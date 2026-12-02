
package com.example.gym360.domain.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Modelo de dominio que representa una asistencia al gimnasio.
 *
 * Es utilizado por la lógica de negocio y la interfaz gráfica,
 * sin depender de Room ni de Firebase Firestore.
 *
 * Incluye métodos para presentar las fechas y horas
 * en un formato adecuado para el usuario.
 */
public class Attendance {

    private String id;
    private String userId;
    private String date;
    private String time;

    // Configuración regional para mostrar los días en español.
    private static final Locale LOCALE_ES = new Locale("es", "SV");

    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("EEE", LOCALE_ES);

    private static final DateTimeFormatter FULL_DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd 'de' MMMM 'de' yyyy", LOCALE_ES);

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm");

    public Attendance() {
    }

    public Attendance(String id, String userId, String date, String time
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

    // ==========================================
    // MÉTODOS PARA LA INTERFAZ GRÁFICA
    // ==========================================

    /**
     * Devuelve el día abreviado de la semana.
     * Ejemplo: Lun, Mar, Mié, Jue.
     */
    public String getDayOfWeekLabel() {
        String day = LocalDate.parse(date)
                .format(DAY_FORMAT)
                .replace(".", "");

        return day.substring(0, 1).toUpperCase(LOCALE_ES)
                + day.substring(1);
    }

    /**
     * Devuelve el número del día del mes.
     * Ejemplo: 26.
     */
    public String getDayOfMonthLabel() {
        return String.format(
                LOCALE_ES,
                "%02d",
                LocalDate.parse(date).getDayOfMonth()
        );
    }

    /**
     * Devuelve la fecha completa para mostrarla en el inicio.
     * Ejemplo: 26 de noviembre de 2026.
     */
    public String getFormattedDate() {
        return LocalDate.parse(date).format(FULL_DATE_FORMAT);
    }

    /**
     * Devuelve la hora de entrada sin segundos.
     * Ejemplo: 13:00:00 se muestra como 13:00.
     */
    public String getFormattedTime() {
        return LocalTime.parse(time).format(TIME_FORMAT);
    }
}
