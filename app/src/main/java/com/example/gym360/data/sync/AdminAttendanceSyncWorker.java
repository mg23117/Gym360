
package com.example.gym360.data.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.gym360.core.auth.AdminAttendanceSession;
import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.dao.AttendanceDao;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestoreException;

// Worker encargado de ejecutar la sincronización administrativa del módulo de asistencias.
// Procesa las operaciones pendientes almacenadas en Room y descarga el historial de asistencias y clientes.
// Los errores temporales se reintentan automáticamente.
// Los errores permanentes conservan los cambios localespara evitar perder información.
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

        // El trabajo debe pertenecer a la sesión actual.
        if (!isSameUser(adminUid) || isStopped()) {
            return Result.failure();
        }
        AppDatabase database = AppDatabase.getInstance(getApplicationContext());
        AttendanceDao dao = database.attendanceDao();
        try {
            // Ejecutar la sincronización administrativa completa.
            int confirmed = new AttendanceSyncEngine(dao).syncAdminBlocking(adminUid, database);

            // Comprobar si aparecieron nuevas operaciones
            // durante la ejecución del Worker.
            int remaining = database.attendancePendingDao().getPendingCount(adminUid);

            Log.d(TAG, "Operaciones enviadas: " + confirmed + " | Pendientes: " + remaining);

            if (!isSameUser(adminUid) || isStopped()) {
                return Result.failure();
            }

            // Si todavía hay operaciones, continuar
            // en una próxima ejecución.
            return remaining == 0
                    ? Result.success()
                    : Result.retry();

        } catch (Exception e) {
            Log.e(TAG, "Error de sincronización administrativa", e);

            // Revocar el acceso local si se detectó
            // una pérdida de permisos administrativos.
            if (isPermissionError(e) && isSameUser(adminUid)) {
                AdminAttendanceSession.clear();
            }
            if (!isSameUser(adminUid) || isStopped() || isPermanentError(e)) {
                return Result.failure();
            }

            // Los errores de red y timeout se reintentan.
            return Result.retry();
        }
    }

    // Comprueba que el trabajo corresponde a la cuenta que continúa autenticada en Firebase.
    private boolean isSameUser(String expectedUid) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && expectedUid != null && expectedUid.equals(current.getUid());
    }

    // Detecta errores relacionados con los permisos o la autenticación de la cuenta administrativa.
    private boolean isPermissionError(Throwable error) {
        for (Throwable t = error;
             t != null;
             t = t.getCause()) {

            if (t instanceof SecurityException) {
                return true;
            }

            if (t instanceof FirebaseFirestoreException) {
                FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) t).getCode();
                if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED || code == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                    return true;
                }
            }
        }
        return false;
    }

    // Identifica errores permanentes que no deben generar ciclos indefinidos de reintentos.
    private boolean isPermanentError(Throwable error) {
        if (isPermissionError(error)) {
            return true;
        }

        for (Throwable t = error;
             t != null;
             t = t.getCause()) {

            if (t instanceof IllegalArgumentException) {
                return true;
            }

            if (t instanceof FirebaseFirestoreException) {
                FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) t).getCode();

                if (code == FirebaseFirestoreException.Code.INVALID_ARGUMENT || code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
                    return true;
                }
            }
        }
        return false;
    }
}
