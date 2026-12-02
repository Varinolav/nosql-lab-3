package ru.nosql.lab3.dto;

import java.util.List;

public record BookingEventPageDto(List<BookingEventDto> content, String nextCursor) {}
