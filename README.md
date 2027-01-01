## Greedy algorithms implementation

#### Directories

* `spark-rules/` – Scala 2.13 module with the Spark rule-induction engine (`RuleInduction.induce`, `RuleStatistics.summarize`). Its tests hold the reference implementation (`rules/oracle`) and the behaviours shared with it (`rules/behaviours`); `rules/golden` is the golden corpus runner and `rules/differential` the engine-vs-reference run on wide generated tables (both `make golden`), `rules/acceptance` the run on the local Spark services (`make acceptance`), all outside `make build`; `rules/benchmark` measures the engine there (`make benchmark`) and draws the charts (`make benchmark-report`).
* `app/` – Kotlin Spring Boot web app: accounts and login, uploads, the queue of searches, results and downloads, PostgreSQL access. The pages are Thymeleaf templates in Polish and English, light and dark (`src/main/resources/templates`, texts in `messages*.properties`). Test packages outside `make build` and `make test-it`: `acceptance` (runs through the local stack's PostgreSQL, `make acceptance`) and `measure` (storing and deleting a 4 GiB dataset, `./gradlew :app:measureStorage`).
* `app/src/main/styles/` – `app.css`, from which the build makes the pages' styles with Tailwind and daisyUI.
* `app/src/main/resources/static/assets/` – the pages' own scripts (upload, theme, dialogs) and the example files of the help page.
* `app/src/main/resources/db/migration/` – the PostgreSQL schema as Flyway migrations, run by the app at startup as the schema owner; `afterMigrate.sql` sets the passwords of the runtime roles `greedy_app` and `greedy_spark`.
* `test-support/` – Kotlin library used only by the other modules' tests (`testing/golden`: access to the golden corpus, the order-insensitive output comparison, the legacy rule-line parser, the CSV input reader; `testing/containers`: the Spark Connect server and PostgreSQL (`TestStack`) in Testcontainers containers, for the integration tests).
* `build-logic/` – Gradle included build with the convention plugins (`greedy.kotlin`, `greedy.scala`, `greedy.collect-guard`) the modules apply, and the collect guard: an ASM bytecode scan that fails the build when `spark-rules` collects Spark data to the driver (allowlist: `spark-rules/collect-guard.txt`).
* `config/` – `detekt.yml` (overrides of detekt's defaults) and `check-links.py`, the part of `make docs-check` that looks for links that lead nowhere; scalafmt, scalafix and ktlint settings are the dotfiles in the repo root (`.scalafmt.conf`, `.scalafix.conf`, `.editorconfig`).
* `gradle/` – Gradle version catalog (`libs.versions.toml`) and wrapper.
* `docker/` – the local stack behind `compose.yaml` (`make db-up spark-up`; `make up` also starts the app, from its image): `spark/` (Spark 4.3 image with the PostgreSQL JDBC driver, checksum-verified, and the settings that keep the database password out of Spark's logs) and `stack/` (`make-env.sh` writes `.env` and appends keys it lacks, `check.sh` is `make stack-check`, `smoke.sh` is `make smoke`).
* `golden/` – the golden corpus: what the 2017 code produces, which every new implementation is checked against (see `golden/README.md`).
* `golden/inputs/` – input CSV files: legacy test fixtures, public UCI datasets, seeded random tables, edge cases.
* `golden/outputs/` – rule files for every input, mode, heuristic and format: legacy's, rewritten where a registry change changed them (the manifest's `registry` key), with the manifest and the nondeterminism reports.
* `golden/scripts/` – Python scripts that produced the public and random inputs and the list of most-common-decision ties.
* `datasets/` – larger public datasets with no golden outputs (`uci/nursery.csv`, `uci/mushroom.csv`), for the acceptance runs on the local stack (`make acceptance`); attribution in `datasets/README.md`.
* `docs/architecture.md` – how the app works, in diagrams: the running system, an upload, a search, the statuses, the tables, the Gradle modules and one round of the engine.
* `docs/behavior-changes.md` – every intended difference between what the app does and what the 2017 program did, under the numbers that the code calls `registry #N`.
* `docs/operations.md` – for whoever runs the app: the first admin, a lost password, limits, what a restart does, and how much disk uploaded datasets take in PostgreSQL.
* `docs/vulnerabilities.md` – the register of vulnerabilities: what the security scans report and what each finding means for this app.
* `docs/static-analysis.md` – what `make sast` reports about our own code, why each finding stays, and what the scan cannot see.
* `docs/benchmarks/` – what the engine costs, in time and memory: `engine-optimizations.md` tells how the engine got faster and needs less memory, with charts and tables that `make benchmark-report` makes from the numbers in `engine/*.json`; `engine/trials/` has those of single trials.
* `docs/plans/` – plans, notes, ledgers and measurements of each modernization phase ([PLAN.md](PLAN.md) is the overview).
* `.claude/` – Claude Code project settings (permission rules for agents).


#### Versions: legacy vs. current

Legacy = what the project was built with in 2017 (resolved from the Maven build, which is in the history up to `c6dfebd`, directory `legacy/`). Current = what the app uses now, "—" means not used.

| Name | Type | Legacy version | Current version |
|---|---|---|---|
| JDK | Runtime | 1.8 | 21 |
| Java | Language (app code) | 8 | — (replaced by Kotlin) |
| Kotlin | Language (app code) | — | 2.4.21 |
| Scala | Language (Spark code) | 2.11.8 | 2.13.18 (as built by Spark 4.3.0) |
| Apache Spark (spark-core, spark-sql) | Framework | 2.1.0 | 4.3.0 |
| Spark runtime | Infrastructure | embedded in the app, `local[4]` | separate local Spark services (standalone master, worker, Spark Connect server, History Server), official `apache/spark` image |
| Spark Connect client | Library | — (app was the Spark driver) | 4.3.0 |
| Spring Boot | Framework | 1.4.3.RELEASE | 4.2.1 |
| Spring Framework | Framework | 4.3.5.RELEASE | 7.0.12 |
| Spring Data MongoDB | Library | 1.9.6.RELEASE | — (replaced by PostgreSQL access through Spring's `JdbcClient` and `JdbcTemplate`) |
| Spring Data REST | Library | 2.5.6.RELEASE | — (removed) |
| Spring Security | Library | — (no security) | managed by Spring Boot 4.2.1 |
| Spring Boot Actuator | Library | 1.4.3.RELEASE | 4.2.1 (health only) |
| Embedded Tomcat | Server | 8.5.6 | 11.0.30 |
| Servlet API | API | javax.servlet 3.1 | jakarta.servlet 6.1.0 |
| Thymeleaf | Template engine | 2.1.5.RELEASE | 3.1.7.RELEASE |
| Bootstrap (WebJar) | Frontend library | 3.3.7-1 | — (replaced by Tailwind CSS + daisyUI) |
| jQuery (WebJar) | Frontend library | 3.1.1-1 | — (replaced by htmx and small scripts of our own) |
| Tailwind CSS | Frontend library (at build time) | — | 4.3.5, the standalone program |
| daisyUI | Frontend library (at build time) | — | 5.8.3 |
| htmx | Frontend library | — | 4.0.2 (WebJar) |
| tus-js-client | Frontend library | — | 4.3.1 (WebJar) |
| WebJars locator | Library | webjars-locator 0.32 | — (the build copies the two files it needs) |
| MongoDB server | Database | `latest` (unpinned; legacy verified on 4.4) | — (replaced by PostgreSQL) |
| PostgreSQL | Database | — | 19.0 (`postgres:19.0`) |
| MongoDB Java driver | Database driver | mongodb-driver 3.2.2 | — (replaced by the PostgreSQL JDBC driver) |
| PostgreSQL JDBC driver | Database driver | — | 42.7.15 |
| MongoDB Spark Connector | Library | — | — (Spark's built-in JDBC data source) |
| Flyway | Library | — | 12.11.0 (managed by Spring Boot 4.2.1) |
| Upload storage | Infrastructure | MongoDB GridFS | PostgreSQL large objects (originals) + one rows table |
| tus (resumable uploads) | Library | — (single multipart request) | tus-java-server 1.0.0-3.3 |
| FastCSV | Library | — (Spark's CSV reader) | 4.4.1 |
| Hadoop client | Library | 2.2.0 | 3.5.0 (as bundled by Spark 4.3.0) |
| Jackson | Library | 2.6.7 (forced for Spark) | 3.1.9 (app) + 2.x required by Spark |
| Janino | Library | 3.0.6 (forced for Spark) | as required by Spark 4.3 |
| Logback | Library | 1.1.8 | 1.5.38 |
| SLF4J | Library | 1.7.22 | 2.0.20 |
| Lombok | Library | 1.16.12 | — (removed; Kotlin) |
| Apache Commons Lang 3 | Library | 3.5 | — (removed) |
| Apache Commons Configuration 2 | Library | 2.1 | — (replaced by Spring `@ConfigurationProperties`) |
| Apache Commons IO | Library | 2.5 | — (removed) |
| Maven (wrapper) | Build tool | 3.3.9 | — (replaced by Gradle) |
| Gradle | Build tool | — | 9.9.4 (wrapper), Kotlin DSL |
| Make | Build tool | — | Makefile wrapping Gradle |
| maven-scala-plugin | Build plugin | 2.15.2 | — (Gradle `scala` plugin) |
| maven-failsafe-plugin | Build plugin | 2.19.1 | — (Gradle test suites) |
| docker-maven-plugin (Spotify) | Build plugin | 0.4.11 | — (Spring Boot `bootBuildImage`) |
| JUnit | Test framework | 4.12 | JUnit Jupiter 6.1.3 |
| ScalaTest | Test framework | — | 3.2.20, on JUnit Platform 1.14 through scalatestplus `junit-5-14` 3.2.20.0 |
| ScalaCheck | Test library (generated tables) | — | 1.20.0, through scalatestplus `scalacheck-1-20` 3.2.20.0 |
| Mockito | Test library | 1.10.19 | — (replaced by MockK) |
| MockK | Test library | — | 1.14.13 |
| AssertJ | Test library | 2.5.0 | — (replaced by Kotest assertions) |
| Kotest assertions | Test library | — | 6.3.0 |
| Testcontainers | Test library | — | 2.0.5 |
| scoverage | Coverage (Scala) | — | 2.5.3 (Gradle plugin 9.1) |
| Kover | Coverage (Kotlin) | — | 0.9.11 |
| scalafmt / scalafix | Code quality (Scala) | — | 3.11.5 / plugin 0.3.1 (SemanticDB 4.17.4) |
| ktlint / detekt | Code quality (Kotlin) | — | 1.8.0 (run by Spotless 8.12.0) / 1.23.8 |
| OSV-Scanner | Dependency audit | — | 2.8.1 (Docker image, `make audit`) |
| Trivy | Security scan (repository and images) | — | installed on the host, 0.77.0 when added (`make trivy`, report only) |
| OpenGrep | Static analysis of our own code | — | installed on the host, 2.3.0 when added (`make sast`, report only); rules: `semgrep-rules` at commit `8e3789b` |
| Gradle Versions Plugin | Build plugin | — | 0.67.0 (`make deps-updates`) |
| Docker base image | Infrastructure | openjdk:8-jre-alpine | Paketo buildpacks via `bootBuildImage` |
| Docker Compose file | Infrastructure | format version 2 | Compose Specification |

#### Development
* To enable Spring Boot Live Reload for Scala in IntelliJ:
  * Go to `Setting` -> `Build, Executions, Deplyment` -> `Compiler` -> enable `Build projects automatically`
  * Press Ctrl+Alt+Shift+/ -> `Registry` -> enable `compiler.automake.allow.when.app.running`
  * Restart application
