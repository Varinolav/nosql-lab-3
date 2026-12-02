package ru.nosql.lab3.dto;

import ru.nosql.lab3.domain.RequestAction;

import java.time.Instant;
import java.util.UUID;

public record BookingEventDto(
        UUID id,
        String requestId,
        RequestAction result,
        Instant occurredAt,
        String comment
) {}
