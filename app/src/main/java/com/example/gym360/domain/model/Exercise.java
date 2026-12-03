package com.example.gym360.domain.model;

import java.util.*;
import org.json.*;
import com.google.firebase.firestore.DocumentSnapshot;
import com.example.gym360.data.local.entity.ExerciseEntity;

public final class Exercise {
    public static final String[] CATEGORIES = { "Fuerza", "Hipertrofia", "Cardio", "Movilidad", "Funcional",
            "Calistenia", "Otros" };
    public static final String[] LEVELS = { "Principiante", "Intermedio", "Avanzado" };
    public String id, name = "", category = "Fuerza", muscles = "", description = "", steps = "", equipment = "",
            location = "", level = "Principiante", tips = "";
    public boolean active = true;
    public List<String> images = new ArrayList<>(), videos = new ArrayList<>();

    public Exercise(String id) {
        this.id = id;
    }

    public Map<String, Object> fields() {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("category", category);
        m.put("muscles", muscles);
        m.put("description", description);
        m.put("steps", steps);
        m.put("equipment", equipment);
        m.put("location", location);
        m.put("level", level);
        m.put("tips", tips);
        m.put("isActive", active);
        m.put("imageUrls", new ArrayList<>(images));
        m.put("videoUrls", new ArrayList<>(videos));
        return m;
    }

    public String json() {
        return new JSONObject(fields()).toString();
    }

    public static Exercise from(ExerciseEntity row) {
        try {
            return parse(row.id, new JSONObject(row.payload));
        } catch (JSONException e) {
            throw new IllegalArgumentException("Ejercicio local inválido", e);
        }
    }

    public static Exercise from(DocumentSnapshot d) {
        return parse(d.getId(), new JSONObject(d.getData()));
    }

    private static Exercise parse(String id, JSONObject o) {
        Exercise e = new Exercise(id);
        e.name = o.optString("name", "");
        e.category = o.optString("category", "");
        e.muscles = o.optString("muscles", "");
        e.description = o.optString("description", "");
        e.steps = o.optString("steps", "");
        e.equipment = o.optString("equipment", "");
        e.location = o.optString("location", "");
        e.level = o.optString("level", "");
        e.tips = o.optString("tips", "");
        e.active = o.optBoolean("isActive", false);
        e.images = urls(o.optJSONArray("imageUrls"));
        e.videos = urls(o.optJSONArray("videoUrls"));
        return e;
    }

    private static List<String> urls(JSONArray a) {
        List<String> r = new ArrayList<>();
        if (a != null)
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                if (v instanceof String && ((String) v).startsWith("https://res.cloudinary.com/"))
                    r.add((String) v);
            }
        return r;
    }

    public void validate() {
        if (name.trim().length() < 2 || name.length() > 120 || muscles.trim().isEmpty() || muscles.length() > 180
                || steps.trim().isEmpty() || steps.length() > 4000 || description.length() > 3000
                || equipment.length() > 500 || location.length() > 180 || tips.length() > 2000
                || !Arrays.asList(CATEGORIES).contains(category) || !Arrays.asList(LEVELS).contains(level)
                || images.size() + videos.size() > 5 || videos.size() > 2)
            throw new IllegalArgumentException("Revisa el nombre, músculos, pasos y límites de los campos y archivos.");
    }
}
