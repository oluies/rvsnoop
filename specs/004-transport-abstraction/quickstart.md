# Quickstart: Validating the Transport-Agnostic Messaging Core

**Date**: 2026-06-09 · **Feature**: 004-transport-abstraction

How to prove the feature works end-to-end. Scenarios map to [spec.md](./spec.md) user stories /
acceptance criteria and [contracts/transport-port-contract.md](./contracts/transport-port-contract.md).
This is a validation guide — implementation lives in `tasks.md`.

## Prerequisites

- The Gradle build (feature 001) with the Java 17 toolchain.
- For **Rendezvous capture / republish** scenarios: the proprietary TIBCO libraries (externalized,
  never committed) and a Rendezvous source.
- For **core / pluggability** scenarios: deliberately run **without** the TIBCO libraries on the
  test classpath to prove the core is transport- and library-independent.
- Convergence note: confirm with the feature 002 branch which feature owns `NeutralMessage` (default:
  this feature owns it; 002 consumes it) **before** validating Scenario 5.

## Scenario 1 — Existing Rendezvous capture works unchanged (US1, P1) 🎯 MVP

1. Launch RvSnoop, configure a Rendezvous connection, start it, and let messages arrive.
2. Inspect a message's field tree; filter/search the trace; copy/paste a record; republish a
   captured message.
3. **Expected**: records appear with the same subject, timestamp, size, and ordering; the detail
   view shows the identical field tree; filter/search/copy/paste behave as today; republish produces
   the same on-bus result — all with messaging invoked **only** through the `Transport` port.
   (CONTRACT-RV-1/2/3, CONTRACT-PORT-1/2; FR-006/FR-007/FR-016, SC-001/SC-002/SC-007.)

## Scenario 2 — Connection lifecycle through the port (US1)

1. With an active Rendezvous connection, pause, resume, stop, and restart it.
2. **Expected**: the lifecycle behaves exactly as the current version; pause/resume act through the
   port (the RV static queue stays internal to the adapter).
   (CONTRACT-PORT-2, CONTRACT-REG-4; FR-001/FR-013, SC-001.)

## Scenario 3 — Core compiles and tests pass with no TIBCO libs, no broker (US2, P2)

1. Build and run the record-model, ledger, detail/matcher, port, registry, `Connection`, and
   `NeutralMessage` tests with the TIBCO libraries **removed** from the test classpath and no broker
   running.
2. **Expected**: they compile and pass; none reference `com.tibco.tibrv.*`.
   (CONTRACT-MSG-4, CONTRACT-TEST-1; FR-002/FR-011, SC-003.)

## Scenario 4 — TIBCO references confined to the adapter (US2)

1. Search the production source for `com.tibco.tibrv.` references.
2. **Expected**: every reference is inside the Rendezvous adapter package (and its shared codec);
   the record model, ledger, and message-display/matcher/filter UI contain **zero**. The
   TIBCO-touching file set is reduced from the current ~15 files to the adapter only.
   (CONTRACT-RV-3; FR-007, SC-002.)

## Scenario 5 — Exactly one neutral message model, shared with 002 (US2)

1. Search the codebase for any transport-neutral message type.
2. **Expected**: exactly **one** (`NeutralMessage`); no second/duplicate/competing type; it is the
   same model feature 002 uses, lives in the transport-agnostic core, and depends on no messaging
   library. (CONTRACT-MSG-3; FR-003/FR-014, SC-004.)

## Scenario 6 — Add a new backend without changing the core (US3, P3)

1. Register the in-memory loopback test adapter under its own transport kind.
2. Configure a connection of that kind, publish through it.
3. **Expected**: messages flow into the same neutral-model → Record → ledger pipeline as Rendezvous,
   with **zero** lines changed in the core, the ledger, the UI, or the Rendezvous adapter.
   (CONTRACT-REG-2, CONTRACT-TEST-2; FR-005/FR-012, SC-005.)

## Scenario 7 — Two backends coexist (US3)

1. Register both the Rendezvous and loopback adapters; run connections of each kind concurrently.
2. **Expected**: each connection uses the adapter matching its declared kind; the two do not
   interfere (no shared mutable global state leaking between them).
   (CONTRACT-REG-4; FR-013, edge case "two backends loaded at once".)

## Scenario 8 — Unknown transport kind (US3, Edge cases)

1. Start a connection whose declared kind has no registered adapter.
2. **Expected**: a clear, actionable error; the app does not crash; other connections are
   unaffected. (CONTRACT-REG-3; FR-009, SC-006.)

## Scenario 9 — Backend / subject error handling (Edge cases)

- A backend that fails to connect (host unreachable, daemon down) → failure reported through the same
  error path as today, no crash (CONTRACT-PORT-3; FR-010).
- An illegal subject/destination pattern → rejected with today's behaviour, surfaced as a
  `TransportException` rather than a raw TIBCO exception (CONTRACT-PORT-3; FR-010).
- A publish of a message the target backend cannot represent → clear error, not a silent drop or
  corruption (CONTRACT-PORT-1; edge case).

## Scenario 10 — Legacy saved connections (Edge cases)

1. Open a project saved by the current version (connections lacking a `transport-kind` attribute).
2. **Expected**: connections load and default to the Rendezvous kind; current behaviour preserved.
   (CONTRACT-CONN-2; FR-015.)

---

## Done = all scenarios pass

Highest-risk to validate earliest: **Scenario 5** (single shared `NeutralMessage` — coordinate with
the 002 branch first), **Scenario 1 republish** (byte-equivalent live republish, FR-016/SC-007), and
**Scenario 6** (pluggability via the loopback adapter — the seam that 005/006 depend on).
