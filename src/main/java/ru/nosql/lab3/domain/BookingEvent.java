package ru.nosql.lab3.domain;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

@Getter
@AllArgsConstructor
@EqualsAndHashCode
@ToString
public class BookingEvent {
    private final String requestId;
    private final RequestHistoryEntry entry;
}
