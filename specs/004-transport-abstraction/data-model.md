# Phase 1 Data Model: Transport-Agnostic Messaging Core

**Date**: 2026-06-09 · **Feature**: 004-transport-abstraction

The core types and config introduced by the transport abstraction. This feature is interface-and-
model heavy rather than schema heavy; the "data" is the neutral message tree, the neutral connection
model, and the port/registry types. Final names/signatures are confirmed during implementation.

---

## Domain types

### Transport (port) — `org.rvsnoop.transport.Transport`
The abstraction every backend implements. Backend-agnostic; **no** messaging-library types in its
surface (FR-001/FR-002).

| Operation | Behaviour |
|-----------|-----------|
| `connect()` | Establish the backend connection; idempotent re-connect semantics matching today's RV start. Failure → `TransportException` (FR-010). |
| `subscribe(subject, sink) -> Subscription` | Begin delivering inbound messages on `subject` as `NeutralMessage` to `sink`; returns a closeable handle. Invalid subject/destination → `TransportException` (edge case). |
| `publish(NeutralMessage)` | Send a message on the backend. For RV, live republish re-uses the retained native message (byte-equivalent, FR-016). A message the backend cannot represent → clear error (edge case). |
| `pause()` / `resume()` | Suspend/resume inbound delivery (preserves today's RV pause/resume semantics). |
| `close()` | Release backend resources; no loss of acknowledged records (edge case). |

### Subscription — `org.rvsnoop.transport.Subscription`
Closeable handle returned by `subscribe`. Hides the backend's native listener/subscription type from
the core. `close()` stops delivery for that subscription only.

### TransportException — `org.rvsnoop.transport.TransportException`
Neutral error type. Backend-specific exceptions (e.g. `com.tibco.tibrv.TibrvException`) are wrapped
here so they never leak to the core (FR-010); preserves the current user-visible error messaging.

### TransportKind — `org.rvsnoop.transport.TransportKind`
The declared kind identifying which backend a connection uses (e.g. `"rendezvous"`). Stable string
id used as the registry key and persisted on the connection (FR-004/FR-015).

### TransportFactory — `org.rvsnoop.transport.TransportFactory`
What a backend implements and registers. `kind() -> TransportKind` and
`create(Connection) -> Transport`. Registering one is the *entire* cost of adding a backend
(additive, FR-005/SC-005).

### TransportRegistry — `org.rvsnoop.transport.TransportRegistry`
Maps `TransportKind → TransportFactory` and resolves the factory for a connection at connect time
(FR-005). Populated by Guice multibinding of `TransportFactory`. Unknown kind → clear
`TransportException`, no crash, other connections unaffected (FR-009/SC-006).

### Connection (neutral) — `org.rvsnoop.transport.Connection`
Transport-neutral connection definition; generalizes `rvsnoop.RvConnection` (FR-004).

| Field | Notes |
|-------|-------|
| `id` / identity | Stable connection identity (today derived from RV service/network/daemon; for the neutral model, an explicit id or the kind+params tuple). |
| `description` | Human-readable name (today `RvConnection` KEY_DESCRIPTION). |
| `subjects` | Subjects/destinations to subscribe to. |
| `transportKind` | The declared kind (FR-004); defaults to `"rendezvous"` when absent on load (FR-015). |
| `params` | Opaque backend-specific parameter bag; RV's service/network/daemon live in the adapter's `RendezvousConnectionParams`, NOT in the core (FR-004). |

**Validation / rules**: a connection MUST declare a kind (defaulted to `rendezvous` for legacy loads,
FR-015); the core never inspects `params` contents — only the resolved adapter does.

### NeutralMessage — `org.rvsnoop.message.NeutralMessage` *(SHARED with feature 002 — single model)*
The single transport-neutral message model (FR-003/FR-014). Carries **no** TIBCO types. Exactly one
such type exists in the codebase (SC-004).

| Field | Notes |
|-------|-------|
| `sendSubject` / `destination` | Subject the message was/will be sent on. |
| `replySubject` | Reply subject, when present. |
| `timestamp` | Capture time (today `Record.timestamp`). |
| `sequence` | Monotonic capture sequence (today `Record.sequenceNumber`, the identity). |
| `connectionId` | Originating connection identity. |
| `sizeInBytes` | Wire size (today `TibrvMsg.getAsBytes().length`). |
| `fields` | Ordered list of `NeutralField` — the complete field tree. |

### NeutralField — `org.rvsnoop.message.NeutralField`
One node in the message field tree (FR-003).

| Field | Notes |
|-------|-------|
| `name` | Field name (may repeat — repeated names preserved, edge case). |
| `id` | Field id, when the backend supplies one (RV field id). |
| `type` | Neutral type tag (scalar kinds, string, opaque/binary, submessage). |
| `value` | Scalar/binary value, or null for a submessage node. |
| `children` | Ordered child fields when this node is a nested submessage (deep nesting preserved, edge case). |

**Validation / rules**: the tree MUST preserve **ordering**, **repeated field names**, **deep
nesting**, and **binary values** exactly so detail view and matchers behave as today (FR-003, edge
case). Binary values are retained verbatim (no lossy text coercion).

### Record — `rvsnoop.Record` (modified) *(shared refactor with 002)*
A captured message in the trace. **Decoupled** from `com.tibco.tibrv.TibrvMsg`: wraps a
`NeutralMessage` for subject/size/detail/identity (FR-002/FR-007). Identity remains `sequence`
(today `sequenceNumber`, used by `equals/hashCode`). For **live** RV records the owning adapter
additionally retains the native `TibrvMsg` to keep republish byte-equivalent (FR-016); that native
reference is held by the adapter, not exposed to the core.

### Rendezvous transport adapter — `org.rvsnoop.transport.rv.RendezvousTransport`
Implements `Transport`; wraps the existing TIBCO RV code with no behaviour change (FR-006). Owns the
`TibrvMsgCallback`, the queue/dispatcher, `Tibrv.open/close`, native↔neutral conversion via
`TibrvMessageCodec` (FR-008), and the retained native message for live republish. The **only**
production code referencing `com.tibco.tibrv.*` (FR-007/SC-002).

### Test transport adapter — `LoopbackTransport` (test only)
Minimal in-memory backend: `publish` delivers back to its own subscribers as `NeutralMessage`. Proves
a new backend is addable by implementing + registering the port alone (FR-012/SC-005).

---

## Relationships

```
TransportRegistry  1 ──────* TransportFactory     (one factory per TransportKind)
TransportFactory   1 ──create──> Transport         (per Connection at connect time)
Connection         *──declares──> TransportKind    (resolved via the registry)
Transport          1 ──────* Subscription          (subscribe returns a handle)
Transport          inbound ──> NeutralMessage ──> Record ──> RecordLedger ──> UI/matchers
NeutralMessage     1 ──────* NeutralField (root)   (each NeutralField *──* children: the tree)
Record             1 ──wraps──> NeutralMessage      (live RV record also holds native TibrvMsg in adapter)
```

## Persistence touch-point (connection XML)

The XOM connection store (`org.rvsnoop.Connections`) gains an optional `transport-kind` attribute on
each connection element:

- **write**: emit `transport-kind="<kind>"` (e.g. `rendezvous`).
- **read**: if `transport-kind` is absent (legacy project), default to `rendezvous` (FR-015); RV
  service/network/daemon attributes load into `RendezvousConnectionParams`.

No other on-disk format change in this feature; the project file format/store is feature 002's scope.

## State / lifecycle

```
start connection:
  resolve TransportFactory for connection.transportKind via TransportRegistry
    -> unknown kind        -> clear TransportException, no crash, others unaffected (FR-009)
    -> known               -> factory.create(connection) -> Transport
  transport.connect()      -> failure -> TransportException via current RV error path (FR-010)
  transport.subscribe(subject, sink) per subject

inbound message:
  adapter converts native -> NeutralMessage (FR-008), retains native for live republish (FR-016)
  adapter publishes MessageReceivedEvent -> Record(NeutralMessage) -> ledger (unchanged pipeline)

pause/resume:
  port pause()/resume() dispatched to the owning adapter (RV static queue stays internal, FR-013)

republish (live):
  adapter.publish(record) re-sends the retained native message -> byte-equivalent on bus (FR-016)

stop/close:
  transport.close(); subscriptions closed; no loss of acknowledged records (edge case)
```
