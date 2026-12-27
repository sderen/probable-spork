#!/usr/bin/env bash
# Walks through the whole flow against a running `docker compose up`. Needs curl and jq.
set -euo pipefail
API=${API:-http://localhost:8080}

call() { # call METHOD PATH TOKEN [BODY] [extra curl arguments...]
  local method=$1 path=$2 token=$3 body=${4:-}
  shift $(( $# < 4 ? $# : 4 ))
  curl -sS -X "$method" "$API$path" -H "Authorization: Bearer $token" \
    -H 'Content-Type: application/json' ${body:+-d "$body"} "$@"
}
login() {
  curl -sS "$API/api/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1@ticketing.local\",\"password\":\"Password123!\"}" | jq -r .accessToken
}
step() { printf '\n== %s\n' "$1"; }

ORGANIZER=$(login organizer)
CUSTOMER=$(login customer)

step "Organizer creates a draft with 10 seats and publishes it"
EVENT=$(call POST /api/events "$ORGANIZER" '{"title":"Jazz Night","venue":"Istanbul","startsAt":"2030-06-01T18:00:00Z","endsAt":"2030-06-01T21:00:00Z","capacity":10}' | jq -r .id)
call POST "/api/events/$EVENT/publish" "$ORGANIZER" | jq -c '{title, capacity, availableSeats, published}'

step "Customer reserves 2 seats, then sends the same request again"
KEY=demo-$RANDOM-$RANDOM
FIRST=$(call POST "/api/events/$EVENT/reservations" "$CUSTOMER" '{"seats":2}' -H "Idempotency-Key: $KEY")
call POST "/api/events/$EVENT/reservations" "$CUSTOMER" '{"seats":2}' -H "Idempotency-Key: $KEY" -D - | grep -i replayed
echo "$FIRST" | jq -c '{id, status, seats, expiresAt}'

step "Customer confirms"
call POST "/api/reservations/$(echo "$FIRST" | jq -r .id)/confirm" "$CUSTOMER" | jq -c '{status, seats}'

step "30 parallel requests fight for the last 8 seats"
for i in $(seq 30); do
  call POST "/api/events/$EVENT/reservations" "$CUSTOMER" '{"seats":1}' \
    -H "Idempotency-Key: $KEY-$i" -o /dev/null -w '%{http_code}\n' &
done | sort | uniq -c
call GET "/api/events/$EVENT" "$CUSTOMER" | jq -c '{capacity, availableSeats}'

step "Customer tries to create an event"
call POST /api/events "$CUSTOMER" '{"title":"x","venue":"x","startsAt":"2030-06-01T18:00:00Z","endsAt":"2030-06-01T21:00:00Z","capacity":1}' | jq -c .
