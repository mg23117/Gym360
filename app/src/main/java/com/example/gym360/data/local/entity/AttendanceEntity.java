
package com.example.gym360.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Entidad que representa una asistencia almacenada localmente en Room.
 *
 * Contiene los datos de la asistencia y los campos necesarios
 * para controlar la sincronización con Firebase Firestore.
 *
 * La tabla attendances es la fuente local de información
 * para el historial de asistencias de los clientes.
 */
@Entity(
        tableName = "attendances",
        indices = {
                @Index(value = {"userId", "date"})
        }
)
public class AttendanceEntity {

    // Estados utilizados para controlar la sincronización.
    public static final String SYNCED = "SYNCED";
    public static final String PENDING_UPSERT = "PENDING_UPSERT";
    public static final String PENDING_DELETE = "PENDING_DELETE";

    // Identificador único de la asistencia (UUID).
    @PrimaryKey
    @NonNull
    private String id;

    // UID de Firebase Auth del cliente al que pertenece la asistencia.
    @NonNull
    private String userId;

    // Fecha de asistencia en formato yyyy-MM-dd.
    @NonNull
    private String date;

    // Hora de entrada en formato HH:mm:ss.
    @NonNull
    private String time;

    // Indica si existen cambios locales pendientes de sincronización.
    @NonNull
    @ColumnInfo(defaultValue = "'SYNCED'")
    private String syncStatus;

    // Permite detectar modificaciones realizadas durante una sincronización.
    @ColumnInfo(defaultValue = "0")
    private long localRevision;

    public AttendanceEntity(
            @NonNull String id,
            @NonNull String userId,
            @NonNull String date,
            @NonNull String time,
            @NonNull String syncStatus,
            long localRevision
    ) {
        this.id = id;
        this.userId = userId;
        this.date = date;
        this.time = time;
        this.syncStatus = syncStatus;
        this.localRevision = localRevision;
    }

    // Getters y Setters

    @NonNull
    public String getId() { return id; }

    public void setId(@NonNull String id) {
        this.id = id;
    }

    @NonNull
    public String getUserId() { return userId; }

    public void setUserId(@NonNull String userId) {
        this.userId = userId;
    }

    @NonNull
    public String getDate() { return date; }

    public void setDate(@NonNull String date) {
        this.date = date;
    }

    @NonNull
    public String getTime() { return time; }

    public void setTime(@NonNull String time) {
        this.time = time;
    }

    @NonNull
    public String getSyncStatus() { return syncStatus; }

    public void setSyncStatus(@NonNull String syncStatus) {
        this.syncStatus = syncStatus;
    }

    public long getLocalRevision() { return localRevision; }

    public void setLocalRevision(long localRevision) {
        this.localRevision = localRevision;
    }
}
