
package com.example.gym360.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.gym360.data.local.entity.AttendancePendingEntity;

import java.util.List;

// DAO encargado de gestionar las operaciones pendientes del administrador sobre las asistencias.
// Todas las consultas están delimitadas por adminUid para evitar mezclar operaciones de diferentes cuentas.

@Dao
public interface AttendancePendingDao {

    // Guarda una operación nueva o reemplaza la operaciónpendiente anterior de la misma asistencia y administrador.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(AttendancePendingEntity operation);

    // Obtiene la operación pendiente asociada a una asistencia.
    // Se utilizará para consultar su revisión antes de editarla.
    @Query("SELECT * FROM attendance_pending_operations " + "WHERE adminUid = :adminUid " + "AND attendanceId = :attendanceId LIMIT 1")
    AttendancePendingEntity findById(String adminUid, String attendanceId);

    // Obtiene las operaciones pendientes de un administrador.
    // El Worker las procesará en orden de actualización.
    @Query("SELECT * FROM attendance_pending_operations " + "WHERE adminUid = :adminUid " + "ORDER BY updatedAtMillis ASC, attendanceId ASC")
    List<AttendancePendingEntity> getPendingOperations(String adminUid);

    // Observa las operaciones pendientes de un cliente específico.
    // Permite actualizar automáticamente su historial administrativo.
    @Query("SELECT * FROM attendance_pending_operations " + "WHERE adminUid = :adminUid AND userId = :userId " + "ORDER BY date DESC, time DESC")
    LiveData<List<AttendancePendingEntity>> observeByClient(String adminUid, String userId);

    //Observa todos los cambios pendientes del administrador.
    // Se utilizará para actualizar el resumen administrativo.
    @Query("SELECT * FROM attendance_pending_operations " + "WHERE adminUid = :adminUid")
    LiveData<List<AttendancePendingEntity>> observeAllPending(String adminUid);

    // Cuenta los cambios pendientes de sincronización.
    @Query("SELECT COUNT(*) FROM attendance_pending_operations " + "WHERE adminUid = :adminUid")
    LiveData<Integer> observePendingCount(String adminUid);

    // Conteo bloqueante utilizado desde Worker.
    @Query("SELECT COUNT(*) FROM attendance_pending_operations " + "WHERE adminUid = :adminUid")
    int getPendingCount(String adminUid);

    //Elimina una operación únicamente si su revisión coincide con la versión que confirmó el servidor.
    // Si el administrador volvió a modificar la asistencia durante el envío, la operación más reciente se conserva.
    @Query("DELETE FROM attendance_pending_operations " + "WHERE adminUid = :adminUid " + "AND attendanceId = :attendanceId " + "AND localRevision = :revision")
    int removeConfirmedOperation(String adminUid, String attendanceId, long revision);
}
