package ru.nosql.lab3.repository.scylla;

import org.springframework.data.cassandra.repository.Consistency;
import org.springframework.data.cassandra.repository.MapIdCassandraRepository;
import org.springframework.data.cassandra.repository.Query;
import ru.nosql.lab3.domain.scylla.BookingEventByResultDay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.datastax.oss.driver.api.core.DefaultConsistencyLevel.QUORUM;

public interface BookingEventByResultDayRepository extends MapIdCassandraRepository<BookingEventByResultDay> {
    @Consistency(QUORUM)
    @Query("""
            SELECT * FROM booking_events_by_result_day
            WHERE result = ?0 AND event_day = ?1
              AND (occurred_at, event_id) >= (?2, '')
              AND (occurred_at, event_id) < (?3, ?4)
            LIMIT ?5
            """)
    List<BookingEventByResultDay> findPage(String result, LocalDate day, Instant from,
                                           Instant before, String beforeEventId, int limit);
}
