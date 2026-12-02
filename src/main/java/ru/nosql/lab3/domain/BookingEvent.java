package ru.nosql.lab3.domain;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

import java.util.UUID;

@Getter
@AllArgsConstructor
@EqualsAndHashCode
@ToString
public class BookingEvent {
    private final UUID id;
    private final String requestId;
    private final RequestHistoryEntry entry;

    public BookingEvent(String requestId, RequestHistoryEntry entry) {
        this(UUID.randomUUID(), requestId, entry);
    }
}
