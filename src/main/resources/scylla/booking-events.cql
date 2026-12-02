CREATE TABLE IF NOT EXISTS booking_history_by_request_day (
    request_id text,
    event_day date,
    occurred_at timestamp,
    action text,
    comment text,
    PRIMARY KEY ((request_id, event_day), occurred_at)
) WITH CLUSTERING ORDER BY (occurred_at ASC);
