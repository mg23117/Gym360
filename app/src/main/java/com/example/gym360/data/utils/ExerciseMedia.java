package com.example.gym360.data.utils;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.widget.ImageView;
import com.example.gym360.data.account.AccountApiClient;
import com.example.gym360.data.repository.ExerciseRepositoryImpl;
import com.google.firebase.auth.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/**
 * Cache multimedia de disco
 */
public final class ExerciseMedia {
    private static final ExecutorService CACHE = Executors.newSingleThreadExecutor(),
            UPLOAD = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface FileCallback {
        void done(File file, String error);
    }

    public interface UploadCallback {
        void done(String url, String error);
    }

    private static final long CAP = 128L * 1024 * 1024;
    public static final int IMAGE_MAX = 5 * 1024 * 1024, VIDEO_MAX = 20 * 1024 * 1024;

    private ExerciseMedia() {
    }

    private static String key(String url) throws Exception {
        byte[] b = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
        StringBuilder s = new StringBuilder();
        for (byte x : b)
            s.append(String.format(Locale.ROOT, "%02x", x & 255));
        return s.toString();
    }

    private static URL safe(String url) throws Exception {
        URL u = new URL(url);
        if (!"https".equals(u.getProtocol()) || !"res.cloudinary.com".equals(u.getHost()) || u.getUserInfo() != null
                || u.getPort() != -1)
            throw new IOException("URL multimedia inválida.");
        return u;
    }

    public static void fetch(Context context, String url, boolean video, FileCallback cb) {
        Context c = context.getApplicationContext();
        CACHE.execute(() -> {
            File temp = null;
            HttpURLConnection conn = null;
            try {
                URL u = safe(url);
                File dir = new File(c.getCacheDir(), "gym360_exercise_media");
                if (!dir.exists() && !dir.mkdirs())
                    throw new IOException("No se pudo crear la caché.");
                File f = new File(dir, key(url) + (video ? ".mp4" : ".img"));
                if (!f.exists()) {
                    if (!StoreNetworkState.online(c))
                        throw new IOException("Archivo no descargado. Disponible al recuperar Internet.");
                    conn = (HttpURLConnection) u.openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(30000);
                    if (conn.getResponseCode() != 200)
                        throw new IOException("No se pudo descargar el archivo.");
                    temp = File.createTempFile("media-", ".tmp", dir);
                    int max = video ? VIDEO_MAX : IMAGE_MAX;
                    try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(temp)) {
                        byte[] buf = new byte[8192];
                        int n, total = 0;
                        while ((n = in.read(buf)) != -1) {
                            total += n;
                            if (total > max)
                                throw new IOException("Archivo demasiado grande.");
                            out.write(buf, 0, n);
                        }
                    }
                    if (!temp.renameTo(f))
                        throw new IOException("No se pudo guardar la copia multimedia.");
                }
                f.setLastModified(System.currentTimeMillis());
                prune(dir, f);
                MAIN.post(() -> cb.done(f, null));
            } catch (Exception ex) {
                MAIN.post(() -> cb.done(null, ex.getMessage() == null ? "Archivo no disponible." : ex.getMessage()));
            } finally {
                if (temp != null)
                    temp.delete();
                if (conn != null)
                    conn.disconnect();
            }
        });
    }

    private static void prune(File dir, File keep) {
        File[] files = dir.listFiles(f -> f.isFile());
        if (files == null)
            return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        long size = 0;
        for (File f : files)
            size += f.length();
        for (File f : files)
            if (size > CAP && !f.equals(keep)) {
                long n = f.length();
                if (f.delete())
                    size -= n;
            }
    }

    public static void image(ImageView view, String url) {
        view.setTag(url);
        view.setImageResource(android.R.drawable.ic_menu_gallery);
        if (url == null || url.isEmpty())
            return;
        fetch(view.getContext(), url, false, (file, error) -> {
            if (file == null || !url.equals(view.getTag()))
                return;
            CACHE.execute(() -> {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), o);
                int sample = 1;
                while (Math.max(o.outWidth, o.outHeight) / sample > 1000)
                    sample *= 2;
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample;
                Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), o);
                MAIN.post(() -> {
                    if (bitmap != null && url.equals(view.getTag()))
                        view.setImageBitmap(bitmap);
                });
            });
        });
    }

    public static void upload(Context context, Uri uri, boolean video, UploadCallback cb) {
        Context c = context.getApplicationContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !StoreNetworkState.online(c)) {
            cb.done(null, "Necesitas sesión y conexión para subir archivos.");
            return;
        }
        String uid = user.getUid();
        user.getIdToken(false).addOnSuccessListener(token -> {
            UPLOAD.execute(() -> {
                HttpURLConnection conn = null;
                try {
                    if (token.getToken() == null || !ExerciseRepositoryImpl.same(uid))
                        throw new IOException("Sesión inválida.");
                    String mime = c.getContentResolver().getType(uri);
                    if (video ? !"video/mp4".equals(mime)
                            : !Arrays.asList("image/jpeg", "image/png", "image/webp").contains(mime))
                        throw new IOException("Formato no compatible. Usa JPEG, PNG, WebP o vídeo MP4.");
                    int max = video ? VIDEO_MAX : IMAGE_MAX;
                    byte[] bytes;
                    try (InputStream in = c.getContentResolver().openInputStream(uri);
                         ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                        if (in == null)
                            throw new IOException("No se pudo abrir el archivo.");
                        byte[] b = new byte[8192];
                        int n;
                        while ((n = in.read(b)) != -1) {
                            if (out.size() + n > max)
                                throw new IOException("Archivo demasiado grande.");
                            out.write(b, 0, n);
                        }
                        bytes = out.toByteArray();
                    }
                    String boundary = "Gym360" + UUID.randomUUID().toString().replace("-", "");
                    byte[] a = ("--" + boundary
                            + "\r\nContent-Disposition: form-data; name=\"media\"; filename=\"exercise\"\r\nContent-Type: "
                            + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8),
                            b = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
                    conn = (HttpURLConnection) new URL(AccountApiClient.baseUrl() + "/api/exercises/media")
                            .openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(120000);
                    conn.setFixedLengthStreamingMode(a.length + bytes.length + b.length);
                    conn.setRequestProperty("Authorization", "Bearer " + token.getToken());
                    conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                    try (OutputStream out = conn.getOutputStream()) {
                        out.write(a);
                        out.write(bytes);
                        out.write(b);
                    }
                    int code = conn.getResponseCode();
                    ByteArrayOutputStream response = new ByteArrayOutputStream();
                    try (InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream()) {
                        if (in != null) {
                            byte[] buf = new byte[2048];
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                if (response.size() + n > 65536)
                                    throw new IOException("Respuesta demasiado grande.");
                                response.write(buf, 0, n);
                            }
                        }
                    }
                    JSONObject json = new JSONObject(response.toString("UTF-8"));
                    if (code < 200 || code >= 300)
                        throw new IOException(json.optString("error", "Error HTTP " + code));
                    String url = json.getString("mediaUrl");
                    safe(url);
                    MAIN.post(
                            () -> cb.done(ExerciseRepositoryImpl.same(uid) ? url : null,
                                    ExerciseRepositoryImpl.same(uid) ? null
                                            : "La sesión cambió."));
                } catch (Exception ex) {
                    MAIN.post(() -> cb.done(null,
                            ex.getMessage() == null ? "No se pudo subir el archivo." : ex.getMessage()));
                } finally {
                    if (conn != null)
                        conn.disconnect();
                }
            });
        }).addOnFailureListener(e -> cb.done(null, "No se pudo validar la sesión."));
    }
}
