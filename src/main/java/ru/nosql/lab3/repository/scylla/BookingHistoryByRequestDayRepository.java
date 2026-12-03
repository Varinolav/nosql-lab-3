package ru.nosql.lab3.repository.scylla;

import org.springframework.data.cassandra.repository.Consistency;
import org.springframework.data.cassandra.repository.MapIdCassandraRepository;
import ru.nosql.lab3.domain.scylla.BookingHistoryByRequestDay;

import java.time.LocalDate;
import java.util.List;

import static com.datastax.oss.driver.api.core.DefaultConsistencyLevel.QUORUM;

public interface BookingHistoryByRequestDayRepository extends MapIdCassandraRepository<BookingHistoryByRequestDay> {
    @Consistency(QUORUM)
    List<BookingHistoryByRequestDay> findByRequestIdAndEventDay(String requestId, LocalDate eventDay);
}
