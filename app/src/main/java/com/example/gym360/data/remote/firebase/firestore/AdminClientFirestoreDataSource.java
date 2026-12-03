
package com.example.gym360.data.remote.firebase.firestore;

import com.example.gym360.data.local.entity.AdminClientEntity;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

// Fuente de datos remota del directorio administrativo de clientes
// Consulta la colección users y convierte los documentos recibidos en entidades locales AdminClientEntity.
// No modifica los perfiles personales de los usuarios.
// Las operaciones son bloqueantes y deben ejecutarse exclusivamente desde un Worker o hilo secundario.

public final class AdminClientFirestoreDataSource {
    private static final long TIMEOUT_SECONDS = 25;
    private final FirebaseFirestore firestore;
    public AdminClientFirestoreDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    // Descarga el directorio completo de clientes.
    // El motor de sincronización deberá verificar previamente la sesión y los permisos del administrador.
    public List<AdminClientEntity> fetchAll(String adminUid) throws Exception {
        QuerySnapshot snapshot = Tasks.await(
                firestore.collection("users").get(Source.SERVER), TIMEOUT_SECONDS, TimeUnit.SECONDS
        );

        // No reemplazar el directorio local con datos incompletos provenientes de la caché.
        if (snapshot.getMetadata().isFromCache() || snapshot.getMetadata().hasPendingWrites()) {
            throw new IllegalStateException("El directorio no está confirmado por el servidor");
        }

        List<AdminClientEntity> result = new ArrayList<>();

        for (QueryDocumentSnapshot doc : snapshot) {
            String uid = doc.getId();
            String storedUid = doc.getString("uid");
            String fullName = doc.getString("fullName");

            // Verificar que el documento tenga los campos requeridos para identificar al cliente.
            if (storedUid == null || !uid.equals(storedUid) || fullName == null || fullName.trim().isEmpty()) {
                throw new IllegalArgumentException("Se encontró un perfil de cliente inválido");
            }

            result.add(new AdminClientEntity(adminUid, uid, fullName.trim()));
        }
        return result;
    }
}
