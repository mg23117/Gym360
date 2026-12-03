package com.example.gym360.feature.exercises;

import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.gym360.R;
import com.example.gym360.data.utils.ExerciseMedia;
import com.example.gym360.domain.model.Exercise;
import java.util.*;

final class ExerciseAdapter extends RecyclerView.Adapter<ExerciseAdapter.Holder> {
    interface Actions {
        void details(Exercise e);

        void edit(Exercise e);

        void more(Exercise e, View anchor);
    }

    private final boolean admin;
    private final Actions actions;
    private final List<Exercise> items = new ArrayList<>();

    ExerciseAdapter(boolean admin, Actions actions) {
        this.admin = admin;
        this.actions = actions;
    }

    void submit(List<Exercise> rows) {
        items.clear();
        items.addAll(rows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(admin ? R.layout.item_exercise_admin : R.layout.item_exercise_client, parent, false));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Exercise e = items.get(position);
        h.name.setText(e.name);
        h.muscles.setText(e.muscles);
        h.info.setText(e.category + (!e.videos.isEmpty() ? " · Vídeo" : "") + (admin && !e.active ? " · Oculto" : ""));
        ExerciseMedia.image(h.image, e.images.isEmpty() ? null : e.images.get(0));
        if (e.images.isEmpty() && !e.videos.isEmpty())
            h.image.setImageResource(android.R.drawable.ic_media_play);
        h.itemView.setOnClickListener(v -> actions.details(e));
        if (admin) {
            h.itemView.findViewById(R.id.btnExerciseAdminDetail).setOnClickListener(v -> actions.details(e));
            h.itemView.findViewById(R.id.btnExerciseAdminEdit).setOnClickListener(v -> actions.edit(e));
            h.itemView.findViewById(R.id.btnExerciseAdminMore).setOnClickListener(v -> actions.more(e, v));
        } else
            h.itemView.findViewById(R.id.btnExerciseAction).setOnClickListener(v -> actions.details(e));
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView name, muscles, info;

        Holder(View v) {
            super(v);
            image = v.findViewById(R.id.imgExercise);
            name = v.findViewById(R.id.tvExerciseName);
            muscles = v.findViewById(R.id.tvExerciseMuscles);
            info = v.findViewById(R.id.tvExerciseInfo);
        }
    }
}
