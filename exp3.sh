#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

node=$(docker compose ps -q scylla-1)
if [[ -z "$node" ]]; then
  printf 'Сначала запусти кластер ScyllaDB.\n' >&2
  exit 1
fi

if ! docker compose exec -T scylla-1 nodetool status lab_3 |
  awk '$1 == "UN" { up++ } END { exit !(up == 3) }'; then
  printf 'Для нагрузочного теста нужны три узла в статусе UN.\n' >&2
  exit 1
fi

image=$(docker inspect --format '{{.Image}}' "$node")
network=$(docker inspect --format '{{range $name, $value := .NetworkSettings.Networks}}{{println $name}}{{end}}' "$node")

docker run --rm -i --pull never --network "$network" --entrypoint bash "$image" -s <<'BASH'
set -euo pipefail

warmup_seconds=5
measure_seconds=15
run_id="$(date +%s%N)_$RANDOM"
read_result="EXP3_READ_$run_id"
write_result="EXP3_WRITE_$run_id"
timestamp="$(date +%s)000"

for ((bucket = 0; bucket < 16; bucket++)); do
  days[bucket]=$(date -u -d "$bucket days ago" +%F)
done

{
  printf 'CONSISTENCY QUORUM;\n'
  for day in "${days[@]}"; do
    for ((row = 1; row <= 16; row++)); do
      printf "INSERT INTO booking_events_by_result_day (result, event_day, occurred_at, event_id, request_id, comment) VALUES ('%s', '%s', %s, '%s', 'exp3-seed', 'exp3');\n" \
        "$read_result" "$day" "$timestamp" "$row"
    done
  done
} | cqlsh --no-color -k lab_3 scylla-1 >/dev/null

read_response() {
  local piece
  response=
  while IFS= read -r -t 15 -d '>' piece <&4; do
    if [[ "$piece" == *'cqlsh:lab_3' ]]; then
      response+=${piece%'cqlsh:lab_3'}
      return
    fi
    response+="$piece>"
  done
  printf 'Не получен ответ cqlsh: %s%s\n' "$response" "$piece" >&2
  return 1
}

worker() {
  local directory=$1 threads=$2 worker_id=$3 index=0
  local session_pid response start_time deadline operation level previous_level=
  local day event_id query sent received success
  coproc CQLSH { cqlsh --tty --no-color --request-timeout=5 -k lab_3 scylla-1 2>&1; }
  session_pid=$CQLSH_PID
  exec 3>&"${CQLSH[1]}" 4<&"${CQLSH[0]}"
  read_response
  touch "$directory/$worker_id.ready"
  until [[ -s "$directory/start" ]]; do
    sleep 0.02
  done
  read -r start_time deadline < "$directory/start"

  while (("${EPOCHREALTIME/./}" < deadline)); do
    day=${days[(index + worker_id) % 16]}
    if (((index + worker_id) % 5 == 0)); then
      operation=write
      level=ONE
      event_id="${run_id}_${threads}_${worker_id}_$index"
      printf -v query "BEGIN BATCH INSERT INTO booking_history_by_request_day (request_id, event_day, occurred_at, action, comment) VALUES ('%s', '%s', %s, '%s', 'exp3'); INSERT INTO booking_events_by_result_day (result, event_day, occurred_at, event_id, request_id, comment) VALUES ('%s', '%s', %s, '%s', '%s', 'exp3'); APPLY BATCH;" \
        "$event_id" "$day" "$timestamp" "$write_result" \
        "$write_result" "$day" "$timestamp" "$event_id" "$event_id"
    else
      operation=read
      level=QUORUM
      query="SELECT event_id, request_id, occurred_at, comment FROM booking_events_by_result_day WHERE result = '$read_result' AND event_day = '$day' LIMIT 16;"
    fi

    if [[ "$level" != "$previous_level" ]]; then
      printf 'CONSISTENCY %s;\n' "$level" >&3
      read_response
      if [[ "$response" != *"Consistency level set to $level"* ]]; then
        printf '%s\n' "$response" >&2
        return 1
      fi
      previous_level=$level
    fi

    sent=${EPOCHREALTIME/./}
    printf '%s\n' "$query" >&3
    read_response
    received=${EPOCHREALTIME/./}
    index=$((index + 1))
    if ((sent < start_time || received > deadline)); then
      continue
    fi
    success=0
    if [[ "$operation" == write && "$response" =~ ^[[:space:]]*$ ]] ||
      [[ "$operation" == read && "$response" == *'(16 rows)'* ]]; then
      success=1
    fi
    printf '%s %d %d\n' "$operation" "$success" "$((received - sent))"
  done
  printf 'EXIT;\n' >&3
  wait "$session_pid"
}

run_load() {
  local threads=$1 directory worker_id attempt ready start_time deadline pid
  local -a pids=()
  directory=$(mktemp -d)
  for ((worker_id = 0; worker_id < threads; worker_id++)); do
    worker "$directory" "$threads" "$worker_id" > "$directory/$worker_id.samples" &
    pids+=("$!")
  done

  for ((attempt = 0; attempt < 300; attempt++)); do
    ready=$(find "$directory" -name '*.ready' | wc -l)
    if ((ready == threads)); then
      break
    fi
    sleep 0.1
  done
  if ((ready != threads)); then
    printf 'Подключились только %d/%d потоков cqlsh.\n' "$ready" "$threads" >&2
    return 1
  fi

  start_time=$(("${EPOCHREALTIME/./}" + warmup_seconds * 1000000))
  deadline=$((start_time + measure_seconds * 1000000))
  printf '%s %s\n' "$start_time" "$deadline" > "$directory/start.tmp"
  mv "$directory/start.tmp" "$directory/start"
  for pid in "${pids[@]}"; do
    wait "$pid"
  done

  sort -k3,3n "$directory"/*.samples |
    awk -v threads="$threads" -v seconds="$measure_seconds" '
      function record(kind, success, elapsed) {
        if (success) {
          latency[kind, ++ok[kind]] = elapsed
          total[kind] += elapsed
        } else {
          errors[kind]++
        }
      }
      function report(kind, label, n, average, p95) {
        n = ok[kind] + 0
        average = n ? sprintf("%.1f мкс", total[kind] / n) : "—"
        p95 = n ? sprintf("%d мкс", latency[kind, int((95*n + 99)/100)]) : "—"
        printf "%d %s · %s — успешно %d/%d, throughput %.1f оп/с, средняя задержка %s, p95 %s, ошибок %d\n",
          threads, (threads == 1 ? "поток" : "потоков"), label,
          n, n + errors[kind], n / seconds, average, p95, errors[kind]
      }
      { record($1, $2, $3); record("all", $2, $3) }
      END { report("read", "чтение"); report("write", "запись"); report("all", "всего") }
    '
}

run_load 1
run_load 16
BASH
