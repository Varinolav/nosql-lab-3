#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

keyspace=lab_3
probe_table="exp2_tombstones_$$_$RANDOM"
read -r run_day run_timestamp < <(date -u '+%F %s')
run_timestamp="${run_timestamp}000"
restore_replica=0

if ! command -v jq >/dev/null; then
  printf 'Для проверки SSTable нужен jq.\n' >&2
  exit 1
fi

cql() {
  docker compose exec -T scylla-1 cqlsh --no-color "$@"
}

quiet() {
  local output
  if ! output=$("$@" 2>&1); then
    printf '%s\n' "$output" >&2
    return 1
  fi
}

wait_for_ring() {
  local expected_up=$1 expected_down=$2 status attempt
  for ((attempt = 0; attempt < 45; attempt++)); do
    if status=$(docker compose exec -T scylla-1 nodetool status "$keyspace" 2>&1) &&
      awk -v expected_up="$expected_up" -v expected_down="$expected_down" '
        $1 == "UN" { up++ }
        $1 == "DN" { down++ }
        END { exit !(up + 0 == expected_up && down + 0 == expected_down) }
      ' <<<"$status"; then
      return
    fi
    sleep 2
  done
  printf 'Кластер не достиг состояния %s UN / %s DN.\n' "$expected_up" "$expected_down" >&2
  printf '%s\n' "$status" >&2
  return 1
}

restore_on_exit() {
  if ((restore_replica)); then
    quiet docker compose start scylla-3
  fi
}

trap restore_on_exit EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

measure() {
  docker compose exec -T scylla-1 bash -s -- "$1" "$keyspace" "$probe_table" "$run_day" "$run_timestamp" <<'BASH'
set -euo pipefail

phase=$1
keyspace=$2
run_id=$3
day=$4
timestamp=$5
phase_label=До
[[ "$phase" != after ]] || phase_label=После
result="EXP2_$run_id"
seed_id="${run_id}_seed"

coproc CQLSH { cqlsh --tty --no-color --request-timeout=5 -k "$keyspace" 2>&1; }
cql_pid=$CQLSH_PID
exec 3>&"${CQLSH[1]}" 4<&"${CQLSH[0]}"

# The next prompt confirms that cqlsh finished processing the statement.
read_response() {
  local piece
  response=
  while IFS= read -r -t 15 -d '>' piece <&4; do
    if [[ "$piece" == *"cqlsh:$keyspace" ]]; then
      response+=${piece%"cqlsh:$keyspace"}
      return
    fi
    response+="$piece>"
  done
  printf 'Не получен ответ cqlsh: %s%s\n' "$response" "$piece" >&2
  return 1
}

set_consistency() {
  printf 'CONSISTENCY %s;\n' "$1" >&3
  read_response
  if [[ "$response" != *"Consistency level set to $1"* ]]; then
    printf '%s\n' "$response" >&2
    return 1
  fi
}

batch() {
  local event_id=$1 event_result=$2
  printf "BEGIN BATCH INSERT INTO booking_history_by_request_day (request_id, event_day, occurred_at, action, comment) VALUES ('%s', '%s', %s, '%s', 'exp2'); INSERT INTO booking_events_by_result_day (result, event_day, occurred_at, event_id, request_id, comment) VALUES ('%s', '%s', %s, '%s', '%s', 'exp2'); APPLY BATCH;" \
    "$event_id" "$day" "$timestamp" "$event_result" \
    "$event_result" "$day" "$timestamp" "$event_id" "$event_id"
}

report() {
  local operation=$1 level=$2 index query start finish average
  local warmup=5
  local succeeded=0 total=0 unavailable=0 other_errors=0
  set_consistency "$level"
  for ((index = 1; index <= warmup + 20; index++)); do
    if [[ "$operation" == запись ]]; then
      query=$(batch "${run_id}_${phase}_${level}_$index" "$result")
    else
      query="SELECT event_id FROM booking_events_by_result_day WHERE result = '${result}_READ' AND event_day = '$day' LIMIT 1;"
    fi
    start=${EPOCHREALTIME/./}
    printf '%s\n' "$query" >&3
    read_response
    finish=${EPOCHREALTIME/./}
    if ((index <= warmup)); then
      continue
    fi
    if [[ "$response" == *Unavailable* ]]; then
      unavailable=$((unavailable + 1))
    elif [[ "$operation" == запись && "$response" =~ ^[[:space:]]*$ ]] ||
      [[ "$operation" == чтение && "$response" == *"$seed_id"* && "$response" == *"(1 rows)"* ]]; then
      succeeded=$((succeeded + 1))
      total=$((total + finish - start))
    else
      other_errors=$((other_errors + 1))
      printf '%s\n' "$response" >&2
    fi
  done

  average=—
  if ((succeeded)); then
    average=$(awk -v total="$total" -v n="$succeeded" 'BEGIN { printf "%.1f мкс", total / n }')
  fi
  printf '%s · %s %s — успешно %d/20, средняя задержка %s' "$phase_label" "$operation" "$level" "$succeeded" "$average"
  if ((unavailable)); then
    printf ', ошибки: Unavailable: %d' "$unavailable"
  fi
  if ((other_errors)); then
    printf ', прочие ошибки: %d' "$other_errors"
  fi
  printf '\n'
}

read_response
printf 'TRACING OFF;\n' >&3
read_response
if [[ "$phase" == before ]]; then
  set_consistency ALL
  batch "$seed_id" "${result}_READ" >&3
  printf '\n' >&3
  read_response
  if [[ ! "$response" =~ ^[[:space:]]*$ ]]; then
    printf 'Не удалось записать тестовое событие: %s\n' "$response" >&2
    exit 1
  fi
fi
report запись ONE
report чтение QUORUM
report запись QUORUM
report запись ALL
report чтение ALL
printf 'EXIT;\n' >&3
wait "$cql_pid"
BASH
}

inspect_sstables() {
  docker compose exec -T scylla-1 sh -c '
    scylla sstable dump-data --sstable-schema /var/lib/scylla/data/lab_3/"$1"-*/*-Data.db
  ' sh "$probe_table" |
    jq -er --arg phase "$1" '
      [.sstables[][] | [.key.value, has("tombstone")]] | unique |
      if $phase == "before" and . == [["control",false],["victim",false],["victim",true]] then "да"
      elif $phase == "after" and . == [["control",false]] then "нет"
      else error("Неожиданное содержимое SSTable (" + $phase + "): " + tostring)
      end
    '
}

quiet docker compose start scylla-3
wait_for_ring 3 0
before=$(measure before)

restore_replica=1
quiet docker compose stop scylla-3
wait_for_ring 2 1
after=$(measure after)

quiet docker compose start scylla-3
wait_for_ring 3 0
restore_replica=0

quiet cql <<CQL
CREATE TABLE $keyspace.$probe_table (id text PRIMARY KEY, payload text)
    WITH tombstone_gc = {'mode': 'disabled'};
CONSISTENCY ALL;
INSERT INTO $keyspace.$probe_table (id, payload) VALUES ('victim', 'delete me');
INSERT INTO $keyspace.$probe_table (id, payload) VALUES ('control', 'keep me');
CQL
quiet docker compose exec -T scylla-1 nodetool flush "$keyspace" "$probe_table"

quiet cql <<CQL
CONSISTENCY ALL;
DELETE FROM $keyspace.$probe_table WHERE id = 'victim';
CQL
visible=$(cql -e "CONSISTENCY ALL; SELECT id FROM $keyspace.$probe_table;" |
  awk '$1 == "victim" || $1 == "control" {print $1}')
if [[ "$visible" != control ]]; then
  printf 'Неожиданный результат SELECT после DELETE: %s\n' "$visible" >&2
  exit 1
fi

quiet docker compose exec -T scylla-1 nodetool flush "$keyspace" "$probe_table"
tombstone_before=$(inspect_sstables before)

quiet cql -e "ALTER TABLE $keyspace.$probe_table WITH tombstone_gc = {'mode': 'immediate'};"
# Both versions of the test row were flushed before compacting this probe table.
quiet docker compose exec -T scylla-1 nodetool compact --consider-only-existing-data true "$keyspace" "$probe_table"
tombstone_after=$(inspect_sstables after)

printf '%s\n' "$before" "$after"
printf 'SELECT после DELETE — %s\n' "$visible"
printf 'Tombstone до compaction — %s\n' "$tombstone_before"
printf 'Tombstone после compaction — %s\n' "$tombstone_after"
