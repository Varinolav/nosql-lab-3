package ru.nosql.lab3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.mongo.BookingRequest;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.dto.BookingEventDto;
import ru.nosql.lab3.dto.BookingEventPageDto;
import ru.nosql.lab3.exception.ValidationException;
import ru.nosql.lab3.repository.scylla.ScyllaBookingEvents;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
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
    private final ApplicationEventPublisher publisher;

    public void recordAfterCommit(String requestId, RequestHistoryEntry entry) {
        publisher.publishEvent(new BookingEvent(requestId, entry));
    }

    @TransactionalEventListener
    public void saveCommittedEvent(BookingEvent event) {
        events.save(event);
    }

    public BookingEventPageDto findByResult(RequestAction result, Instant from, Instant to, int size, String cursor) {
        if (result == null || from == null || to == null || !from.isBefore(to)) {
            throw new ValidationException("Укажите результат и период, в котором from меньше to");
        }
        if (size < 1 || size > 100) {
            throw new ValidationException("Размер страницы должен быть от 1 до 100");
        }

        var lower = from.truncatedTo(ChronoUnit.MILLIS);
        var upper = to.truncatedTo(ChronoUnit.MILLIS);
        String scope = result.name() + "|" + from + "|" + to + "|";
        var boundary = cursor == null ? new EventCursor(upper, "") : decodeCursor(cursor, scope, lower, upper);
        if (lower.equals(upper)) {
            return new BookingEventPageDto(List.of(), null);
        }

        var oldestDay = lower.atOffset(ZoneOffset.UTC).toLocalDate();
        var newestInstant = cursor == null ? upper.minusMillis(1) : boundary.occurredAt();
        var newestDay = newestInstant.atOffset(ZoneOffset.UTC).toLocalDate();

        int limit = size + 1;
        List<BookingEvent> found = new ArrayList<>(limit);
        for (var day = newestDay; !day.isBefore(oldestDay) && found.size() < limit; day = day.minusDays(1)) {
            found.addAll(events.findByResult(result, day, lower, boundary.occurredAt(), boundary.eventId(),
                    limit - found.size()));
        }

        String nextCursor = null;
        if (found.size() > size) {
            var last = found.get(size - 1);
            String next = scope + last.getEntry().occurredAt().toEpochMilli() + "|" + last.getId();
            nextCursor = Base64.getUrlEncoder().withoutPadding().encodeToString(next.getBytes(StandardCharsets.UTF_8));
        }

        var content = found.stream().limit(size).map(event -> {
            var entry = event.getEntry();
            return new BookingEventDto(event.getId(), event.getRequestId(), entry.action(),
                    entry.occurredAt(), entry.comment());
        }).toList();
        return new BookingEventPageDto(content, nextCursor);
    }

    private static EventCursor decodeCursor(String cursor, String scope, Instant lower, Instant upper) {
        String invalidCursor = "Некорректный курсор событий";
        try {
            String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!value.startsWith(scope)) {
                throw new ValidationException(invalidCursor);
            }
            String[] position = value.substring(scope.length()).split("\\|", 2);
            if (position.length != 2) {
                throw new ValidationException(invalidCursor);
            }
            var occurredAt = Instant.ofEpochMilli(Long.parseLong(position[0]));
            if (occurredAt.isBefore(lower) || !occurredAt.isBefore(upper)) {
                throw new ValidationException(invalidCursor);
            }
            return new EventCursor(occurredAt, UUID.fromString(position[1]).toString());
        } catch (IllegalArgumentException exception) {
            throw new ValidationException(invalidCursor);
        }
    }

    private record EventCursor(Instant occurredAt, String eventId) {}

    public List<RequestHistoryEntry> history(BookingRequest request, RequestHistoryEntry latestEntry) {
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

        if (latestEntry != null) {
            history.put(latestEntry.occurredAt(), latestEntry);
        }
        return List.copyOf(history.values());
    }
}
