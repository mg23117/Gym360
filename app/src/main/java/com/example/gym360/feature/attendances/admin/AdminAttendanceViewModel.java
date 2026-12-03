package com.example.gym360.feature.attendances.admin;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.example.gym360.data.repository.AdminAttendanceRepositoryImpl;
import com.example.gym360.domain.model.AdminAttendanceItem;
import com.example.gym360.domain.model.UserProfile;
import com.example.gym360.domain.repository.AdminAttendanceRepository;

import java.util.List;

// ViewModel del módulo administrativo de asistencias.
// Conecta la interfaz gráfica con el repositorio Offline-First.
// Conserva los datos observables durante cambios de configuración y delega las operaciones CRUD al repositorio.

public final class AdminAttendanceViewModel extends ViewModel {
    private final AdminAttendanceRepository repository;
    private final LiveData<List<UserProfile>> clients;
    private final LiveData<Integer> pendingCount;

    public AdminAttendanceViewModel(AdminAttendanceRepository repository) {
        this.repository = repository;
        clients = repository.observeClients();
        pendingCount = repository.observePendingCount();
    }

    // Directorio de clientes almacenados en Room.
    public LiveData<List<UserProfile>> getClients() {
        return clients;
    }

    // Cantidad de operaciones pendientes.
    public LiveData<Integer> getPendingCount() {
        return pendingCount;
    }

    // Historial confirmado y pendiente del cliente seleccionado.
    public LiveData<List<AdminAttendanceItem>> getHistory(String userId) {
        return repository.observeHistory(userId);
    }

    // Registrar una asistencia localmente.
    public void create(String userId, String date, String time, AdminAttendanceRepository.Callback callback) {
        repository.createAttendance(userId, date, time, callback);
    }

    // Editar únicamente la fecha y la hora.
    public void update(String attendanceId, String userId, String date, String time, AdminAttendanceRepository.Callback callback) {
        repository.updateAttendance(attendanceId, userId, date, time, callback);
    }

    // Marcar una asistencia como pendiente de eliminación.
    public void delete(String attendanceId, String userId, AdminAttendanceRepository.Callback callback) {
        repository.deleteAttendance(attendanceId, userId, callback);
    }

    // Solicitar una sincronización mediante WorkManager.
    public void sync() {
        repository.requestSync();
    }

    // Factory necesaria para construir el ViewModel con el contexto y el UID del administrador.
    public static class Factory implements ViewModelProvider.Factory {
        private final Context context;
        private final String adminUid;

        public Factory(Context context, String adminUid) {
            this.context = context.getApplicationContext();
            this.adminUid = adminUid;
        }

        @NonNull
        @Override
        @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {

            if (!modelClass.isAssignableFrom(AdminAttendanceViewModel.class)) {
                throw new IllegalArgumentException("ViewModel desconocido");
            }

            AdminAttendanceRepository repository = new AdminAttendanceRepositoryImpl(context, adminUid);

            return (T) new AdminAttendanceViewModel(repository);
        }
    }
}
