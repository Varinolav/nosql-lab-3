package ru.nosql.lab3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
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

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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

    public void recordAfterCommit(String requestId, String roomId, RequestHistoryEntry entry) {
        publisher.publishEvent(new BookingEvent(requestId, roomId, entry));
    }

    @TransactionalEventListener
    public void saveCommittedEvent(BookingEvent event) {
        events.save(event);
    }

    public BookingEventPageDto findByResult(RequestAction result, Instant from, Instant to, int size,
                                            Sort.Direction direction, Instant lastOccurredAt, UUID lastEventId) {
        if (result == null) {
            throw new ValidationException("Укажите результат операции");
        }
        return findPage(result, null, from, to, size, direction, lastOccurredAt, lastEventId);
    }

    public BookingEventPageDto findByRoom(String roomId, Instant from, Instant to, int size,
                                          Sort.Direction direction, Instant lastOccurredAt, UUID lastEventId) {
        if (roomId == null || roomId.isBlank()) {
            throw new ValidationException("Укажите аудиторию");
        }
        return findPage(null, roomId.strip(), from, to, size, direction, lastOccurredAt, lastEventId);
    }

    private BookingEventPageDto findPage(RequestAction result, String roomId, Instant from, Instant to, int size,
                                         Sort.Direction direction, Instant lastOccurredAt, UUID lastEventId) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new ValidationException("Укажите период, в котором from меньше to");
        }
        if (size < 1 || size > 100) {
            throw new ValidationException("Размер страницы должен быть от 1 до 100");
        }
        if ((lastOccurredAt == null) != (lastEventId == null)) {
            throw new ValidationException("Укажите время и идентификатор последнего события вместе");
        }

        var lower = from.truncatedTo(ChronoUnit.MILLIS);
        var upper = to.truncatedTo(ChronoUnit.MILLIS);

        var position = lastOccurredAt == null ? null : lastOccurredAt.truncatedTo(ChronoUnit.MILLIS);
        if (position != null && (position.isBefore(lower) || !position.isBefore(upper))) {
            throw new ValidationException("Последнее событие должно быть в выбранном периоде");
        }

        if (lower.equals(upper)) {
            return new BookingEventPageDto(List.of(), false);
        }

        boolean ascending = direction.isAscending();
        boolean descendingCursor = !ascending && position != null;

        var pageFrom = ascending && position != null ? position : lower;
        var pageTo = descendingCursor ? position : upper;

        var oldestDay = pageFrom.atOffset(ZoneOffset.UTC).toLocalDate();
        var newestDay = (descendingCursor ? pageTo : pageTo.minusMillis(1)).atOffset(ZoneOffset.UTC).toLocalDate();
        var firstDay = ascending ? oldestDay : newestDay;
        int dayStep = ascending ? 1 : -1;


        String eventId = lastEventId == null ? "" : lastEventId.toString();

        int limit = size + 1;
        List<BookingEventDto> found = new ArrayList<>(limit);
        for (var day = firstDay; !day.isBefore(oldestDay) && !day.isAfter(newestDay) && found.size() < limit;
             day = day.plusDays(dayStep)) {
            int remaining = limit - found.size();
            var page = roomId == null
                    ? events.findByResult(result, day, pageFrom, pageTo, eventId, remaining, direction)
                    : events.findByRoom(roomId, day, pageFrom, pageTo, eventId, remaining, direction);
            found.addAll(page);
        }

        return new BookingEventPageDto(found.stream().limit(size).toList(), found.size() > size);
    }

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
