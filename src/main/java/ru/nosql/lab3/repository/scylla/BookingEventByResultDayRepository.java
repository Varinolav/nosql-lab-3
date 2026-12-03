package ru.nosql.lab3.repository.scylla;

import org.springframework.data.cassandra.core.mapping.MapId;
import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.data.cassandra.repository.Consistency;
import org.springframework.data.cassandra.repository.Query;
import ru.nosql.lab3.domain.scylla.BookingEventByResultDay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.datastax.oss.driver.api.core.DefaultConsistencyLevel.QUORUM;

public interface BookingEventByResultDayRepository extends CassandraRepository<BookingEventByResultDay, MapId> {
    @Consistency(QUORUM)
    @Query("""
            SELECT * FROM booking_events_by_result_day
            WHERE result = ?0 AND event_day = ?1
              AND (occurred_at, event_id) >= (?2, '')
              AND (occurred_at, event_id) < (?3, ?4)
            LIMIT ?5
            """)
    List<BookingEventByResultDay> findDescendingPage(String result, LocalDate day, Instant from,
                                                     Instant to, String eventId, int limit);

    @Consistency(QUORUM)
    @Query("""
            SELECT * FROM booking_events_by_result_day
            WHERE result = ?0 AND event_day = ?1
              AND (occurred_at, event_id) > (?2, ?4)
              AND (occurred_at, event_id) < (?3, '')
            ORDER BY occurred_at ASC, event_id ASC
            LIMIT ?5
            """)
    List<BookingEventByResultDay> findAscendingPage(String result, LocalDate day, Instant from,
                                                    Instant to, String eventId, int limit);
}
