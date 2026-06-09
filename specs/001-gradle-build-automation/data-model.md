# Phase 1 Data Model: Gradle Build Migration & Automation Foundation

**Date**: 2026-06-09 · **Feature**: 001-gradle-build-automation

This feature has no runtime/application data model. The "entities" are configuration artifacts;
their fields, relationships, and validation rules are captured here so tasks can be derived.

---

## Entity: Dependency Catalog Entry

Represents one open-source dependency in `gradle/libs.versions.toml`.

- **Fields**: alias (catalog key), group, name, version (pinned, explicit), configuration scope
  (implementation / testImplementation), `mappedFromSnapshot` (bool), `originalSnapshot` (string,
  if mapped), `notes`.
- **Relationships**: referenced by the Build Definition; watched by the Dependabot Config
  (gradle ecosystem).
- **Validation rules**:
  - Exactly one version per (group, name) across the whole build (no duplicate versions).
  - Released libraries: version == current vendored version.
  - Snapshot-origin libraries: version == nearest public release, with `mappedFromSnapshot=true`
    and `originalSnapshot` recorded (FR-002, SC-002).
  - License must be Apache-2.0-compatible for any *newly introduced* dependency (Principle I);
    pre-existing licenses unchanged.

## Entity: Proprietary Library Reference

Represents a TIBCO jar required to compile/run but never committed.

- **Fields**: logical name (tibrv / tibsdk), expected filename (`tibrvj.jar`, `TIBCOrt.jar`),
  source location key (local property and/or CI secured directory), scope (compileOnly +
  testRuntimeOnly).
- **Relationships**: consumed by the Build Definition; provided to the CI Workflow via secured
  storage.
- **Validation rules**: never tracked in git; never echoed to logs or bundled into published
  artifacts (FR-004, FR-015); build fails with a clear, actionable message when absent
  (FR-005, FR-015).

## Entity: Build Definition

The Gradle build (`build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`).

- **Fields**: project name (`rvsnoop`), version (`1.6.2`), Java toolchain (17), applied plugins
  (java, application, pmd, spotbugs), mainClass (`org.rvsnoop.ui.RvSnoopApplication`), task set
  (compileJava, test, jar, javadoc, pmd, spotbugs, distZip/distTar), resource packaging rules.
- **Relationships**: consumes Dependency Catalog Entries + Proprietary Library References;
  invoked by the CI Workflow and by contributors via the Gradle wrapper.
- **Validation rules**: produces outputs equivalent to the Ant targets (FR-003, R8); offline
  with a warm cache (FR-006); carries the ASL 2.0 header (Principle I); no runtime-behaviour
  change vs. the prior build (FR-012, SC-006).

## Entity: Gradle Wrapper

- **Fields**: pinned Gradle distribution version, `gradlew` / `gradlew.bat`, wrapper jar +
  `gradle-wrapper.properties`.
- **Relationships**: the single entry point for the Build Definition (local + CI).
- **Validation rules**: committed to the repo; same version used everywhere (reproducibility,
  Principle IV).

## Entity: CI Workflow

`.github/workflows/ci.yml`.

- **Fields**: triggers (`push`, `pull_request`), job name + named status check, steps (checkout,
  setup JDK 17, provision TIBCO jars from secured storage, `./gradlew build`, publish test
  results).
- **Relationships**: runs the Build Definition; consumes the secured TIBCO jars; gates merges
  via a (maintainer-enabled) branch-protection rule; re-used by Dependabot update PRs.
- **Validation rules**: runs on every push and PR (FR-007); a failure can act as a required
  blocking status (FR-008); result visible on the PR (FR-009); secrets not leaked (FR-015).

## Entity: Dependabot Config

`.github/dependabot.yml`.

- **Fields**: two `updates` entries — ecosystem `gradle` (root) and `github-actions`
  (`/.github/workflows`); schedule (weekly); PR limits/labels (optional).
- **Relationships**: watches the Dependency Catalog and the CI Workflow's action versions; its
  PRs trigger the CI Workflow.
- **Validation rules**: covers both ecosystems (FR-010); generated PRs validated by CI (FR-011).

---

## State / lifecycle (migration cut-over)

```
[Ant build authoritative]
        │  add Gradle build + wrapper (parallel)
        ▼
[Both builds present] ── verify Gradle reaches output parity (R8) ──┐
        │                                                            │ parity NOT met
        │ parity confirmed                                          ▼
        ▼                                                   [fix Gradle build]
[Remove build.xml + lib/*.jar; update docs (FR-013, SC-007)]
        ▼
[Gradle authoritative + CI + Dependabot active]
```

There is exactly one terminal state: the Ant build and vendored jars are gone, Gradle is the
sole build, and CI + Dependabot are live. Cut-over happens only after parity is demonstrated.
