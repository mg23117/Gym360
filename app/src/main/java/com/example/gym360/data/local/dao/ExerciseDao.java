package com.example.gym360.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.*;
import com.example.gym360.data.local.entity.ExerciseEntity;
import java.util.List;

@Dao
public interface ExerciseDao {
    @Query("SELECT * FROM exercises WHERE scope=:scope")
    LiveData<List<ExerciseEntity>> observe(String scope);

    @Query("SELECT * FROM exercises WHERE scope=:scope")
    List<ExerciseEntity> all(String scope);

    @Query("SELECT * FROM exercises WHERE scope=:scope AND id=:id LIMIT 1")
    ExerciseEntity get(String scope, String id);

    @Query("SELECT * FROM exercises WHERE scope=:scope AND syncState='PENDING' ORDER BY changedAtMillis")
    List<ExerciseEntity> pending(String scope);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ExerciseEntity row);

    @Query("DELETE FROM exercises WHERE scope=:scope AND id=:id AND syncState='SYNCED'")
    void deleteSynced(String scope, String id);

    @Query("UPDATE exercises SET syncState='ERROR', error=:error WHERE scope=:scope AND id=:id AND revision=:revision AND syncState='PENDING'")
    void fail(String scope, String id, String revision, String error);
}
