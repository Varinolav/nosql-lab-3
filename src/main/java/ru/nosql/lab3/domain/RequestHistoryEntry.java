package ru.nosql.lab3.domain;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

public record RequestHistoryEntry(
        RequestAction action,
        Instant occurredAt,
        String comment
) {
    public String utcMonth() {
        return YearMonth.from(occurredAt.atOffset(ZoneOffset.UTC)).toString();
    }
}
