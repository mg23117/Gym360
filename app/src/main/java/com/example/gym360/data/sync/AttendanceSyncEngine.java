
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

import java.util.concurrent.TimeUnit;

import java.util.List;

//Motor de sincronización del historial de asistencias del cliente.
// Descarga las asistencias desde Firestore y las combina con Room.
// Protege los cambios locales pendientes y evita mezclar información de diferentes usuarios.
// Debe ejecutarse exclusivamente desde un Worker o hilo de I/O.
public final class AttendanceSyncEngine {

    // Evita que dos sincronizaciones se ejecuten simultáneamente.
    private static final Object SYNC_LOCK = new Object();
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


    // Descarga todas las asistencias para el módulo administrativo.
    // Verifica la sesión y los permisos del administrador antes de consultar la colección completa.
    // Utiliza el mismo bloqueo de sincronización que el cliente para evitar descargas concurrentes sobre Room.
    public int syncAdminBlocking(String adminUid) throws Exception {

        synchronized (SYNC_LOCK) {

            // Verificar que la sesión pertenece al administrador que solicitó la sincronización.
            assertSameUser(adminUid);

            // Confirmar los permisos administrativos desde el servidor.
            DocumentSnapshot adminDocument = Tasks.await(
                    FirebaseFirestore.getInstance().collection("admin_users").document(adminUid).get(Source.SERVER), 25, TimeUnit.SECONDS
            );

            if (!adminDocument.exists()) {
                throw new SecurityException("No tienes permisos administrativos");
            }

            assertSameUser(adminUid);
            List<AttendanceEntity> downloaded = remote.fetchAll(); // Descargar todas las asistencias del gimnasio.
            assertSameUser(adminUid);  // No guardar información si cambió la sesión.
            dao.mergeAdminServerSnapshot(downloaded); // Actualizar Room mediante una transacción.
            return downloaded.size();
        }
    }
}
