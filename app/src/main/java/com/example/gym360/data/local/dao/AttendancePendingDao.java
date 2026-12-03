
package com.example.gym360.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.gym360.data.local.entity.AttendanceEntity;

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


    // Obtiene el historial administrativo de un cliente.
    // Los registros pendientes de edición reemplazan visualmente la versión confirmada.
    // Los registros pendientes de eliminación quedan ocultos. Los registros nuevos aparecen aunque todavía no existan en Firestore.
    //  Solo se consideran las operaciones del administrador actual.
    @Query("SELECT a.id, a.userId, a.date, a.time, " + "a.syncStatus, a.localRevision " +
                    "FROM attendances a " + "WHERE a.userId = :userId " + "AND a.syncStatus = 'SYNCED' " +

                    "AND NOT EXISTS (" + "SELECT 1 FROM attendance_pending_operations p " +
                    "WHERE p.adminUid = :adminUid " + "AND p.attendanceId = a.id) " +

                    "UNION ALL " +

                    "SELECT p.attendanceId AS id, p.userId, " + "p.date, p.time, p.syncStatus, p.localRevision " +
                    "FROM attendance_pending_operations p " + "WHERE p.adminUid = :adminUid " +
                    "AND p.userId = :userId " + "AND p.syncStatus = 'PENDING_UPSERT' " +

                    "ORDER BY date DESC, time DESC, id DESC")
    LiveData<List<AttendanceEntity>> observeAdminHistory(String adminUid, String userId);


    //Cuenta todas las asistencias visibles del día seleccionado.
    // Incluye registros nuevos y modificaciones pendientes del administrador actual, excluyendo las eliminaciones.
    // Permite actualizar el panel inmediatamente sin internet.

    @Query("SELECT COUNT(*) FROM (" +

                    "SELECT a.id FROM attendances a " + "WHERE a.date = :date " + "AND a.syncStatus = 'SYNCED' " +

                    "AND NOT EXISTS (" + "SELECT 1 FROM attendance_pending_operations p " +
                    "WHERE p.adminUid = :adminUid " + "AND p.attendanceId = a.id) " +

                    "UNION ALL " +

                    "SELECT p.attendanceId AS id " + "FROM attendance_pending_operations p " +
                    "WHERE p.adminUid = :adminUid " + "AND p.date = :date " +  "AND p.syncStatus = 'PENDING_UPSERT'" +

                    ") AS visible_attendances")
    LiveData<Integer> observeAdminDailyCount(String adminUid, String date);

}
