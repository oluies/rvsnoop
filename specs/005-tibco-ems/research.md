# Phase 0 Research: TIBCO EMS Transport

**Date**: 2026-06-09 · **Feature**: 005-tibco-ems

Resolves the technical unknowns behind the EMS transport adapter. Items marked **(verify)** are
best-known and must be confirmed in a real build environment — no Gradle/JDK17/network/TIBCO EMS jar
or live EMS broker was available when authoring; coordinates such as exact jar names, version numbers,
and class names are stated to the best available knowledge and must be checked. Items flagged
**[CLARIFY]** are informed defaults carried from the spec that the maintainer should confirm.

---

## R1. EMS = JMS: code against the JMS API, not the proprietary client (FR-001, FR-005, FR-010/011)

- **Decision**: Treat TIBCO EMS as a **JMS provider** and write the adapter against the **standard
  JMS API** (`javax.jms` / `jakarta.jms` — package choice per the EMS client version, see R7). The
  adapter obtains a JMS `ConnectionFactory` for the EMS server, creates a `Connection`, one or more
  `Session`s, resolves `Destination`s, and attaches `MessageConsumer`/`QueueBrowser`s. Only the
  *factory creation* step is EMS-specific (`com.tibco.tibjms.TibjmsConnectionFactory` or JNDI lookup);
  everything else is plain JMS.
- **Rationale**: The JMS API is a stable, permissively licensed, **committable** surface, so the
  adapter compiles and the broker-free tests run with only the API + a test double on the classpath —
  the proprietary `tibjms.jar` is needed only at runtime/integration (satisfies FR-010/FR-011). This
  is the standard way to integrate EMS and keeps EMS-specific code to a single seam.
- **EMS-specific factory without compile coupling**: reach `TibjmsConnectionFactory` **reflectively**
  or via configuration/JNDI at runtime so the proprietary type never lands on the compile classpath.
  **(verify the exact factory class/JNDI name for the pinned EMS version)**
- **Alternatives considered**: compile directly against `tibjms.jar` (rejected — re-couples the build
  to the proprietary jar, breaks FR-011 broker-free/jar-free build); abstract over a home-grown
  messaging interface instead of JMS (rejected — JMS *is* the natural abstraction EMS implements;
  re-inventing it adds no value and loses tooling/test-double compatibility).

## R2. Plugging into the feature-004 transport port (FR-001, FR-015) — cross-feature dependency

- **Decision**: Implement `EmsTransport` as an adapter behind feature 004's transport **port**
  (connect / subscribe / publish-or-receive / close) and register it in 004's **registry** under the
  transport kind `"ems"` via an additive Guice binding. Inbound conversion (JMS → `NeutralMessage`)
  happens **inside the adapter** (per 004 FR-008). The core record model, ledger, and UI are not
  touched.
- **Rationale**: Principle II — EMS becomes a pluggable backend with zero core changes; this is the
  scenario 004 was built to enable (its US3 / test adapter prove the seam).
- **⚠ Risk / sequencing (validate after 004 lands)**: the port's exact method signatures, the
  registry registration mechanism, the neutral-connection model, and `NeutralMessage`'s API are
  **owned by 004 and not verifiable here**. This plan codes against 004's *intended* surface; once 004
  is authoritative, re-check the adapter signatures, the contract, and the Constitution gate. **004
  MUST land before 005.** **(verify against 004's delivered port)**
- **Alternatives considered**: define an EMS-local connection/subscription abstraction (rejected —
  duplicates/competes with 004, violates Principle II and 004 FR-014's "exactly one" intent).

## R3. Broker-free testing strategy (FR-011, FR-012, SC-004) — **[CLARIFY]**

- **Decision**: Test all EMS *transport logic* (lifecycle, subscription management, conversion, error
  paths) against the **JMS API** using an **in-process non-TIBCO JMS test double**, so the default
  suite needs neither a live broker nor the proprietary jar (Principle III). Real-provider behaviour is
  exercised only behind an **opt-in, environment-gated `ems-integration` profile, skipped by default**.
- **Test-double options (decide in implementation, [CLARIFY] which)**:
  - **(a) Embeddable Apache-2.0 JMS broker** — Apache **ActiveMQ Artemis** can run embedded in-process
    and speaks the JMS API, giving high-fidelity topic/queue/selector/browse behaviour. License:
    Apache-2.0 (Principle I/V OK). Heavier test dependency. **(verify embeddable-broker artifact +
    version + that it is test-scope only)**
  - **(b) Hand-rolled JMS mock/fake** — minimal in-process implementations of the `javax.jms`
    interfaces the adapter uses (Connection/Session/MessageConsumer/QueueBrowser/the five Message
    subtypes), or a mocking library (e.g. Mockito) driving them. Zero broker dependency, full control,
    but lower fidelity (selector/browse semantics are simulated, not real).
- **Recommended default (verify with maintainer)**: **(b)** for unit-level converter/lifecycle tests
  (fast, no extra runtime), **optionally (a)** for a small set of behavioural tests if real
  topic/queue/browse semantics need exercising — both still broker-free and jar-free.
- **Rationale**: Satisfies Principle III and FR-012 without the proprietary provider; keeps the default
  pipeline offline (Principle IV). The split isolates "does our logic call JMS correctly" (always run)
  from "does the real EMS provider behave" (opt-in).
- **Alternatives considered**: require a live EMS broker for the suite (rejected — violates Principle
  III); mock at our own port level only (rejected — wouldn't exercise the JMS→neutral conversion that
  is the feature's core risk).

## R4. JMS message → neutral field-tree conversion (FR-005, FR-006, SC-003) — **[CLARIFY]** mapping

- **Decision**: `JmsMessageConverter` maps each inbound JMS `Message` to the shared `NeutralMessage`
  field tree as follows:
  - **Standard JMS headers** (`JMSMessageID`, `JMSTimestamp`, `JMSCorrelationID`, `JMSDeliveryMode`,
    `JMSRedelivered`, `JMSType`, `JMSExpiration`, `JMSPriority`, `JMSDestination`, `JMSReplyTo`) →
    named fields under a `headers` subtree. **(verify exact header set to capture)**
  - **User properties** (`getPropertyNames()`) → named fields under a `properties` subtree, each typed
    by its JMS property type (boolean/byte/short/int/long/float/double/string).
  - **Body by JMS body type**:
    - `TextMessage` → a single text field.
    - `BytesMessage` → a raw-bytes field.
    - `MapMessage` → nested named fields (one per map entry, typed).
    - `StreamMessage` → ordered fields (preserving stream order).
    - `ObjectMessage` → **opaque raw bytes with a marker**; **no `getObject()` / Java
      deserialization** (security: avoid arbitrary class loading; also avoids needing the producing
      app's classes). **[CLARIFY] object-body policy** — confirm raw-bytes-with-marker (the safe
      default) vs. attempting structured extraction.
  - **Core fields** (subject/destination, timestamp, type, originating connection, sequence) populated
    from the JMS destination + headers + the adapter's connection identity + a monotonic sequence,
    consistent with how RV records expose them (FR-007).
- **Uninterpretable / unknown body** → captured as **raw bytes with a marker** rather than dropped;
  the converter never throws into the receiving pipeline (FR-006, edge case).
- **Rationale**: Field-tree-lossless capture without the proprietary lib to read it back (FR-005);
  resilient to odd/large/empty/unknown bodies (edge cases). **Byte-exact reproduction of the original
  JMS wire form is out of scope**, consistent with feature 002.
- **Alternatives considered**: deserialize `ObjectMessage` payloads (rejected — class-loading/security
  risk, classpath coupling); store only headers/properties and drop bodies (rejected — lossy, fails
  SC-003); store original wire bytes for republish (rejected — out of scope, consistent with 002).

## R5. Topic vs. queue, and observe-without-consuming for queues (FR-003, FR-013, SC-002) — **[CLARIFY]**

- **Decision**: Support both **topic** (pub/sub) and **queue** (point-to-point) destinations, with
  **topic as the default** new-subscription kind (mirrors today's RV subject experience). For **queues**,
  default to an **observe-without-consuming** mode using a JMS **`QueueBrowser`** (non-destructive);
  a **consuming** mode (a real `MessageConsumer` that acknowledges/removes) requires **explicit user
  opt-in** (FR-013).
- **Caveat (document, [CLARIFY])**: a `QueueBrowser` is a **snapshot** of currently-enqueued messages,
  not a live tail; semantics differ from a topic subscription's live feed. Whether "observe a queue"
  should mean *browse the current contents*, *poll/refresh the browse*, or *non-acknowledging
  consume* is the precise behaviour to confirm. The safe, non-destructive default is browse. **(verify
  EMS QueueBrowser behaviour / any EMS-specific non-destructive consume option)**
- **Rationale**: A tracing tool must never silently drain a production queue (FR-013); browse is the
  guaranteed non-destructive option in standard JMS.
- **Alternatives considered**: always use a consuming `MessageConsumer` (rejected — destroys queued
  messages, violates FR-013); a transacted/rolled-back consumer to "peek" (rejected for the default —
  more complex, redelivery side-effects; could be the opt-in consuming mode's basis).

## R6. Connection lifecycle, threading, and error handling (FR-002, FR-008, FR-009; SC-007)

- **Decision**: Map RvSnoop's start/stop lifecycle onto JMS: **start** = create `Connection` from the
  factory, set an `ExceptionListener`, create `Session`(s) and consumer(s)/browser(s), then
  `Connection.start()`; **stop/remove** = close consumers, sessions, and the connection to **release
  provider resources** (FR-009). Inbound messages arrive on the JMS provider's delivery thread (via a
  `MessageListener`); the adapter converts and hands the record to the existing event pipeline
  (matching the RV path's hand-off), keeping conversion off the UI thread.
- **Error handling**: surface failures through 004's error path with clear, actionable messages —
  unreachable server / wrong address, **authentication failure**, and **mid-trace disconnect** (caught
  via the `ExceptionListener`) leave the connection in a stopped/error state without crashing or
  corrupting the trace (FR-008, edge cases; SC-007). Use a **bounded connect timeout** so a bad
  address does not hang indefinitely. **(verify EMS connect-timeout property name)**
- **Rationale**: Standard JMS lifecycle + `ExceptionListener` gives deterministic, testable
  start/stop/failure semantics (the test double can inject failures), satisfying SC-007 broker-free.
- **Alternatives considered**: synchronous `receive()` polling loops (rejected — needs extra threads,
  worse shutdown semantics than listener-based delivery).

## R7. JMS API package: `javax.jms` vs `jakarta.jms` (FR-014; Principle V) — **(verify)**

- **Decision**: Use the JMS API **namespace that the pinned TIBCO EMS client version targets**.
  Historically EMS clients use `javax.jms` (JMS 1.1/2.0). Newer EMS releases may target
  `jakarta.jms`. Pin **one** API artifact matching the chosen EMS jar, in the version catalog (feature
  001), Dependabot-tracked. **(verify the namespace for the EMS version to be pinned)**
- **Rationale**: Principle V — exactly one JMS-API version on the build path; it must match the
  proprietary client to avoid a runtime split-package/namespace mismatch.
- **Alternatives considered**: shade/relocate, or support both namespaces (rejected — unnecessary
  complexity; pick the one the pinned EMS client uses).

## R8. Proprietary EMS jar externalization & CI provisioning (FR-010, FR-014; Principles I/IV) — **[CLARIFY]**

- **Decision**: The TIBCO EMS client jar(s) — `tibjms.jar` and any companion jars **(verify the exact
  jar set for the pinned version)** — are **never committed**. They are supplied via the **same
  external-provisioning pattern as the Rendezvous jars**: a build property pointing at a local/secured
  path (default-build), and a **secured CI fetch** for the opt-in integration stage only. The default
  (broker-free, jar-free) build and test stages MUST succeed even when the secured source is absent
  (FR-011, SC-005). The exact jar set, the pinned version, redistribution terms, and the precise
  provisioning mechanism are the **[CLARIFY]** items for the maintainer.
- **Rationale**: Principle I (no proprietary redistribution) + Principle IV (reproducible/offline
  default build); mirrors the established RV-jar handling and feature 001's externalization.
- **Alternatives considered**: commit the jar / a stub jar (rejected — Principle I violation /
  misleading); vendor a public Maven coordinate (rejected — EMS client is not freely redistributable).

## R9. Runtime guard when the EMS jar is absent (FR-016; edge case)

- **Decision**: An `EmsProviderAvailability` check (e.g. a guarded `Class.forName` of the EMS factory)
  runs when a user starts an EMS connection; if the provider is not on the runtime path, present a
  **clear, actionable message** ("the TIBCO EMS client library must be provisioned …") and keep other
  transports (Rendezvous) fully usable (FR-016). Absence must never throw an uncaught
  `NoClassDefFoundError` into the UI.
- **Rationale**: Graceful degradation — the app remains useful for other transports even if EMS isn't
  provisioned; directly satisfies the FR-016 edge case.
- **Alternatives considered**: fail hard at startup if the jar is missing (rejected — breaks
  jar-free build/run and FR-015/FR-016 coexistence).

---

## Resolved unknowns summary

No outstanding NEEDS CLARIFICATION. The dominant managed risks are **cross-feature sequencing**
(R2: 004 must land first; R8/R7 build wiring owned by 001) and the **proprietary-jar /
broker-free-testability** mechanics (R1/R3/R8). The maintainer-confirmation items, all carried as
informed defaults, are flagged **[CLARIFY]**: R3 (mock vs. embedded Artemis double), R4 (object-body
policy + exact header set), R5 (queue observe semantics: browse vs. non-ack consume), and R8 (exact
EMS jar set / pinned version / provisioning mechanism). De-risk R2 (port surface) and R1/R3 (jar-free
compile + broker-free tests) first.
</content>
