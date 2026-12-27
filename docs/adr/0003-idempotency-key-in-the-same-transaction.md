# 3. The idempotency key commits together with the reservation

**Status:** accepted

**Context.** A client that times out cannot know whether its reservation was made, so it retries.

**Decision.** `POST /api/events/{id}/reservations` requires `Idempotency-Key`. In one transaction we insert the key, make the reservation and store the response.

| Situation | Result |
|---|---|
| Same key, same request | The stored response, with `Idempotency-Replayed: true` |
| Same key, different event or seats | `422 IDEMPOTENCY_KEY_REUSED` |
| Same key at the same moment | The unique constraint makes the second wait, then it replays |
| First attempt failed | The key was rolled back, so the same key may try again |
| Older than 24 hours | Treated as a new key |

**Changes to the brief's entity.**
- `responseHash` became `response_body`. A hash cannot be turned back into the answer.
- `user_id` was added, so that two customers can use the same key.
- `status` was dropped. The key and its result become visible together, so nobody could ever read "in progress".
- `ttl` is stored as `expires_at`, which can be indexed for cleanup.

**Consequence.** This works because the action only touches our own database. Calling a payment provider inside it would need an "in progress" state.

Confirm and cancel need no key. Repeating them already changes nothing.
