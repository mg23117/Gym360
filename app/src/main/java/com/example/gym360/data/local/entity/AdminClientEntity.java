
package com.example.gym360.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;

// Copia local del directorio de clientes utilizado en el módulo administrativo de asistencias.
// Permite buscar clientes por nombre o UID incluso cuando el dispositivo pierde la conexión.
// Se mantiene separada de UserEntity para no sobrescribir cambios pendientes en el perfil personal del usuario.

@Entity(
        tableName = "admin_attendance_clients",
        primaryKeys = {"adminUid", "uid"},
        indices = {
                @Index(value = {"adminUid", "fullName"})
        }
)
public class AdminClientEntity {
    @NonNull
    private String adminUid; // Administrador que descargó este directorio.
    @NonNull
    private String uid; // UID del cliente registrado en Firebase.
    @NonNull
    private String fullName; // Nombre completo del cliente.

    public AdminClientEntity(
            @NonNull String adminUid,
            @NonNull String uid,
            @NonNull String fullName
    ) {

        this.adminUid = adminUid;
        this.uid = uid;
        this.fullName = fullName;
    }

    // ==========================================
    // GETTERS Y SETTERS
    // ==========================================
    @NonNull
    public String getAdminUid() {
        return adminUid;
    }
    public void setAdminUid(@NonNull String adminUid) {
        this.adminUid = adminUid;
    }
    @NonNull
    public String getUid() {
        return uid;
    }
    public void setUid(@NonNull String uid) {
        this.uid = uid;
    }
    @NonNull
    public String getFullName() {
        return fullName;
    }
    public void setFullName(@NonNull String fullName) {
        this.fullName = fullName;
    }
}
