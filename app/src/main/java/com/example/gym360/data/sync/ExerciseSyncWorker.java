package com.example.gym360.data.sync;

import android.Manifest;
import android.app.*;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.*;
import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.entity.ExerciseEntity;
import com.example.gym360.data.repository.ExerciseRepositoryImpl;
import com.example.gym360.domain.model.Exercise;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.*;
import java.util.*;
import java.util.concurrent.*;

public final class ExerciseSyncWorker extends Worker {
    public ExerciseSyncWorker(@NonNull Context c, @NonNull WorkerParameters p) {
        super(c, p);
    }

    public static void schedule(Context context, String uid) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(ExerciseSyncWorker.class)
                .setInputData(new Data.Builder().putString("uid", uid).build())
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build();
        WorkManager.getInstance(context).enqueueUniqueWork("gym360-exercises-" + uid,
                ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    @NonNull
    @Override
    public Result doWork() {
        String uid = getInputData().getString("uid");
        if (uid == null || !ExerciseRepositoryImpl.same(uid))
            return Result.success();
        String scope = ExerciseRepositoryImpl.scope(uid, true);
        AppDatabase db = AppDatabase.getInstance(getApplicationContext());
        FirebaseFirestore remote = FirebaseFirestore.getInstance();
        int notified = 0;
        boolean retry = false;
        try {
            if (!Tasks.await(remote.collection("admin_users").document(uid).get(Source.SERVER), 25, TimeUnit.SECONDS)
                    .exists()) {
                for (ExerciseEntity row : db.exerciseDao().pending(scope))
                    db.exerciseDao().fail(scope, row.id, row.revision,
                            "El usuario ya no tiene permisos administrativos.");
                return Result.success();
            }
            for (ExerciseEntity row : db.exerciseDao().pending(scope)) {
                if (isStopped() || !ExerciseRepositoryImpl.same(uid))
                    break;
                try {
                    Exercise e = Exercise.from(row);
                    e.validate();
                    DocumentReference ref = remote.collection("exercises").document(row.id);
                    Map<String, Object> data = e.fields();
                    data.put("updatedAt", FieldValue.serverTimestamp());
                    data.put("updatedBy", uid);
                    data.put("mutationId", row.revision);
                    Tasks.await(remote.runTransaction(tx -> {
                        if (!ExerciseRepositoryImpl.same(uid))
                            throw new FirebaseFirestoreException("Sesión cambió",
                                    FirebaseFirestoreException.Code.UNAUTHENTICATED);
                        DocumentSnapshot current = tx.get(ref);
                        ExerciseEntity latest = db.exerciseDao().get(scope, row.id);
                        if (latest != null && row.revision.equals(latest.revision) && "PENDING".equals(latest.syncState)
                                && !row.revision.equals(current.getString("mutationId")))
                            tx.set(ref, data);
                        return null;
                    }), 45, TimeUnit.SECONDS);
                    DocumentSnapshot confirmed = Tasks.await(ref.get(Source.SERVER), 25, TimeUnit.SECONDS);
                    if (!ExerciseRepositoryImpl.same(uid) || !confirmed.exists())
                        continue;
                    final boolean[] done = { false };
                    db.runInTransaction(() -> {
                        ExerciseEntity latest = db.exerciseDao().get(scope, row.id);
                        if (latest != null && row.revision.equals(latest.revision)
                                && "PENDING".equals(latest.syncState)) {
                            db.exerciseDao().upsert(ExerciseRepositoryImpl.remoteRow(scope, confirmed));
                            done[0] = true;
                        }
                    });
                    if (done[0] && row.notifyOnSync)
                        notified++;
                } catch (Exception ex) {
                    Throwable cause = ex instanceof ExecutionException ? ex.getCause() : ex;
                    if (!ExerciseRepositoryImpl.same(uid))
                        break;
                    if (cause instanceof FirebaseFirestoreException
                            && (((FirebaseFirestoreException) cause)
                            .getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED
                            || ((FirebaseFirestoreException) cause)
                            .getCode() == FirebaseFirestoreException.Code.INVALID_ARGUMENT)
                            || cause instanceof IllegalArgumentException) {
                        db.exerciseDao().fail(scope, row.id, row.revision,
                                "Cambio rechazado. Revisa los permisos o edita el ejercicio para reintentar.");
                    } else {
                        retry = true;
                        break;
                    }
                }
            }
        } catch (Exception ex) {
            retry = true;
        }
        if (notified > 0 && ExerciseRepositoryImpl.same(uid))
            notifySynced(notified);
        return retry && ExerciseRepositoryImpl.same(uid) ? Result.retry() : Result.success();
    }

    private void notifySynced(int count) {
        Context c = getApplicationContext();
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            return;
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager == null)
            return;
        String channel = "gym360_exercise_sync";
        manager.createNotificationChannel(
                new NotificationChannel(channel, "Sincronización de ejercicios", NotificationManager.IMPORTANCE_LOW));
        manager.notify(3310, new NotificationCompat.Builder(c, channel)
                .setSmallIcon(android.R.drawable.stat_notify_sync_noanim).setContentTitle("Gym360 actualizado")
                .setContentText(count + " ejercicio(s) sincronizados con el servidor.").setAutoCancel(true).build());
    }
}
