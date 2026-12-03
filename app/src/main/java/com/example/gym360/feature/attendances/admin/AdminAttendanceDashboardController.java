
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
import com.example.gym360.data.sync.AdminAttendanceSyncScheduler;
import com.example.gym360.domain.model.AttendanceTime;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

import java.util.List;
import com.example.gym360.core.auth.AdminAttendanceSession;
import com.example.gym360.data.local.dao.AttendancePendingDao;
import com.google.firebase.firestore.FirebaseFirestoreException;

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
    // DAO que combina las asistencias confirmadas con las operaciones administrativas pendientes.
    private final AttendancePendingDao pendingDao;
    private final String adminUid;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ListenerRegistration registration;
    // Listener para detectar clientes nuevos o cambios de nombre.
    private ListenerRegistration clientsRegistration;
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

        pendingDao = AppDatabase.getInstance(context).attendancePendingDao();
    }


    /**
     * Activa la observación del contador y los cambios remotos.
     *
     * Configura dos listeners independientes:
     *
     * 1. attendances: detecta cambios en las asistencias.
     * 2. users: detecta clientes nuevos o cambios de nombre.
     *
     * Los listeners únicamente solicitan sincronizaciones.
     * La información mostrada en pantalla proviene de Room.
     */
    public void start() {

        // Evitar iniciar el controlador más de una vez o utilizar una sesión que ya no corresponde.
        if (active || !isSameUser()) return;

        active = true;

        final int currentGeneration = ++generation;

        observeToday();

        scheduleMidnightRefresh();


        // OBSERVAR WORKMANAGER
        // Permite conocer cuándo se ha completado una sincronización administrativa.
        workInfo = WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(AdminAttendanceSyncScheduler.workName(adminUid));

        workInfo.observe(lifecycleOwner, workObserver);

        // LISTENER DE ASISTENCIAS
        // Detecta registros, ediciones y eliminaciones
        // realizadas en la colección attendances.
        registration = FirebaseFirestore.getInstance()
                .collection("attendances")
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (snapshot, error) -> {

                            // Ignorar respuestas de una sesión anterior
                            // o de un controlador que ya fue detenido.
                            if (!active || generation != currentGeneration || !isSameUser()) {
                                return;
                            }

                            if (error != null) {
                                Log.e(TAG, "Error del listener administrativo", error);

                                // Revocar la autorización únicamente cuando existe un problema de permisos.
                                if (error.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED || error.getCode() == FirebaseFirestoreException.Code.UNAUTHENTICATED) {

                                    authorized = false;
                                    AdminAttendanceSession.clear();
                                }

                                renderCount();
                                return;
                            }

                            if (snapshot == null) return;
                            // No utilizar información de caché o escrituras pendientes como datos confirmados.
                            if (snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) {
                                return;
                            }
                            // Firestore permitió la consulta administrativa.
                            authorized = true;
                            AdminAttendanceSession.authorize(adminUid);
                            renderCount();

                            // Descargar los cambios y actualizar Room.
                            AdminAttendanceSyncScheduler.enqueue(context, adminUid);
                        }
                );

        // LISTENER DEL DIRECTORIO DE CLIENTES
        // Este listener es independiente del de asistencias.
        // Detecta clientes nuevos y modificaciones de nombres.
        clientsRegistration = FirebaseFirestore.getInstance()
                .collection("users")
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (clientsSnapshot, clientsError) -> {
                            // Ignorar respuestas de sesiones anteriores.
                            if (!active || generation != currentGeneration || !isSameUser()) {
                                return;
                            }

                            if (clientsError != null) {
                                Log.e(TAG, "Error actualizando directorio de clientes", clientsError
                                );

                                // Revocar los permisos locales si el servidor
                                // rechaza la consulta administrativa.
                                if (clientsError.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED || clientsError.getCode() == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                                    authorized = false;
                                    AdminAttendanceSession.clear();
                                    renderCount();
                                }
                                return;
                            }

                            // Ignorar datos que todavía no están
                            // confirmados por el servidor.
                            if (clientsSnapshot == null
                                    || clientsSnapshot.getMetadata().isFromCache()
                                    || clientsSnapshot.getMetadata().hasPendingWrites()) {

                                return;
                            }

                            // Solicitar la descarga del directorio
                            // mediante el Worker administrativo.
                            AdminAttendanceSyncScheduler.enqueue(
                                    context,
                                    adminUid
                            );
                        }
                );


        // SINCRONIZACIÓN INICIAL
        // Solicitar una actualización al abrir la Activity.
        // Si no hay conexión, WorkManager esperará hasta recuperarla.
        AdminAttendanceSyncScheduler.enqueue(
                context,
                adminUid
        );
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
        // Contar registros confirmados y operaciones offline del administrador autenticado.
        dailyCount = pendingDao.observeAdminDailyCount(adminUid, observedDate);

        dailyCount.observe(lifecycleOwner, countObserver);
    }

    // Actualiza el contador utilizando el resultado combinado de las tablas de Room.
    private void renderCount() {
        if (!active || !isSameUser() || !authorized || !hasSnapshot || !AdminAttendanceSession.isAuthorized(adminUid)) {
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

        // Detener el listener del directorio administrativo.
        if (clientsRegistration != null) {
            clientsRegistration.remove();
            clientsRegistration = null;
        }
    }

    // Comprueba que la cuenta autenticada continúa siendo la misma.
    private boolean isSameUser() {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && adminUid.equals(current.getUid());
    }
}
