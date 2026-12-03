package ru.nosql.lab3.domain;

import lombok.*;

import java.util.UUID;

@Getter
@AllArgsConstructor
@Setter
public class BookingEvent {
    private final UUID id;
    private final String requestId;
    private final RequestHistoryEntry entry;

    public BookingEvent(String requestId, RequestHistoryEntry entry) {
        this(UUID.randomUUID(), requestId, entry);
    }
}
