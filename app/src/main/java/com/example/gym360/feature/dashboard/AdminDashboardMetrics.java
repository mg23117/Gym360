package com.example.gym360.feature.dashboard;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Definitions shared by the dashboard and local tests. */
final class AdminDashboardMetrics {
    static final ZoneId ZONE = ZoneId.of("America/El_Salvador");
    static final int LOW_STOCK = 5, EXPIRING_DAYS = 7, PREVIEW_LIMIT = 5;

    static boolean lowStock(boolean active, long stock) {
        return active && stock >= 0 && stock <= LOW_STOCK;
    }

    static long daysLeft(String exclusive, LocalDate today) {
        if (exclusive == null || !exclusive.matches("\\d{4}-\\d{2}-\\d{2}"))
            return Long.MIN_VALUE;
        try {
            return ChronoUnit.DAYS.between(today, LocalDate.parse(exclusive));
        } catch (java.time.DateTimeException error) {
            return Long.MIN_VALUE;
        }
    }

    static boolean active(long days) {
        return days > 0;
    }

    static boolean expiring(long days) {
        return active(days) && days <= EXPIRING_DAYS;
    }

    static boolean pending(String source, String status) {
        return "APP".equals(source) && ("PENDING".equals(status) || "READY".equals(status));
    }

    static boolean ready(String source, String status) {
        return "APP".equals(source) && "READY".equals(status);
    }
}
