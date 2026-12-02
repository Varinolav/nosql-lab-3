CREATE TABLE IF NOT EXISTS booking_events_by_result_day (
    result text,
    event_day date,
    occurred_at timestamp,
    event_id text,
    request_id text,
    comment text,
    PRIMARY KEY ((result, event_day), occurred_at, event_id)
) WITH CLUSTERING ORDER BY (occurred_at DESC, event_id DESC);
