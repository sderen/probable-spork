#!/usr/bin/env bash
# Creates realistic traffic and problems, so that dashboards move and every alert can be seen firing.
# Each scenario waits until its alerts fire and then repairs what it broke. Needs curl, jq and docker compose.
set -euo pipefail
cd "$(dirname "$0")/.."
API=${API:-http://localhost:8080}
PROMETHEUS=${PROMETHEUS:-http://localhost:9090}
COMPOSE=${COMPOSE:-docker compose}

usage() {
  cat <<'TEXT'
Usage: scripts/scenario.sh NAME

  traffic [SECONDS]   normal customers, 120 seconds by default     no alert
  sellout             60 customers want 10 seats                   DemandExceedsSeats
  login-attack        someone guesses passwords                    SuspiciousLogins
  hot-event           a transaction keeps one event locked         SlowRequests, ConnectionPoolExhausted, HighErrorRate
  stuck-expiry        the expiry job cannot reach an old hold      HoldsNotExpiring
  wrong-counter       someone edits the seat counter by hand       SeatCounterMismatch
  database-down       the database stops                           HighErrorRate
  service-down        the service stops                            ServiceNotReporting
  all                 every scenario above, about 10 minutes
TEXT
}

say() { printf '%s  %s\n' "$(date +%T)" "$*"; }
sql() { $COMPOSE exec -T db psql -U ticketing -qtA -v ON_ERROR_STOP=1 -c "$1"; }

login() {
  local answer
  answer=$(curl -sS "$API/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1@ticketing.local\",\"password\":\"Password123!\"}")
  jq -er .accessToken <<<"$answer" || { say "Login failed: $answer" >&2; return 1; }
}
login_all() {
  ORGANIZER=$(login organizer)
  CUSTOMER=$(login customer)
}

post() { # post PATH TOKEN [BODY] [IDEMPOTENCY_KEY]
  curl -sS -m 40 -X POST "$API$1" -H "Authorization: Bearer $2" -H 'Content-Type: application/json' \
    -H "Idempotency-Key: ${4:-scenario-$RANDOM$RANDOM$RANDOM}" ${3:+-d "$3"}
}
new_event() { # new_event TITLE CAPACITY -> id
  local id
  id=$(post /api/events "$ORGANIZER" "{\"title\":\"$1\",\"venue\":\"Istanbul\",\"startsAt\":\"2030-06-01T18:00:00Z\",\"endsAt\":\"2030-06-01T21:00:00Z\",\"capacity\":$2}" | jq -er .id)
  post "/api/events/$id/publish" "$ORGANIZER" >/dev/null
  echo "$id"
}
reserve() { # reserve EVENT SEATS [IDEMPOTENCY_KEY]
  post "/api/events/$1/reservations" "$CUSTOMER" "{\"seats\":$2}" ${3:+"$3"}
}

wait_for() { # wait_for ALERT... : until each one has fired
  local alert tries
  for alert in "$@"; do
    say "Waiting for the alert $alert"
    for ((tries = 0; tries < 90; tries++)); do
      if curl -sS "$PROMETHEUS/api/v1/alerts" |
        jq -e --arg a "$alert" '.data.alerts[] | select(.labels.alertname == $a and .state == "firing")' >/dev/null; then
        say "FIRING: $alert"
        continue 2
      fi
      sleep 2
    done
    say "NOT FIRING after 3 minutes: $alert"
    return 1
  done
}

# Whatever a scenario breaks, it adds the repair here first. Repairs also run after Ctrl+C.
REPAIRS=()
repair() {
  local command
  for command in ${REPAIRS[@]+"${REPAIRS[@]}"}; do eval "$command" || true; done
  REPAIRS=()
}
trap repair EXIT
trap 'exit 130' INT TERM

background() { # background COMMAND... : runs until repair
  (
    trap 'kill $(jobs -p) 2>/dev/null; exit' TERM   # also stop what the command itself started
    "$@"
  ) >/dev/null 2>&1 &
  REPAIRS+=("kill $! 2>/dev/null")
}
lock_event() { # lock_event EVENT : holds its row lock until repair
  background sql "begin; select id from events where id = '$1' for update; select pg_sleep(300); commit"
  REPAIRS+=("sql \"select pg_terminate_backend(pid) from pg_stat_activity where query like '%pg_sleep(300)%' and pid <> pg_backend_pid()\" >/dev/null")
  sleep 2
}

traffic() {
  local end=$((SECONDS + ${1:-120})) events=() event id key
  say "Normal customers for ${1:-120} seconds"
  for name in "Jazz Night" "Indie Rock" "Stand-up Comedy"; do events+=("$(new_event "$name" $((RANDOM % 300 + 400)))"); done
  while ((SECONDS < end)); do
    event=${events[RANDOM % 3]}
    key=traffic-$RANDOM$RANDOM$RANDOM
    id=$(reserve "$event" 2 "$key" | jq -r .id)
    if ((RANDOM % 10 == 0)); then reserve "$event" 2 "$key" >/dev/null; fi   # a retry after a lost answer
    if [[ $id != null ]]; then
      case $((RANDOM % 10)) in
        [0-6]) post "/api/reservations/$id/confirm" "$CUSTOMER" >/dev/null ;;
        7) post "/api/reservations/$id/cancel" "$CUSTOMER" >/dev/null ;;
      esac   # the rest forget to confirm
    fi
    curl -sS "$API/api/events/public?q=jazz" >/dev/null
    sleep 0.3
  done
}

sellout() {
  local event
  event=$(new_event "Sold Out Show" 10)
  say "60 customers want 10 seats"
  for _ in $(seq 60); do reserve "$event" 1 >/dev/null & done
  wait
  wait_for DemandExceedsSeats
}

login_attack() {
  say "60 wrong passwords. After 10, the rate limit answers 429"
  for i in $(seq 60); do
    curl -sS -o /dev/null "$API/api/auth/login" -H 'Content-Type: application/json' \
      -d "{\"email\":\"admin@ticketing.local\",\"password\":\"guess-$i\"}"
    sleep 0.4
  done
  wait_for SuspiciousLogins
}

buyers() { # buyers EVENT : 25 customers who keep trying
  for _ in $(seq 25); do while true; do reserve "$1" 1; sleep 0.5; done & done
  wait
}
hot_event() {
  local event
  event=$(new_event "Hot Event" 1000)
  say "One transaction locks the event and does not finish, while 25 customers try to book"
  lock_event "$event"
  background buyers "$event"
  wait_for SlowRequests ConnectionPoolExhausted HighErrorRate
}

stuck_expiry() {
  local event id
  event=$(new_event "Forgotten Hold" 10)
  id=$(reserve "$event" 2 | jq -er .id)
  say "A hold ended an hour ago, but its event is locked, so the expiry job cannot free the seats"
  lock_event "$event"
  sql "update reservations set expires_at = now() - interval '1 hour' where id = '$id'"
  wait_for HoldsNotExpiring
}

wrong_counter() {
  local event
  event=$(new_event "Edited By Hand" 10)
  say "Someone changes the seat counter in the database"
  REPAIRS+=("sql \"update events set reserved_seats = 0 where id = '$event'\"")
  sql "update events set reserved_seats = 3 where id = '$event'"
  wait_for SeatCounterMismatch
}

browse() { while true; do curl -sS -m 10 "$API/api/events/public"; sleep 0.5; done; }
database_down() {
  say "The database stops while customers browse"
  REPAIRS+=("say 'Starting the database again'" "$COMPOSE start db")
  background browse
  $COMPOSE stop db
  wait_for HighErrorRate
}

service_down() {
  say "The service stops"
  REPAIRS+=("say 'Starting the service again'" "$COMPOSE start app")
  $COMPOSE stop app
  wait_for ServiceNotReporting
}

run() { say "== $1"; "$@"; repair; }

case ${1:-} in
  traffic) login_all; traffic "${2:-120}" ;;
  sellout) login_all; run sellout ;;
  hot-event) login_all; run hot_event ;;
  stuck-expiry) login_all; run stuck_expiry ;;
  wrong-counter) login_all; run wrong_counter ;;
  login-attack) run login_attack ;;
  database-down) run database_down ;;
  service-down) run service_down ;;
  all)
    login_all
    traffic 60
    for scenario in sellout hot_event stuck_expiry wrong_counter login_attack database_down service_down; do
      run "$scenario"
    done
    ;;
  *) usage; exit 1 ;;
esac
say "Done. Alerts clear by themselves within a few minutes."
