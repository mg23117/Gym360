
package com.example.gym360.data.sync;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.concurrent.TimeUnit;

/**
 * Scheduler encargado de programar la sincronización de asistencias mediante WorkManager.
 *
 * Los trabajos requieren conexión a internet y están asociados al UID del cliente que solicita la actualización.
 */
public final class AttendanceSyncScheduler {

    private static final String UNIQUE_WORK_NAME =
            "gym360_attendance_sync_";

    // Clave utilizada para enviar el UID al Worker.
    public static final String KEY_USER_ID = "attendance_user_id";

    private AttendanceSyncScheduler() {
    }

    /**
     * Programa una sincronización para el cliente autenticado.
     *
     * Si no existe conexión, WorkManager conserva el trabajo
     * pendiente hasta que se cumplan las condiciones necesarias.
     */
    public static void enqueue(Context context, String userId) {

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        // No programar trabajos de otras cuentas o sin sesión.
        if (current == null || !current.getUid().equals(userId)) {
            return;
        }

        // Enviar el UID al Worker para identificar la sesión.
        Data inputData = new Data.Builder()
                .putString(KEY_USER_ID, userId)
                .build();

        // El trabajo solo puede ejecutarse si existe conexión.
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        OneTimeWorkRequest request =
                new OneTimeWorkRequest.Builder(
                        AttendanceSyncWorker.class
                )
                        .setInputData(inputData)
                        .setConstraints(constraints)
                        .setBackoffCriteria(
                                BackoffPolicy.EXPONENTIAL,
                                30,
                                TimeUnit.SECONDS
                        )
                        .build();

        // Cada cliente tiene su propio trabajo de sincronización.
        // KEEP evita acumular descargas equivalentes pendientes.
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(
                        UNIQUE_WORK_NAME + userId,
                        ExistingWorkPolicy.KEEP,
                        request
                );
    }

    /**
     * Cancela los trabajos pendientes de un cliente.
     *
     * Se puede utilizar al cerrar sesión para evitar que trabajos antiguos se ejecuten después de cambiar de cuenta.
     */
    public static void cancel(Context context, String userId) {

        if (userId == null || userId.trim().isEmpty()) {
            return;
        }

        WorkManager.getInstance(context.getApplicationContext())
                .cancelUniqueWork(UNIQUE_WORK_NAME + userId);
    }
}
