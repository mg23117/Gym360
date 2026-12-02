
package com.example.gym360.data.model;

/**
 * DTO utilizado para transferir información de asistencias
 * entre Gym360 y Firebase Firestore.
 *
 * Contiene exclusivamente los campos almacenados en la nube.
 * No incluye syncStatus ni localRevision, ya que esos campos
 * pertenecen únicamente a la persistencia local de Room.
 */
public class AttendanceDto {

    private String id;
    private String userId;
    private String date;
    private String time;

    // Constructor vacío requerido por Firestore para deserializar documentos.
    public AttendanceDto() {
    }

    public AttendanceDto(
            String id,
            String userId,
            String date,
            String time
    ) {
        this.id = id;
        this.userId = userId;
        this.date = date;
        this.time = time;
    }

    // Getters y Setters

    public String getId() { return id; }

    public void setId(String id) {
        this.id = id;
    }

    public String getUserId() { return userId; }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getDate() { return date; }

    public void setDate(String date) {
        this.date = date;
    }

    public String getTime() { return time; }

    public void setTime(String time) {
        this.time = time;
    }
}
