#!/usr/bin/env python3
"""Shows the API at work, and creates real problems so that every alert can be seen firing.

Each scenario waits until its alerts fire and then repairs what it broke, also after Ctrl+C.
Works on Windows, macOS and Linux. Needs Python 3.9 or newer and Docker, no extra packages.
"""
import argparse
import json
import os
import random
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

# 127.0.0.1 and not localhost: Windows may try IPv6 first and lose seconds on every request.
API = os.environ.get("API", "http://127.0.0.1:8080")
PROMETHEUS = os.environ.get("PROMETHEUS", "http://127.0.0.1:9090")
PROJECT = Path(__file__).resolve().parent.parent
ALERT_TIMEOUT_SECONDS = 180

# Company laptops often have a proxy configured, which must not be used for local addresses.
http = urllib.request.build_opener(urllib.request.ProxyHandler({}))


class ScenarioError(Exception):
    """Something the user should read, without a stack trace."""


def say(text):
    print(time.strftime("%H:%M:%S"), "", text, flush=True)


# --- API ---------------------------------------------------------------------------------------

def call(method, path, token=None, body=None, key=None):
    """Returns (status, JSON answer, headers). Error answers are returned like any other."""
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if key:
        headers["Idempotency-Key"] = key
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(API + path, data=data, headers=headers, method=method)
    try:
        with http.open(request, timeout=40) as answer:
            return answer.status, json.loads(answer.read() or b"null"), answer.headers
    except urllib.error.HTTPError as error:
        with error:
            return error.code, json.loads(error.read() or b"null"), error.headers


def expect(status, result):
    if result[0] != status:
        raise ScenarioError(f"Expected status {status} but got {result[0]}: {result[1]}")
    return result[1]


def login(name):
    status, answer, _ = call("POST", "/api/auth/login",
                             body={"email": f"{name}@ticketing.local", "password": "Password123!"})
    if status == 429:
        raise ScenarioError("Too many logins from this address. Wait a minute and try again.")
    return expect(200, (status, answer))["accessToken"]


class Session:
    """The seeded organizer and customer."""

    def __init__(self):
        self.organizer = login("organizer")
        self.customer = login("customer")

    def new_event(self, title, capacity):
        event = expect(201, call("POST", "/api/events", self.organizer, {
            "title": title, "venue": "Istanbul", "capacity": capacity,
            "startsAt": "2030-06-01T18:00:00Z", "endsAt": "2030-06-01T21:00:00Z"}))
        expect(200, call("POST", f"/api/events/{event['id']}/publish", self.organizer))
        return event["id"]

    def reserve(self, event, seats, key=None):
        return call("POST", f"/api/events/{event}/reservations", self.customer, {"seats": seats},
                    key or str(uuid.uuid4()))

    def change(self, reservation, action):
        return call("POST", f"/api/reservations/{reservation}/{action}", self.customer)


# --- Breaking and repairing ----------------------------------------------------------------------

def compose(*arguments):
    result = subprocess.run(["docker", "compose", *arguments], cwd=PROJECT, capture_output=True, text=True)
    if result.returncode != 0:
        raise ScenarioError(f"docker compose {arguments[0]} failed: {result.stderr.strip()}")
    return result.stdout.strip()


def sql(statement):
    return compose("exec", "-T", "db", "psql", "-U", "ticketing", "-qtA", "-v", "ON_ERROR_STOP=1", "-c", statement)


class Repairs:
    """Whatever a scenario breaks, it adds the repair here first. Repairs run in reverse order."""

    def __init__(self):
        self.actions = []

    def add(self, action, *arguments):
        self.actions.append((action, arguments))

    def __enter__(self):
        return self

    def __exit__(self, *_):
        while self.actions:
            action, arguments = self.actions.pop()
            try:
                action(*arguments)
            except Exception as error:  # one failed repair must not stop the others
                say(f"Repair failed: {error}")


def keep_doing(repairs, workers, action):
    """Repeats the action in the background until the scenario is repaired."""
    stop = threading.Event()

    def work():
        while not stop.is_set():
            try:
                action()
            except (OSError, ValueError):
                pass  # failing requests are the point of these scenarios
            stop.wait(0.5)

    repairs.add(stop.set)
    for _ in range(workers):
        threading.Thread(target=work, daemon=True).start()


def lock_event(repairs, event):
    """Holds the event's row lock in an open transaction until the scenario is repaired."""
    marker = f"scenario-{uuid.uuid4()}"
    repairs.add(sql, f"select pg_terminate_backend(pid) from pg_stat_activity where application_name = '{marker}'")
    holder = threading.Thread(daemon=True, target=lambda: subprocess.run(
        ["docker", "compose", "exec", "-T", "db", "psql", "-U", "ticketing", "-c",
         f"begin; set local application_name = '{marker}'; "
         f"select id from events where id = '{event}' for update; select pg_sleep(600)"],
        cwd=PROJECT, capture_output=True))
    holder.start()
    for _ in range(50):
        if sql("select count(*) from pg_stat_activity "
               f"where application_name = '{marker}' and wait_event = 'PgSleep'") == "1":
            return
        time.sleep(0.2)
    raise ScenarioError("Could not lock the event.")


def wait_for(*alerts):
    for alert in alerts:
        say(f"Waiting for the alert {alert}")
        deadline = time.monotonic() + ALERT_TIMEOUT_SECONDS
        while alert not in firing_alerts():
            if time.monotonic() > deadline:
                raise ScenarioError(f"{alert} did not fire within {ALERT_TIMEOUT_SECONDS} seconds.")
            time.sleep(2)
        say(f"FIRING: {alert}")


def firing_alerts():
    with http.open(PROMETHEUS + "/api/v1/alerts", timeout=10) as answer:
        alerts = json.load(answer)["data"]["alerts"]
    return {alert["labels"]["alertname"] for alert in alerts if alert["state"] == "firing"}


# --- Scenarios -------------------------------------------------------------------------------------

def demo(session, _repairs):
    """the whole flow, step by step"""
    say("Organizer creates an event with 10 seats and publishes it")
    event = session.new_event("Jazz Night", 10)

    say("Customer reserves 2 seats, then sends the same request again")
    key = str(uuid.uuid4())
    first = expect(201, session.reserve(event, 2, key))
    status, second, headers = session.reserve(event, 2, key)
    say(f"  Same reservation: {first['id'] == second['id']}, "
        f"Idempotency-Replayed: {headers['Idempotency-Replayed']}")

    say("Customer confirms")
    say(f"  Status: {expect(200, session.change(first['id'], 'confirm'))['status']}")

    say("30 customers want the last 8 seats at the same moment")
    with ThreadPoolExecutor(30) as pool:
        results = Counter(pool.map(lambda _: session.reserve(event, 1)[0], range(30)))
    say(f"  Reserved: {results[201]}, refused: {results[409]}")
    left = expect(200, call("GET", f"/api/events/{event}", session.customer))["availableSeats"]
    say(f"  Seats left: {left}")

    say("Customer tries to create an event")
    status, answer, _ = call("POST", "/api/events", session.customer, {
        "title": "My Event", "venue": "Istanbul", "capacity": 1,
        "startsAt": "2030-06-01T18:00:00Z", "endsAt": "2030-06-01T21:00:00Z"})
    say(f"  {status} {answer['code']}")


def traffic(session, _repairs, seconds=120):
    """normal customers"""
    say(f"Normal customers for {seconds} seconds")
    events = [session.new_event(title, random.randint(400, 700))
              for title in ("Jazz Night", "Indie Rock", "Stand-up Comedy")]
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        event, seats, key = random.choice(events), random.randint(1, 4), str(uuid.uuid4())
        status, reservation, _ = session.reserve(event, seats, key)
        if random.random() < 0.1:
            session.reserve(event, seats, key)  # a retry after a lost answer
        if status == 201:
            # The rest forget to confirm.
            action = random.choices(["confirm", "cancel", None], [70, 10, 20])[0]
            if action:
                session.change(reservation["id"], action)
        call("GET", "/api/events/public?q=jazz")
        time.sleep(0.3)


def sellout(session, _repairs):
    """60 customers want 10 seats"""
    event = session.new_event("Sold Out Show", 10)
    say("60 customers want 10 seats")
    with ThreadPoolExecutor(60) as pool:
        list(pool.map(lambda _: session.reserve(event, 1), range(60)))
    wait_for("DemandExceedsSeats")


def hot_event(session, repairs):
    """a transaction keeps one event locked"""
    event = session.new_event("Hot Event", 1000)
    say("One transaction locks the event and does not finish, while 25 customers try to book")
    lock_event(repairs, event)
    keep_doing(repairs, 25, lambda: session.reserve(event, 1))
    wait_for("SlowRequests", "ConnectionPoolExhausted", "HighErrorRate")


def stuck_expiry(session, repairs):
    """the expiry job cannot free an old hold"""
    event = session.new_event("Forgotten Hold", 10)
    reservation = expect(201, session.reserve(event, 2))["id"]
    say("A hold ended an hour ago, but its event is locked, so the expiry job cannot free the seats")
    lock_event(repairs, event)
    sql(f"update reservations set expires_at = now() - interval '1 hour' where id = '{reservation}'")
    wait_for("HoldsNotExpiring")


def wrong_counter(session, repairs):
    """someone edits the seat counter by hand"""
    event = session.new_event("Edited By Hand", 10)
    say("Someone changes the seat counter in the database")
    repairs.add(sql, f"update events set reserved_seats = 0 where id = '{event}'")
    sql(f"update events set reserved_seats = 3 where id = '{event}'")
    wait_for("SeatCounterMismatch")


def login_attack(_session, _repairs):
    """someone guesses passwords"""
    say("60 wrong passwords. After 10, the rate limit answers 429")
    for attempt in range(60):
        call("POST", "/api/auth/login", body={"email": "admin@ticketing.local", "password": f"guess-{attempt}"})
        time.sleep(0.4)
    wait_for("SuspiciousLogins")


def database_down(_session, repairs):
    """the database stops"""
    say("The database stops while customers browse")
    repairs.add(compose, "start", "db")
    repairs.add(say, "Starting the database again")
    keep_doing(repairs, 1, lambda: call("GET", "/api/events/public"))
    compose("stop", "db")
    wait_for("HighErrorRate")


def service_down(_session, repairs):
    """the service stops"""
    say("The service stops")
    repairs.add(compose, "start", "app")
    repairs.add(say, "Starting the service again")
    compose("stop", "app")
    wait_for("ServiceNotReporting")


SCENARIOS = {scenario.__name__.replace("_", "-"): scenario for scenario in (
    demo, traffic, sellout, hot_event, stuck_expiry, wrong_counter, login_attack, database_down, service_down)}
NEED_NO_LOGIN = {"login-attack", "database-down", "service-down"}


def run(name, session, **options):
    say(f"== {name}")
    with Repairs() as repairs:
        SCENARIOS[name](session, repairs, **options)


def main():
    width = max(map(len, SCENARIOS)) + 2
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="scenarios:\n" + "\n".join(f"  {name:<{width}}{scenario.__doc__}"
                                          for name, scenario in SCENARIOS.items())
               + f"\n  {'all':<{width}}everything above, about 6 minutes")
    parser.add_argument("scenario", choices=[*SCENARIOS, "all"], metavar="scenario")
    parser.add_argument("--seconds", type=int, default=120, help="how long traffic runs (default: 120)")
    arguments = parser.parse_args()

    names = list(SCENARIOS) if arguments.scenario == "all" else [arguments.scenario]
    try:
        session = None if NEED_NO_LOGIN.issuperset(names) else Session()
        for name in names:
            run(name, session, **({"seconds": arguments.seconds} if name == "traffic" else {}))
    except KeyboardInterrupt:
        sys.exit("Stopped.")
    except ScenarioError as error:
        sys.exit(f"Error: {error}")
    except OSError as error:
        sys.exit(f"Error: {error}. Is `docker compose up` running?")
    say("Done. Alerts clear by themselves within a few minutes.")


if __name__ == "__main__":
    main()
