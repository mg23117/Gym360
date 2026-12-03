
package com.example.gym360.data.sync;

import com.example.gym360.data.local.dao.AttendanceDao;
import com.example.gym360.data.local.entity.AttendanceEntity;
import com.example.gym360.data.remote.firebase.firestore.AttendanceFirestoreDataSource;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Source;
import com.example.gym360.data.local.AppDatabase;
import com.example.gym360.data.local.dao.AttendancePendingDao;
import com.example.gym360.data.local.entity.AttendancePendingEntity;
import com.example.gym360.data.local.entity.AdminClientEntity;

import com.example.gym360.data.remote.firebase.firestore.AdminClientFirestoreDataSource;

import java.util.ArrayList;

import java.util.concurrent.TimeUnit;

import java.util.List;

//Motor de sincronización del historial de asistencias del cliente.
// Descarga las asistencias desde Firestore y las combina con Room.
// Protege los cambios locales pendientes y evita mezclar información de diferentes usuarios.
// Debe ejecutarse exclusivamente desde un Worker o hilo de I/O.
public final class AttendanceSyncEngine {

    // Evita que dos sincronizaciones se ejecuten simultáneamente.
    private static final Object SYNC_LOCK = new Object();
    // Limita la cantidad de operaciones enviadas por ejecución. Evita que un único Worker realice demasiadas peticiones.
    private static final int MAX_CHANGES_PER_RUN = 10;
    private final AttendanceDao dao;
    private final AttendanceFirestoreDataSource remote;

    public AttendanceSyncEngine(AttendanceDao dao) {
        this.dao = dao;
        this.remote = new AttendanceFirestoreDataSource(FirebaseFirestore.getInstance());
    }

    // Descarga el historial completo del cliente autenticado.
    // Devuelve la cantidad de registros recibidos desde Firestore.
    // Si ocurre un error, conserva los datos existentes en Room.
    public int syncBlocking(String userId) throws Exception {

        synchronized (SYNC_LOCK) {

            // Verificar que el trabajo pertenece a la sesión actual.
            assertSameUser(userId);

            // Descargar todo el historial desde el servidor.
            // No se utiliza la caché de Firestore.
            List<AttendanceEntity> downloaded = remote.fetchByUser(userId);

            // La sesión podría haber cambiado durante la descarga.
            // Se comprueba nuevamente antes de modificar Room.
            assertSameUser(userId);

            // Combinar los datos remotos con la persistencia local.
            // El DAO protege las operaciones pendientes.
            dao.mergeServerSnapshot(userId, downloaded);

            return downloaded.size();
        }
    }

    // Comprueba que la sesión de Firebase continúa perteneciendo al usuario que solicitó la sincronización.
    private static void assertSameUser(String expectedUid) {

        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        if (current == null) {
            throw new IllegalStateException("Inicia sesión para sincronizar las asistencias");
        }

        if (!current.getUid().equals(expectedUid)) {
            throw new IllegalStateException("Cambió la sesión durante la sincronización");
        }
    }


    /**
     * Ejecuta la sincronización administrativa completa.
     *
     * 1. Verifica la identidad y los permisos administrativos.
     * 2. Obtiene las operaciones pendientes desde Room.
     * 3. Envía las modificaciones y eliminaciones a Firestore.
     * 4. Descarga el historial completo y el directorio de clientes.
     * 5. Actualiza Room y confirma las operaciones enviadas.
     *
     * Utiliza el mismo bloqueo que la sincronización del cliente.
     */
    public int syncAdminBlocking(String adminUid, AppDatabase database) throws Exception {
        synchronized (SYNC_LOCK) {
            assertSameUser(adminUid);
            assertAdminPermissions(adminUid);
            AttendancePendingDao pendingDao = database.attendancePendingDao();

            // Obtener una copia de las operaciones que se enviarán.
            List<AttendancePendingEntity> pending = pendingDao.getPendingOperations(adminUid);
            // Conservar las operaciones confirmadas durante esta ejecución.
            List<AttendancePendingEntity> confirmed = new ArrayList<>();

            int limit = Math.min(pending.size(), MAX_CHANGES_PER_RUN);

            // SUBIR OPERACIONES PENDIENTES
            for (int i = 0; i < limit; i++) {
                assertSameUser(adminUid);
                AttendancePendingEntity operation = pending.get(i);

                // Protección adicional contra operaciones ajenas.
                if (!adminUid.equals(operation.getAdminUid())) {
                    throw new SecurityException("La operación pertenece a otro administrador");
                }

                if (AttendancePendingEntity.PENDING_UPSERT.equals(operation.getSyncStatus())) {
                    // Convertir la operación local en una entidad
                    // compatible con AttendanceFirestoreDataSource.
                    AttendanceEntity attendance = new AttendanceEntity(operation.getAttendanceId(), operation.getUserId(),
                                    operation.getDate(),
                                    operation.getTime(),
                                    AttendanceEntity.SYNCED,
                                    operation.getLocalRevision());

                    // Utilizar el mismo UUID evita duplicados cuando una operación debe reintentarse.
                    remote.upsert(attendance);

                } else if (AttendancePendingEntity.PENDING_DELETE.equals(operation.getSyncStatus())) {
                    remote.delete(operation.getAttendanceId());
                } else {
                    throw new IllegalArgumentException("Estado de sincronización desconocido");
                }

                assertSameUser(adminUid);
                // Firestore confirmó la escritura.
                // Todavía no eliminamos la operación local: primero necesitamos actualizar la tabla confirmada.
                confirmed.add(operation);
            }

            // DESCARGAR ASISTENCIAS Y CLIENTES
            assertSameUser(adminUid);
            List<AttendanceEntity> downloaded = remote.fetchAll();
            assertSameUser(adminUid);

            AdminClientFirestoreDataSource clientRemote = new AdminClientFirestoreDataSource(FirebaseFirestore.getInstance());
            List<AdminClientEntity> clients = clientRemote.fetchAll(adminUid);
            assertSameUser(adminUid);


            // CONFIRMAR OPERACIONES EN ROOM
            // La actualización de las asistencias, el directorio y la eliminación de operaciones confirmadas se realizan en una sola transacción.
            // Esto evita que una asistencia desaparezca temporalmente entre ambas tablas.
            database.runInTransaction(() -> {
                assertSameUser(adminUid);
                // Actualizar la copia local de todas las asistencias.
                dao.mergeAdminServerSnapshot(downloaded);
                // Actualizar el directorio del administrador.
                database.adminClientDao().replaceServerSnapshot(adminUid, clients);

                // Retirar únicamente las revisiones confirmadas.
                for (AttendancePendingEntity operation : confirmed) {
                    pendingDao.removeConfirmedOperation(adminUid, operation.getAttendanceId(), operation.getLocalRevision()
                    );
                }
            });
            return confirmed.size();
        }
    }

    // Confirma los permisos administrativos directamente desde Firebase Firestore.
    // No utiliza la autorización local en memoria porque WorkManager puede ejecutarse después de que Android haya recreado el proceso de la aplicación.
    private static void assertAdminPermissions(String adminUid) throws Exception {
        assertSameUser(adminUid);
        DocumentSnapshot adminDocument = Tasks.await(
                FirebaseFirestore.getInstance().collection("admin_users").document(adminUid).get(Source.SERVER), 25, TimeUnit.SECONDS);

        if (adminDocument.getMetadata().isFromCache() || adminDocument.getMetadata().hasPendingWrites()) {
            throw new IllegalStateException("No se pudieron confirmar los permisos administrativos");
        }
        if (!adminDocument.exists()) {
            throw new SecurityException("No tienes permisos administrativos");
        }
        assertSameUser(adminUid);
    }
}
