(
  set -e
  set -o pipefail

  write_cql=$(cat <<'CQL'
BEGIN BATCH
    INSERT INTO booking_history_by_request_day
        (request_id, event_day, occurred_at, action, comment)
    VALUES ('manual-cl', currentDate(), toTimestamp(currentDate()),
            'MANUAL_CL', 'test');

    INSERT INTO booking_events_by_result_day
        (result, event_day, occurred_at, event_id, request_id, comment)
    VALUES ('MANUAL_CL', currentDate(), toTimestamp(currentDate()),
            'manual-event', 'manual-cl', 'test');
APPLY BATCH;
CQL
  )

  read_cql="SELECT event_id, request_id FROM booking_events_by_result_day
WHERE result = 'MANUAL_CL' AND event_day = currentDate() LIMIT 1;"

  run_series() {
    label=$1
    level=$2
    statement=$3

    {
      printf '%s\n' 'USE lab_3;' "CONSISTENCY $level;"
      for i in $(seq 1 5); do
        printf '%s\n' "$statement"
      done
      printf '%s\n' 'TRACING ON;'
      for i in $(seq 1 20); do
        printf '%s\n' "$statement"
      done
    } | docker compose exec -T scylla-1 cqlsh --no-color |
      awk -F '|' -v label="$label" '
        /Request complete/ && $4 ~ /^[[:space:]]*[0-9]+[[:space:]]*$/ {
          sum += $4
          count++
        }
        END {
          printf "%s — замеров %d/20", label, count
          if (count) printf ", средняя задержка %.1f мкс", sum / count
          print ""
          if (count != 20) exit 1
        }'
  }

  run_series 'A · запись ONE'       ONE    "$write_cql"
  run_series 'A · чтение QUORUM'   QUORUM "$read_cql"
  run_series 'B · запись QUORUM'   QUORUM "$write_cql"
  run_series 'B · чтение QUORUM'   QUORUM "$read_cql"
)
