
package com.example.gym360.domain.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.Duration;
import java.time.format.DateTimeFormatter;

// Clase de utilidad para gestionar las fechas y horas del módulo de asistencias
// Centraliza la zona horaria del gimnasio y los formatos utilizados para almacenar registros en Room y Firestore.

public final class AttendanceTime {

    // Zona horaria oficial del gimnasio.
    public static final ZoneId GYM_ZONE = ZoneId.of("America/El_Salvador");

    // Formatos utilizados en la persistencia.
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private AttendanceTime() {}

    // Obtiene la fecha actual del gimnasio.
    public static String today() {
        return LocalDate.now(GYM_ZONE).format(DATE_FORMAT);
    }

    // Obtiene la hora actual del gimnasio.

    public static String nowTime() {
        return LocalTime.now(GYM_ZONE).format(TIME_FORMAT);
    }

    //Convierte una fecha seleccionada mediante calendario al formato utilizado por Room y Firestore.
    // El mes recibido debe estar entre 1 y 12.
    public static String formatDate(int year, int month, int day) {
        return LocalDate.of(year, month, day).format(DATE_FORMAT);
    }

    // Convierte una hora seleccionada mediante reloj al formato utilizado por Room y Firestore.
    public static String formatTime(int hour, int minute) {
        return LocalTime.of(hour, minute, 0).format(TIME_FORMAT);
    }

    // Calcula cuánto falta para el siguiente día del gimnasio.
    // Se utiliza para actualizar automáticamente el contador de asistencias del panel cuando llega la medianoche.
    public static long millisUntilNextDay() {
        ZonedDateTime now = ZonedDateTime.now(GYM_ZONE);
        ZonedDateTime nextDay = now.toLocalDate().plusDays(1).atStartOfDay(GYM_ZONE);
        return Math.max(1000, Duration.between(now, nextDay).toMillis() + 100);
    }
}
