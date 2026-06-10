# Phase 1 Data Model: TIBCO EMS Transport

**Date**: 2026-06-09 · **Feature**: 005-tibco-ems

This feature introduces **no new persistent schema** — captured EMS records flow into the existing
trace/ledger and (if feature 002 is present) persist as the shared `NeutralMessage` through the
unchanged `ProjectStore`. The "data model" here is therefore the **adapter's configuration types**,
the **JMS-input shape**, and the **conversion mapping** to the shared neutral model. Names/types are
provisional and confirmed during implementation against feature 004's delivered port and neutral
model.

---

## Domain entities (transport-specific, held by the EMS adapter)

### EmsConnection
A configured connection to a TIBCO EMS server; a transport-specific realization of feature 004's
neutral connection (declares transport kind `"ems"`). Same start/stop lifecycle as other transports.

| Field | Type | Notes / validation |
|-------|------|--------------------|
| `id` | string | Stable connection identity (shared with the neutral connection model). |
| `serverUrl` | string | EMS server address, e.g. `tcp://host:7222`. **Required**, non-empty. Single URL for the MVP (no FT/failover list — Out of Scope). |
| `username` | string? | Optional. |
| `password` | secret? | Optional; never logged or persisted in clear (handled like other credentials). |
| `clientId` | string? | Optional JMS client identifier. |
| `transportKind` | enum | Fixed `"ems"`; how the registry resolves this adapter (004 FR-005). |

- **Validation**: `serverUrl` must be present and syntactically a URL the JMS factory accepts; auth is
  username+password only (richer schemes are Out of Scope). A connect attempt uses a **bounded
  timeout** so a bad address fails fast rather than hanging (FR-008).
- **Lifecycle**: `start` → create JMS `Connection`/`Session`(s), attach `ExceptionListener`, then
  `Connection.start()`; `stop` → close consumers/browsers, sessions, connection (release resources,
  FR-009).

### EmsSubscription
A subscription belonging to an `EmsConnection` that targets one `EmsDestination`; a transport-specific
realization of feature 004's neutral subscription.

| Field | Type | Notes / validation |
|-------|------|--------------------|
| `destination` | EmsDestination | The topic or queue to observe. **Required**. |
| `selector` | string? | Optional JMS message selector (not a first-class UI feature — Out of Scope as UI; accepted if provided). |
| `mode` | enum {OBSERVE, CONSUME} | **Default OBSERVE** (non-destructive). CONSUME requires explicit user opt-in (FR-013). |

- **Validation**: a `QUEUE` destination in OBSERVE mode uses a non-destructive **`QueueBrowser`**;
  CONSUME (a real `MessageConsumer`) is permitted only on explicit opt-in. Duplicate subscription to
  the same destination on one connection is handled predictably — rejected with a clear message or
  de-duplicated (edge case), never silently double-delivering beyond broker redelivery.

### EmsDestination
The EMS analogue of a Rendezvous subject for routing received messages into the trace.

| Field | Type | Notes / validation |
|-------|------|--------------------|
| `name` | string | Topic or queue name. **Required**, non-empty. |
| `kind` | enum {TOPIC, QUEUE} | **Default TOPIC** (mirrors RV subject-style flow, FR-003). |

---

## Input shape (provider side, not owned by us)

### JMS Message (inbound)
The provider message the converter consumes. Comprises:
- **Standard JMS headers**: `JMSMessageID`, `JMSTimestamp`, `JMSCorrelationID`, `JMSDeliveryMode`,
  `JMSRedelivered`, `JMSType`, `JMSExpiration`, `JMSPriority`, `JMSDestination`, `JMSReplyTo`.
- **User properties**: arbitrary named, typed values (`getPropertyNames()`).
- **Typed body**, one of: `TextMessage`, `BytesMessage`, `MapMessage`, `StreamMessage`,
  `ObjectMessage` (FR-006).

This type belongs to the JMS API (`javax.jms`/`jakarta.jms`), never to the proprietary jar at compile
time (research R1/R7).

---

## Output shape (shared, not redefined here)

### NeutralMessage (shared with features 004/002 — consumed, not defined here)
The single transport-neutral field-tree model. This feature **produces** it via `JmsMessageConverter`
and adds **no** EMS-specific fields to it (Principle II; 004 FR-014 "exactly one"). It carries the
core fields (subject/destination, timestamp, type, originating connection, sequence, size) plus the
captured field tree.

### Record
A captured message in the trace; wraps a `NeutralMessage` (per 004). EMS records are indistinguishable
in shape from RV records to the ledger/UI, differing only by their originating connection (FR-004/
FR-007/FR-015).

---

## Conversion mapping (JMS → NeutralMessage field tree) — FR-005, FR-006, SC-003

| JMS input | Neutral field-tree output |
|-----------|---------------------------|
| Standard JMS headers | Named fields under a `headers` subtree (typed). |
| User properties | Named fields under a `properties` subtree (typed per JMS property type). |
| `TextMessage` body | One text field. |
| `BytesMessage` body | One raw-bytes field. |
| `MapMessage` body | Nested named fields, one per entry (typed). |
| `StreamMessage` body | Ordered fields, preserving stream order. |
| `ObjectMessage` body | **Opaque raw bytes + marker** — no Java deserialization (research R4, **[CLARIFY]**). |
| Unknown / uninterpretable body | **Raw bytes + marker**; never dropped, never throws into the pipeline (FR-006). |
| Empty body (headers/properties only) | Empty body subtree; header/property fields populated (edge case). |

**Core-field population (FR-007)**: subject/destination ← `JMSDestination` (and the subscription's
destination name); timestamp ← `JMSTimestamp` (or capture time if absent); type ← classified per the
existing record-type machinery; originating connection ← the `EmsConnection` identity; sequence ← a
monotonic capture sequence consistent with other transports; size ← body/serialized size.

**Fidelity rule**: conversion is **field-tree lossless** — every header, property, and body element is
recoverable from the neutral tree **without the proprietary TIBCO libraries** (FR-005). **Byte-exact
reproduction of the original JMS/EMS wire form is out of scope** (consistent with feature 002).

---

## Configuration / build-side "data" (no runtime persistence)

| Item | Where | Notes |
|------|-------|-------|
| Externalized EMS jar path | build property (feature 001) | Points at a local/secured path; **never committed** (FR-010). |
| JMS API + test-broker versions | version catalog (feature 001) | Pinned, single version each (Principle V); committed/permissive. |
| `ems-integration` profile flag | build/CI (feature 001) | Opt-in; default build/test runs without it (FR-011). |

---

## State / lifecycle (adapter)

```
start(EmsConnection):
  if EMS provider jar absent on runtime path -> clear "must be provisioned" message; other transports stay usable (FR-016)
  else: factory(serverUrl, creds) -> Connection (+ ExceptionListener) -> Session(s) -> Connection.start() -> CONNECTED
        connect failure / auth failure / bad address (bounded timeout) -> ERROR state, clear message, no crash (FR-008)

addSubscription(EmsSubscription):
  TOPIC            -> MessageConsumer (live feed)
  QUEUE + OBSERVE  -> QueueBrowser (non-destructive, default)            (FR-013)
  QUEUE + CONSUME  -> MessageConsumer (only on explicit opt-in)          (FR-013)

on message:
  JmsMessageConverter: JMS Message -> NeutralMessage -> Record -> existing event/ledger pipeline (FR-004)

stop/remove:
  close consumers/browsers, sessions, connection -> resources released, delivery ceases (FR-009)

mid-trace disconnect (ExceptionListener fires):
  connection -> lost/ERROR state, clear message, trace uncorrupted, no crash (FR-008, SC-007)
```
</content>
