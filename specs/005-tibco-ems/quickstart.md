# Quickstart: Validating the TIBCO EMS Transport

**Date**: 2026-06-09 · **Feature**: 005-tibco-ems

How to prove the EMS transport works end-to-end. Scenarios map to [spec.md](./spec.md) user
stories/acceptance criteria and [contracts/ems-transport-contract.md](./contracts/ems-transport-contract.md).
This is a **validation guide** — implementation lives in `tasks.md`. The default scenarios run
**without a live EMS broker and without the proprietary TIBCO jar**, using the in-process JMS test
double; integration-only scenarios are explicitly marked and require the externally provisioned EMS
client.

## Prerequisites

- The Gradle build (feature 001) with the **JMS API** and the **in-process JMS test double** on the
  test classpath; and feature 004's transport port + registry + shared `NeutralMessage` in place
  (this feature depends on 004 landing first).
- For **default (broker-free)** scenarios: **no** live EMS broker and **no** `tibjms.jar` needed.
- For **integration** scenarios (marked ⚙): the proprietary TIBCO EMS client jar supplied via the
  documented external mechanism, and a reachable EMS server.

## Scenario 1 — Trace messages from an EMS topic (US1, P1) 🎯 MVP

1. Configure an EMS connection (server address, optional credentials) against the **faked** JMS
   provider and start it.
2. Add a **topic** subscription; publish a set of messages to that topic.
3. **Expected**: the connection reports CONNECTED; each published message appears as a record in the
   trace, attributed to its connection/topic, presented in the **same** record table/columns/filter/
   search as RV records; inspecting a record shows the neutral field tree (headers, properties, body)
   and populated core fields. (CONTRACT-EMS-1, CONTRACT-SUB-1, CONTRACT-CONV-8; FR-002/003/004/007,
   SC-001.)

## Scenario 2 — JMS body kinds convert losslessly, no broker/jar (US1, SC-003)

1. With the faked provider, publish one message of **each** JMS body kind: text, bytes, map, stream,
   object — plus an **empty-body** message and an intentionally **uninterpretable** body.
2. Run the conversion tests with the proprietary jar **absent** from the classpath.
3. **Expected**: 100% are captured as records; headers/properties/body are recoverable from the
   neutral tree; the object body is opaque raw bytes + marker (no deserialization); the uninterpretable
   body is raw bytes + marker (not dropped, no pipeline failure); none requires the TIBCO jar to read.
   (CONTRACT-CONV-1..7; FR-005/006, SC-003.)

## Scenario 3 — Trace messages from an EMS queue, non-destructively (US2, P2)

1. Configure an EMS connection and add a **queue** destination (confirm **topic is the default** and a
   queue is an explicit choice).
2. Enqueue messages; observe with the **default OBSERVE** mode.
3. **Expected**: enqueued messages appear as records attributed to the connection/queue; the queue
   **retains** its messages (observe-without-consuming); a consuming mode is used only after explicit
   opt-in. (CONTRACT-SUB-2/3/4; FR-003/013, SC-002.)

## Scenario 4 — Coexistence with Rendezvous (US1, SC-006)

1. In one project, run an EMS connection (faked provider) **and** a Rendezvous connection together;
   let messages arrive from both.
2. **Expected**: both streams populate the **same** trace; each record is attributed to its
   originating connection; existing Rendezvous behaviour is unchanged. (CONTRACT-EMS-4; FR-015,
   SC-006.)

## Scenario 5 — Lifecycle & resource release (US1)

1. Start an EMS connection, subscribe, receive messages, then stop/remove the connection.
2. **Expected**: delivery ceases on stop and the underlying JMS sessions/consumers/connection are
   released. (CONTRACT-EMS-3; FR-009.)

## Scenario 6 — Error handling, no crashes (Edge cases, SC-007)

- Start a connection to an **unreachable / wrong address** → clear error, stopped/error state, no
  hang (bounded timeout), no crash (CONTRACT-ERR-1).
- Start with **bad credentials** → clear error, no silent failure / indefinite hang (CONTRACT-ERR-2).
- Inject a **mid-trace disconnect** (fire the exception listener) → lost state reported, trace
  uncorrupted, no crash (CONTRACT-ERR-3).
- Attempt EMS use with the **provider jar absent at runtime** → clear "must be provisioned" message;
  Rendezvous stays usable; no uncaught error reaches the UI (CONTRACT-ERR-4; FR-016).
- **Expected**: every scenario yields a clear user-facing message and leaves the app running and the
  trace uncorrupted — zero crashes. (SC-007.)

## Scenario 7 — Builds & tests without the proprietary jar (US3, P3, SC-004/SC-005)

1. With the EMS jar **absent**, run the **default** build and the full broker-free EMS test suite.
2. **Expected**: the project compiles and the complete EMS transport suite (lifecycle, subscription,
   conversion, error handling) **passes** with no live broker and no TIBCO jar. (CONTRACT-LIB-2/6;
   FR-011/012, SC-004/005.)

## Scenario 8 — Proprietary jar never committed; secured CI provisioning (US3, SC-005)

1. Inspect the repository contents and the CI configuration.
2. **Expected**: the EMS jar appears **nowhere** in version control; CI fetches it through a secured
   mechanism for the **opt-in** integration stage only, and absence of the secured source does not
   break the default build/test stages. (CONTRACT-LIB-1/4/5; FR-010/014, SC-005.)

## Scenario 9 ⚙ — Real EMS provider (integration-only, opt-in)

1. Provision the EMS jar via the documented external mechanism and enable the `ems-integration`
   profile against a reachable EMS server.
2. Subscribe to a real topic and a real queue; publish/enqueue messages.
3. **Expected**: the EMS transport is available at runtime and traces real EMS traffic exactly as the
   faked-provider scenarios did. (CONTRACT-LIB-3; FR-010, SC-005.) **Skipped by default.**

---

## Done = all default scenarios pass

The highest-value/highest-risk to validate **earliest**: Scenario 1 (topic MVP through the 004 port),
Scenario 2 (jar-free lossless conversion), and Scenario 7 (jar-free build + broker-free suite) — these
de-risk the cross-feature dependency on 004 and the proprietary-jar/Principle-III constraints.
Scenario 9 is integration-only and never gates the default build.
</content>
