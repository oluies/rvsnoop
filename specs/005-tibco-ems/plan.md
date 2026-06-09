# Implementation Plan: TIBCO EMS Transport

**Branch**: `005-tibco-ems` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/005-tibco-ems/spec.md`

## Summary

Add a **TIBCO Enterprise Message Service (EMS)** transport adapter behind the feature-004 transport
abstraction, making EMS a second backend alongside Rendezvous. EMS is **JMS-based**, so the adapter
maps RvSnoop's connection/subscription/record concepts onto JMS: an EMS connection wraps a JMS
`Connection`/`Session`, a subscription wraps a `MessageConsumer` on a `Destination` (topic **or**
queue, topic default), and each inbound JMS `Message` is converted to the **shared transport-neutral
field-tree model** (`NeutralMessage`, defined by 004/002) — standard JMS headers and user properties
become named fields; the body is mapped per JMS body type (text/bytes/map/stream/object). The
proprietary TIBCO EMS client library (`tibjms.jar` + companions) is **never committed**; it is
externalized via the same provisioning pattern as the Rendezvous jars (build property + secured CI),
and all EMS *transport logic* is tested **without a live broker** using an in-process non-TIBCO JMS
test double, with the real EMS provider exercised only behind an opt-in, environment-gated
integration profile. Two structural realities drive the risks below: this feature is **strictly
downstream of 004** (the port, the registry, and the neutral model must exist first), and the JMS
client API surface that the adapter codes against must be obtainable **without** committing the
proprietary jar (so tests compile and run against a standard `javax.jms`/`jakarta.jms` API).

## Technical Context

**Language/Version**: Java (per feature 001: Java 17 toolchain). New code is pure JVM; no native
libraries are introduced by this feature.

**Primary Dependencies**: **API (compile/test, committed, permissive):** the JMS API
(`javax.jms`/`jakarta.jms`) plus an in-process non-TIBCO JMS test double (an embeddable Apache-2.0
broker such as ActiveMQ Artemis, or a hand-rolled mock — see research R3) for broker-free tests.
**Provider (runtime/integration, proprietary, externalized):** the TIBCO EMS client jar
(`tibjms.jar` and any companions), supplied like the Rendezvous jars and **never committed**.
**Reused, unchanged:** feature 004's transport port + registry + `NeutralMessage`; Guice (adapter
binding), EventBus (message-received events), Glazed Lists ledger, the record table/filter/search UI.

**Storage**: N/A for this feature. Captured EMS records flow into the existing trace/ledger and, if
feature 002 is present, persist as `NeutralMessage` through the unchanged `ProjectStore` (no
EMS-specific persistence).

**Testing**: JUnit 4.4. EMS transport tests (connection lifecycle, subscription, JMS→neutral
conversion, error handling) run with **no live EMS broker and without the proprietary TIBCO jar** on
the classpath — they exercise the JMS API through the in-process test double (FR-012). The real EMS
provider is exercised only behind an opt-in `ems-integration` profile, skipped by default (FR-011).

**Target Platform**: Cross-platform desktop JVM. EMS is reached over TCP to an EMS server; no
OS-specific behaviour is added.

**Project Type**: Single desktop-app project. New code is an EMS transport adapter package; the core
(`org.rvsnoop` record/ledger/UI, `rvsnoop.Record`) is **not** modified to be EMS-aware — it consumes
the neutral model and the port from 004.

**Performance Goals**: Sustain a high-rate EMS subscription feeding the ledger without dropping
acknowledged messages and without blocking the UI thread (delivery handled on the JMS provider's
callback/listener thread, then handed to the existing event pipeline), matching the responsiveness
of the Rendezvous path.

**Constraints**: Additive and behaviour-preserving for Rendezvous and persistence (FR-015); no new
project file format; proprietary jar externalized and never committed (FR-010, Principle I);
broker-free default test suite (FR-011/FR-012, Principle III); queue tracing must not silently
consume messages (FR-013).

**Scale/Scope**: An `EmsTransport` adapter implementing the 004 port; an EMS connection/subscription
model (transport-specific parameters held by the adapter); a `JmsMessageConverter` (JMS→neutral); a
runtime-availability guard for the absent provider jar; the build/CI wiring to externalize the EMS
jar and gate the integration profile. The core record/ledger/UI is untouched.

**NEEDS CLARIFICATION**: none outstanding. The three consequential decisions (EMS jar
licensing/externalization, JMS↔neutral mapping fidelity, broker-free testing strategy) are resolved
to informed defaults in the spec Clarifications/Assumptions and in Phase 0 research; they are flagged
`[CLARIFY]` there for maintainer confirmation, not left as blocking unknowns.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance | The EMS client jar is **proprietary** and is **never committed**; it is externalized via a build property + secured CI fetch, exactly like the Rendezvous jars (FR-010/FR-014). Committed/redistributed additions (JMS API, test broker) are Apache-2.0-compatible / no new copyleft. New files carry the ASL 2.0 header. | ✅ PASS (mirrors RV-jar handling) |
| II. Transport-Agnostic Core | The EMS adapter plugs into the 004 port and registry **additively**; it introduces **no** EMS-specific concept into the core record model, ledger, or UI (FR-001/FR-015). This is exactly the pluggable-backend story Principle II exists for. | ✅ PASS (exercises the abstraction) |
| III. Tests for Domain & Transport Logic | All EMS transport logic is tested **without a live broker and without the proprietary jar**, via an in-process JMS test double (FR-011/FR-012; SC-004). The real provider is opt-in/skipped by default. | ✅ PASS |
| IV. Reproducible, Automated Build & CI | Inherits feature 001: the EMS jar is declared as an externalized dependency (pinned), the default build/test runs offline without it, and CI provisions it securely only for the opt-in integration stage (FR-010/FR-011). | ✅ PASS (depends on 001) |
| V. Dependency Currency & Supply-Chain | One pinned EMS jar version; committed additions (JMS API, test broker) are pinned single versions in the catalog and Dependabot-tracked; each addition is justified (JMS API to code the adapter; test double to satisfy Principle III) and avoids redundancy. | ✅ PASS (depends on 001 catalog) |

**Gate result: PASS.** No principle is violated. The substantive risks are *cross-feature
sequencing* (004 must land first; 001 owns the build/provisioning) and the *proprietary-jar
provisioning + broker-free testability* mechanics — tracked in Complexity Tracking, not gate
failures. These DRAFT artifacts are authored without a build environment (no Gradle/JDK17/network/
TIBCO EMS jar/live broker) and are therefore **unverified**.

## Project Structure

### Documentation (this feature)

```text
specs/005-tibco-ems/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/
│   └── ems-transport-contract.md   # the EMS transport-adapter contract
└── checklists/          # (requirements checklist, if generated)
```

### Source Code (repository root)

Concrete paths. The EMS adapter lives in a new `org.rvsnoop.transport.ems` package (final package
name confirmed against feature 004's adapter package convention). **No core file is modified** to be
EMS-aware; the only non-adapter touch points are the additive Guice binding and the build files.

```text
# New (EMS transport adapter — all references to the EMS/JMS API confined here, per Principle II)
src/main/org/rvsnoop/transport/ems/EmsTransport.java          # implements the 004 transport port for EMS
src/main/org/rvsnoop/transport/ems/EmsConnection.java         # EMS connection params (server URL, credentials, client id)
src/main/org/rvsnoop/transport/ems/EmsSubscription.java       # destination (topic|queue), selector, observe/consume mode
src/main/org/rvsnoop/transport/ems/EmsDestination.java        # topic|queue value type (name + kind)
src/main/org/rvsnoop/transport/ems/JmsMessageConverter.java   # JMS Message -> shared NeutralMessage (headers/properties/body)
src/main/org/rvsnoop/transport/ems/EmsProviderAvailability.java # runtime guard: is tibjms on the path? clear message if not (FR-016)
src/main/org/rvsnoop/transport/ems/EmsTransportModule.java    # Guice module contributing the EMS adapter binding (additive)

src/test/org/rvsnoop/transport/ems/EmsTransportTest.java          # lifecycle (connect/stop) against JMS test double
src/test/org/rvsnoop/transport/ems/EmsSubscriptionTest.java       # topic + queue subscription, observe-not-consume default
src/test/org/rvsnoop/transport/ems/JmsMessageConverterTest.java   # all 5 JMS body kinds -> neutral field tree (SC-003)
src/test/org/rvsnoop/transport/ems/EmsErrorHandlingTest.java      # unreachable/auth/disconnect/missing-lib (SC-007)
src/test/org/rvsnoop/transport/ems/support/FakeJmsProvider.java   # in-process non-TIBCO JMS test double (or Artemis harness)

# Modified (additive only; no behaviour change to existing transports)
src/main/.../TransportRegistry wiring (from 004)   # register "ems" kind -> EmsTransport (additive; exact file owned by 004)
gradle/libs.versions.toml                          # add JMS API + test broker (pinned); declare externalized EMS jar (feature 001)
build.gradle.kts                                   # externalized EMS jar property; opt-in `ems-integration` test profile (feature 001)
.github/workflows/*.yml                            # secured EMS jar provisioning for the integration stage only (feature 001)
```

**Structure Decision**: Implement the EMS backend as a self-contained **transport adapter** behind
the feature-004 port (Principle II), confined to `org.rvsnoop.transport.ems`, so that **every**
reference to the JMS/EMS API stays inside the adapter and the core record model/ledger/UI remain
transport-agnostic (FR-001/FR-002 of 004). The adapter is contributed to the transport **registry**
via an additive Guice module binding under the kind `"ems"`; no core, UI, or Rendezvous-adapter code
changes. The `JmsMessageConverter` performs inbound JMS→neutral conversion (the adapter owns the
conversion knowledge, per 004 FR-008). An `EmsProviderAvailability` guard gives a clear
"library must be provisioned" message when the proprietary jar is absent at runtime (FR-016) while
keeping other transports usable. The build files (owned by feature 001) declare the **committed,
permissive** API/test dependencies in the version catalog and the **externalized, proprietary** EMS
jar via a build property, gating the real-provider integration tests behind an opt-in profile.

## Complexity Tracking

> Risks/justifications. None blocks the Constitution gate, but each needs active management; the
> cross-feature ones are the dominant risks for this feature.

| Item | Why it arises | Handling / alternative rejected |
|------|---------------|---------------------------------|
| **Hard dependency on feature 004** | The EMS adapter targets 004's transport port, registry, and the shared `NeutralMessage`. None of these exist until 004 lands, so the adapter's exact plug-in surface (method signatures, registration mechanism) is **unverifiable** now. | Sequence **004 before 005** (spec Assumption). This plan codes against 004's *intended* surface (connect/subscribe/publish/close + a registry kind + neutral conversion in the adapter). Treat the port signatures as **provisional** until 004 is authoritative; re-check the Constitution gate and contract after 004 merges. Alternative (define an EMS-local abstraction) rejected — it would duplicate/compete with 004 and violate Principle II. |
| **Dependency on feature 001 for build/provisioning** | Declaring the externalized EMS jar, the committed JMS-API/test-broker deps, the pinned versions, and the opt-in integration profile all live in the Gradle build + CI that feature 001 owns. Authored here without a build environment. | Inherit 001's externalization pattern (build property → local/secured path; CI secured fetch). The catalog entries and profile are specified here but **owned and verified by 001**. Until 001 is authoritative, the wiring is **unverified**. Alternative (commit the jar / hard-code a path) rejected — violates Principles I and IV. |
| **Proprietary EMS jar must never be committed, yet the adapter must compile** | The adapter codes against the JMS/EMS API; if that API is only inside the proprietary `tibjms.jar`, compiling/testing without the jar is impossible — colliding with FR-010/FR-011. | Code the adapter against the **standard JMS API** (`javax.jms`/`jakarta.jms`), which is permissively licensed and committable, so compile + broker-free tests need only the API + a test double, never the proprietary provider (research R1/R2/R3). EMS-specific niceties (e.g. `TibjmsConnectionFactory`) are reached **reflectively/by configuration at runtime** so they don't pull the proprietary type onto the compile classpath. Alternative (compile against `tibjms.jar`) rejected — re-couples the build to the proprietary jar and breaks FR-011. |
| **Broker-free testing of provider-specific behaviour** | Principle III/FR-012 require the suite to pass with no live broker; but some EMS behaviour (real auth, real reconnect) only manifests against the actual provider. | Test all *transport logic* against the JMS API via an in-process test double (default suite); gate *real-provider* behaviour behind an opt-in `ems-integration` profile, skipped by default (research R3). Decide mock-vs-embedded-Artemis for the double in Phase 0; flagged `[CLARIFY]`. Alternative (require a live broker for the suite) rejected — violates Principle III. |
| **JMS body-type → neutral field-tree fidelity** | JMS has five distinct body kinds (text/bytes/map/stream/object) plus headers/properties; the neutral model must capture all without the proprietary lib to read them back, and an uninterpretable body must not crash the pipeline (FR-005/FR-006). | The converter maps each kind explicitly (text→text field, bytes→raw-bytes field, map→nested fields, stream→ordered fields, object→opaque raw bytes + marker, **no Java deserialization**); unknown/failed bodies fall back to raw-bytes-with-marker (research R4). Field-tree losslessness only; byte-exact republish out of scope (consistent with 002). Object-body policy and exact header set flagged `[CLARIFY]`. Alternative (deserialize object bodies) rejected — security/classpath risk and re-couples reading. |
| **Queue tracing must not drain production queues** | Consuming a queue removes its messages; a tracing tool must not silently destroy traffic (FR-013, edge case). | Default to an **observe-without-consuming** mode (queue browse / non-destructive); a consuming mode requires explicit user opt-in (research R5). Browser semantics differ from a live consumer (snapshot vs. live feed) — documented and flagged `[CLARIFY]`. Alternative (always consume) rejected — destroys production data; (never support queues) rejected — US2 requires them. |
</content>
</invoke>
