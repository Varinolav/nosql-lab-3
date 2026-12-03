package ru.nosql.lab3.repository.scylla;

import lombok.RequiredArgsConstructor;
import org.springframework.data.cassandra.core.CassandraOperations;
import org.springframework.data.cassandra.core.InsertOptions;
import org.springframework.data.cassandra.core.cql.QueryOptions;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.domain.scylla.BookingEventByResultDay;
import ru.nosql.lab3.domain.scylla.BookingEventByRoomDay;
import ru.nosql.lab3.domain.scylla.BookingHistoryByRequestDay;
import ru.nosql.lab3.dto.BookingEventDto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.datastax.oss.driver.api.core.DefaultConsistencyLevel.ONE;

@Repository
@RequiredArgsConstructor
public class ScyllaBookingEvents {
    private final CassandraOperations cassandra;
    private final BookingHistoryByRequestDayRepository historyRepository;
    private final BookingEventByResultDayRepository resultRepository;
    private final BookingEventByRoomDayRepository roomRepository;

    public void save(BookingEvent event) {
        var entry = event.getEntry();
        var day = entry.utcDay();
        String eventId = event.getId().toString();

        var byResult = new BookingEventByResultDay(entry.action(), day, entry.occurredAt(),
                eventId, event.getRequestId(), entry.comment());
        var byRoom = new BookingEventByRoomDay(event.getRoomId(), day, entry.occurredAt(),
                eventId, event.getRequestId(), entry.action(), entry.comment());
        var history = new BookingHistoryByRequestDay(event.getRequestId(), day, entry.occurredAt(),
                entry.action(), entry.comment());

        cassandra.batchOps()
                .withQueryOptions(QueryOptions.builder().consistencyLevel(ONE).idempotent(true).build())
                .insert(List.of(history, byResult, byRoom), InsertOptions.builder().build())
                .execute();
    }

    public List<RequestHistoryEntry> findByDay(String requestId, LocalDate day) {

        return historyRepository.findByRequestIdAndEventDay(requestId, day).stream()
                .map(row -> new RequestHistoryEntry(row.getAction(), row.getOccurredAt(), row.getComment()))
                .toList();
    }

    public List<BookingEventDto> findByResult(RequestAction result, LocalDate day, Instant from, Instant to,
                                              String eventId, int limit, Sort.Direction direction) {
        var rows = direction.isAscending()
                ? resultRepository.findAscendingPage(result.name(), day, from, to, eventId, limit)
                : resultRepository.findDescendingPage(result.name(), day, from, to, eventId, limit);

        return rows.stream()
                .map(row -> new BookingEventDto(UUID.fromString(row.getEventId()), row.getRequestId(),
                        row.getResult(), row.getOccurredAt(), row.getComment()))
                .toList();
    }

    public List<BookingEventDto> findByRoom(String roomId, LocalDate day, Instant from, Instant to,
                                            String eventId, int limit, Sort.Direction direction) {
        var rows = direction.isAscending()
                ? roomRepository.findAscendingPage(roomId, day, from, to, eventId, limit)
                : roomRepository.findDescendingPage(roomId, day, from, to, eventId, limit);

        return rows.stream()
                .map(row -> new BookingEventDto(UUID.fromString(row.getEventId()), row.getRequestId(),
                        row.getAction(), row.getOccurredAt(), row.getComment()))
                .toList();
    }
}
