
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

// Worker encargado de sincronizar las asistencias del módulo administrativo.
// Actualmente descarga el historial completo del gimnasio.
// Posteriormente también procesará las operaciones administrativas pendientes almacenadas en Room.

public final class AdminAttendanceSyncWorker extends Worker {
    public static final String KEY_ADMIN_UID = "attendance_admin_uid";
    private static final String TAG = "Gym360AdminAttendance";

    public AdminAttendanceSyncWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {

        String adminUid = getInputData().getString(KEY_ADMIN_UID);

        // Descartar trabajos que pertenecen a otra cuenta.
        if (!isSameUser(adminUid)) {
            return Result.failure();
        }

        AttendanceDao dao = AppDatabase.getInstance(getApplicationContext()).attendanceDao();

        try {
            int count = new AttendanceSyncEngine(dao).syncAdminBlocking(adminUid);
            Log.d(TAG, "Asistencias sincronizadas: " + count);
            return Result.success();

        } catch (Exception e) {

            Log.e(TAG, "Error de sincronización administrativa", e);

            if (!isSameUser(adminUid) || isPermanentError(e)) {
                return Result.failure();
            }

            return Result.retry(); // Reintentar errores temporales de comunicación.
        }
    }

    // Comprueba que el trabajo pertenece a la sesión actual.
    private boolean isSameUser(String expectedUid) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && expectedUid != null && expectedUid.equals(current.getUid());
    }

    // Identifica errores que no se solucionarán reintentando automáticamente la misma operación.

    private boolean isPermanentError(Throwable error) {
        for (Throwable t = error;
             t != null;
             t = t.getCause()) {

            if (t instanceof SecurityException || t instanceof IllegalArgumentException) {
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
        return false;
    }
}
