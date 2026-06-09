# Phase 0 Research: Transport-Agnostic Messaging Core

**Date**: 2026-06-09 · **Feature**: 004-transport-abstraction

Resolves the technical unknowns behind the transport abstraction. Items marked **(verify)** are
best-known from a static read of the source and must be confirmed in a real build environment (no
network / Gradle / JDK 17 / TIBCO jars were available when authoring). Source coordinates cited
below were read from the worktree and are marked **(verify)** where line-level detail matters.

---

## R1. Shape of the `Transport` port (FR-001)

- **Decision**: A `Transport` interface with `connect()`, `subscribe(subject, sink) -> Subscription`,
  `publish(NeutralMessage)`, and `close()`, plus pause/resume of inbound delivery. Inbound messages
  are delivered as `NeutralMessage` to a sink (callback) the adapter owns; the adapter publishes the
  existing `MessageReceivedEvent` so the ledger/UX hand-off is unchanged. `subscribe` returns a
  `Subscription` handle (closeable) rather than coupling callers to listener objects.
- **Rationale**: connect / subscribe / publish / close is the minimal lifecycle the spec mandates
  and the common denominator across RV, EMS, and NATS. Returning a `Subscription` mirrors how all
  three middlewares model a subscription and avoids leaking backend listener types into the core.
  Keeping `MessageReceivedEvent` as the hand-off means zero change to the capture pipeline (SC-001).
- **Alternatives considered**: (a) a reactive `Flow.Publisher<NeutralMessage>` stream — cleaner but
  a larger surface and a behavioural change to the EventBus-driven flow, rejected for a
  behaviour-preserving refactor; (b) folding pause/resume into start/stop — rejected because the
  current RV code exposes distinct pause/resume (static `pauseQueue()/resumeQueue()` at
  `RvConnection.java:208/227` **(verify)**) that the UI's "Pause all connections" action relies on.

## R2. Single neutral message model, shared with feature 002 (FR-003/FR-014) — DOMINANT RISK

- **Problem**: `rvsnoop.Record` holds a live `com.tibco.tibrv.TibrvMsg` (`Record.java:34` **(verify)**)
  and derives subject, size (`message.getAsBytes().length`, `Record.java:67` **(verify)**), and the
  detail tree from it. Feature 002 must break exactly this coupling for library-independent storage,
  and *also* introduces a neutral message model. Two independent implementations would produce two
  models and two divergent `Record` rewrites — a guaranteed conflict.
- **Decision**: There is **exactly one** `NeutralMessage` (`org.rvsnoop.message`), a portable,
  self-describing field tree (`NeutralField`: name, type, value, ordered children) carrying the core
  metadata the spec lists (subject/destination, timestamp, sequence, originating connection,
  send/reply subject, size). It depends on **no** messaging library. **Single-owner rule**: whichever
  of 002/004 lands first defines it; the other consumes it. **Recommended order**: 004 defines
  `NeutralMessage` + `NeutralField` + the `TibrvMessageCodec` bridge; 002 consumes them for
  persistence. The `Record` refactor (wrap `NeutralMessage`, not `TibrvMsg`) is done **once** and
  shared.
- **Rationale**: One model satisfies both the live-capture needs here and the field-tree-level
  lossless-storage needs of 002, and advances Principle II. Doing the `Record` decoupling once avoids
  a destructive merge.
- **Convergence contract** (the explicit cross-branch agreement): the shared surface is
  `NeutralMessage`, `NeutralField`, `TibrvMessageCodec` (native↔neutral), and the new `Record` shape.
  These four are co-owned by the 002 and 004 branches and merged as one unit.
- **Alternatives considered**: each feature ships its own model and reconciles later — rejected
  (violates FR-014/SC-004, painful merge); 004 defines an interface and 002 a class — rejected as
  needless indirection over a value type.

## R3. Decoupling `rvsnoop.RvConnection` into model + driver (FR-004)

- **Problem**: `RvConnection` is fused: it is the connection *model* (description, subjects,
  service/network/daemon, identity), the TIBCO *driver* (`createTransport()` builds a
  `TibrvRvdTransport`, `RvConnection.java:354/356` **(verify)**; `Tibrv.open()/close()` at
  `:143/:159/:246` **(verify)**; `start()/stop()/pause()` at `:550/:573/:473` **(verify)**), and it
  *implements* `TibrvMsgCallback` (`:57`, `onMsg` at `:74/:465` **(verify)**).
- **Decision**: Split into (a) a neutral `Connection` (identity, description, subjects, a
  `TransportKind`, and an opaque backend-params bag) in the core, and (b) a `RendezvousTransport`
  adapter holding the driver logic and the `TibrvMsgCallback`/queue. RV-specific params
  (service/network/daemon, defaults `DEFAULT_DAEMON`/`DEFAULT_NETWORK`/`DEFAULT_SERVICE` at
  `:96-100` **(verify)**) move to `RendezvousConnectionParams` in the adapter package. The static RV
  queue and `pauseQueue/resumeQueue` stay *inside* the adapter, reached only via the port.
- **Rationale**: Generalizes the connection without leaking TIBCO into the core (FR-002/FR-007) and
  isolates the static global state so two backends can coexist (FR-013).
- **Alternatives considered**: leave `RvConnection` whole behind an interface — rejected, leaves
  TIBCO types in the core; introduce a separate `RvDriver` but keep model coupling — rejected,
  half-measure that still fails FR-004.

## R4. Transport-kind selection and the registry (FR-005/FR-009)

- **Decision**: Each `Connection` declares a `TransportKind` (a string id, e.g. `"rendezvous"`). A
  `TransportRegistry` maps kind → `TransportFactory`; at connect time it resolves the factory for the
  connection's kind and creates a `Transport`. Adapters self-register via Guice multibinding of
  `TransportFactory` (additive: a new backend adds one binding, no core/UI edit — FR-005/SC-005). An
  unknown kind yields a clear `TransportException` surfaced through the existing error path, not a
  crash (FR-009/SC-006).
- **Rationale**: Registry + factory keyed by kind is the standard pluggable-backend pattern and maps
  directly onto the existing Guice DI. Self-registration keeps the core closed to modification.
- **Alternatives considered**: `java.util.ServiceLoader` SPI — viable and DI-free, but the app
  already standardizes on Guice (Constitution §2 Architecture), so a Guice multibinding is more
  consistent and testable; ServiceLoader noted as the fallback if a future plugin-jar model is
  wanted. Hard-coded `switch` on kind — rejected, not additive (violates FR-005).

## R5. Native ↔ neutral conversion lives in the adapter (FR-008)

- **Decision**: `TibrvMessageCodec` (in `org.rvsnoop.transport.rv`) performs inbound
  `TibrvMsg → NeutralMessage` (walking fields via `TibrvMsgField`, mirroring the existing tree-node
  walkers `RvMessageTreeNode`/`RvFieldTreeNode`/`AeMessageTreeNode`) and outbound
  `NeutralMessage → TibrvMsg` for publish/republish. This codec is the **shared bridge** with feature
  002 (002 reuses it to convert at capture time for storage).
- **Rationale**: Keeps all conversion knowledge with the backend that owns the wire format (FR-008),
  and gives 002 a single, tested converter rather than its own copy.
- **Alternatives considered**: conversion in the core — rejected, would re-introduce TIBCO types into
  the core (FR-002/FR-007); duplicate converters in 002 and 004 — rejected per the R2 single-owner
  rule.

## R6. Live byte-equivalent republish vs. stored field-tree losslessness (FR-016) — flagged risk

- **Problem**: FR-016 requires byte-equivalent **live** Rendezvous republish; feature 002 declares
  byte-exact **stored** reproduction out of scope (field-tree only). A naïve design that retains only
  `NeutralMessage` for live records and republishes by reconstructing a `TibrvMsg` could drift from
  the original bytes.
- **Decision**: For **live** in-session records the adapter keeps the **native** `TibrvMsg`
  reachable; republish re-sends the native message, so the on-bus result is byte-identical to today
  (the codec round-trip is not on the republish path). `NeutralMessage` is the cross-layer *view*
  used by the core/ledger/UI and by 002's storage, not the only retained form for live records. The
  field-tree-only limit applies solely to records *reconstructed from a saved 002 project*.
- **Rationale**: Satisfies FR-016/SC-007 without conflicting with 002's stored-scope boundary; the
  two are complementary, not contradictory (per spec `[CLARIFY]`).
- **Alternatives considered**: neutral-only retention for live records + reconstruct-on-republish —
  rejected, risks byte drift and regresses FR-016; store original wire bytes for every record —
  rejected, that is 002's explicitly out-of-scope raw-bytes blob and would bloat storage.

## R7. Multi-backend coexistence and global state (FR-013)

- **Decision**: Each `Transport` instance owns its lifecycle and (for RV) its queue/dispatcher; no
  mutable transport state is exposed through the port or held in shared core statics. The TIBCO
  `Tibrv.open()/close()` singleton remains an internal detail of `RendezvousTransport` (reference-
  counted there if multiple RV connections are active, as the current static `count` at `:94`
  **(verify)** already implies).
- **Rationale**: Lets Rendezvous and the loopback (and later EMS/NATS) run simultaneously without
  interference (FR-013, edge case "two backends loaded at once").
- **Alternatives considered**: a shared global transport manager — rejected, re-introduces the
  cross-backend leakage the spec forbids.

## R8. Test loopback adapter and broker-free testing (FR-011/FR-012)

- **Decision**: A `LoopbackTransport` (in `src/test`) implements the port in memory:
  `publish(NeutralMessage)` is delivered back to its own subscribers. `PluggabilityTest` registers it
  under a new kind and asserts a message flows into the same neutral-model/Record/ledger pipeline as
  Rendezvous with **zero** core/ledger/UI/RV-adapter edits (SC-005). Core tests (port, registry,
  `Connection`, `NeutralMessage`) run with the TIBCO jar absent (FR-011).
- **Rationale**: Proves pluggability *within this feature* (US3) and gives the broker-free, TIBCO-
  free test bed Principle III requires, before EMS/NATS exist.
- **Alternatives considered**: prove pluggability only via EMS/NATS later — rejected, leaves the seam
  unvalidated in this feature; mock the `Transport` interface ad hoc per test — rejected, the
  loopback doubles as the SC-005 proof artifact.

## R9. Legacy connections default to the Rendezvous kind (FR-015)

- **Decision**: The connection XML loader (`org.rvsnoop.Connections`, `toXML`/`fromXML` **(verify)**)
  reads a new optional `transport-kind` attribute; when absent (pre-existing projects) it defaults to
  `"rendezvous"`. New saves write the attribute.
- **Rationale**: Existing saved projects continue to work unchanged (FR-015, edge case "legacy
  project / saved connections").
- **Alternatives considered**: require migration of old projects — rejected, breaks the
  behaviour-preserving guarantee for existing users.

---

## Resolved unknowns summary

No outstanding NEEDS CLARIFICATION. The managed risks, in priority order: **R2** (single shared
`NeutralMessage` + single `Record` refactor — the 002↔004 convergence, dominant), **R3** (splitting
`RvConnection` model from driver), **R6** (live republish must not be forced through a lossy round-
trip), and **R7** (isolating TIBCO global state for multi-backend coexistence). R2 must be
coordinated with the 002 branch before either lands; R8's loopback adapter is the earliest way to
de-risk the port surface that 005/006 will depend on.
