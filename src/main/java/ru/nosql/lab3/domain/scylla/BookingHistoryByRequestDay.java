package ru.nosql.lab3.domain.scylla;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.data.cassandra.core.mapping.PrimaryKeyColumn;
import org.springframework.data.cassandra.core.mapping.Table;
import ru.nosql.lab3.domain.RequestAction;

import java.time.Instant;
import java.time.LocalDate;

import static org.springframework.data.cassandra.core.cql.PrimaryKeyType.CLUSTERED;
import static org.springframework.data.cassandra.core.cql.PrimaryKeyType.PARTITIONED;

@Table("booking_history_by_request_day")
@Getter
@AllArgsConstructor
public class BookingHistoryByRequestDay {
    @PrimaryKeyColumn(name = "request_id", ordinal = 0, type = PARTITIONED)
    private final String requestId;

    @PrimaryKeyColumn(name = "event_day", ordinal = 1, type = PARTITIONED)
    private final LocalDate eventDay;

    @PrimaryKeyColumn(name = "occurred_at", ordinal = 2, type = CLUSTERED)
    private final Instant occurredAt;

    private final RequestAction action;
    private final String comment;
}
