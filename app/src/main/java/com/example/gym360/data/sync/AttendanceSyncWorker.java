
package com.example.gym360.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.dao.AttendanceDao;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestoreException;

/**
 * Worker encargado de ejecutar la sincronización de asistencias programada mediante WorkManager.
 *
 * Verifica la sesión, ejecuta el motor de sincronización y determina si el trabajo debe finalizar o reintentarse según el error recibido.
 */
public final class AttendanceSyncWorker extends Worker {

    private static final String TAG = "Gym360AttendanceSync";

    public AttendanceSyncWorker(
            @NonNull Context appContext,
            @NonNull WorkerParameters workerParams
    ) {
        super(appContext, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {

        // Recuperar el UID asociado al trabajo.
        String userId = getInputData().getString(AttendanceSyncScheduler.KEY_USER_ID);

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        // No ejecutar trabajos pertenecientes a una sesión anterior.
        if (userId == null || current == null || !userId.equals(current.getUid())) {
            Log.d(TAG, "Trabajo descartado: sesión inválida o cambiada");
            return Result.success();
        }

        AttendanceDao dao = AppDatabase.getInstance(getApplicationContext()).attendanceDao();

        try {

            // Ejecutar la descarga y actualización de Room.
            int count = new AttendanceSyncEngine(dao).syncBlocking(userId);

            Log.d(TAG, "Asistencias descargadas: " + count);

            return Result.success();

        } catch (Exception e) {

            Log.w(TAG, "No se pudieron sincronizar las asistencias", e);

            // Los errores permanentes no deben producir un ciclo infinito de reintentos.
            if (isPermanentError(e)) {
                return Result.failure();
            }

            // Los errores temporales, como problemas de conexión o timeout, se reintentarán mediante WorkManager.
            return Result.retry();
        }
    }

    /**
     * Identifica errores que no se solucionarán simplemente
     * reintentando la operación.
     */
    private boolean isPermanentError(Throwable error) {

        for (Throwable t = error; t != null; t = t.getCause()) {

            if (t instanceof IllegalArgumentException) {
                return true;
            }

            if (t instanceof FirebaseFirestoreException) {

                FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) t).getCode();

                return code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                        || code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                        || code == FirebaseFirestoreException.Code.INVALID_ARGUMENT
                        || code == FirebaseFirestoreException.Code.FAILED_PRECONDITION;
            }
        }

        // Si la sesión cambió durante la sincronización, no tiene sentido reintentar para la cuenta anterior.
        String expectedUid = getInputData().getString(
                AttendanceSyncScheduler.KEY_USER_ID
        );

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        return expectedUid == null || current == null || !expectedUid.equals(current.getUid());
    }
}
