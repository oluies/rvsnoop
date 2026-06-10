# Implementation Plan: Transport-Agnostic Messaging Core

**Branch**: `004-transport-abstraction` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/004-transport-abstraction/spec.md`

## Summary

Refactor the Rendezvous-specific messaging code behind a common **`Transport`** port
(connect / subscribe / publish / close) so messaging backends become pluggable per Constitution
Principle II (Rendezvous now; EMS and NATS in features 005/006). The change introduces four core
abstractions in the transport-agnostic core: a **`Transport` port**, a **`TransportRegistry`** that
resolves a connection's declared *transport kind* to an adapter at connect time, a **neutral
`Connection`** model that generalizes today's `rvsnoop.RvConnection`, and the single
**`NeutralMessage`** field-tree model *shared with feature 002* (not duplicated). A
**`RendezvousTransport`** adapter wraps the existing TIBCO RV code with **no observable behaviour
change**, and a minimal in-memory **loopback test adapter** proves pluggability. The record model
(`rvsnoop.Record`), the ledger, and the message-display / matcher / filter UI are decoupled from
`com.tibco.tibrv.*`; after this feature all TIBCO references are confined to the Rendezvous adapter
(and the serialization bridge it shares with 002), shrinking the TIBCO-touching surface from ~15
files to the adapter only.

Two structural realities of the codebase make this an architectural change rather than a mechanical
move: (1) `rvsnoop.Record` holds a live `com.tibco.tibrv.TibrvMsg` and derives subject / size /
detail from it — the *same* coupling feature 002 must break — so the `Record`-decoupling must be
done **once** and shared; and (2) `rvsnoop.RvConnection` is simultaneously the connection *model*,
the TIBCO transport *driver* (`TibrvRvdTransport`, `TibrvListener`, `Tibrv.open/close`), and a
`TibrvMsgCallback`, so generalizing it means splitting model from driver. The dominant project risk
is **convergence with feature 002** on the shared `NeutralMessage` and the shared `Record` refactor;
this plan establishes the landing order and the single-owner rule that keep 002 and 004 from
conflicting.

## Technical Context

**Language/Version**: Java (per feature 001: Java 17 toolchain). No new language features required;
the work is package/interface refactoring plus one adapter.

**Primary Dependencies**: **No new runtime dependency.** Existing: Guice (DI — wires the
`TransportRegistry` and adapter bindings), EventBus / `org.bushe` (`MessageReceivedEvent` stays the
capture hand-off), Glazed Lists (ledger `EventList<Record>` — unchanged by this feature), XOM
(connection persistence), and the proprietary TIBCO `com.tibco.tibrv.*` libraries (now confined to
the Rendezvous adapter). Shares `NeutralMessage` with feature 002 (one model, one owner).

**Storage**: N/A for this feature. Connection persistence (XOM project XML) gains a `transport-kind`
attribute defaulting to `rendezvous` for legacy projects (FR-015); on-disk project format/db4o vs
DuckDB is feature 002's concern.

**Testing**: JUnit 4.4. New tests for the `Transport` port, `TransportRegistry`, neutral
`Connection`, `NeutralMessage`, and the loopback adapter MUST run **without a live broker** and
**without the proprietary TIBCO libraries on the test classpath** (FR-011, Principle III). The
loopback adapter (FR-012) is the broker-free vehicle for exercising the capture pipeline end-to-end.

**Target Platform**: Cross-platform desktop JVM (Swing). No platform-specific code added.

**Project Type**: Single desktop-app project; touches `rvsnoop` (Record, RvConnection,
Marshaller, RecordSelection) and `org.rvsnoop` (tree nodes, matchers, ui) packages plus a new
`org.rvsnoop.transport` core package and an `org.rvsnoop.transport.rv` adapter package.

**Performance Goals**: No regression. The added indirection is one virtual dispatch per
connect / subscribe / publish and per inbound message conversion; capture throughput and UI
responsiveness MUST match the current version (SC-001). The live Rendezvous republish path MUST stay
byte-equivalent and MUST NOT be forced through a lossy field-tree round-trip (FR-016).

**Constraints**: Behaviour-preserving refactor — zero observable change to the Rendezvous
experience (connect, subscribe, capture, ordering, field-tree display, filter/search, copy/paste,
republish) (SC-001/SC-007). Additive extension — registering a new backend changes no core, ledger,
UI, or other adapter (FR-005/SC-005). Offline/broker-free tests (FR-011). No new copyleft
dependency (Principle I).

**Scale/Scope**: New `org.rvsnoop.transport` core (port + registry + neutral `Connection` + shared
`NeutralMessage`) + an `org.rvsnoop.transport.rv` Rendezvous adapter wrapping the existing TIBCO
code + a test loopback adapter; modify the ~15 TIBCO-touching files to read the neutral model;
re-point Guice wiring and the connection XML loader. Roughly the same blast radius as 002's
`Record`-decoupling, with which it MUST converge.

**NEEDS CLARIFICATION**: none outstanding (resolved in spec Clarifications 2026-06-09). The two
`[CLARIFY]`-flagged items in the spec (002↔004 convergence; live-republish vs stored-losslessness
boundary) are cross-feature **coordination** decisions with a recommended default, not unresolved
spec ambiguities; they are tracked in Complexity Tracking.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance | No new dependency; **no copyleft** added. The proprietary TIBCO jar is *further* isolated (confined to one adapter), not committed, and stays externalized per Principle I. New files carry the ASL 2.0 header. | ✅ PASS (improves isolation) |
| II. Transport-Agnostic Core | This feature **is** the direct implementation of Principle II: it creates the common connect/subscribe/publish/close abstraction, makes record model / ledger / matchers / UI depend on no specific messaging system, and makes backends additive (new adapter = no core/UI change). | ✅ PASS (fulfils the principle) |
| III. Tests for Domain & Transport Logic | The port, registry, neutral `Connection`, `NeutralMessage`, and the loopback + Rendezvous adapters get JUnit tests that run without a live broker (FR-011/FR-012); the neutral model is what makes broker-free, TIBCO-free core tests possible. | ✅ PASS (advances it) |
| IV. Reproducible, Automated Build & CI | Inherits feature 001's Gradle/CI. No build-tool change here; the new packages compile and test in the same offline pipeline. The TIBCO-free test set can run even where the proprietary jar is absent in CI. | ✅ PASS (depends on 001) |
| V. Dependency Currency & Supply-Chain | Adds **zero** dependencies; reduces coupling to the proprietary lib. One pinned version per lib is unchanged. | ✅ PASS (net reduction) |

**Gate result: PASS** (this feature is the concrete realization of Principle II). Risks — chiefly the
cross-feature convergence with 002 — are tracked in Complexity Tracking, none blocks the gate.

## Project Structure

### Documentation (this feature)

```text
specs/004-transport-abstraction/
├── plan.md            # This file
├── research.md        # Phase 0 output
├── data-model.md      # Phase 1 output
├── quickstart.md      # Phase 1 output
└── contracts/
    └── transport-port-contract.md
```

### Source Code (repository root)

```text
# New — transport-agnostic core (no messaging-library types)
src/main/org/rvsnoop/transport/Transport.java               # the port: connect/subscribe/publish/close
src/main/org/rvsnoop/transport/Subscription.java            # handle returned by subscribe(); closeable
src/main/org/rvsnoop/transport/TransportException.java      # neutral error type (no TIBCO leakage, FR-010)
src/main/org/rvsnoop/transport/TransportRegistry.java       # kind -> adapter resolution (FR-005)
src/main/org/rvsnoop/transport/TransportFactory.java        # SPI a backend implements + registers
src/main/org/rvsnoop/transport/Connection.java              # neutral connection model (generalizes RvConnection, FR-004)
src/main/org/rvsnoop/transport/TransportKind.java           # the declared-kind value (e.g. "rendezvous")
src/main/org/rvsnoop/message/NeutralMessage.java            # SHARED with 002 — single model, single owner (FR-003/FR-014)
src/main/org/rvsnoop/message/NeutralField.java              # one field node (name/type/value/children)

# New — Rendezvous adapter (the ONLY place com.tibco.tibrv.* survives, FR-007)
src/main/org/rvsnoop/transport/rv/RendezvousTransport.java        # implements Transport; wraps existing TIBCO code (FR-006)
src/main/org/rvsnoop/transport/rv/RendezvousTransportFactory.java # registers kind "rendezvous"
src/main/org/rvsnoop/transport/rv/RendezvousConnectionParams.java # RV-specific service/network/daemon (moved out of core)
src/main/org/rvsnoop/transport/rv/TibrvMessageCodec.java          # native TibrvMsg <-> NeutralMessage (FR-008); shared bridge with 002

# New — test loopback adapter + tests (broker-free, TIBCO-free)
src/test/org/rvsnoop/transport/LoopbackTransport.java             # in-memory adapter proving pluggability (FR-012)
src/test/org/rvsnoop/transport/LoopbackTransportFactory.java
src/test/org/rvsnoop/transport/TransportRegistryTest.java
src/test/org/rvsnoop/transport/PluggabilityTest.java              # add-a-backend-without-core-change (SC-005)
src/test/org/rvsnoop/message/NeutralMessageTest.java
src/test/org/rvsnoop/transport/rv/TibrvMessageCodecTest.java      # native<->neutral round-trip (needs TIBCO libs; tagged)

# Modified — decouple core from com.tibco.tibrv.* (FR-002/FR-007); read NeutralMessage
src/main/rvsnoop/Record.java                  # wrap NeutralMessage instead of TibrvMsg (shared with 002)
src/main/rvsnoop/RvConnection.java            # split: neutral model -> core Connection; TIBCO driver -> RendezvousTransport
src/main/rvsnoop/Marshaller.java              # marshal via NeutralMessage / adapter codec, not TibrvMsg
src/main/rvsnoop/RecordSelection.java         # copy/paste via neutral model + adapter (re)serialization
src/main/org/rvsnoop/TibrvUtils.java          # move TIBCO helpers into the rv adapter package
src/main/org/rvsnoop/RvMessageTreeNode.java   # render from NeutralField, not TibrvMsg
src/main/org/rvsnoop/RvFieldTreeNode.java     # render from NeutralField, not TibrvMsgField
src/main/org/rvsnoop/AeMessageTreeNode.java   # render from NeutralMessage (AE/ActiveEnterprise view)
src/main/org/rvsnoop/matchers/DataAccessor.java        # read message data through NeutralMessage
src/main/org/rvsnoop/ui/MainFrame.java                 # drop direct TIBCO imports; use Connection/Transport
src/main/org/rvsnoop/ui/RecordLedgerTable.java         # render via neutral model
src/main/rvsnoop/ui/RvDetailsPanel.java                # detail tree from NeutralMessage
src/main/rvsnoop/ui/UIUtils.java                       # remove TIBCO-typed helpers from shared UI util
src/main/rvsnoop/actions/PauseAllConnections.java      # operate via Transport (pauseQueue/resumeQueue behind port)
src/main/org/rvsnoop/actions/Paste.java                # paste via neutral model + adapter
src/main/org/rvsnoop/Connections.java                  # hold neutral Connection list; persist transport-kind
src/main/org/rvsnoop/ui/RvSnoopApplication.java        # Guice: bind TransportRegistry + register adapters (additive)
gradle/libs.versions.toml + build.gradle.kts (feature 001)  # TIBCO-free test source set / tag; no new lib
```

**Structure Decision**: Introduce an `org.rvsnoop.transport` core package holding the messaging-
library-free port surface (`Transport`, `Subscription`, `TransportException`, `TransportRegistry`,
`TransportFactory`, neutral `Connection`, `TransportKind`) plus the shared `org.rvsnoop.message`
(`NeutralMessage` / `NeutralField`). The Rendezvous backend lives in `org.rvsnoop.transport.rv` and
is the **sole** module importing `com.tibco.tibrv.*`; it owns the native↔neutral codec
(`TibrvMessageCodec`, the bridge shared with feature 002) and the RV-specific connection params.
`rvsnoop.RvConnection` is split: its *model* aspect (description, subjects, identity) folds into the
neutral `Connection`; its *driver* aspect (`Tibrv.open/close`, `TibrvRvdTransport`, listeners,
`TibrvMsgCallback`) moves into `RendezvousTransport`. `rvsnoop.Record` wraps `NeutralMessage`
instead of `TibrvMsg`. The `TransportRegistry` is a Guice-bound singleton populated by adapter
`TransportFactory` bindings (additive: a new backend contributes one binding). The loopback adapter
lives under `src/test` because it ships only as a test/proof vehicle, not production code.

## Complexity Tracking

> Risks/justifications; none blocks the gate, but the 002 convergence item is the dominant risk and
> must be actively coordinated.

| Item | Why it arises | Handling / alternative rejected |
|------|---------------|---------------------------------|
| **002 ↔ 004 convergence on `NeutralMessage` + the `Record` refactor** (dominant risk) | BOTH features decouple `rvsnoop.Record` from `TibrvMsg` and BOTH introduce a neutral message model. Implemented independently they collide (two models, two divergent Record rewrites) — see spec `[CLARIFY]`. | Single-owner rule: exactly **one** `NeutralMessage` (`org.rvsnoop.message`) and **one** `Record` refactor, done once and shared. Recommended landing order: **004 defines the port + `NeutralMessage` + the `TibrvMessageCodec` bridge; 002 consumes them** for persistence. The shared surface (NeutralMessage, NeutralField, the codec, Record's new shape) is the explicit merge contract between the branches. Alternative (each feature ships its own model, reconcile later) rejected — guarantees a painful, regression-prone merge and violates FR-014/SC-004. |
| **`RvConnection` is model + driver + callback in one class** | `rvsnoop.RvConnection` is the connection model, holds the live `TibrvRvdTransport`, calls `Tibrv.open/close`, manages listeners/queue, and *is* a `TibrvMsgCallback`. Generalizing it (FR-004) means separating concerns that are currently fused. | Split into a neutral `Connection` (model/identity/subjects/kind + params) and a `RendezvousTransport` (the driver) that the registry instantiates per kind. The `TibrvMsgCallback`/`MessageReceivedEvent` hand-off moves into the adapter, which emits `NeutralMessage`. Alternative (leave RvConnection whole, add an interface on top) rejected — it leaves TIBCO types in the core, failing FR-002/FR-007. |
| **Static/global TIBCO state (`Tibrv.open/close`, static pause/resume queue)** | `RvConnection` uses static `Tibrv.open()/close()` and a shared static queue with static `pauseQueue()/resumeQueue()`; two adapters loaded at once must not leak this global state (FR-013, edge case). | The adapter owns its own lifecycle/queue; the static RV singleton stays *inside* `RendezvousTransport`, never exposed through the port. Pause/resume become port operations dispatched to the owning adapter. Alternative (keep static globals reachable from core) rejected — breaks FR-013 multi-backend coexistence. |
| **Byte-equivalent live republish vs. field-tree-only stored losslessness** | FR-016 requires byte-equivalent *live* Rendezvous republish; feature 002 declares byte-exact *stored* reproduction out of scope (field-tree only). Risk: routing the live path through a lossy neutral round-trip would break republish — see spec `[CLARIFY]`. | The live in-session path keeps the **native** `TibrvMsg` reachable inside the adapter (the neutral model is the cross-layer view, not the only retained form for live records); republish re-uses the native message, not a reconstructed one. The field-tree-only limit applies to messages rebuilt from a *saved* 002 project. Phase 0 confirms the neutral model never *forces* the live path through reconstruction. Alternative (neutral-only retention for live records) rejected — would regress FR-016/SC-007. |
| **~15 files reference `com.tibco.tibrv.*`, several in UI** | Decoupling touches record model, marshaller, copy/paste selection, four tree-node renderers, the matcher data accessor, and several Swing classes — a wide blast radius for a "no behaviour change" guarantee. | Drive every touched file to read `NeutralMessage`/`NeutralField`; move TIBCO-typed helpers (`TibrvUtils`, UIUtils fragments) into the adapter package. Lean on the broker-free core test set (FR-011) + the loopback adapter (FR-012) to catch regressions without a broker. Alternative (big-bang rewrite of the RV integration) rejected — out of scope; this is a *wrap*, not a rewrite (FR-006). |
| **Prerequisite for 005 (EMS) and 006 (NATS)** | 005/006 add adapters against this port; if the port surface is wrong, both inherit the flaw. | The port is validated *here* by two independent adapters (Rendezvous + loopback) before 005/006 exist (US3/SC-005), so the seam is proven pluggable, not assumed. The contract doc fixes the surface 005/006 build against. |
| **Adapter test needs the proprietary jar** | `TibrvMessageCodecTest` (native↔neutral) needs the TIBCO libs, which CI may not have (Principle I: never committed). | Tag/segregate the TIBCO-dependent test from the broker-free core test set so CI runs the core suite offline (FR-011) and the codec test runs only where the externalized jar is present. Alternative (commit the jar) rejected — violates Principle I. |
