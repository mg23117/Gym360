
package com.example.gym360.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;

// Entidad local que representa una operación administrativa pendiente sobre una asistencia.
// Permite registrar, editar y eliminar asistencias sin conexión.
// Se mantiene separada de AttendanceEntity para evitar mostrar al cliente modificaciones que todavía no han sido confirmadas por Firebase Firestore.
// Esta entidad nunca se envía directamente a Firestore.

@Entity(tableName = "attendance_pending_operations",
        primaryKeys = {"adminUid", "attendanceId"},
        indices = {@Index(value = {"adminUid", "userId"}), @Index(value = {"adminUid", "date"})
        }
)
public class AttendancePendingEntity {
    public static final String PENDING_UPSERT = "PENDING_UPSERT";
    public static final String PENDING_DELETE = "PENDING_DELETE";
    @NonNull
    private String adminUid; // UID del administrador responsable de la operación.
    @NonNull
    private String attendanceId; // UUID de la asistencia que se modificará.
    @NonNull
    private String userId; // UID del cliente propietario de la asistencia.
    @NonNull
    private String date; // Fecha en formato yyyy-MM-dd.
    @NonNull
    private String time; // Hora en formato HH:mm:ss.
    @NonNull
    private String syncStatus; // Tipo de operación pendiente: guardar o eliminar.
    private long localRevision; // Control de modificaciones durante la sincronización.
    private long updatedAtMillis; // Momento en que se guardó la operación local.

    public AttendancePendingEntity(@NonNull String adminUid,
            @NonNull String attendanceId, @NonNull String userId,
            @NonNull String date, @NonNull String time, @NonNull String syncStatus,
            long localRevision, long updatedAtMillis
    ) {
        this.adminUid = adminUid;
        this.attendanceId = attendanceId;
        this.userId = userId;
        this.date = date;
        this.time = time;
        this.syncStatus = syncStatus;
        this.localRevision = localRevision;
        this.updatedAtMillis = updatedAtMillis;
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
    public String getAttendanceId() {
        return attendanceId;
    }
    public void setAttendanceId(@NonNull String attendanceId) {
        this.attendanceId = attendanceId;
    }
    @NonNull
    public String getUserId() {
        return userId;
    }
    public void setUserId(@NonNull String userId) {
        this.userId = userId;
    }
    @NonNull
    public String getDate() {
        return date;
    }
    public void setDate(@NonNull String date) {
        this.date = date;
    }
    @NonNull
    public String getTime() {
        return time;
    }
    public void setTime(@NonNull String time) {
        this.time = time;
    }
    @NonNull
    public String getSyncStatus() {
        return syncStatus;
    }
    public void setSyncStatus(@NonNull String syncStatus) {
        this.syncStatus = syncStatus;
    }
    public long getLocalRevision() {
        return localRevision;
    }
    public void setLocalRevision(long localRevision) {
        this.localRevision = localRevision;
    }
    public long getUpdatedAtMillis() {
        return updatedAtMillis;
    }
    public void setUpdatedAtMillis(long updatedAtMillis) {
        this.updatedAtMillis = updatedAtMillis;
    }
}
