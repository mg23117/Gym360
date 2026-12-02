
package com.example.gym360.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Transformations;

import com.example.gym360.data.local.dao.AttendanceDao;
import com.example.gym360.data.local.entity.AttendanceEntity;
import com.example.gym360.data.mapper.AttendanceMapper;
import com.example.gym360.data.sync.AttendanceSyncEngine;
import com.example.gym360.data.sync.AttendanceSyncScheduler;
import com.example.gym360.domain.model.Attendance;
import com.example.gym360.domain.repository.AttendanceRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Implementación del repositorio de asistencias del cliente.
 *
 * Room es la fuente local de información para la interfaz gráfica.
 * El repositorio proporciona consultas observables, filtros por mes, resúmenes y solicitudes de sincronización con Firestore.
 *
 * Las operaciones bloqueantes se ejecutan en un hilo secundario y los resultados se notifican desde el hilo principal.
 */
public class AttendanceRepositoryImpl implements AttendanceRepository {

    private static final String TAG = "Gym360AttendanceSync";

    // Hilo secundario compartido para operaciones de I/O.
    private static final ExecutorService IO =
            Executors.newSingleThreadExecutor();

    // Permite notificar resultados de forma segura a la interfaz.
    private static final Handler MAIN =
            new Handler(Looper.getMainLooper());

    private final Context context;
    private final AttendanceDao dao;

    public AttendanceRepositoryImpl(
            @NonNull Context context,
            @NonNull AttendanceDao dao
    ) {
        this.context = context.getApplicationContext();
        this.dao = dao;
    }

    // ==========================================
    // CONSULTAS LOCALES
    // ==========================================

    /**
     * Observa el historial completo del cliente.
     *
     * LiveData notifica automáticamente cuando Room recibe nuevas asistencias o modifica las existentes.
     */
    @Override
    public LiveData<List<Attendance>> observeAttendances(String userId) {
        assertOwnUser(userId);

        return Transformations.map(dao.observeByUser(userId), AttendanceRepositoryImpl::toDomainList);
    }

    /**
     * Consulta las asistencias de un mes y año específicos.
     *
     * El filtro se realiza localmente, sin consultar Firestore cada vez que el cliente cambia el mes.
     */
    @Override
    public LiveData<List<Attendance>> observeMonthlyAttendances(String userId, int year, int month) {
        assertOwnUser(userId);

        YearMonth selectedMonth = YearMonth.of(year, month);

        String startDate = selectedMonth.atDay(1).toString();

        String endDateExclusive = selectedMonth
                .plusMonths(1)
                .atDay(1)
                .toString();
        return Transformations.map(dao.observeByMonth(userId, startDate, endDateExclusive), AttendanceRepositoryImpl::toDomainList);
    }

    /**
     * Obtiene el total de asistencias registradas durante el mes.
     * Incluye varias entradas realizadas durante un mismo día.
     */
    @Override
    public LiveData<Integer> observeMonthlyCount(String userId, int year, int month) {
        assertOwnUser(userId);

        YearMonth selectedMonth = YearMonth.of(year, month);

        return dao.observeMonthlyCount(
                userId,
                selectedMonth.atDay(1).toString(),
                selectedMonth.plusMonths(1).atDay(1).toString()
        );
    }

    /**
     * Obtiene la cantidad de días diferentes con asistencia.
     * Este valor se utilizará para calcular el gráfico circular.
     */
    @Override
    public LiveData<Integer> observeDistinctAttendanceDays(String userId, int year, int month) {
        assertOwnUser(userId);

        YearMonth selectedMonth = YearMonth.of(year, month);

        return dao.observeDistinctAttendanceDays(
                userId,
                selectedMonth.atDay(1).toString(),
                selectedMonth.plusMonths(1).atDay(1).toString()
        );
    }

    /**
     * Observa la asistencia más reciente del cliente.
     * Se utiliza principalmente en la pantalla de inicio.
     */
    @Override
    public LiveData<Attendance> observeLatestAttendance(String userId) {
        assertOwnUser(userId);

        return Transformations.map(dao.observeLatestAttendance(userId), AttendanceMapper::fromEntityToDomain);
    }

    // ==========================================
    // SINCRONIZACIÓN
    // ==========================================

    /**
     * Programa una actualización mediante WorkManager.
     *
     * Si el cliente está sin conexión, el trabajo queda pendiente hasta que el dispositivo pueda conectarse.
     */
    @Override
    public void requestSync(String userId) {

        if (!isOwnUser(userId)) {
            return;
        }

        try {
            AttendanceSyncScheduler.enqueue(context, userId);
        } catch (RuntimeException e) {
            Log.e(TAG, "No se pudo programar la sincronización", e);
        }
    }

    /**
     * Ejecuta una sincronización inmediata en el hilo de I/O.
     *
     * Se utiliza para actualizaciones manuales o cuando AutoSync detecta cambios en Firestore.
     */
    @Override
    public void syncAttendances(String userId, SyncCallback callback) {

        IO.execute(() -> {

            try {
                assertOwnUser(userId);
                int count = new AttendanceSyncEngine(dao)
                        .syncBlocking(userId);

                // Notificar el resultado en el hilo principal.
                MAIN.post(() -> {

                    if (!isOwnUser(userId)) {
                        callback.onError("La sesión cambió");
                        return;
                    }

                    callback.onSuccess(count);
                });

            } catch (Exception e) {

                String errorMessage = message(e);

                MAIN.post(() ->
                        callback.onError(errorMessage)
                );
            }
        });
    }

    // ==========================================
    // MÉTODOS AUXILIARES
    // ==========================================

    //Convierte una lista de entidades de Room en modelos de dominio utilizados por la interfaz gráfica.
    private static List<Attendance> toDomainList(List<AttendanceEntity> entities) {

        List<Attendance> result = new ArrayList<>();

        if (entities != null) {
            for (AttendanceEntity entity : entities) {
                result.add(AttendanceMapper.fromEntityToDomain(entity));
            }
        }
        return result;
    }

    /**
     * Comprueba que el UID solicitado pertenece
     * al cliente autenticado actualmente.
     */
    private static boolean isOwnUser(String userId) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        return current != null && userId != null && userId.equals(current.getUid());
    }

    // Impide que el repositorio del cliente consulte información local de otras cuentas.
    private static void assertOwnUser(String userId) {

        if (!isOwnUser(userId)) {
            throw new IllegalStateException("No tienes autorización para consultar estas asistencias");
        }
    }

    // Recupera el mensaje original de una excepción.
    private static String message(Exception e) {

        Throwable cause = e;

        while (cause.getCause() != null) {
            cause = cause.getCause();
        }

        return cause.getMessage() == null
                ? "No se pudieron actualizar las asistencias"
                : cause.getMessage();
    }
}
