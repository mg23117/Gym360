
package com.example.gym360.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.Transformations;

import com.example.gym360.core.auth.AdminAttendanceSession;
import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.dao.AdminClientDao;
import com.example.gym360.data.local.dao.AttendanceDao;
import com.example.gym360.data.local.dao.AttendancePendingDao;
import com.example.gym360.data.local.entity.AdminClientEntity;
import com.example.gym360.data.local.entity.AttendanceEntity;
import com.example.gym360.data.local.entity.AttendancePendingEntity;
import com.example.gym360.data.mapper.AttendanceMapper;
import com.example.gym360.data.sync.AdminAttendanceSyncScheduler;
import com.example.gym360.domain.model.AdminAttendanceItem;
import com.example.gym360.domain.model.UserProfile;
import com.example.gym360.domain.repository.AdminAttendanceRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.time.LocalDate;
import com.example.gym360.domain.model.AttendanceTime;

/**
 * Repositorio administrativo de asistencias
 * Implementa la arquitectura Offline-First:
 *
 * 1. Valida los permisos y los datos.
 * 2. Guarda las operaciones pendientes en Room.
 * 3. Actualiza las consultas observables mediante LiveData.
 * 4. Solicita sincronizar mediante WorkManager.
 *
 * Nunca escribe directamente en Firestore desde la interfaz.
 * Las operaciones se asocian al UID del administrador.
 */
public final class AdminAttendanceRepositoryImpl implements AdminAttendanceRepository {
    private static final String TAG = "Gym360AdminAttendance";
    // Hilo secundario para realizar operaciones sobre Room.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    // Permite entregar los callbacks al hilo de la interfaz.
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context context;
    private final AppDatabase database;
    private final AttendanceDao attendanceDao;
    private final AttendancePendingDao pendingDao;
    private final AdminClientDao clientDao;
    private final String adminUid;

    public AdminAttendanceRepositoryImpl(Context context, String adminUid) {

        // No crear el repositorio para una cuenta no autorizada.
        AdminAttendanceSession.requireAuthorization(adminUid);

        this.context = context.getApplicationContext();
        this.adminUid = adminUid;

        database = AppDatabase.getInstance(this.context);
        attendanceDao = database.attendanceDao();
        pendingDao = database.attendancePendingDao();
        clientDao = database.adminClientDao();
    }

    // CONSULTAS OBSERVABLES
    // Observa el directorio de clientes almacenado localmente. No consulta directamente Firestore.

    @Override
    public LiveData<List<UserProfile>> observeClients() {
        AdminAttendanceSession.requireAuthorization(adminUid);

        return Transformations.map(clientDao.observeClients(adminUid), entities -> {
                    List<UserProfile> result = new ArrayList<>();

                    if (!AdminAttendanceSession.isAuthorized(adminUid)) {
                        return result;
                    }

                    if (entities != null) {
                        for (AdminClientEntity client : entities) {
                            // El directorio administrativo únicamente
                            // almacena UID y nombre, no correo.
                            result.add(new UserProfile(client.getUid(), client.getFullName(), ""));
                        }
                    }
                    return result;
                }
        );
    }

    // Observa las asistencias confirmadas y las operaciones pendientes correspondientes al cliente seleccionado.
    @Override
    public LiveData<List<AdminAttendanceItem>> observeHistory(String userId) {
        AdminAttendanceSession.requireAuthorization(adminUid);
        if (!AttendanceMapper.validUserId(userId)) {
            throw new IllegalArgumentException("UID del cliente inválido");
        }

        return Transformations.map(pendingDao.observeAdminHistory(adminUid, userId),
                entities -> {
                    List<AdminAttendanceItem> result = new ArrayList<>();
                    if (!AdminAttendanceSession.isAuthorized(adminUid)) {
                        return result;
                    }

                    if (entities != null) {
                        for (AttendanceEntity entity : entities) {
                            boolean pending = !AttendanceEntity.SYNCED.equals(entity.getSyncStatus());
                            result.add(new AdminAttendanceItem(
                                    AttendanceMapper.fromEntityToDomain(entity), pending
                            ));
                        }
                    }
                    return result;
                }
        );
    }

    // Observa la cantidad de operaciones pendientes del administrador autenticado.
    @Override
    public LiveData<Integer> observePendingCount() {
        AdminAttendanceSession.requireAuthorization(adminUid);
        return Transformations.map(pendingDao.observePendingCount(adminUid), count -> AdminAttendanceSession.isAuthorized(adminUid) ? count : null
        );
    }

    // Observa el contador diario incluyendo cambios offline.
    @Override
    public LiveData<Integer> observeDailyCount(String date) {
        AdminAttendanceSession.requireAuthorization(adminUid);
        if (!AttendanceMapper.validDate(date)) {
            throw new IllegalArgumentException("Fecha inválida");
        }

        return Transformations.map(pendingDao.observeAdminDailyCount(adminUid, date),
                count -> AdminAttendanceSession.isAuthorized(adminUid) ? count : null
        );
    }


    // REGISTRAR ASISTENCIA
    //Genera un UUID y guarda la asistencia como una operación pendiente de sincronización.
    @Override
    public void createAttendance(String userId, String date, String time, Callback callback) {
        executeLocalOperation(() -> {
            validateAttendance(userId, date, time);

            // Verificar que el cliente existe en el
            // directorio previamente descargado.
            if (clientDao.findClient(adminUid, userId) == null) {
                throw new IllegalArgumentException("El cliente no está disponible localmente");
            }

            // Generar un identificador compatible
            // con las reglas de seguridad de Firestore.
            String attendanceId = UUID.randomUUID().toString();

            AttendancePendingEntity operation = new AttendancePendingEntity(adminUid, attendanceId, userId, date, time,
                            AttendancePendingEntity.PENDING_UPSERT,
                            1,
                            System.currentTimeMillis());

            pendingDao.upsert(operation);
        }, callback);
    }


    // EDITAR ASISTENCIA
    // Actualiza exclusivamente la fecha y hora.
    // Conserva el UUID y el propietario de la asistencia.
    // Incrementa la revisión para proteger modificaciones realizadas durante una sincronización.
    @Override
    public void updateAttendance(String attendanceId, String userId, String date, String time, Callback callback) {
        executeLocalOperation(() -> {
            validateAttendance(userId, date, time);

            AttendanceEntity current = requireVisibleAttendance(attendanceId, userId);

            long revision = current.getLocalRevision() + 1;

            AttendancePendingEntity operation = new AttendancePendingEntity(adminUid, attendanceId, userId, date, time,
                            AttendancePendingEntity.PENDING_UPSERT,
                            revision,
                            System.currentTimeMillis());

            pendingDao.upsert(operation);
        }, callback);
    }


    // ELIMINAR ASISTENCIA
    // Oculta la asistencia mediante una operación pendiente.
    // No elimina directamente el registro confirmado hasta que Firestore acepte la operación.
    @Override
    public void deleteAttendance(String attendanceId, String userId, Callback callback) {
        executeLocalOperation(() -> {

            AttendanceEntity current = requireVisibleAttendance(attendanceId, userId);

            AttendancePendingEntity operation = new AttendancePendingEntity(adminUid, attendanceId, userId, current.getDate(), current.getTime(),
                            AttendancePendingEntity.PENDING_DELETE,
                            current.getLocalRevision() + 1,
                            System.currentTimeMillis());

            pendingDao.upsert(operation);
        }, callback);
    }


    // CONSULTA INDIVIDUAL COMBINADA
    // Obtiene la versión actualmente visible de una asistencia.
    // Primero consulta las operaciones pendientes del administrador.
    // Si no existe ninguna, consulta el registro confirmado.
    // Debe ejecutarse dentro de una transacción de Room.
    private AttendanceEntity requireVisibleAttendance(String attendanceId, String userId) {
        if (!AttendanceMapper.validId(attendanceId) || !AttendanceMapper.validUserId(userId)) {
            throw new IllegalArgumentException("Identificador de asistencia inválido");
        }

        AttendancePendingEntity pending = pendingDao.findById(adminUid, attendanceId);

        if (pending != null) {
            if (!userId.equals(pending.getUserId())) {
                throw new IllegalArgumentException("La asistencia pertenece a otro cliente");
            }

            if (AttendancePendingEntity.PENDING_DELETE.equals(pending.getSyncStatus())) {
                throw new IllegalStateException("La asistencia ya fue eliminada");
            }

            return new AttendanceEntity(pending.getAttendanceId(), pending.getUserId(), pending.getDate(),
                    pending.getTime(), pending.getSyncStatus(), pending.getLocalRevision()
            );
        }

        AttendanceEntity confirmed = attendanceDao.getById(attendanceId);

        if (confirmed == null || !userId.equals(confirmed.getUserId()) || !AttendanceEntity.SYNCED.equals(confirmed.getSyncStatus())) {
            throw new IllegalArgumentException("La asistencia no existe o ya no está disponible");
        }
        return confirmed;
    }

    // EJECUCIÓN DE OPERACIONES LOCALES
    // Ejecuta las escrituras desde un hilo de I/O.
    // La transacción protege la lectura de la revisión anterior y el almacenamiento de la nueva operación.
    private void executeLocalOperation(Runnable operation, Callback callback) {
        IO.execute(() -> {
            try {
                AdminAttendanceSession.requireAuthorization(adminUid);
                database.runInTransaction(() -> {
                    AdminAttendanceSession.requireAuthorization(adminUid);
                    operation.run();
                });

                // La operación ya está almacenada localmente.
                // Si falla la programación del Worker, no se pierde la información guardada.
                requestSyncSafely();

                MAIN.post(() -> {
                    if (AdminAttendanceSession.isAuthorized(adminUid)) {
                        callback.onSuccess();
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "Error guardando asistencia local", e);

                MAIN.post(() -> {
                    if (AdminAttendanceSession.isAuthorized(adminUid)) {
                        callback.onError(message(e));
                    }
                });
            }
        });
    }


    // SINCRONIZACIÓN
    @Override
    public void requestSync() {
        AdminAttendanceSession.requireAuthorization(adminUid);
        AdminAttendanceSyncScheduler.enqueue(context, adminUid);
    }

    private void requestSyncSafely() {
        try {
            requestSync();
        } catch (RuntimeException e) {
            Log.e(TAG, "La operación quedó guardada, pero no se pudo programar la sincronización", e);
        }
    }


    // VALIDACIONES
    // Valida los datos antes de almacenar una operación administrativa en Room.
    // Impide registrar o editar asistencias con fechas futuras.
    private static void validateAttendance(String userId, String date, String time) {

        if (!AttendanceMapper.validUserId(userId)) {throw new IllegalArgumentException("UID del cliente inválido");
        }

        if (!AttendanceMapper.validDate(date)) {
            throw new IllegalArgumentException("Selecciona una fecha válida");
        }

        // Impedir guardar asistencias en fechas que todavía no han ocurrido.
        LocalDate selectedDate = LocalDate.parse(date);
        LocalDate today = LocalDate.parse(AttendanceTime.today());

        if (selectedDate.isAfter(today)) {throw new IllegalArgumentException("No puedes registrar asistencias en fechas futuras");
        }

        if (!AttendanceMapper.validTime(time)) {throw new IllegalArgumentException("Selecciona una hora válida");
        }
    }

    private static String message(Exception e) {
        return e.getMessage() == null
                ? "Ocurrió un error al guardar la asistencia"
                : e.getMessage();
    }
}
