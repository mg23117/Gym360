
package com.example.gym360.domain.repository;

import androidx.lifecycle.LiveData;

import com.example.gym360.data.local.entity.ExerciseEntity;
import com.example.gym360.domain.model.Exercise;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;

public interface ExerciseRepository {

    interface Status {
        void update(boolean cache, String error);
    }

    interface Saved {
        void complete(String error);
    }

    LiveData<List<ExerciseEntity>> observe();

    ListenerRegistration listen(Status cb);

    void resumePending();

    void save(Exercise exercise, Saved cb);
}
