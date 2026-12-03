
package com.example.gym360.data.repository;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;

import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.entity.ExerciseEntity;
import com.example.gym360.data.sync.ExerciseSyncWorker;
import com.example.gym360.data.utils.StoreNetworkState;
import com.example.gym360.domain.model.Exercise;
import com.example.gym360.domain.repository.ExerciseRepository;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.*;

import java.util.*;
import java.util.concurrent.*;

public final class ExerciseRepositoryImpl implements ExerciseRepository {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context context;
    private final AppDatabase db;
    private final String uid, scope;
    private final boolean admin;

    public ExerciseRepositoryImpl(Context context, String uid, boolean admin) {
        this.context = context.getApplicationContext();
        this.uid = uid;
        this.admin = admin;
        scope = scope(uid, admin);
        db = AppDatabase.getInstance(context);
    }

    public static String scope(String uid, boolean admin) {
        return (admin ? "admin:" : "client:") + uid;
    }

    public static boolean same(String uid) {
        return FirebaseAuth.getInstance().getCurrentUser() != null
                && uid.equals(FirebaseAuth.getInstance().getCurrentUser().getUid());
    }

    @Override
    public LiveData<List<ExerciseEntity>> observe() {
        return db.exerciseDao().observe(scope);
    }

    @Override
    public ListenerRegistration listen(Status cb) {
        Query q = FirebaseFirestore.getInstance().collection("exercises");

        if (!admin)
            q = q.whereEqualTo("isActive", true);

        return q.addSnapshotListener(MetadataChanges.INCLUDE, (snap, err) -> {
            if (!same(uid))
                return;

            if (err != null) {
                cb.update(true, err.getMessage());
                return;
            }

            if (snap == null)
                return;

            boolean cache = snap.getMetadata().isFromCache();
            cb.update(cache, null);

            if (cache || snap.getMetadata().hasPendingWrites())
                return;

            // Room retains last complete server snapshot
            long received = System.currentTimeMillis();

            IO.execute(() -> {
                if (!same(uid))
                    return;

                db.runInTransaction(() -> {
                    Set<String> seen = new HashSet<>();

                    for (DocumentSnapshot doc : snap.getDocuments()) {
                        seen.add(doc.getId());

                        ExerciseEntity old = db.exerciseDao().get(scope, doc.getId());

                        if (old != null && (!"SYNCED".equals(old.syncState)
                                || old.changedAtMillis > received))
                            continue;

                        ExerciseEntity row = remoteRow(scope, doc);

                        if (old == null || row.remoteAtMillis >= old.remoteAtMillis)
                            db.exerciseDao().upsert(row);
                    }

                    for (ExerciseEntity old : db.exerciseDao().all(scope))
                        if (!seen.contains(old.id) && old.changedAtMillis <= received)
                            db.exerciseDao().deleteSynced(scope, old.id);
                });
            });
        });
    }

    public static ExerciseEntity remoteRow(String scope, DocumentSnapshot doc) {
        ExerciseEntity row = new ExerciseEntity();

        row.scope = scope;
        row.id = doc.getId();
        row.payload = Exercise.from(doc).json();
        row.revision = Optional.ofNullable(doc.getString("mutationId")).orElse("");
        row.changedAtMillis = System.currentTimeMillis();

        com.google.firebase.Timestamp ts = doc.getTimestamp("updatedAt");

        row.remoteAtMillis = ts == null
                ? 0
                : ts.toDate().getTime();

        return row;
    }

    @Override
    public void resumePending() {
        if (admin)
            IO.execute(() -> {
                if (same(uid) && !db.exerciseDao().pending(scope).isEmpty())
                    ExerciseSyncWorker.schedule(context, uid);
            });
    }

    @Override
    public void save(Exercise e, Saved cb) {
        if (!admin || !same(uid)) {
            cb.complete("Sesión administrativa requerida.");
            return;
        }

        try {
            e.validate();
        } catch (IllegalArgumentException ex) {
            cb.complete(ex.getMessage());
            return;
        }

        String payload = e.json();
        boolean offline = !StoreNetworkState.online(context);

        IO.execute(() -> {
            try {
                if (!same(uid))
                    throw new IllegalStateException("La sesión cambió.");

                db.runInTransaction(() -> {
                    ExerciseEntity old = db.exerciseDao().get(scope, e.id);

                    ExerciseEntity row = new ExerciseEntity();
                    row.scope = scope;
                    row.id = e.id;
                    row.payload = payload;
                    row.syncState = "PENDING";
                    row.revision = UUID.randomUUID().toString();
                    row.changedAtMillis = System.currentTimeMillis();
                    row.remoteAtMillis = old == null ? 0 : old.remoteAtMillis;
                    row.notifyOnSync = offline || (old != null && old.notifyOnSync);

                    db.exerciseDao().upsert(row);
                });

                ExerciseSyncWorker.schedule(context, uid);

                MAIN.post(() -> cb.complete(null));

            } catch (Exception ex) {
                MAIN.post(() -> cb.complete(
                        ex.getMessage() == null
                                ? "No se pudo guardar localmente."
                                : ex.getMessage()
                ));
            }
        });
    }
}
