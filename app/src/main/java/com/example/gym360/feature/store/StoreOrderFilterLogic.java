package com.example.gym360.feature.store;

import com.example.gym360.domain.model.StoreOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

final class StoreOrderFilterLogic {
    static final ZoneId ZONE = ZoneId.of("America/El_Salvador");

    static void apply(List<StoreOrder> rows, LocalDate from, LocalDate to,
                      int sort, String uid, String status) {
        rows.removeIf(o -> {
            if (!uid.isEmpty() && !uid.equals(o.userUid))
                return true;
            if (!status.isEmpty() && !status.equals(o.status))
                return true;
            if (from == null && to == null)
                return false;
            if (o.createdAtMillis <= 0)
                return true;
            LocalDate date = Instant.ofEpochMilli(o.createdAtMillis).atZone(ZONE).toLocalDate();
            return (from != null && date.isBefore(from)) || (to != null && date.isAfter(to));
        });
        Comparator<StoreOrder> known = Comparator.comparing(o -> o.createdAtMillis <= 0);
        Comparator<StoreOrder> recent = known
                .thenComparing(Comparator.comparingLong((StoreOrder o) -> o.createdAtMillis).reversed());
        Comparator<StoreOrder> old = known.thenComparingLong(o -> o.createdAtMillis);
        Comparator<StoreOrder> comparator = sort == 1 ? old
                : sort == 2 ? Comparator.comparingLong((StoreOrder o) -> o.totalCents).thenComparing(recent)
                : sort == 3
                ? Comparator.comparingLong((StoreOrder o) -> o.totalCents).reversed()
                .thenComparing(recent)
                : recent;
        rows.sort(comparator.thenComparing(o -> o.id));
    }
}
