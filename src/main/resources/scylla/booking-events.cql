CREATE TABLE IF NOT EXISTS booking_history_by_request (
    request_id text,
    event_month text,
    occurred_at timestamp,
    action text,
    comment text,
    PRIMARY KEY ((request_id, event_month), occurred_at)
) WITH CLUSTERING ORDER BY (occurred_at ASC);
