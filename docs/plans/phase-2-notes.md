# Phase 2 notes

Findings of the [Phase 2 skeleton](phase-2.md), built 2026-11-08 to 2026-12-06 on the owner's MacBook (Colima VM: 4 CPUs, 8 GB, aarch64). Every ruling and deferred finding is in [phase-2-ledger.md](phase-2-ledger.md).

## What was built

The Gradle build of the rewrite stands next to the legacy Maven project, which moved to `legacy/` and still runs through `make legacy-*`. `make build` compiles, lints, runs the collect guard, the unit tests and the coverage checks; every target in `PLAN.md` exists. No algorithm, storage, export or security logic: the engine (`RuleInduction.induce`) and the legacy export API (`LegacyFormats`, `LegacyFormat.fileName`) are stubs, and their ported tests are pending.

| Task | Commits | What |
|---|---|---|
| 1 | `50ee383` | Maven project moved to `legacy/`; the golden tests find the corpus through `golden.root` |
| 2 | `63d9754`, `b0a2c7d` | Gradle 9.9.0 build: `spark-rules`, `test-support`, `app`, `build-logic`; version catalog, strict dependency locking, `@Pending`, `make build/test*/lock/clean` |
| 3 | `2c32c4a`, `6532b39` | scalafmt, scalafix, ktlint (Spotless), detekt; `make lint/format` |
| 4 | `652370c`, `0dbac21` | Collect guard: ASM scan of the `spark-rules` classes, allowlist `spark-rules/collect-guard.txt` |
| 5 | `1737aa4` | `compose.yaml`: PostgreSQL 18.6 and the Spark services; `.env`; `make db-*/spark-*/stack-check` |
| 6 | `c1fab95` | `test-support` golden helpers: corpus access, `GoldenFiles.normalize` port, legacy `.rul` parser, CSV reader |
| 7 | `37c1c54`, `2a7a380` | Integration suites over Spark Connect and PostgreSQL in Testcontainers; health only, without probe groups |
| 8 | `fa6ecb5`, `a1f05c6` | App image (`bootBuildImage`), whole stack with `make up/down`, app capped at 1 GB |
| 9 | `177e0b2` | Engine tests ported as pending (`HeuristicChoiceSpec`, `PreparationSpec`), `RuleColumns` output contract, `GoldenRulesSpec`, `make golden` |
| 10 | `3865a30` | Export tests ported as pending (`LegacyFormatsTest`, `LegacyFileNamesTest`, `GoldenFormatsTest`), export API stubs |
| 11 | `0238987` | scoverage and Kover thresholds in `check`, `make coverage` |
| 12 | `314abf1` | `make audit` (OSV-Scanner), `make deps-updates` (versions plugin) |
| 13 | this commit | Docs, these notes, the ledger |

## Pinned versions

As in the plan's Tech Stack (checked 2026-11-08), all in `gradle/libs.versions.toml` except where noted: Gradle 9.9.0 (wrapper, with `distributionSha256Sum`), JDK 21 toolchain, Scala 2.13.18, Spark 4.3.0, Kotlin 2.3.21, Spring Boot 4.1.2, PostgreSQL 18.6 (`compose.yaml`), pgjdbc 42.7.14, `apache/spark:4.3.0-scala2.13-java21-ubuntu` (`docker/spark/Dockerfile`), ScalaTest 3.2.19 with scalatestplus `junit-5-13` 3.2.19.0, JUnit Jupiter 6.0.3 (Boot's), Kotest assertions 6.2.6, Testcontainers 2.0.5, FastCSV 4.4.0, Jackson 2.21.2 (test-support), Spotless 8.11.0 (scalafmt 3.11.5, ktlint 1.8.0), scalafix plugin 0.3.0 (SemanticDB 4.17.4), detekt 1.23.8, scoverage 2.5.2 (Gradle plugin 9.1), Kover 0.9.11, ASM 9.11.1. Added in the phase: the versions plugin 0.67.0 (settings scripts, see below) and OSV-Scanner 2.7.0 (`Makefile`).

## Plugin compatibility on Gradle 9.9

- detekt 1.23.8 runs, with the `org.jetbrains.kotlin` dependencies of its own configuration pinned to 2.0.21 (it refuses any other Kotlin); the `dev.detekt` 2.0 alpha was not needed. It checks module sources only, not `*.gradle.kts` or `build-logic`. Its plugin causes the two Gradle deprecation warnings ("incompatible with Gradle 10") that every run prints.
- Spotless: the root project applies it with `apply(plugin = …)`, because the root build script's `plugins` block does not search `build-logic`'s classpath.
- The scalafix plugin is published on the Gradle plugin portal only; `build-logic` reaches the portal for its group alone. `checkScalafix` compiles Scala (SemanticDB).
- scoverage (plugin 9.1, scalac plugin 2.5.2) works after three fixes in `greedy.scala.gradle.kts`: `reportScoverage` depends on every Test task (so `check` would start the Docker-based `integrationTest` and the failing `golden`) and is limited to `reportTestScoverage`; it declares the measurement directory by path only, so it stayed up to date after new test runs and `checkScoverage` read a stale report, and it now takes the directory as an input; measurements were never removed, so a deleted test kept counting, and `test` now clears them first. It must be applied before scalafix, which ignores its instrumented `scoverage` source set (no SemanticDB there). Its README says it is not compatible with composite builds; that concerns its aggregation across builds, and the included `build-logic` is unaffected.
- Kover 0.9.11 works as documented: `koverVerify` runs in `check`; `integrationTest` is excluded from instrumentation so `check` needs no Docker. It brings FreeMarker 2.3.32 onto `build-logic`'s runtime (see the audit).
- The versions plugin 0.67.0 is a settings plugin now (`io.github.ben-manes.versions`, one report over every project); a settings `plugins` block cannot read the version catalog, so the version is written in both settings scripts. It runs alongside strict dependency locking without conflict; `rejectPreReleases` keeps the report to stable releases.
- `make lock` is idempotent (checked 2026-12-06: a second run changes no lockfile); the header rewrite seen in Task 6 did not recur.

## Testcontainers on Colima

- Ryuk mounts the Docker socket; with `DOCKER_HOST` at Colima's host socket that mount fails (`operation not supported`). The integration test tasks set `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock` when `DOCKER_HOST` contains `/.colima/` and the variable is unset, so `make test-it` and plain `./gradlew integrationTest` work.
- Testcontainers builds `docker/spark/Dockerfile` with Docker's classic builder, so the Dockerfile uses no BuildKit-only syntax: the JDBC jar is downloaded with `ADD` and its checksum verified in a `RUN` step. The test image `greedy-spark:4.3.0-test` is kept between runs; the Connect server starts in about 4 s.
- `ApplicationIT` declares its PostgreSQL container as a Spring bean with `@ServiceConnection`: as a JUnit-managed container it stopped before the cached context closed, and Hikari's shutdown hung for 3.3 s.
- Run the integration tests with the Compose stack down: both together exceed the 8 GB VM.


## Legacy tests not ported

The ported tests are `HeuristicChoiceSpec` and `PreparationSpec` (engine, pending until Phase 3), `LegacyFormatsTest` and `LegacyFileNamesTest` (exports, pending until Phase 4), plus the two golden runners, `GoldenRulesSpec` and `GoldenFormatsTest`. These legacy tests are not ported:

- `WebLayerTest`, `StorageIT`, `StorageValidationTest`, `SparkMongoIT` and `EndToEndGoldenIT` pin the legacy HTTP and GridFS behaviour, which Phases 4–5 replace. Their replacements are the security, upload and export tests of Phases 4–5.
- `ExplorationServiceTest`: its file names are ported (`LegacyFileNamesTest`); its fallbacks for unknown or missing form values cannot occur with the typed `Mode` and `Heuristic`.
- The 2017 tests under `legacy/src/test/java/org/kduda/greedy/unit`: those on the heuristics, the rule formats and decision-table preparation run on `paper-sample`, `complex-sample`, `sample`, `inconsistencies` and `empty.csv`, which the golden fixture cases (`golden/inputs/fixtures`) and `edge/header-only` cover, with `PreparationSpec` for the preparation steps. `CsvInputTest` and the `storage` tests pin legacy CSV reading and GridFS, replaced in Phase 4.
- `SparkTestConfigTest`, `LegacyRulesTest`, `LegacyPipelineMatchesServiceTest`, the `golden` package and the `integration` package (`SampleIT`, `MongoSparkIT`) test the legacy test infrastructure or MongoDB access.

## Audit findings

`make audit` (OSV-Scanner 2.7.0, 2026-12-06) over the six Gradle lockfiles: 85 known vulnerabilities in 21 package versions (2 Critical, 32 High, 50 Medium, 1 Low), each with a fixed version. None is suppressed; whether to upgrade, override or accept them is the owner's call. OSV-Scanner reports none on the app's production runtime (`app` `productionRuntimeClasspath`), where Spring Boot manages Jackson 2.21.7 and Log4j 2.25.5, but that runtime is not clean: a lockfile scan sees the Spark Connect client as one artifact and cannot see the Netty and Guava shaded into it, and it sees `org.jline:jline` but not the `jline-builtins` and `jline-remote-telnet` bundled in that jar. `make trivy` finds them in the app image (next section). The OSV findings sit on test and tool classpaths:

| Package | Version | Findings (max CVSS) | Fixed in | Where |
|---|---|---|---|---|
| `io.netty:netty-handler`, `-codec-http`, `-codec-http2`, `-codec-compression`, `-resolver-dns`, `-codec-dns`, `-transport-native-epoll`, `-kqueue` | 4.2.13.Final | 26 (9.1) | 4.2.17.Final | spark-rules `testRuntimeClasspath` (classic Spark 4.3.0) |
| `org.freemarker:freemarker` | 2.3.32 | 1 (9.1) | 2.3.35 | build-logic runtime (through Kover 0.9.11) |
| `com.fasterxml.jackson.core:jackson-databind`, `jackson-core` | 2.21.2 | 38 (8.7) | 2.21.7 | spark-rules compile and test classpaths (`spark-sql-api`, compileOnly), test-support (pinned in the catalog) |
| `com.google.protobuf:protobuf-java` | 3.19.6 | 1 (8.7) | 3.25.5 | spark-rules `scalafixCli*` (the scalafix tool) |
| `com.google.guava:guava` | 32.0.0-jre | 1 (8.2) | 33.x | spark-rules `testRuntimeClasspath` |
| `org.assertj:assertj-core` | 3.27.6 | 1 (8.2) | 3.27.7 | test-support tests |
| `org.xerial.snappy:snappy-java` | 1.1.10.8 | 3 (7.5) | 1.1.10.9 | spark-rules `testRuntimeClasspath` |
| `at.yawk.lz4:lz4-java` | 1.11.0 | 6 (7.3) | 1.11.4 | spark-rules `testRuntimeClasspath` |
| `org.apache.logging.log4j:log4j-core`, `log4j-api` | 2.17.1, 2.25.4 | 6 (6.9) | 2.25.5 | spark-rules `zinc` (the Scala compiler) and compile/test classpaths |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | 2.3.21 | 1 (6.7) | 2.4.20 | build-logic (Kotlin 2.3 is what Spring Boot 4.1 targets) |
| `org.apache.commons:commons-lang3` | 3.16.0 | 1 (6.5) | 3.18.0 | build-logic runtime |

`make deps-updates` (the same day, stable releases only) offers patch updates for most of the pins (Gradle 9.9.3, Spring Boot 4.1.3, Spotless 8.12.0, scalafix 0.3.1 / 0.14.10, ScalaTest 3.2.20, Kotest 6.2.7, FastCSV 4.4.1, pgjdbc 42.7.15) and minor or major ones that Spring Boot 4.1 or Scala 2.13 rule out (Kotlin 2.5, Boot 4.2, JUnit 6.1, scala-library 3.x).

## Trivy findings

`make trivy` (Trivy 0.77.0 on the host, 2026-12-06, the default `HIGH,CRITICAL`; 73 s with its database cached) is a report, not a gate: it exits 0 with findings. None is suppressed; acting on them is the owner's call.

| Target | Findings (High / Critical) | What |
|---|---|---|
| Repository lockfiles | 18 (17 / 1) | build-logic 1 (FreeMarker 2.3.32, critical), spark-rules 9, test-support 8, app 0: the audit's packages above, at High and up |
| Repository secrets, `docker/spark/Dockerfile` | 0 / 0 misconfigurations | `.env` is skipped, so its password is never printed; Trivy has no scanner for `compose.yaml` |
| `greedy-app:dev` | 28 (26 / 2) | Netty 4.2.13 (`netty-handler` critical, fixed in 4.2.17) and Guava 33.6.0 shaded into `spark-connect-client-jvm_2.13-4.3.0.jar`; jline 3.29.0 (`jline-builtins`, `jline-remote-telnet`, fixed in 3.30.15); Ubuntu 24.04 packages 0 |
| `greedy-spark:4.3.0` | 66 (63 / 3) | Ubuntu 22.04 packages 2; Spark's own jars 64: Netty, Guava, Jackson, jline, Jetty, Thrift, snappy-java, lz4-java, Derby (critical) |
| `postgres:18.6` | 155 (153 / 2), 1 secret | Debian 13.7 packages 129 (libxml2 critical), `gosu` 26 (Go standard library, 1 critical); the secret is the Debian `ssl-cert` package's self-signed key `/etc/ssl/private/ssl-cert-snakeoil.key` that ships in the stock image |

In the app image, Netty and Guava are shaded into the Spark Connect client, so only a Spark release that updates them removes them; jline is an ordinary dependency, which the app's build could pin to a fixed version. The Spark and PostgreSQL images' findings go with newer upstream images.

## Timings

Measured 2026-12-06 in the final verification, Gradle daemon running, dependencies and images cached:

| Step | Time |
|---|---|
| `make clean build` | 23 s (a warm `make build`: 7–16 s) |
| `make test-it` | 20 s; the Connect server container starts in about 4 s |
| `make golden` | 8 s (1,260 tests, all failing fast on the stub) |
| `make lint` / `make coverage` | 8 s / 10 s |
| `make db-up spark-up` / `make stack-check` | 66 s (image rebuild from cache, health waits) / 2 s, every check OK |
| `make legacy-test` | 5:45 min: 106 unit and 17 integration tests (1 skipped), coverage checks met |
| first `make image` | not recorded (Task 8); a warm `make image` takes 10 s, a warm `make up` 1:06 min |

## Open points for Phase 3

- Implement `RuleInduction.induce` against `HeuristicChoiceSpec`, `PreparationSpec` and `GoldenRulesSpec`; remove each `pendingUntilFixed` in the change that makes its test pass, and `PendingUntilImplemented` once none is left. Every golden difference must be attributed to a registry entry (#1, #2, #10, #12; `MCD tie` in a mismatch message points at #2).
- `RuleColumns` is the output contract (`decision_attribute`, `conditions` in chosen order, `decision`, `support`, all non-null, `""` for an empty cell); Phase 3 may add columns.
- The oracle (reference implementation in test code) and ScalaCheck are not in the build yet; add ScalaCheck to the catalog with the oracle.
- The coverage thresholds are met trivially by the stubs now; real engine code must keep line >= 95% and branch >= 90% on the unit tests alone (integration tests do not count).
- The collect guard's allowlist is empty; any driver-side collection needs an entry with its reason.
- Spark Connect gaps left by Phase 1 (many local checkpoints per run, joins at scale, concurrent sessions under FAIR, Scala UDFs) are still untested.
- The audit and Trivy findings above wait for the owner's decision.
- `RuleColumns` documents conditions "in chosen order"; PLAN's decision for registry #1 (conditions as a set) stores them in original column order. Decide with #1 and update the contract.
- Add one direct assertion on raw `induce` output that an empty cell is `""`, neither null nor the string `"null"`: the legacy notation the ported tests use prints both as `null` (final review).