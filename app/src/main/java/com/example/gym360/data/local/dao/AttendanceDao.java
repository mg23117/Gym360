
package com.example.gym360.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import com.example.gym360.data.local.entity.AttendanceEntity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * DAO encargado de realizar las operaciones sobre la tabla
 * attendances de Room.
 *
 * Permite consultar historiales, registrar cambios locales,
 * controlar operaciones pendientes y combinar los datos
 * descargados desde Firestore sin perder cambios locales.
 */
@Dao
public interface AttendanceDao {

    // ==========================================
    // INSERCIÓN Y ACTUALIZACIÓN
    // ==========================================

    // ABORT evita reemplazar accidentalmente una asistencia existente.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insert(AttendanceEntity attendance);

    // Inserta una asistencia remota solamente si todavía no existe.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertRemoteIfMissing(AttendanceEntity attendance);

    @Update
    int update(AttendanceEntity attendance);

    // ==========================================
    // CONSULTAS DEL CLIENTE
    // ==========================================

    // Historial completo de un cliente, de más reciente a más antiguo.
    @Query("SELECT * FROM attendances " +
            "WHERE userId = :userId " +
            "AND syncStatus != 'PENDING_DELETE' " +
            "ORDER BY date DESC, time DESC, id DESC")
    LiveData<List<AttendanceEntity>> observeByUser(String userId);

    // Historial correspondiente al mes seleccionado.
    // El límite superior es exclusivo: primer día del siguiente mes.
    @Query("SELECT * FROM attendances " +
            "WHERE userId = :userId " +
            "AND date >= :startDate " +
            "AND date < :endDateExclusive " +
            "AND syncStatus != 'PENDING_DELETE' " +
            "ORDER BY date DESC, time DESC, id DESC")
    LiveData<List<AttendanceEntity>> observeByMonth(
            String userId,
            String startDate,
            String endDateExclusive
    );

    // Cantidad total de registros del periodo seleccionado.
    @Query("SELECT COUNT(*) FROM attendances " +
            "WHERE userId = :userId " +
            "AND date >= :startDate " +
            "AND date < :endDateExclusive " +
            "AND syncStatus != 'PENDING_DELETE'")
    LiveData<Integer> observeMonthlyCount(
            String userId,
            String startDate,
            String endDateExclusive
    );

    // Cantidad de días diferentes con asistencias durante el mes.
    // Se utilizará para calcular el gráfico circular sin superar el 100%.
    @Query("SELECT COUNT(DISTINCT date) FROM attendances " +
            "WHERE userId = :userId " +
            "AND date >= :startDate " +
            "AND date < :endDateExclusive " +
            "AND syncStatus != 'PENDING_DELETE'")
    LiveData<Integer> observeDistinctAttendanceDays(
            String userId,
            String startDate,
            String endDateExclusive
    );

    // Obtiene la asistencia más reciente para mostrarla en HomeFragment.
    @Query("SELECT * FROM attendances " +
            "WHERE userId = :userId " +
            "AND syncStatus != 'PENDING_DELETE' " +
            "ORDER BY date DESC, time DESC, id DESC LIMIT 1")
    LiveData<AttendanceEntity> observeLatestAttendance(String userId);

    // Consulta individual por identificador.
    @Query("SELECT * FROM attendances WHERE id = :id LIMIT 1")
    AttendanceEntity getById(String id);

    // ==========================================
    // CONTROL DE CAMBIOS PENDIENTES
    // ==========================================

    // Obtiene las operaciones pendientes de un cliente específico.
    @Query("SELECT * FROM attendances " +
            "WHERE userId = :userId " +
            "AND syncStatus IN ('PENDING_UPSERT', 'PENDING_DELETE') " +
            "ORDER BY date ASC, time ASC, id ASC")
    List<AttendanceEntity> getPendingChanges(String userId);

    // Cantidad de cambios pendientes de sincronización.
    @Query("SELECT COUNT(*) FROM attendances " +
            "WHERE userId = :userId AND syncStatus != 'SYNCED'")
    LiveData<Integer> observePendingCount(String userId);

    @Query("SELECT COUNT(*) FROM attendances " +
            "WHERE userId = :userId AND syncStatus != 'SYNCED'")
    int getPendingCount(String userId);

    // Oculta el registro localmente sin eliminarlo todavía.
    // La revisión aumenta porque se trata de una modificación local.
    @Query("UPDATE attendances " +
            "SET syncStatus = 'PENDING_DELETE', " +
            "localRevision = localRevision + 1 " +
            "WHERE id = :id AND userId = :userId " +
            "AND syncStatus != 'PENDING_DELETE'")
    int markPendingDelete(String id, String userId);

    // Confirma la subida únicamente si el registro no fue modificado
    // mientras se realizaba la comunicación con Firestore.
    @Query("UPDATE attendances SET syncStatus = 'SYNCED' " +
            "WHERE id = :id AND userId = :userId " +
            "AND localRevision = :revision " +
            "AND syncStatus = 'PENDING_UPSERT'")
    int markSynced(String id, String userId, long revision);

    // Elimina definitivamente después de confirmar el borrado remoto.
    @Query("DELETE FROM attendances " +
            "WHERE id = :id AND userId = :userId " +
            "AND localRevision = :revision " +
            "AND syncStatus = 'PENDING_DELETE'")
    int deleteIfRevisionMatches(
            String id,
            String userId,
            long revision
    );

    // ==========================================
    // COMBINACIÓN DE DATOS ROOM Y FIRESTORE
    // ==========================================

    // Obtiene únicamente los identificadores sincronizados de un cliente.
    @Query("SELECT id FROM attendances " +
            "WHERE userId = :userId AND syncStatus = 'SYNCED'")
    List<String> getSyncedIds(String userId);

    // Propaga eliminaciones remotas únicamente sobre registros sincronizados.
    @Query("DELETE FROM attendances " +
            "WHERE id = :id AND userId = :userId " +
            "AND syncStatus = 'SYNCED'")
    int removeSyncedIfAbsent(String id, String userId);

    /**
     * Combina una descarga completa de Firestore con Room.
     *
     * Protege los registros pendientes y conserva las revisiones locales.
     * Solo modifica asistencias pertenecientes al cliente indicado.
     *
     * Debe recibir una descarga completa y confirmada por el servidor,
     * nunca una consulta parcial por mes ni datos de caché.
     */
    @Transaction
    default void mergeServerSnapshot(
            String userId,
            List<AttendanceEntity> remote
    ) {
        if (userId == null || userId.trim().isEmpty() || remote == null) {
            throw new IllegalArgumentException("Descarga inválida");
        }

        Set<String> serverIds = new HashSet<>();

        for (AttendanceEntity downloaded : remote) {

            // Evita mezclar información de diferentes clientes.
            if (!userId.equals(downloaded.getUserId())) {
                throw new IllegalArgumentException(
                        "La asistencia pertenece a otro usuario"
                );
            }

            downloaded.setSyncStatus(AttendanceEntity.SYNCED);
            serverIds.add(downloaded.getId());

            AttendanceEntity current = getById(downloaded.getId());

            if (current == null) {

                // La asistencia existe en Firestore, pero no en Room.
                insertRemoteIfMissing(downloaded);

            } else {

                // Detecta inconsistencias entre el ID y su propietario.
                if (!userId.equals(current.getUserId())) {
                    throw new IllegalStateException(
                            "Conflicto de propietario en la asistencia"
                    );
                }

                if (AttendanceEntity.SYNCED.equals(
                        current.getSyncStatus())) {

                    // Actualiza los datos sin perder la revisión local.
                    downloaded.setLocalRevision(
                            current.getLocalRevision()
                    );

                    update(downloaded);
                }

                // PENDING_UPSERT y PENDING_DELETE no se sobrescriben.
            }
        }

        // Si un registro sincronizado ya no existe en el servidor,
        // también debe eliminarse de Room.
        // Solo se revisan registros del cliente actual.
        for (String localId : getSyncedIds(userId)) {

            if (!serverIds.contains(localId)) {
                removeSyncedIfAbsent(localId, userId);
            }
        }
    }
}
