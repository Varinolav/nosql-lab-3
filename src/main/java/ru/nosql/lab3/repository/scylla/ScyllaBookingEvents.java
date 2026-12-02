package ru.nosql.lab3.repository.scylla;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.DefaultConsistencyLevel;
import com.datastax.oss.driver.api.core.cql.BatchStatement;
import com.datastax.oss.driver.api.core.cql.DefaultBatchType;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import com.datastax.oss.driver.api.core.cql.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ScyllaBookingEvents implements InitializingBean {
    private final CqlSession session;
    private PreparedStatement insert;
    private PreparedStatement insertByResult;
    private PreparedStatement findByDay;
    private PreparedStatement findByResult;

    @Override
    public void afterPropertiesSet() throws IOException {
        for (String path : List.of("scylla/booking-events.cql", "scylla/booking-events-by-result.cql")) {
            session.execute(new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8));
        }
        insert = session.prepare("""
                INSERT INTO booking_history_by_request_day
                (request_id, event_day, occurred_at, action, comment)
                VALUES (?, ?, ?, ?, ?)
                """);
        findByDay = session.prepare("""
                SELECT occurred_at, action, comment FROM booking_history_by_request_day
                WHERE request_id = ? AND event_day = ?
                """);
        insertByResult = session.prepare("""
                INSERT INTO booking_events_by_result_day
                (result, event_day, occurred_at, event_id, request_id, comment)
                VALUES (?, ?, ?, ?, ?, ?)
                """);
        findByResult = session.prepare("""
                SELECT event_id, request_id, occurred_at, comment FROM booking_events_by_result_day
                WHERE result = ? AND event_day = ?
                  AND (occurred_at, event_id) >= (?, '')
                  AND (occurred_at, event_id) < (?, ?)
                LIMIT ?
                """);
    }

    public void save(BookingEvent event) {
        var entry = event.getEntry();
        var day = entry.utcDay();
        var byResult = insertByResult.bind(entry.action().name(), day, entry.occurredAt(),
                event.getId().toString(), event.getRequestId(), entry.comment());
        var history = insert.bind(event.getRequestId(), day, entry.occurredAt(),
                entry.action().name(), entry.comment());
        session.execute(BatchStatement.builder(DefaultBatchType.LOGGED)
                .addStatement(history)
                .addStatement(byResult)
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM)
                .setIdempotence(true)
                .build());
    }

    public List<RequestHistoryEntry> findByDay(String requestId, LocalDate day) {
        var rows = session.execute(findByDay.bind(requestId, day)
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM));
        List<RequestHistoryEntry> history = new ArrayList<>();
        for (var row : rows) {
            history.add(readEntry(row));
        }
        return history;
    }

    public List<BookingEvent> findByResult(RequestAction result, LocalDate day, Instant from,
                                           Instant before, String beforeEventId, int limit) {
        var rows = session.execute(findByResult.bind(result.name(), day, from, before, beforeEventId, limit)
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM));
        List<BookingEvent> page = new ArrayList<>();
        for (var row : rows) {
            var entry = new RequestHistoryEntry(result, row.getInstant("occurred_at"), row.getString("comment"));
            page.add(new BookingEvent(UUID.fromString(row.getString("event_id")), row.getString("request_id"), entry));
        }
        return page;
    }

    private RequestHistoryEntry readEntry(Row row) {
        return new RequestHistoryEntry(RequestAction.valueOf(row.getString("action")),
                row.getInstant("occurred_at"), row.getString("comment"));
    }
}
