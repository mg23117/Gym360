
package com.example.gym360.domain.repository;

import androidx.lifecycle.LiveData;

import com.example.gym360.domain.model.Attendance;

import java.util.List;

/**
 * Contrato del repositorio de asistencias.
 *
 * Define las operaciones disponibles para las capas superiores sin depender directamente de Room, Firestore o WorkManager.
 *
 * El ViewModel utiliza esta interfaz para consultar datos y solicitar actualizaciones del historial.
 */
public interface AttendanceRepository {

    // ==========================================
    // CONSULTAS LOCALES
    // ==========================================

    // Observa el historial completo del cliente.
    LiveData<List<Attendance>> observeAttendances(String userId);

    // Observa las asistencias correspondientes a un mes y año.
    LiveData<List<Attendance>> observeMonthlyAttendances(
            String userId,
            int year,
            int month
    );

    // Observa el total de registros del mes seleccionado.
    LiveData<Integer> observeMonthlyCount(
            String userId,
            int year,
            int month
    );

    // Observa la cantidad de días distintos con asistencia.
    // Se utiliza para calcular el gráfico circular.
    LiveData<Integer> observeDistinctAttendanceDays(
            String userId,
            int year,
            int month
    );

    // Observa la asistencia más reciente para mostrarla en el inicio.
    LiveData<Attendance> observeLatestAttendance(String userId);

    // ==========================================
    // SINCRONIZACIÓN
    // ==========================================

    // Solicita una actualización mediante el Scheduler de WorkManager.
    void requestSync(String userId);

    // Solicita una sincronización manual y notifica el resultado.
    void syncAttendances(String userId, SyncCallback callback);

    // Notifica el resultado de una sincronización.
    interface SyncCallback {

        void onSuccess(int count);

        void onError(String message);
    }
}
