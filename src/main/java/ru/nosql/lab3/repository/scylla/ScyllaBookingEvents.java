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
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class ScyllaBookingEvents implements InitializingBean {
    private final CqlSession session;
    private PreparedStatement insert;
    private PreparedStatement findByMonth;

    @Override
    public void afterPropertiesSet() throws IOException {
        var schema = new ClassPathResource("scylla/booking-events.cql");
        session.execute(schema.getContentAsString(StandardCharsets.UTF_8));
        insert = session.prepare("""
                INSERT INTO booking_history_by_request
                (request_id, event_month, occurred_at, action, comment)
                VALUES (?, ?, ?, ?, ?)
                """);
        findByMonth = session.prepare("""
                SELECT occurred_at, action, comment FROM booking_history_by_request
                WHERE request_id = ? AND event_month = ?
                """);
    }

    public void save(BookingEvent event) {
        var entry = event.getEntry();
        session.execute(insert.bind(event.getRequestId(), entry.utcMonth(), entry.occurredAt(),
                        entry.action().name(), entry.comment())
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM)
                .setIdempotent(true));
    }

    public List<RequestHistoryEntry> findByMonth(String requestId, String month) {
        var rows = session.execute(findByMonth.bind(requestId, month)
                .setConsistencyLevel(DefaultConsistencyLevel.LOCAL_QUORUM));
        List<RequestHistoryEntry> history = new ArrayList<>();
        for (var row : rows) {
            history.add(new RequestHistoryEntry(RequestAction.valueOf(row.getString("action")),
                    row.getInstant("occurred_at"), row.getString("comment")));
        }
        return history;
    }
}
