
package com.example.gym360.data.remote.firebase.firestore;

import com.example.gym360.data.local.entity.AttendanceEntity;
import com.example.gym360.data.mapper.AttendanceMapper;
import com.example.gym360.data.model.AttendanceDto;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

//Fuente de datos remota encargada de comunicarse con Firestore para consultar, registrar, modificar y eliminar asistencias.
// Todas sus operaciones son bloqueantes y deben ejecutarse desde un Worker o hilo secundario, nunca desde Main.
// Las reglas de Firestore determinan qué operaciones puede realizar cada usuario según su rol.
public final class AttendanceFirestoreDataSource {

    private static final long TIMEOUT_SECONDS = 25;
    private static final String COLLECTION = "attendances";
    private final FirebaseFirestore firestore;

    public AttendanceFirestoreDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    // ==========================================
    // OPERACIONES REMOTAS DEL ADMINISTRADOR
    // ==========================================
    // Crea o actualiza una asistencia en Firestore.
    // Utiliza el UUID como identificador del documento para evitar duplicados al reintentar una misma operación.
    // Solo puede completarse con permisos de administrador.
    public void upsert(AttendanceEntity attendance) throws Exception {
        Tasks.await(firestore.collection(COLLECTION).document(attendance.getId()).set(AttendanceMapper.toDto(attendance)), TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }


     // Elimina una asistencia de Firestore.
     // Solo puede completarse con permisos de administrador.
    public void delete(String id) throws Exception {
        Tasks.await(firestore.collection(COLLECTION).document(id).delete(), TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    // ==========================================
    // CONSULTAS REMOTAS
    // ==========================================
    // Descarga el historial completo de un cliente específico.
    // El filtro userId es obligatorio para respetar las reglas de seguridad y evitar consultar datos de otros clientes.
    // Source.SERVER garantiza que la consulta requiere conexión con el servidor y no utiliza únicamente la caché local.

    public List<AttendanceEntity> fetchByUser(String userId) throws Exception {

        if (!AttendanceMapper.validUserId(userId)) {
            throw new IllegalArgumentException("Identificador de cliente inválido");
        }

        QuerySnapshot snapshot = Tasks.await(
                firestore.collection(COLLECTION)
                        .whereEqualTo("userId", userId)
                        .get(Source.SERVER),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        // No utilizar datos con escrituras locales pendientes
        // como si fueran una descarga definitiva del servidor.
        if (snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) {

            throw new IllegalStateException("La descarga no está confirmada por el servidor");
        }

        List<AttendanceEntity> result = new ArrayList<>();

        for (QueryDocumentSnapshot doc : snapshot) {
            AttendanceDto dto = doc.toObject(AttendanceDto.class);

            // El identificador del documento es el ID canónico.
            dto.setId(doc.getId());

            // Protección adicional para no mezclar clientes.
            if (!userId.equals(dto.getUserId())) {
                throw new IllegalStateException("Se recibió una asistencia de otro cliente");
            }

            // Valida y transforma el DTO en una entidad local.
            result.add(AttendanceMapper.fromDto(dto));
        }

        return result;
    }


    // Descarga todas las asistencias almacenadas en Firestore.
    // Esta operación es exclusiva del administrador.
    // Las reglas de seguridad impiden que un cliente realice una consulta global sobre la colección attendances.
    // Debe ejecutarse desde un hilo secundario o Worker.
    public List<AttendanceEntity> fetchAll() throws Exception {
        QuerySnapshot snapshot = Tasks.await(
                firestore.collection(COLLECTION).get(Source.SERVER), TIMEOUT_SECONDS, TimeUnit.SECONDS
        );

        // No aceptar información de caché o escrituras
        // pendientes como una descarga definitiva.
        if (snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) {
            throw new IllegalStateException("La descarga no está confirmada por el servidor");
        }

        List<AttendanceEntity> result = new ArrayList<>();

        for (QueryDocumentSnapshot doc : snapshot) {
            AttendanceDto dto = doc.toObject(AttendanceDto.class);

            // Utilizar el identificador canónico del documento.
            dto.setId(doc.getId());

            // Validar y convertir cada asistencia antes de guardarla.
            result.add(AttendanceMapper.fromDto(dto));
        }

        return result;
    }

}
