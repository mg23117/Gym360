
package com.example.gym360.feature.attendances.admin;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.TextView;

import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import android.content.Context;

import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.dao.AttendanceDao;
import com.example.gym360.data.sync.AdminAttendanceSyncScheduler;
import com.example.gym360.domain.model.AttendanceTime;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

import java.util.List;

/**
 * Controlador encargado de actualizar el contador
 * de asistencias del panel administrativo.
 *
 * Observa los registros almacenados en Room y utiliza
 * Firestore únicamente para detectar cambios remotos.
 *
 * También actualiza el filtro cuando comienza un nuevo día
 * según la zona horaria de El Salvador.
 */
public final class AdminAttendanceDashboardController {

    private static final String TAG =
            "Gym360AdminAttendance";

    private final Context context;
    private final LifecycleOwner lifecycleOwner;
    private final TextView counter;
    private final AttendanceDao dao;
    private final String adminUid;

    private final Handler main =
            new Handler(Looper.getMainLooper());

    private ListenerRegistration registration;

    private LiveData<Integer> dailyCount;

    private LiveData<List<WorkInfo>> workInfo;

    private boolean active;

    // Solo mostrar el conteo administrativo después
    // de confirmar los permisos mediante el servidor.
    private boolean authorized;

    // Indica que existe una descarga administrativa completada.
    private boolean hasSnapshot;

    private int cachedCount;

    private String observedDate;

    private int generation;

    private final Observer<Integer> countObserver = count -> {

        cachedCount = count == null ? 0 : count;

        renderCount();
    };

    private final Observer<List<WorkInfo>> workObserver = items -> {

        if (items == null || !isSameUser()) return;

        for (WorkInfo item : items) {

            if (item.getState() == WorkInfo.State.SUCCEEDED) {

                hasSnapshot = true;
                break;
            }
        }

        renderCount();
    };

    // Tarea que se ejecuta cuando comienza un nuevo día.
    private final Runnable midnightTask = this::refreshAtMidnight;

    // Actualiza el contador cuando cambia la fecha del gimnasio.
    // Cambia la consulta de Room al nuevo día, programa la siguiente actualización y solicita sincronizar Firestore.
    private void refreshAtMidnight() {

        if (!active || !isSameUser()) {
            return;
        }

        observeToday();

        scheduleMidnightRefresh();

        AdminAttendanceSyncScheduler.enqueue(context, adminUid);
    }

    public AdminAttendanceDashboardController(Context context, LifecycleOwner lifecycleOwner, TextView counter, String adminUid) {
        this.context = context.getApplicationContext();
        this.lifecycleOwner = lifecycleOwner;
        this.counter = counter;
        this.adminUid = adminUid;

        dao = AppDatabase.getInstance(context).attendanceDao();
    }

    // Activa la observación del contador y los cambios remotos.
    public void start() {

        if (active || !isSameUser()) return;
        active = true;
        final int currentGeneration = ++generation;
        observeToday();
        scheduleMidnightRefresh();

        // Observar el resultado de las tareas de WorkManager.
        workInfo = WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(AdminAttendanceSyncScheduler.workName(adminUid));

        workInfo.observe(lifecycleOwner, workObserver);

        // Una consulta global solo está permitida al administrador.
        // No utilizar el contenido del listener para mostrar el contador:
        // los datos de la interfaz deben provenir de Room.
        registration = FirebaseFirestore.getInstance()
                .collection("attendances")
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (snapshot, error) -> {

                            if (!active || generation != currentGeneration || !isSameUser()) {
                                return;
                            }

                            if (error != null) {
                                Log.e(TAG, "Error del listener administrativo", error);
                                authorized = false;
                                renderCount();
                                return;
                            }

                            if (snapshot == null) return;

                            // Cuando Firestore responde desde caché, mantener la última información disponible.
                            if (snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) {
                                return;
                            }

                            authorized = true; // El servidor permitió la consulta global.
                            renderCount();

                            AdminAttendanceSyncScheduler.enqueue(context, adminUid); // Descargar y actualizar Room mediante WorkManager.
                        }
                );

        // Solicitar una actualización incluso si no hay conexión.
        AdminAttendanceSyncScheduler.enqueue(context, adminUid);
    }

    // Cambia la consulta de Room al día actual.
    // Se llama al iniciar el controlador y al llegar la medianoche.
    private void observeToday() {
        if (dailyCount != null) {
            dailyCount.removeObserver(countObserver);
        }

        observedDate = AttendanceTime.today();
        cachedCount = 0;
        counter.setText("—");
        dailyCount = dao.observeDailyAttendanceCount(observedDate);

        dailyCount.observe(lifecycleOwner, countObserver);
    }

    // Actualiza el TextView utilizando exclusivamente el valor obtenido desde Room.
    private void renderCount() {

        if (!active || !isSameUser() || !authorized || !hasSnapshot) {
            counter.setText("—");
            return;
        }

        counter.setText(String.valueOf(cachedCount));
    }

    // Programa una actualización al comenzar el siguiente día.
    private void scheduleMidnightRefresh() {
        main.removeCallbacks(midnightTask);
        main.postDelayed(midnightTask, AttendanceTime.millisUntilNextDay());
    }

    // Elimina los observadores y listeners cuando la Activity deja de estar visible.
    // Los trabajos de WorkManager pueden continuar ejecutándose.
    public void stop() {

        active = false;
        generation++;
        main.removeCallbacks(midnightTask);

        if (registration != null) {
            registration.remove();
            registration = null;
        }

        if (dailyCount != null) {
            dailyCount.removeObserver(countObserver);
            dailyCount = null;
        }

        if (workInfo != null) {
            workInfo.removeObserver(workObserver);
            workInfo = null;
        }
    }

    // Comprueba que la cuenta autenticada continúa siendo la misma.
    private boolean isSameUser() {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && adminUid.equals(current.getUid());
    }
}
