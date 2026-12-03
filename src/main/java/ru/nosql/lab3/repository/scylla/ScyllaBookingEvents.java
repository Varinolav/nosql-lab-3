package ru.nosql.lab3.repository.scylla;

import com.datastax.oss.driver.api.core.DefaultConsistencyLevel;
import com.datastax.oss.driver.api.core.cql.BatchStatement;
import com.datastax.oss.driver.api.core.cql.DefaultBatchType;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.cassandra.core.CassandraOperations;
import org.springframework.data.cassandra.core.cql.CqlOperations;
import org.springframework.stereotype.Repository;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public class ScyllaBookingEvents implements InitializingBean {
    private final CqlOperations cql;
    private PreparedStatement insert;
    private PreparedStatement insertByResult;
    private PreparedStatement findByDay;
    private PreparedStatement findByResult;

    public ScyllaBookingEvents(CassandraOperations cassandra) {
        this.cql = cassandra.getCqlOperations();
    }

    @Override
    public void afterPropertiesSet() throws IOException {
        for (String path : List.of("scylla/booking-events.cql", "scylla/booking-events-by-result.cql")) {
            cql.execute(new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8));
        }
        insert = prepare("""
                INSERT INTO booking_history_by_request_day
                (request_id, event_day, occurred_at, action, comment)
                VALUES (?, ?, ?, ?, ?)
                """);
        findByDay = prepare("""
                SELECT occurred_at, action, comment FROM booking_history_by_request_day
                WHERE request_id = ? AND event_day = ?
                """);
        insertByResult = prepare("""
                INSERT INTO booking_events_by_result_day
                (result, event_day, occurred_at, event_id, request_id, comment)
                VALUES (?, ?, ?, ?, ?, ?)
                """);
        findByResult = prepare("""
                SELECT event_id, request_id, occurred_at, comment FROM booking_events_by_result_day
                WHERE result = ? AND event_day = ?
                  AND (occurred_at, event_id) >= (?, '')
                  AND (occurred_at, event_id) < (?, ?)
                LIMIT ?
                """);
    }

    private PreparedStatement prepare(String query) {
        return cql.execute(query, (session, statement) -> statement);
    }

    public void save(BookingEvent event) {
        var entry = event.getEntry();
        var day = entry.utcDay();

        var byResult = insertByResult.bind(entry.action().name(), day, entry.occurredAt(),
                event.getId().toString(), event.getRequestId(), entry.comment());
        var history = insert.bind(event.getRequestId(), day, entry.occurredAt(),
                entry.action().name(), entry.comment());

        cql.execute(BatchStatement.builder(DefaultBatchType.LOGGED)
                .addStatement(history)
                .addStatement(byResult)
                .setConsistencyLevel(DefaultConsistencyLevel.ONE)
                .setIdempotence(true)
                .build());
    }

    public List<RequestHistoryEntry> findByDay(String requestId, LocalDate day) {
        var statement = findByDay.bind(requestId, day).setConsistencyLevel(DefaultConsistencyLevel.QUORUM);

        return cql.query(statement, (row, index) -> new RequestHistoryEntry(
                RequestAction.valueOf(row.getString("action")), row.getInstant("occurred_at"), row.getString("comment")));
    }

    public List<BookingEvent> findByResult(RequestAction result, LocalDate day, Instant from,
                                           Instant before, String beforeEventId, int limit) {
        var statement = findByResult.bind(result.name(), day, from, before, beforeEventId, limit)
                .setConsistencyLevel(DefaultConsistencyLevel.QUORUM);

        return cql.query(statement, (row, index) -> {
            var entry = new RequestHistoryEntry(result, row.getInstant("occurred_at"), row.getString("comment"));
            return new BookingEvent(UUID.fromString(row.getString("event_id")), row.getString("request_id"), entry);
        });
    }
}
