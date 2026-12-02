package ru.nosql.lab3.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.dto.BookingEventPageDto;
import ru.nosql.lab3.service.BookingEventJournal;

import java.time.Instant;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class BookingEventController {
    private final BookingEventJournal journal;

    @GetMapping
    public BookingEventPageDto findByResult(
            @RequestParam RequestAction result,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String cursor
    ) {
        return journal.findByResult(result, from, to, size, cursor);
    }
}
