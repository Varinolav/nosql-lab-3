package ru.nosql.lab3.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.dto.BookingEventPageDto;
import ru.nosql.lab3.exception.ValidationException;
import ru.nosql.lab3.service.BookingEventJournal;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class BookingEventController {
    private final BookingEventJournal journal;

    @GetMapping
    public BookingEventPageDto findEvents(
            @RequestParam(required = false) RequestAction result,
            @RequestParam(required = false) String roomId,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "DESC") Sort.Direction direction,
            @RequestParam(required = false) Instant beforeOccurredAt,
            @RequestParam(required = false) UUID beforeEventId
    ) {
        if ((result == null) == (roomId == null)) {
            throw new ValidationException("Укажите либо результат операции, либо аудиторию");
        }
        return roomId == null
                ? journal.findByResult(result, from, to, size, direction, beforeOccurredAt, beforeEventId)
                : journal.findByRoom(roomId, from, to, size, direction, beforeOccurredAt, beforeEventId);
    }
}
