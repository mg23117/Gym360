package com.example.gym360.feature.exercises;

import android.content.Context;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.*;
import android.widget.*;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import com.example.gym360.R;
import com.example.gym360.data.utils.ExerciseMedia;
import com.example.gym360.domain.model.Exercise;
import com.google.android.material.button.MaterialButton;

final class ExerciseDetails {
    static void show(Fragment owner, Exercise e, Runnable edit) {
        Context c = owner.requireContext();
        ExerciseDialog dialog = new ExerciseDialog(owner, e.name, edit == null ? "Aceptar" : "Editar",
                edit == null ? null : "Cerrar");
        if (edit != null)
            dialog.positive.setOnClickListener(v -> {
                dialog.dialog.dismiss();
                edit.run();
            });
        if (!e.images.isEmpty()) {
            HorizontalScrollView gallery = new HorizontalScrollView(c);
            LinearLayout pictures = new LinearLayout(c);
            gallery.addView(pictures);
            for (String url : e.images) {
                ImageView image = new ImageView(c);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                pictures.addView(image, new LinearLayout.LayoutParams(dp(c, 220), dp(c, 190)));
                ExerciseMedia.image(image, url);
                image.setOnClickListener(v -> {
                    ExerciseDialog photo = new ExerciseDialog(owner, "Fotografía", "Cerrar", null);
                    ImageView large = new ImageView(c);
                    large.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    photo.body.addView(large, new LinearLayout.LayoutParams(-1, dp(c, 320)));
                    ExerciseMedia.image(large, url);
                    photo.show();
                });
            }
            dialog.add(gallery);
        }
        for (int i = 0; i < e.videos.size(); i++) {
            String url = e.videos.get(i);
            MaterialButton b = (MaterialButton) LayoutInflater.from(c).inflate(R.layout.dialog_store_action_button,
                    dialog.body, false);
            b.setText("Reproducir vídeo " + (i + 1));
            b.setOnClickListener(v -> play(owner, url));
            dialog.add(b);
        }
        section(dialog, c, "Tipo de ejercicio", e.category);
        section(dialog, c, "Músculos trabajados", e.muscles);
        section(dialog, c, "Nivel recomendado", e.level);
        section(dialog, c, "Descripción", e.description);
        section(dialog, c, "Cómo realizarlo", numbered(e.steps));
        section(dialog, c, "Equipo necesario", e.equipment.isEmpty() ? "No especificado" : e.equipment);
        section(dialog, c, "Ubicación", e.location.isEmpty() ? "No especificada" : e.location);
        section(dialog, c, "Consejos y errores frecuentes", e.tips);
        if (edit != null)
            section(dialog, c, "Disponibilidad", e.active ? "Visible" : "Oculto");
        View root = owner.getView();
        if (Build.VERSION.SDK_INT >= 31 && root != null) {
            root.setRenderEffect(RenderEffect.createBlurEffect(12f, 12f, Shader.TileMode.CLAMP));
            dialog.afterDismiss = () -> root.setRenderEffect(null);
        }
        dialog.show();
    }

    private static String numbered(String text) {
        StringBuilder s = new StringBuilder();
        int n = 1;
        for (String line : text.split("\\r?\\n")) {
            if (!line.trim().isEmpty()) {
                if (s.length() > 0)
                    s.append('\n');
                s.append(n++).append(". ").append(line.trim());
            }
        }
        return s.toString();
    }

    private static void section(ExerciseDialog d, Context c, String title, String content) {
        if (content.isEmpty())
            return;
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(ContextCompat.getColor(c, R.color.card_accent));
        t.setTextSize(15);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(c, 12), 0, dp(c, 3));
        d.add(t);
        d.message(content);
    }

    private static int dp(Context c, int d) {
        return Math.round(d * c.getResources().getDisplayMetrics().density);
    }

    private static void play(Fragment owner, String url) {
        Context c = owner.requireContext();
        ExerciseDialog dialog = new ExerciseDialog(owner, "Vídeo del ejercicio", "Cerrar", null);
        TextView status = new TextView(c);
        status.setText("Preparando vídeo…");
        status.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        dialog.add(status);
        VideoView video = new VideoView(c);
        video.setVisibility(View.GONE);
        dialog.body.addView(video, new LinearLayout.LayoutParams(-1, dp(c, 260)));
        MediaController controller = new MediaController(c);
        controller.setAnchorView(video);
        video.setMediaController(controller);
        dialog.afterDismiss = () -> {
            video.stopPlayback();
            controller.hide();
        };
        dialog.show();
        ExerciseMedia.fetch(c, url, true, (file, error) -> {
            if (!dialog.dialog.isShowing())
                return;
            if (file == null) {
                status.setText(error);
                return;
            }
            video.setVisibility(View.VISIBLE);
            video.setOnPreparedListener(mp -> {
                status.setVisibility(View.GONE);
                video.start();
            });
            video.setOnErrorListener((mp, what, extra) -> {
                status.setVisibility(View.VISIBLE);
                status.setText("No se pudo reproducir. Usa vídeo MP4 con H.264 y audio AAC.");
                return true;
            });
            video.setVideoURI(android.net.Uri.fromFile(file));
        });
    }
}
