# Contract: Transport Port, Registry & Neutral Model

**Date**: 2026-06-09 · **Feature**: 004-transport-abstraction

The internal surface this feature exposes is the **`Transport`** port, the **`TransportRegistry`**,
the neutral **`Connection`**, and the shared **`NeutralMessage`** model. These contracts are the
seam that features 005 (EMS) and 006 (NATS) build against. Most assertions are verifiable **without
a live broker and without the proprietary TIBCO libraries** (via the loopback adapter); assertions
that require the TIBCO jar are marked **[needs TIBCO libs]**.

---

## C1. Transport port (conceptual surface) — FR-001

A `Transport` resolved for a connection MUST support:

| Operation | Behaviour |
|-----------|-----------|
| `connect()` | Establish the backend connection; failure reported as `TransportException` (FR-010) |
| `subscribe(subject, sink) -> Subscription` | Deliver inbound messages as `NeutralMessage`; invalid subject → `TransportException` |
| `publish(NeutralMessage)` | Send on the backend; live RV republish re-uses the retained native message (FR-016) |
| `pause()` / `resume()` | Suspend/resume inbound delivery (preserves today's RV semantics) |
| `close()` | Release resources; no loss of acknowledged records |

### Assertions
- `CONTRACT-PORT-1`: The `Transport` surface declares **no** `com.tibco.tibrv.*` (or any messaging-
  library) type in its signatures (FR-001/FR-002; SC-002).
- `CONTRACT-PORT-2`: `connect`, `subscribe`, `publish`, `close` are the only messaging-lifecycle
  operations the core invokes; the core never references a backend driver type directly
  (FR-002/FR-007; SC-002).
- `CONTRACT-PORT-3`: A backend `connect`/`subscribe`/`publish` failure surfaces as a
  `TransportException` (no backend exception type escapes to the core), preserving the current
  user-visible error behaviour (FR-010; SC-006).

## C2. Registry & pluggability — FR-005/FR-009/FR-012/FR-013

- `CONTRACT-REG-1`: A connection's declared `TransportKind` resolves to the matching
  `TransportFactory` at connect time (FR-005).
- `CONTRACT-REG-2`: Registering a new adapter (a `TransportFactory` under a new kind) requires
  **zero** changes to the core, ledger, UI, or other adapters — verified by the loopback adapter
  test (FR-005/FR-012; **SC-005**).
- `CONTRACT-REG-3`: Starting a connection whose kind has **no** registered adapter yields a clear,
  actionable error and does **not** crash the app or disrupt other connections (FR-009; **SC-006**).
- `CONTRACT-REG-4`: Two adapters registered at once (Rendezvous + loopback) operate independently;
  no shared mutable global state leaks between them (FR-013; edge case "two backends loaded at
  once").

## C3. Neutral message model — FR-003/FR-014

- `CONTRACT-MSG-1`: `NeutralMessage` carries subject/destination, timestamp, sequence, originating
  connection, send/reply subject, size, and the complete field tree (`NeutralField`: name, id, type,
  value, ordered children) (FR-003).
- `CONTRACT-MSG-2`: The field tree preserves **ordering**, **repeated field names**, **deep
  nesting**, and **binary values** exactly (FR-003; edge case "deep nesting / repeated names /
  binary values").
- `CONTRACT-MSG-3`: Exactly **one** transport-neutral message type exists in the codebase; a search
  finds no second/duplicate, and it is the same model feature 002 uses (FR-014; **SC-004**).
- `CONTRACT-MSG-4`: `NeutralMessage` / `NeutralField` reference **no** `com.tibco.tibrv.*` type and
  compile with the TIBCO jar absent (FR-002; **SC-003**).

## C4. Neutral connection model — FR-004/FR-015

- `CONTRACT-CONN-1`: A `Connection` is transport-neutral and declares a `TransportKind`; RV-specific
  parameters (service/network/daemon) live with the Rendezvous adapter, not the core `Connection`
  (FR-004).
- `CONTRACT-CONN-2`: A saved connection lacking an explicit `transport-kind` attribute loads and
  defaults to the Rendezvous kind, preserving current behaviour (FR-015).

## C5. Conversion contract (adapter-owned) — FR-008

- `CONTRACT-CODEC-1` **[needs TIBCO libs]**: `TibrvMsg → NeutralMessage → TibrvMsg` round-trips the
  field tree (names, ids, types, values, nested submessages) without loss (FR-008).
- `CONTRACT-CODEC-2`: Inbound (native → neutral) and outbound (neutral → native) conversion is
  performed by the **adapter**, not the core; the converter is the bridge shared with feature 002
  (FR-008).

## C6. Behaviour-preservation contract (Rendezvous) — FR-006/FR-016

- `CONTRACT-RV-1`: With the Rendezvous adapter wired, connect/subscribe/capture/ordering/field-tree
  display/filter/search/copy-paste behave identically to the current version (FR-006; **SC-001**).
- `CONTRACT-RV-2` **[needs TIBCO libs / broker]**: A captured Rendezvous message republished through
  the adapter produces a **byte-equivalent** on-bus result vs. the current version — the live path
  re-uses the retained native message and is **not** routed through a lossy field-tree reconstruction
  (FR-016; **SC-007**).
- `CONTRACT-RV-3`: After the refactor, `com.tibco.tibrv.*` references are confined to the Rendezvous
  adapter (and its shared codec); the record model, ledger, and message-display/matcher/filter UI
  reference **zero** TIBCO types (FR-007; **SC-002**).

## C7. Test & coexistence contract — FR-011/FR-012

- `CONTRACT-TEST-1`: The port, registry, neutral `Connection`, and `NeutralMessage` have JUnit tests
  that compile and pass with **no live broker** and **no TIBCO libraries** on the test classpath
  (FR-011; **SC-003**).
- `CONTRACT-TEST-2`: A message published through the loopback adapter flows into the same neutral-
  model → Record → ledger pipeline as Rendezvous, demonstrated with no edits to the core or the
  Rendezvous adapter (FR-012; **SC-005**).

---

## Coverage map (assertions → requirements / success criteria)

| Assertion(s) | FR | SC |
|---|---|---|
| CONTRACT-PORT-1/2 | FR-001, FR-002, FR-007 | SC-002 |
| CONTRACT-PORT-3 | FR-010 | SC-006 |
| CONTRACT-REG-1 | FR-005 | — |
| CONTRACT-REG-2 | FR-005, FR-012 | SC-005 |
| CONTRACT-REG-3 | FR-009 | SC-006 |
| CONTRACT-REG-4 | FR-013 | — |
| CONTRACT-MSG-1/2 | FR-003 | — |
| CONTRACT-MSG-3 | FR-014 | SC-004 |
| CONTRACT-MSG-4 | FR-002 | SC-003 |
| CONTRACT-CONN-1 | FR-004 | — |
| CONTRACT-CONN-2 | FR-015 | — |
| CONTRACT-CODEC-1/2 | FR-008 | — |
| CONTRACT-RV-1 | FR-006 | SC-001 |
| CONTRACT-RV-2 | FR-016 | SC-007 |
| CONTRACT-RV-3 | FR-007 | SC-002 |
| CONTRACT-TEST-1 | FR-011 | SC-003 |
| CONTRACT-TEST-2 | FR-012 | SC-005 |
