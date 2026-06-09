# Phase 1 Data Model: Upgrade Dependencies to Current Versions

**Date**: 2026-06-09 · **Feature**: 003-dependency-upgrades

This feature ships almost no runtime *data*; its "entities" are the **build-configuration records**
and **per-library upgrade decisions** that drive the manifest edits. Two genuine config artifacts
change at runtime: the **logging configuration** and the **annotation namespace** (only if Guice 7.x
is chosen). Concrete coordinates/versions are **(verify)** — see research.md.

---

## Configuration entities

### Dependency manifest entry (`gradle/libs.versions.toml` row)
The version-pinned record of one OSS dependency, from feature 001, edited here.

| Field | Meaning | Validation / rule |
|-------|---------|-------------------|
| `alias` | Catalog key (e.g. `guava`, `guice`, `glazedlists`) | Stable across the bump unless coordinate changes |
| `group:name` | Maven coordinate | May change (Glazed Lists, jgoodies-forms) — record old→new |
| `version` | Pinned version | Exactly **one** per library (FR-008); `(verify)` against public repo |
| `licence` | SPDX licence of the target | MUST be Apache-2.0-compatible, no NEW copyleft (FR-016) |
| `status` | `upgraded` \| `pinned-latest-viable` \| `vendor-patched` \| `replaced` \| `unchanged` | Every in-scope lib MUST be non-original or carry a decision record (FR-001/SC-004) |

Relationships: each entry is referenced by 0..n **call sites** (source files importing its API) and
by exactly one **upgrade-decision record**.

### Upgrade-decision record (documentation, per FR-017)
One per in-scope library; the auditable "why".

| Field | Meaning |
|-------|---------|
| `library` | Name + old coordinate/version (001-mapped baseline) |
| `target` | Chosen coordinate/version (or "no viable release") |
| `decision` | upgrade / pin-latest-viable / vendor-patched / replace |
| `rationale` | Why this target (currency, CVE, Java-17 compat) |
| `licence_check` | SPDX licence + Apache-2.0 compatibility result (FR-016) |
| `api_delta` | Removed/renamed APIs and the migrated call sites (FR-007) |
| `risk` | Especially Java-17 / unmaintained-library cases (R1, R5) |
| `verified` | Whether confirmed against a real build (initially **no** — DRAFT) |

### Resolution constraint (`build.gradle.kts` `resolutionStrategy.force` / catalog `constraints`)
| Field | Meaning | Rule |
|-------|---------|------|
| `coordinate` | Library forced to a single version | One per clash-prone lib (ASM/cglib, Guava, SLF4J) |
| `forced_version` | The single pinned version | No unresolved conflict permitted (FR-009/SC-006) |

### Logging configuration (runtime config file)
| Field | Meaning | Rule |
|-------|---------|------|
| source | `src/main/log4j.properties` (today) | EOL log4j 1.2 format |
| target | `logback.xml` / Log4j2 config (SLF4J path) **or** unchanged (reload4j) | Preserve levels/appenders/targets (FR-005) |
| legacy bridge | `log4j-1.2-api` / `log4j-over-slf4j` on the path | Capture legacy-API output, no silent loss (FR-006) |

### Annotation namespace (only if Guice 7.x selected — flagged decision)
| Field | Meaning | Rule |
|-------|---------|------|
| from | `com.google.inject.Inject` / `javax.inject.*` | Current state across `@Inject` sites |
| to | `jakarta.inject.*` | All `@Inject`/`@Singleton`/`@Named` sites migrated consistently; no lib left binding `javax.inject` |

(Default is Guice 5.x → namespace **unchanged**; this entity is inert unless 7.x is chosen.)

---

## In-scope library inventory (baseline → default target; all `(verify)`)

| Library | Coordinate (baseline) | Default target | Call sites (found in src) | Risk |
|---------|----------------------|----------------|---------------------------|------|
| Logging | `log4j:log4j:1.2.15` | SLF4J+Logback (+1.2 bridge) / reload4j | `org/rvsnoop/Logger.java`, `log4j.properties` | EOL/CVE; single seam |
| DI | `com.google.inject:guice:2.0` | Guice 5.1.x (javax) / 7.x (jakarta) | `Application`, `ui/RvSnoopApplication`, `ProjectService`, `Connections`, `ui/RecordLedgerFormat`, `rvsnoop/RecordTypes`; **internal API** in `matchers/RvSnoopMatcherEditor` | **launch blocker** + compile break |
| Guava | `com.google.guava:guava:r08` | 33.x | ~20 files; `Objects→MoreObjects` in `rvsnoop/RvConnection` etc.; `Preconditions` stable | API removals |
| Glazed Lists | `net.java.dev.glazedlists:glazedlists_java15:1.7.0` | `com.glazedlists:glazedlists` (current) | ~21 files (`ca.odell.glazedlists.*`) | coordinate + API churn; UI |
| beansbinding | `org.jdesktop:beansbinding:1.2.1` | pin-latest-viable-on-17 | data-bound dialogs (`Connections`, dialogs) | unmaintained / VERIFY-AVAIL |
| BSAF | `org.bsaf:bsaf:1.9` | pin-latest-viable-on-17 | ~17 files (`org.jdesktop.application`) — app lifecycle | unmaintained; may block launch |
| jgoodies-forms | `com.jgoodies:forms:1.2.0` | `jgoodies-forms:1.9.x` | `rvsnoop/ui/RvConnectionDialog`, `RvDetailsPanel` | low |
| commons-cli | `commons-cli:commons-cli:1.2` | current 1.x | `ui/RvSnoopApplication` (`OptionBuilder`→`Option.builder`) | low-medium |
| XOM | `xom:xom:1.2.6` | 1.3.x | ~9 `nu.xom.*` files | low |
| JUnit (test) | `junit:junit:4.4` | 4.13.2 (default) / JUnit 5 | 4 active test classes (2 use `junit.framework.TestCase`) | low |
| **db4o** | (as 001 pinned) | **UNCHANGED** | persistence (feature 002 owns) | **excluded** (FR-015) |

---

## Relationships & lifecycle

```
manifest entry  1 ── 1  upgrade-decision record        (every in-scope lib documented; FR-001/FR-017)
manifest entry  1 ── n  call site (source file)         (migrated iff api_delta non-empty; FR-007)
manifest entry  n ── 1  resolution constraint           (clash-prone libs forced to one version; FR-009)
logging stack    ── produces ─→ logging config + legacy bridge   (FR-005/FR-006)

state per library:
  original(2007–2011)
    → upgraded            (clean current release)         most libs
    → pin-latest-viable   (newest that runs on Java 17)   default for BSAF/beansbinding
    → vendor-patched|replaced  (escalation if none runs on 17, documented)   edge case
    → unchanged           (db4o only — out of scope)      FR-015
```

### Cross-cutting validation rules
- **FR-008/SC-006**: exactly one resolved version per library; the dependency report shows no
  unresolved conflict.
- **FR-016/SC-007**: every `licence` field is Apache-2.0-compatible and recorded; no NEW copyleft.
- **SC-004**: no library remains in the `original` state without a decision record.
- **FR-015/SC-008**: the db4o entry's `version` is byte-identical to feature 001's pin.
- **FR-014/SC-010**: no manifest/config change alters user-facing behaviour beyond the intended
  effects (Java 17, current libs, equivalent logging) — verified by tests + smoke launch, since the
  data here is configuration, not application data.
