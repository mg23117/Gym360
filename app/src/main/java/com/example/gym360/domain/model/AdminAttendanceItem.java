package com.example.gym360.domain.model;

// Modelo utilizado para representar una asistencia dentro del historial administrativo.
// Combina los datos de la asistencia con su estado de sincronización, sin depender directamente de Room.

public final class AdminAttendanceItem {
    private final Attendance attendance;
    private final boolean pending;

    public AdminAttendanceItem(Attendance attendance, boolean pending) {
        this.attendance = attendance;
        this.pending = pending;
    }

    // Datos de negocio de la asistencia.
    public Attendance getAttendance() {
        return attendance;
    }

    // Indica si existen cambios pendientes de sincronización.
    public boolean isPending() {
        return pending;
    }
}
