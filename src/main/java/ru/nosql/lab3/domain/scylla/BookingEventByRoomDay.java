package ru.nosql.lab3.domain.scylla;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.data.cassandra.core.mapping.Column;
import org.springframework.data.cassandra.core.mapping.PrimaryKeyColumn;
import org.springframework.data.cassandra.core.mapping.Table;
import ru.nosql.lab3.domain.RequestAction;

import java.time.Instant;
import java.time.LocalDate;

import static org.springframework.data.cassandra.core.cql.Ordering.DESCENDING;
import static org.springframework.data.cassandra.core.cql.PrimaryKeyType.CLUSTERED;
import static org.springframework.data.cassandra.core.cql.PrimaryKeyType.PARTITIONED;

@Table("booking_events_by_room_day")
@Getter
@AllArgsConstructor
public class BookingEventByRoomDay {
    @PrimaryKeyColumn(name = "room_id", ordinal = 0, type = PARTITIONED)
    private final String roomId;

    @PrimaryKeyColumn(name = "event_day", ordinal = 1, type = PARTITIONED)
    private final LocalDate eventDay;

    @PrimaryKeyColumn(name = "occurred_at", ordinal = 2, type = CLUSTERED, ordering = DESCENDING)
    private final Instant occurredAt;

    @PrimaryKeyColumn(name = "event_id", ordinal = 3, type = CLUSTERED, ordering = DESCENDING)
    private final String eventId;

    @Column("request_id")
    private final String requestId;

    private final RequestAction action;
    private final String comment;
}
