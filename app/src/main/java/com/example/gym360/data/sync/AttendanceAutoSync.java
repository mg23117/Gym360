
package com.example.gym360.data.sync;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.gym360.domain.repository.AttendanceRepository;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;

/**
 * Controlador de sincronización automática del historial de asistencias.
 *
 * Escucha cambios en Firestore mientras una pantalla está activa.
 * Cuando detecta información nueva, solicita al repositorio actualizar Room, manteniendo la arquitectura Offline-First.
 *
 * También informa a la interfaz sobre el estado de sincronización.
 */
public final class AttendanceAutoSync {

    public interface StatusListener {
        void onStatus(@NonNull String message, boolean offline);
    }

    private final AttendanceRepository repository;
    private final String uid;

    @Nullable
    private final StatusListener listener;

    @Nullable
    private ListenerRegistration registration;

    // Indica si la pantalla que utiliza AutoSync está activa.
    private boolean active;

    // Evita ejecutar varias solicitudes simultáneamente.
    private boolean loading;

    // Indica que llegaron cambios mientras se realizaba una descarga.
    private boolean dirty;

    // Permite ignorar callbacks de ciclos anteriores de la pantalla.
    private int generation;

    public AttendanceAutoSync(
            @NonNull AttendanceRepository repository,
            @NonNull String uid,
            @Nullable StatusListener listener
    ) {
        this.repository = repository;
        this.uid = uid;
        this.listener = listener;
    }

    /**
     * Inicia la escucha de cambios remotos.
     * Debe llamarse desde onStart() del Fragment.
     */
    public void start() {

        if (active || !isSameUser()) {
            return;
        }

        active = true;
        loading = false;
        dirty = false;

        final int currentGeneration = ++generation;

        status("Actualizando asistencias…", false);

        registration = FirebaseFirestore.getInstance()
                .collection("attendances")
                .whereEqualTo("userId", uid)
                .addSnapshotListener(
                        MetadataChanges.INCLUDE,
                        (snapshot, error) -> {

                            // Ignorar eventos de listeners anteriores.
                            if (!isCurrent(currentGeneration)) {
                                return;
                            }

                            if (error != null) {
                                status("No se pudieron consultar las asistencias", false);
                                return;
                            }

                            if (snapshot == null) {
                                return;
                            }

                            // Una respuesta de caché no confirma que los
                            // datos estén actualizados en el servidor.
                            if (snapshot.getMetadata().isFromCache()) {
                                status("Mostrando la última copia guardada", true);
                                return;
                            }

                            // Ignorar escrituras locales todavía pendientes.
                            if (snapshot.getMetadata().hasPendingWrites()) {
                                return;
                            }

                            // Firestore confirmó información del servidor.
                            // La interfaz no utiliza directamente el snapshot: solicita al repositorio actualizar Room.
                            requestRefresh();
                        }
                );

        // Garantiza una actualización pendiente mediante WorkManager
        // incluso si la pantalla se cierra antes de reconectar.
        repository.requestSync(uid);
    }

    /**
     * Detiene el listener cuando la pantalla deja de estar visible.
     * Debe llamarse desde onStop() del Fragment.
     */
    public void stop() {

        active = false;

        // Invalida los callbacks que todavía estén ejecutándose.
        generation++;

        loading = false;
        dirty = false;

        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }

    /**
     * Solicita una actualización inmediata del historial.
     *
     * Si ya existe una descarga en curso, marca dirty para realizar
     * otra actualización después de finalizar la operación actual.
     */
    private void requestRefresh() {

        if (!active || !isSameUser()) {
            return;
        }

        if (loading) {
            dirty = true;
            return;
        }

        loading = true;

        final int currentGeneration = generation;

        status("Actualizando asistencias…", false);

        repository.syncAttendances(uid, new AttendanceRepository.SyncCallback() {

                    @Override
                    public void onSuccess(int count) {

                        if (!isCurrent(currentGeneration)) {
                            return;
                        }
                        loading = false;

                        status("Asistencias actualizadas", false);
                        repeatIfNeeded();
                    }

                    @Override
                    public void onError(String message) {

                        if (!isCurrent(currentGeneration)) {
                            return;
                        }

                        loading = false;

                        status("No se pudo actualizar. Mostrando datos guardados", false);

                        // Si llegó otro cambio durante la descarga,
                        // se procesa sin perder esa notificación.
                        repeatIfNeeded();
                    }
                }
        );
    }

    /**
     * Ejecuta otra actualización si llegaron cambios remotos
     * mientras se estaba procesando una solicitud anterior.
     */
    private void repeatIfNeeded() {

        if (dirty) {
            dirty = false;
            requestRefresh();
        }
    }

    // Comprueba que la cuenta autenticada continúa siendo la misma.
    private boolean isSameUser() {

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        return current != null && uid.equals(current.getUid());
    }

    // Comprueba que el callback pertenece al ciclo actual de la pantalla.
    private boolean isCurrent(int expectedGeneration) {

        return active && generation == expectedGeneration && isSameUser();
    }

    // Envía mensajes de estado a la pantalla activa.
    private void status(String message, boolean offline) {
        if (listener != null && active && isSameUser()) {
            listener.onStatus(message, offline);
        }
    }
}
