# Phase 2 notes

Findings of the [Phase 2 skeleton](phase-2.md). The rest of these notes is written when the phase ends (Task 13).

## Legacy tests not ported

The ported tests are `HeuristicChoiceSpec` and `PreparationSpec` (engine, pending until Phase 3), `LegacyFormatsTest` and `LegacyFileNamesTest` (exports, pending until Phase 4), plus the two golden runners, `GoldenRulesSpec` and `GoldenFormatsTest`. These legacy tests are not ported:

- `WebLayerTest`, `StorageIT`, `StorageValidationTest`, `SparkMongoIT` and `EndToEndGoldenIT` pin the legacy HTTP and GridFS behaviour, which Phases 4–5 replace. Their replacements are the security, upload and export tests of Phases 4–5.
- `ExplorationServiceTest`: its file names are ported (`LegacyFileNamesTest`); its fallbacks for unknown or missing form values cannot occur with the typed `Mode` and `Heuristic`.
- The 2017 tests under `legacy/src/test/java/org/kduda/greedy/unit`: those on the heuristics, the rule formats and decision-table preparation run on `paper-sample`, `complex-sample`, `sample`, `inconsistencies` and `empty.csv`, which the golden fixture cases (`golden/inputs/fixtures`) and `edge/header-only` cover, with `PreparationSpec` for the preparation steps. `CsvInputTest` and the `storage` tests pin legacy CSV reading and GridFS, replaced in Phase 4.
- `SparkTestConfigTest`, `LegacyRulesTest`, `LegacyPipelineMatchesServiceTest`, the `golden` package and the `integration` package (`SampleIT`, `MongoSparkIT`) test the legacy test infrastructure or MongoDB access.

## Audit findings

`make audit` (OSV-Scanner 2.7.0, 2026-12-06) over the six Gradle lockfiles: 85 known vulnerabilities in 21 package versions (2 Critical, 32 High, 50 Medium, 1 Low), each with a fixed version. None is suppressed; whether to upgrade, override or accept them is the owner's call. The app's production runtime (`app` `productionRuntimeClasspath`) has none: Spring Boot manages Jackson 2.21.7 and Log4j 2.25.5 there. The findings sit on test and tool classpaths:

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
