
package com.example.gym360.data.mapper;

import com.example.gym360.data.local.entity.AttendanceEntity;
import com.example.gym360.data.model.AttendanceDto;
import com.example.gym360.domain.model.Attendance;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * Mapper encargado de convertir las asistencias entre las distintas capas de la aplicación.
 *
 * Entity: persistencia local en Room.
 * Domain: lógica de negocio e interfaz gráfica.
 * DTO: transferencia de datos con Firestore.
 *
 * También centraliza las validaciones de los datos
 * para evitar almacenar registros incorrectos.
 */
public final class AttendanceMapper {

    // Clase de utilidades: no necesita ser instanciada.
    private AttendanceMapper() {
    }

    /**
     * Convierte una entidad de Room en un modelo de dominio.
     * Se utiliza para mostrar las asistencias en la interfaz.
     */
    public static Attendance fromEntityToDomain(
            AttendanceEntity entity
    ) {
        if (entity == null) return null;

        return new Attendance(
                entity.getId(),
                entity.getUserId(),
                entity.getDate(),
                entity.getTime()
        );
    }

    /**
     * Convierte un modelo de dominio en una entidad local.
     *
     * La revisión inicial es 1 porque representa una operación nueva.
     * Para actualizar registros existentes, el repositorio deberá
     * incrementar la revisión anterior.
     */
    public static AttendanceEntity fromDomainToEntity(
            Attendance domain,
            String status
    ) {
        if (domain == null) return null;

        return new AttendanceEntity(
                domain.getId(),
                domain.getUserId(),
                domain.getDate(),
                domain.getTime(),
                status,
                1
        );
    }

    /**
     * Convierte una entidad local en un DTO para Firestore.
     * Los campos de sincronización local no se envían a la nube.
     */
    public static AttendanceDto toDto(AttendanceEntity entity) {

        return new AttendanceDto(
                entity.getId(),
                entity.getUserId(),
                entity.getDate(),
                entity.getTime()
        );
    }

    /**
     * Convierte una asistencia descargada de Firestore
     * en una entidad válida para almacenarla en Room.
     *
     * Los registros remotos se reciben con estado SYNCED.
     */
    public static AttendanceEntity fromDto(AttendanceDto dto) {

        if (dto == null
                || !validId(dto.getId())
                || !validUserId(dto.getUserId())
                || !validDate(dto.getDate())
                || !validTime(dto.getTime())) {

            throw new IllegalArgumentException(
                    "Asistencia inválida recibida de Firestore"
            );
        }

        return new AttendanceEntity(
                dto.getId(),
                dto.getUserId(),
                dto.getDate(),
                dto.getTime(),
                AttendanceEntity.SYNCED,
                0
        );
    }

    // ==========================================
    // VALIDACIONES
    // ==========================================

    // Comprueba que el identificador tenga formato UUID.
    public static boolean validId(String id) {

        return id != null && id.matches(
                "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-" +
                        "[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-" +
                        "[0-9a-fA-F]{12}$"
        );
    }

    // Comprueba que el UID del cliente sea válido.
    public static boolean validUserId(String userId) {

        return userId != null
                && !userId.trim().isEmpty()
                && userId.length() <= 128
                && !userId.contains("/");
    }

    /**
     * Valida el formato y la existencia real de una fecha.
     * LocalDate permite detectar fechas inexistentes,
     * como el 31 de febrero.
     */
    public static boolean validDate(String date) {

        if (date == null
                || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                || date.startsWith("0000")) {

            return false;
        }

        try {
            LocalDate.parse(date);
            return true;

        } catch (DateTimeParseException e) {
            return false;
        }
    }

    // Valida horas en formato HH:mm:ss.
    public static boolean validTime(String time) {

        if (time == null || !time.matches(
                "[0-9]{2}:[0-9]{2}:[0-9]{2}")) {

            return false;
        }

        try {
            LocalTime.parse(time);
            return true;

        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
