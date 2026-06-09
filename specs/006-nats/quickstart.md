# Quickstart: Validating the NATS Transport

**Date**: 2026-06-09 · **Feature**: 006-nats

How to prove the NATS transport works end-to-end. Scenarios map to [spec.md](./spec.md) user
stories / acceptance criteria and [contracts/nats-transport-contract.md](./contracts/nats-transport-contract.md).
This is a validation guide — implementation lives in `tasks.md`. Every default scenario is designed
to run **without a live NATS server**.

## Prerequisites

- The Gradle build (feature 001) with `io.nats:jnats` on the classpath.
- The feature-004 transport abstraction (port, registry, neutral connection, shared
  `NeutralMessage`) and the feature-002 project store present.
- For **default** scenarios: a **mock NATS client seam** (`NatsClientFactory` test double) — no
  server, no network.
- For the **opt-in integration** scenario: an in-process embeddable NATS server (Apache-2.0,
  Java-17 — research R5), gated by an environment/profile flag and skipped by default.

## Scenario 1 — Capture from a NATS subject (US1, P1)

1. Configure a NATS connection (one server URL, anonymous auth) and subscribe to `foo.bar`.
2. Publish a message to `foo.bar` (via the mock seam or, opt-in, the in-process server).
3. **Expected**: a record appears in the trace with subject `foo.bar`, its payload preserved, and
   its headers visible — in the same record table/filter/search as other transports.
   (CONTRACT-NATS-PORT-1, CONTRACT-NATS-MSG-1; FR-001/008/009, SC-001.)

## Scenario 2 — Wildcard subscriptions (US1)

1. Subscribe to `foo.*`; publish to `foo.a`, `foo.b`, and `foo.a.b`.
2. **Expected**: `foo.a` and `foo.b` produce records; `foo.a.b` does **not**.
3. Subscribe to `foo.>`; publish to `foo.a.b`.
4. **Expected**: `foo.a.b` produces a record. (CONTRACT-NATS-SUBJ-2/3/6; FR-006, SC-003.)

## Scenario 3 — Stop a subscription (US1)

1. With an active subscription on `foo.bar`, stop/remove it; publish to `foo.bar`.
2. **Expected**: no further records for `foo.bar`. (CONTRACT-NATS-LIFE-5; FR-005.)

## Scenario 4 — Filter/search NATS records (US1)

1. With captured NATS records present, apply the existing filter/search.
2. **Expected**: filter/search behave over NATS records as for other transports.
   (CONTRACT-NATS-PORT-1; FR-008, SC-001.)

## Scenario 5 — Payload fidelity edge cases (US1)

- **Binary payload** → recorded byte-for-byte, displayed as bytes/hex without mangling
  (CONTRACT-NATS-MSG-3; FR-010, SC-002).
- **Empty payload** → recorded with an empty payload, **not** dropped (CONTRACT-NATS-MSG-4; FR-010).
- **No headers / multi-valued headers** → both represented correctly; multi-valued preserved as a
  string-list field (CONTRACT-NATS-MSG-5; FR-009).
- **Reply-to present** → reply-to recorded; RvSnoop does not answer the request
  (CONTRACT-NATS-MSG-6; FR-009).

## Scenario 6 — Configure & persist a connection, all auth modes (US2, P2)

1. Create a NATS connection with each auth mode in turn — anonymous, username/password, token,
   credentials-file (`.creds`) — optionally enabling TLS; add subscriptions.
2. Save the project, close, reopen.
3. **Expected**: server URLs, auth mode, TLS setting, and subscriptions are restored; secrets are
   handled per the project's credential policy and not exposed in plain logs.
   (CONTRACT-NATS-CFG-2/3/6/7; FR-003/004/016/017, SC-004.)

## Scenario 7 — Authentication and TLS at start (US2)

1. Start a connection that requires a credential against an appropriately configured (mock or
   opt-in) endpoint.
2. **Expected**: it authenticates with the supplied credential; with TLS enabled it establishes over
   TLS or fails with a clear, actionable error. (CONTRACT-NATS-CFG-2/3; FR-003/004, SC-004.)

## Scenario 8 — Invalid configuration & auth-vs-network errors (US2, Edge)

- Malformed server URL / missing required credential / unreadable `.creds` → clear validation error,
  **no** zombie connection (CONTRACT-NATS-CFG-4; FR-014).
- Bad credentials → an **authentication**-specific error, **distinct** from a network error
  (CONTRACT-NATS-CFG-5; FR-015).
- No reachable server → a clear, actionable error, no zombie connection (Edge; FR-014).

## Scenario 9 — Resilient lifecycle (US3, P3)

1. Start a capture against the (mock/opt-in) endpoint; simulate a transient disconnect and recovery.
2. **Expected**: state transitions disconnected → reconnected and capture resumes automatically.
3. Pause the connection, then resume.
4. **Expected**: no records while paused; capture continues after resume.
5. Force reconnection to be exhausted.
6. **Expected**: the connection is shown as **failed** with a clear reason; the app stays usable.
   (CONTRACT-NATS-LIFE-1/2/3/4; FR-011/012, SC-008.)

## Scenario 10 — Coexistence & additivity (Edge, SC-007)

1. Run a NATS connection and another transport's connection in the same project; capture from both.
2. **Expected**: both feed the same trace, each record attributed to its connection; the existing
   transports' behaviour and tests are unchanged. (CONTRACT-NATS-PORT-3; FR-021, SC-007.)

## Scenario 11 — Overlapping subscriptions & high-volume burst (Edge)

1. Create two subscriptions whose subjects both match a published message; publish a rapid burst.
2. **Expected**: the documented dedup policy applies (one record per delivery received), the trace
   is not corrupted, and the UI does not freeze. (CONTRACT-NATS-LIFE-6/7; FR-013/020.)

## Scenario 12 — Offline test suite & licensing (SC-005/SC-006)

1. Run the full NATS test suite with **no** external NATS server.
2. **Expected**: it passes using the mock seam (and, if available, the opt-in in-process server).
   (CONTRACT-NATS-TEST-1/2; FR-019, SC-005.)
3. Inspect the dependency graph.
4. **Expected**: jnats is Apache-2.0, pinned to one version; **no** new copyleft and **no**
   proprietary jar anywhere in the repo. (CONTRACT-NATS-DEP-1/2; FR-018, SC-006.)

---

## Done = all scenarios pass

Validate earliest: **Scenario 5** (payload fidelity, the core opaque-bytes mapping risk),
**Scenario 9** (lifecycle/reconnect), and **Scenario 12** (offline-only + Apache-2.0 gate). These
DRAFT scenarios are unverified until features 004, 002, and 001 land and a build environment exists.
