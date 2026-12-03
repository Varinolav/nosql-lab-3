package ru.nosql.lab3.repository.scylla;

import org.springframework.data.cassandra.core.mapping.MapId;
import org.springframework.data.cassandra.repository.CassandraRepository;
import org.springframework.data.cassandra.repository.Consistency;
import org.springframework.data.cassandra.repository.Query;
import ru.nosql.lab3.domain.scylla.BookingEventByRoomDay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.datastax.oss.driver.api.core.DefaultConsistencyLevel.QUORUM;

public interface BookingEventByRoomDayRepository extends CassandraRepository<BookingEventByRoomDay, MapId> {
    @Consistency(QUORUM)
    @Query("""
            SELECT * FROM booking_events_by_room_day
            WHERE room_id = ?0 AND event_day = ?1
              AND (occurred_at, event_id) >= (?2, '')
              AND (occurred_at, event_id) < (?3, ?4)
            LIMIT ?5
            """)
    List<BookingEventByRoomDay> findDescendingPage(String roomId, LocalDate day, Instant from,
                                                   Instant to, String eventId, int limit);

    @Consistency(QUORUM)
    @Query("""
            SELECT * FROM booking_events_by_room_day
            WHERE room_id = ?0 AND event_day = ?1
              AND (occurred_at, event_id) > (?2, ?4)
              AND (occurred_at, event_id) < (?3, '')
            ORDER BY occurred_at ASC, event_id ASC
            LIMIT ?5
            """)
    List<BookingEventByRoomDay> findAscendingPage(String roomId, LocalDate day, Instant from,
                                                  Instant to, String eventId, int limit);
}
