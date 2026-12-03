package com.example.gym360.feature.exercises;

import android.content.Context;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.core.content.ContextCompat;
import com.example.gym360.R;
import com.example.gym360.data.repository.ExerciseRepositoryImpl;
import com.example.gym360.data.utils.ExerciseMedia;
import com.example.gym360.data.utils.StoreNetworkState;
import com.example.gym360.domain.model.Exercise;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.*;
import java.util.*;

final class ExerciseEditor {
    private final ExerciseCatalogFragment owner;
    private final ExerciseRepositoryImpl repo;
    private final Context c;
    private final ExerciseDialog modal;
    private final Exercise e;
    private final TextInputEditText name, muscles, description, steps, equipment, location, tips;
    private final MaterialAutoCompleteTextView category, level;
    private final MaterialSwitch active;
    private final ImageView mainImage;
    private final LinearLayout media;
    private final TextView status;
    private final MaterialButton imageButton, videoButton;
    private boolean busy, saving;

    ExerciseEditor(ExerciseCatalogFragment owner, ExerciseRepositoryImpl repo, Exercise original) {
        this.owner = owner;
        this.repo = repo;
        c = owner.requireContext();
        e = new Exercise(original == null ? UUID.randomUUID().toString() : original.id);
        if (original != null) {
            e.name = original.name;
            e.category = original.category;
            e.muscles = original.muscles;
            e.description = original.description;
            e.steps = original.steps;
            e.equipment = original.equipment;
            e.location = original.location;
            e.level = original.level;
            e.tips = original.tips;
            e.active = original.active;
            e.images.addAll(original.images);
            e.videos.addAll(original.videos);
        }
        modal = new ExerciseDialog(owner, original == null ? "Crear ejercicio" : "Editar ejercicio",
                original == null ? "Crear" : "Guardar", "Cancelar");
        modal.message("Fotografías y vídeos · Máximo 5 archivos, de ellos hasta 2 vídeos.");
        mainImage = new ImageView(c);
        mainImage.setContentDescription("Vista previa multimedia");
        mainImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        modal.body.addView(mainImage, new LinearLayout.LayoutParams(-1, dp(142)));
        media = new LinearLayout(c);
        media.setOrientation(LinearLayout.VERTICAL);
        modal.add(media);
        imageButton = button("Agregar fotografía", () -> choose(false));
        videoButton = button("Agregar vídeo MP4", () -> choose(true));
        modal.add(imageButton);
        modal.add(videoButton);
        status = new TextView(c);
        status.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        modal.add(status);
        name = field("Nombre del ejercicio", e.name, 120, false);
        category = dropdown("Categoría / tipo de ejercicio", Exercise.CATEGORIES, e.category);
        muscles = field("Músculos trabajados (principal y secundarios)", e.muscles, 180, false);
        description = field("Descripción", e.description, 3000, true);
        steps = field("Pasos de ejecución (uno por línea)", e.steps, 4000, true);
        equipment = field("Equipo necesario (opcional)", e.equipment, 500, true);
        location = field("Ubicación en el gimnasio (opcional)", e.location, 180, false);
        level = dropdown("Nivel recomendado", Exercise.LEVELS, e.level);
        tips = field("Consejos y errores frecuentes (opcional)", e.tips, 2000, true);
        active = new MaterialSwitch(c);
        active.setText("Visible para los clientes");
        active.setChecked(e.active);
        active.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        modal.add(active);
        modal.positive.setOnClickListener(v -> save());
        renderMedia();
    }

    private MaterialButton button(String label, Runnable action) {
        MaterialButton b = (MaterialButton) LayoutInflater.from(c).inflate(R.layout.button_exercise_secondary,
                modal.body, false);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private TextInputEditText field(String hint, String value, int max, boolean multiline) {
        TextInputLayout box = (TextInputLayout) LayoutInflater.from(c).inflate(R.layout.field_exercise_text, modal.body,
                false);
        box.setHint(hint);
        TextInputEditText edit = box.findViewById(R.id.etExerciseField);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        edit.setSingleLine(!multiline);
        if (multiline)
            edit.setMinLines(2);
        edit.setFilters(new InputFilter[] { new InputFilter.LengthFilter(max) });
        edit.setText(value);
        modal.body.addView(box);
        return edit;
    }

    private MaterialAutoCompleteTextView dropdown(String label, String[] values, String current) {
        TextInputLayout box = (TextInputLayout) LayoutInflater.from(c).inflate(R.layout.field_exercise_dropdown,
                modal.body, false);
        box.setHint(label);
        MaterialAutoCompleteTextView field = box.findViewById(R.id.etExerciseDropdown);
        field.setAdapter(new ArrayAdapter<>(c, android.R.layout.simple_dropdown_item_1line, values));
        field.setKeyListener(null);
        field.setText(values[Math.max(0, Arrays.asList(values).indexOf(current))], false);
        modal.body.addView(box);
        return field;
    }

    private int dp(int d) {
        return Math.round(d * c.getResources().getDisplayMetrics().density);
    }

    private String text(EditText edit) {
        return edit.getText() == null ? "" : edit.getText().toString().trim();
    }

    private void choose(boolean video) {
        if (busy || saving)
            return;
        if (e.images.size() + e.videos.size() >= 5 || video && e.videos.size() >= 2) {
            status.setText("Límite multimedia alcanzado.");
            return;
        }
        if (!StoreNetworkState.online(c)) {
            status.setText("Puedes guardar el ejercicio sin nuevas fotos o vídeos. Para subirlos necesitas Internet.");
            return;
        }
        owner.pick(this, video);
    }

    boolean isOpen() {
        return modal.dialog.isShowing();
    }

    void show() {
        modal.show();
    }

    void close() {
        modal.dialog.dismiss();
    }

    void upload(Uri uri, boolean video) {
        if (busy || saving || !isOpen())
            return;
        busy = true;
        setBusy();
        status.setText("Subiendo archivo…");
        ExerciseMedia.upload(c, uri, video, (url, error) -> {
            if (!isOpen())
                return;
            busy = false;
            if (url != null) {
                (video ? e.videos : e.images).add(url);
                status.setText("Archivo cargado. Guarda el ejercicio para asociarlo.");
            } else
                status.setText(error);
            renderMedia();
        });
    }

    private void setBusy() {
        boolean enabled = !busy && !saving;
        modal.positive.setEnabled(enabled);
        modal.negative.setEnabled(enabled);
        modal.dialog.setCancelable(enabled);
        imageButton.setEnabled(enabled && e.images.size() + e.videos.size() < 5);
        videoButton.setEnabled(enabled && e.images.size() + e.videos.size() < 5 && e.videos.size() < 2);
    }

    private void renderMedia() {
        media.removeAllViews();
        ExerciseMedia.image(mainImage, e.images.isEmpty() ? null : e.images.get(0));
        if (e.images.isEmpty() && !e.videos.isEmpty())
            mainImage.setImageResource(android.R.drawable.ic_media_play);
        for (String url : new ArrayList<>(e.images))
            addMedia(url, false);
        for (String url : new ArrayList<>(e.videos))
            addMedia(url, true);
        setBusy();
    }

    private void addMedia(String url, boolean video) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));
        ImageView img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(img, new LinearLayout.LayoutParams(dp(64), dp(64)));
        if (video)
            img.setImageResource(android.R.drawable.ic_media_play);
        else
            ExerciseMedia.image(img, url);
        TextView title = new TextView(c);
        title.setText(video ? "Vídeo MP4" : "Fotografía " + (e.images.indexOf(url) + 1));
        title.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton remove = new ImageButton(c);
        remove.setImageResource(R.drawable.ic_trash);
        remove.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        remove.setContentDescription("Quitar archivo");
        row.addView(remove, new LinearLayout.LayoutParams(dp(48), dp(48)));
        remove.setOnClickListener(v -> {
            if (!busy && !saving) {
                (video ? e.videos : e.images).remove(url);
                renderMedia();
            }
        });
        media.addView(row);
    }

    private void save() {
        if (busy || saving)
            return;
        e.name = text(name);
        e.category = text(category);
        e.muscles = text(muscles);
        e.description = text(description);
        e.steps = text(steps);
        e.equipment = text(equipment);
        e.location = text(location);
        e.level = text(level);
        e.tips = text(tips);
        e.active = active.isChecked();
        try {
            e.validate();
        } catch (IllegalArgumentException ex) {
            status.setText(ex.getMessage());
            Toast.makeText(c, ex.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        saving = true;
        setBusy();
        repo.save(e, error -> {
            if (!isOpen())
                return;
            if (error == null)
                close();
            else {
                saving = false;
                setBusy();
                status.setText(error);
                Toast.makeText(c, error, Toast.LENGTH_LONG).show();
            }
        });
    }
}
