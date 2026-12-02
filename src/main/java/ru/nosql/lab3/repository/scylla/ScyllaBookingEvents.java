package ru.nosql.lab3.repository.scylla;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.DefaultConsistencyLevel;
import com.datastax.oss.driver.api.core.cql.PreparedStatement;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class ScyllaBookingEvents implements InitializingBean {
    private final CqlSession session;
    private PreparedStatement insert;
    private PreparedStatement findByDay;

    @Override
    public void afterPropertiesSet() throws IOException {
        var schema = new ClassPathResource("scylla/booking-events.cql");
        session.execute(schema.getContentAsString(StandardCharsets.UTF_8));
        insert = session.prepare("""
                INSERT INTO booking_history_by_request_day
                (request_id, event_day, occurred_at, action, comment)
                VALUES (?, ?, ?, ?, ?)
                """);
        findByDay = session.prepare("""
                SELECT occurred_at, action, comment FROM booking_history_by_request_day
                WHERE request_id = ? AND event_day = ?
                """);
    }

    public void save(BookingEvent event) {
        var entry = event.getEntry();
        session.execute(insert.bind(event.getRequestId(), entry.utcDay(), entry.occurredAt(),
                        entry.action().name(), entry.comment())
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM)
                .setIdempotent(true));
    }

    public List<RequestHistoryEntry> findByDay(String requestId, LocalDate day) {
        var rows = session.execute(findByDay.bind(requestId, day)
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM));
        List<RequestHistoryEntry> history = new ArrayList<>();
        for (var row : rows) {
            history.add(new RequestHistoryEntry(RequestAction.valueOf(row.getString("action")),
                    row.getInstant("occurred_at"), row.getString("comment")));
        }
        return history;
    }
}
