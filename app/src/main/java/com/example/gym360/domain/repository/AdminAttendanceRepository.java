
package com.example.gym360.domain.repository;
import androidx.lifecycle.LiveData;
import com.example.gym360.domain.model.AdminAttendanceItem;
import com.example.gym360.domain.model.UserProfile;
import java.util.List;

// Contrato del repositorio administrativo de asistencias.
// Define las operaciones que utilizará el ViewModel para consultar clientes y gestionar sus asistencias.
// La implementación deberá guardar primero en Room y sincronizar posteriormente con Firestore.

public interface AdminAttendanceRepository {

    // CONSULTAS OBSERVABLES
    LiveData<List<UserProfile>> observeClients();
    LiveData<List<AdminAttendanceItem>> observeHistory(String userId);
    LiveData<Integer> observePendingCount();
    LiveData<Integer> observeDailyCount(String date);

    // OPERACIONES CRUD
    // Registrar una nueva asistencia.
    void createAttendance(String userId, String date, String time, Callback callback);
    // Modificar exclusivamente fecha y hora.
    void updateAttendance(String attendanceId, String userId, String date, String time, Callback callback);
    // Marcar una asistencia como pendiente de eliminación.
    void deleteAttendance(String attendanceId, String userId, Callback callback);
    // Solicitar sincronización mediante WorkManager.
    void requestSync();

    // Callback para notificar el resultado del guardado local.
    // onSuccess no significa que Firestore haya confirmado la operación, sino que ya está almacenada en Room.

    interface Callback {
        void onSuccess();
        void onError(String message);
    }
}
