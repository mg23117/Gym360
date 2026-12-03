
package com.example.gym360.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import com.example.gym360.data.local.entity.AdminClientEntity;

import java.util.List;

// DAO que proporciona el directorio local de clientes utilizado por la gestión administrativa de asistencias.
// Las consultas se delimitan por el UID del administrador.

@Dao
public interface AdminClientDao {

    // Observa el listado completo de clientes descargados y los ordena alfabéticamente por nombre.
    @Query("SELECT * FROM admin_attendance_clients " +
            "WHERE adminUid = :adminUid " +
            "ORDER BY fullName COLLATE NOCASE ASC, uid ASC")
    LiveData<List<AdminClientEntity>> observeClients(String adminUid);

    // Consulta un cliente específico del directorio local.
    // Permite comprobar su existencia antes de registrar una asistencia sin conexión.

    @Query("SELECT * FROM admin_attendance_clients " + "WHERE adminUid = :adminUid " + "AND uid = :clientUid LIMIT 1")
    AdminClientEntity findClient(String adminUid, String clientUid);

    // Guarda todos los clientes descargados.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<AdminClientEntity> clients);

    // Elimina solamente la copia del directorio asociada al administrador indicado.
    @Query("DELETE FROM admin_attendance_clients " +
            "WHERE adminUid = :adminUid")
    void deleteDirectory(String adminUid);

    // Reemplaza el directorio local mediante una transacción.
    // Debe utilizarse exclusivamente después de una descarga completa y exitosa desde el servidor.
    @Transaction
    default void replaceServerSnapshot(String adminUid, List<AdminClientEntity> remote) {

        if (remote == null) {
            throw new IllegalArgumentException("El directorio descargado no es válido");
        }

        // Evitar almacenar registros de otra cuenta administrativa.
        for (AdminClientEntity client : remote) {
            if (!adminUid.equals(client.getAdminUid())) {
                throw new IllegalArgumentException("El directorio pertenece a otra cuenta");
            }
        }

        // Room ejecuta ambas operaciones en una sola transacción.
        // Si falla la inserción, se conserva el directorio anterior.
        deleteDirectory(adminUid);
        upsertAll(remote);
    }
}
