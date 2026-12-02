package ru.nosql.lab3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.BookingRequest;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.dto.BookingEventDto;
import ru.nosql.lab3.dto.BookingEventPageDto;
import ru.nosql.lab3.exception.ValidationException;
import ru.nosql.lab3.repository.scylla.ScyllaBookingEvents;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingEventJournal {
    private final ScyllaBookingEvents events;

    public void recordAfterCommit(String requestId, RequestHistoryEntry entry) {
        var event = new BookingEvent(requestId, entry);
        TransactionSynchronizationManager.registerSynchronization(new WriteAfterCommit(event, events));
    }

    public BookingEventPageDto findByResult(RequestAction result, Instant from, Instant to, int size, String cursor) {
        if (result == null || from == null || to == null || !from.isBefore(to)) {
            throw new ValidationException("Укажите результат и период, в котором from меньше to");
        }
        if (size < 1 || size > 100) {
            throw new ValidationException("Размер страницы должен быть от 1 до 100");
        }

        var lower = roundUpToMillis(from);
        var upper = roundUpToMillis(to);
        String scope = result.name() + "|" + from + "|" + to + "|";
        var boundary = cursor == null ? new EventCursor(upper, "") : decodeCursor(cursor, scope, lower, upper);
        if (lower.equals(upper)) {
            return new BookingEventPageDto(List.of(), null);
        }

        var oldestDay = lower.atOffset(ZoneOffset.UTC).toLocalDate();
        var newestInstant = cursor == null ? upper.minusMillis(1) : boundary.occurredAt();
        var newestDay = newestInstant.atOffset(ZoneOffset.UTC).toLocalDate();
        List<BookingEventDto> content = new ArrayList<>(size + 1);
        for (var day = newestDay; !day.isBefore(oldestDay) && content.size() <= size; day = day.minusDays(1)) {
            for (var event : events.findByResult(result, day, lower, boundary.occurredAt(), boundary.eventId(),
                    size + 1 - content.size())) {
                var entry = event.getEntry();
                content.add(new BookingEventDto(event.getId(), event.getRequestId(), entry.action(),
                        entry.occurredAt(), entry.comment()));
            }
        }

        if (content.size() <= size) {
            return new BookingEventPageDto(List.copyOf(content), null);
        }
        var last = content.get(size - 1);
        String next = scope + last.occurredAt().toEpochMilli() + "|" + last.id();
        String nextCursor = Base64.getUrlEncoder().withoutPadding().encodeToString(next.getBytes(StandardCharsets.UTF_8));
        return new BookingEventPageDto(List.copyOf(content.subList(0, size)), nextCursor);
    }

    private static Instant roundUpToMillis(Instant instant) {
        // CQL timestamps have millisecond precision. Round both half-open boundaries upward.
        try {
            long millis = instant.toEpochMilli();
            return Instant.ofEpochMilli(instant.getNano() % 1_000_000 == 0 ? millis : Math.incrementExact(millis));
        } catch (ArithmeticException exception) {
            throw new ValidationException("Дата вне диапазона timestamp");
        }
    }

    private static EventCursor decodeCursor(String cursor, String scope, Instant lower, Instant upper) {
        try {
            String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (value.startsWith(scope)) {
                String[] position = value.substring(scope.length()).split("\\|", 2);
                if (position.length == 2) {
                    var occurredAt = Instant.ofEpochMilli(Long.parseLong(position[0]));
                    String eventId = UUID.fromString(position[1]).toString();
                    if (!occurredAt.isBefore(lower) && occurredAt.isBefore(upper)) {
                        return new EventCursor(occurredAt, eventId);
                    }
                }
            }
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("Некорректный курсор событий");
        }
        throw new ValidationException("Некорректный курсор событий");
    }

    private record EventCursor(Instant occurredAt, String eventId) {}

    public List<RequestHistoryEntry> history(BookingRequest request) {
        Instant createdAt = request.getCreatedAt();
        Instant updatedAt = request.getUpdatedAt();
        if (updatedAt == null || updatedAt.isBefore(createdAt)) {
            updatedAt = createdAt;
        }
        var firstDay = createdAt.atOffset(ZoneOffset.UTC).toLocalDate();
        var lastDay = updatedAt.atOffset(ZoneOffset.UTC).toLocalDate();

        Map<Instant, RequestHistoryEntry> history = new TreeMap<>();
        for (var day = firstDay; !day.isAfter(lastDay); day = day.plusDays(1)) {
            for (var entry : events.findByDay(request.getId(), day)) {
                history.put(entry.occurredAt(), entry);
            }
        }

        // A response assembled inside the transaction can include its own uncommitted changes.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                if (synchronization instanceof WriteAfterCommit write) {
                    var event = write.event();
                    if (request.getId().equals(event.getRequestId())) {
                        var entry = event.getEntry();
                        history.put(entry.occurredAt(), entry);
                    }
                }
            }
        }
        return List.copyOf(history.values());
    }

    private record WriteAfterCommit(BookingEvent event, ScyllaBookingEvents events)
            implements TransactionSynchronization {
        @Override
        public void afterCommit() {
            try {
                events.save(event);
            } catch (RuntimeException exception) {
                log.error("Failed to write {} event for committed booking request {}",
                        event.getEntry().action(), event.getRequestId(), exception);
            }
        }
    }
}
