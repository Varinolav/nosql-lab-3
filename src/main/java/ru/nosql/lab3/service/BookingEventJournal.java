package ru.nosql.lab3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ru.nosql.lab3.domain.BookingEvent;
import ru.nosql.lab3.domain.BookingRequest;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.repository.scylla.ScyllaBookingEvents;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class BookingEventJournal {
    private final ScyllaBookingEvents events;

    public void recordAfterCommit(String requestId, RequestHistoryEntry entry) {
        var event = new BookingEvent(requestId, entry);
        TransactionSynchronizationManager.registerSynchronization(new WriteAfterCommit(event, events));
    }

    public List<RequestHistoryEntry> history(BookingRequest request) {
        Instant createdAt = request.getCreatedAt();
        Instant updatedAt = request.getUpdatedAt();
        if (updatedAt == null || updatedAt.isBefore(createdAt)) {
            updatedAt = createdAt;
        }
        var firstMonth = YearMonth.from(createdAt.atOffset(ZoneOffset.UTC));
        var lastMonth = YearMonth.from(updatedAt.atOffset(ZoneOffset.UTC));

        Map<Instant, RequestHistoryEntry> history = new TreeMap<>();
        for (var month = firstMonth; !month.isAfter(lastMonth); month = month.plusMonths(1)) {
            for (var entry : events.findByMonth(request.getId(), month.toString())) {
                history.put(entry.occurredAt(), entry);
            }
        }

        // A response assembled inside the transaction can include its own uncommitted changes.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                if (synchronization instanceof WriteAfterCommit write) {
                    var event = write.event();
                    if (request.getId().equals(event.getRequestId())) {
                        var entry = event.getEntry();
                        history.put(entry.occurredAt(), entry);
                    }
                }
            }
        }
        return List.copyOf(history.values());
    }

    private record WriteAfterCommit(BookingEvent event, ScyllaBookingEvents events)
            implements TransactionSynchronization {
        @Override
        public void afterCommit() {
            try {
                events.save(event);
            } catch (RuntimeException exception) {
                log.error("Failed to write {} event for committed booking request {}",
                        event.getEntry().action(), event.getRequestId(), exception);
            }
        }
    }
}
