package ru.nosql.lab3.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

public record RequestHistoryEntry(
        RequestAction action,
        Instant occurredAt,
        String comment
) {
    public LocalDate utcDay() {
        return occurredAt.atOffset(ZoneOffset.UTC).toLocalDate();
    }
}
