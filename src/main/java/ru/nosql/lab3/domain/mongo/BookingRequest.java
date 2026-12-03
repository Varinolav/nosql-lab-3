package ru.nosql.lab3.domain.mongo;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ru.nosql.lab3.domain.RequestAction;
import ru.nosql.lab3.domain.RequestHistoryEntry;
import ru.nosql.lab3.domain.RequestStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
@Document("booking_requests")
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class BookingRequest {

    @Id
    private String id;

    private Integer userId;

    private String roomId;

    private String ruleId;

    private LocalDateTime startsAt;

    private LocalDateTime endsAt;

    private String purpose;

    private int attendeesCount;

    private RequestStatus status;

    private Instant createdAt;

    private Instant reviewedAt;

    private String reviewerComment;

    private Instant updatedAt;

    private List<String> tags = new ArrayList<>();

    public RequestHistoryEntry recordCreated() {
        return recordAction(RequestAction.CREATED, createdAt, null);
    }

    public RequestHistoryEntry approve(Instant reviewedAt) {
        status = RequestStatus.APPROVED;
        this.reviewedAt = reviewedAt;
        reviewerComment = null;
        return recordAction(RequestAction.APPROVED, reviewedAt, null);
    }

    public RequestHistoryEntry reject(Instant reviewedAt, String reviewerComment) {
        status = RequestStatus.REJECTED;
        this.reviewedAt = reviewedAt;
        this.reviewerComment = reviewerComment;
        return recordAction(RequestAction.REJECTED, reviewedAt, reviewerComment);
    }

    public RequestHistoryEntry recordRuleRevision(Instant revisedAt, String comment) {
        return recordAction(RequestAction.RULE_REVISED, revisedAt, comment);
    }

    public RequestHistoryEntry assignRule(String ruleId, String name, Instant now) {
        this.ruleId = ruleId;
        return recordAction(RequestAction.RULE_ASSIGNED, now, "Назначено правило: " + name);
    }

    private RequestHistoryEntry recordAction(RequestAction action, Instant occurredAt, String comment) {
        updatedAt = occurredAt;
        return new RequestHistoryEntry(action, occurredAt, comment);
    }
}
