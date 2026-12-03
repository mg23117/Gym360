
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

//Programa las tareas de sincronización administrativa utilizando WorkManager.
// Cada administrador tiene su propia cadena de trabajos,  evitando mezclar solicitudes de diferentes cuentas.
public final class AdminAttendanceSyncScheduler {

    private static final String PREFIX = "gym360_admin_attendance_sync_";

    private AdminAttendanceSyncScheduler() {}

    // Nombre único de la cadena de sincronización.
    public static String workName(String adminUid) {
        return PREFIX + adminUid;
    }

    // Programa una sincronización que requiere conexión.
    // Si no existe internet, WorkManager mantiene el trabajo pendiente hasta que se cumplan las restricciones.
    public static void enqueue(Context context, String adminUid) {

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        if (current == null || !current.getUid().equals(adminUid)) {
            return;
        }

        Data data = new Data.Builder().putString(AdminAttendanceSyncWorker.KEY_ADMIN_UID, adminUid).build();

        Constraints constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(AdminAttendanceSyncWorker.class)
                        .setInputData(data)
                        .setConstraints(constraints)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build();

        // No cancelar un trabajo que podría estar procesando una operación importante.
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniqueWork(workName(adminUid), ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    // Cancela los trabajos de la cuenta administrativa cuando se cierra sesión.
    public static void cancel(Context context, String adminUid) {
        if (adminUid == null) return;
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(workName(adminUid));
    }
}
