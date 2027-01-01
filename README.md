# Greedy

Greedy is a web application that finds decision rules in a table. You upload a file of examples, such as patients and their diagnoses or days and their weather, and it finds short sentences that say when something is the case.

Eight days, and whether they were good for a trip:

| weather | temperature | wind | day | trip |
|---|---|---|---|---|
| sunny | warm | weak | weekend | yes |
| cloudy | warm | weak | weekend | yes |
| rain | warm | weak | weekend | yes |
| rain | warm | strong | weekend | no |
| rain | warm | strong | weekday | no |
| cloudy | cold | weak | weekday | no |
| rain | cold | weak | weekday | no |
| rain | cold | strong | weekday | no |

These are the rules that heuristic M finds in them. The coverage is the number of rows that confirm a rule; rows that are equal in every column count once.

| Rule | Coverage |
|---|---|
| If wind = strong then trip = no | 3 |
| If temperature = cold then trip = no | 3 |
| If day = weekend and wind = weak then trip = yes | 3 |
| If weather = sunny then trip = yes | 1 |
| If weather = cloudy and temperature = warm then trip = yes | 1 |

Each user has an account and sees only their own files and results. The pages are in English and Polish. Files may have millions of rows: the search runs on Apache Spark, and the rows and the rules are in PostgreSQL.

## Starting it

You need Docker with Docker Compose, JDK 21 and `make`. Docker needs 8 GB of memory and about 10 GB of free disk for the images. Then, in this directory:

```bash
make up
```

The first time this takes several minutes, because it fetches and builds the images. Afterwards open <http://localhost:8081> and sign in as `admin` with the password `admin`. Change it under your name, Change password. The admin makes the accounts of the other users, under Users.

The file with the eight days above is on the page How it works. Save it there, choose it under Find rules, and you get the rules shown here.

`make down` stops everything and keeps the data. [docs/operations.md](docs/operations.md) is for whoever runs the app: limits, a lost password, Spark's logs, disk use, a new version of PostgreSQL. The app is made for one machine and answers only to that machine.

## The files it reads

- **CSV** in UTF-8, with commas between the values, the names of the columns in the first row, and at least two columns. A value with a comma, a quote or a line break in it is in double quotes.
- **Data files of RSES** (`.tab`), in UTF-8 or ISO-8859-2. [rses-overview.md](rses-overview.md) describes them.

Every value is compared as text, letter by letter, so `5` and `5.0` are two values. Replace measurements by ranges first. An empty cell, `MISSING`, `NULL` and `?` all mean that the value is missing. A file may take up to 4 GB.

## Looking for rules

**What to look for.** Either the last column is the question and the others are the conditions (a decision table, `dt` in the code), or every column takes its turn as the question (an information system, `is`). The second takes longer and finds more rules.

**How a rule is built.** The app takes a row and its decision `d`, and adds conditions from that row, one at a time, until all rows that are left have the decision `d`. It does this for every row and lists equal rules once. When rows contradict one another (the same conditions, different decisions), they first all get the one decision among theirs that is the most common in the whole table.

**How a condition is chosen.** That is what the five heuristics differ in. Let `α` be the number of confirming rows that a condition loses (rows with the decision `d`), and `β` the number of contradicting rows that it removes. `N` is the number of rows left after it, and `M` the number of contradicting ones among them. Here too, equal rows count once.

| Heuristic | Takes the condition with | When to choose it |
|---|---|---|
| M | the smallest `M` | To begin with. Rules are short, but may cover few rows. |
| RM | the smallest `M / N` | Like M, but by the share of contradicting rows, not by their number. |
| maxCov | the smallest `α`, among those with `β > 0` | Rules should cover many rows, and may be long. |
| poly | the largest `β / (α + 1)` | Between the two: it weighs what is removed against what is lost. |
| log | the largest `β / log₂(α + 2)` | Like poly, but losing many rows matters less. |

When two conditions are equally good, the column further left wins. None of them is the best for every file; the app compares the results of one file side by side.

## Saving the rules

| Format | For |
|---|---|
| CSV | a spreadsheet or a script: one rule in a row, with its length |
| CSV with statistics | the same with coverage and the decided column, and at the end the smallest, average and largest coverage and length |
| RSES | the program RSES: a complete rule set (`.rul`), for every column in a ZIP archive |
| RSES, rules only | the same rules without the beginning of the file, as the version of 2017 wrote them |

## Looking at Spark

While the app runs, Spark shows what it does on pages of its own, on this machine only:

| Address | What is there |
|---|---|
| <http://localhost:4040> | the searches that are going: their queries, stages and memory |
| <http://localhost:18080> | the same for searches that are over (History Server) |
| <http://localhost:8090> | the master: workers and applications |
| <http://localhost:8091> | the worker and its executors |

## Working on it

```bash
make              # lists every command
make verify       # what every change has to pass: the next two together
make build        # compile, lint, unit tests, coverage; without Docker
make test-it      # integration tests, in containers of their own
make golden       # the rules for 126 inputs, compared with those of the 2017 program
make run          # the app from the sources, on the local database and Spark
```

`make stack-check` and `make docs-check` also need `python3`, and `make trivy` and `make sast` the programs they are named after in the versions below.

- [docs/architecture.md](docs/architecture.md): how it works, in diagrams.
- [docs/behavior-changes.md](docs/behavior-changes.md): where it differs on purpose from the program of 2017 that it replaces.
- [docs/benchmarks/engine-optimizations.md](docs/benchmarks/engine-optimizations.md): what a search costs in time and memory.
- [docs/vulnerabilities.md](docs/vulnerabilities.md) and [docs/static-analysis.md](docs/static-analysis.md): what the security scans find, and what it means here.
- [PLAN.md](PLAN.md): the plan of the rewrite, and what comes next. [AGENTS.md](AGENTS.md): the rules for working in this repository.

## References

- RSES 2.2, a program for the analysis of data with rough sets: its [user's guide](https://www.mimuw.edu.pl/~szczuka/rses/RSES_doc_eng.pdf). It has not been developed since 2005.
- [Rseslib 3](https://github.com/awojna/Rseslib), its successor.
- [UCI Machine Learning Repository](https://archive.ics.uci.edu), from which the public data sets in `golden/` and `datasets/` come. Their authors are named in [golden/README.md](golden/README.md) and [datasets/README.md](datasets/README.md).

The code is under the [GNU Affero General Public License, version 3](LICENSE.md).

## Directories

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


## Versions: 2017 and now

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
| Spring Framework | Framework | 4.3.5.RELEASE | 7.1.1 |
| Spring Data MongoDB | Library | 1.9.6.RELEASE | — (replaced by PostgreSQL access through Spring's `JdbcClient` and `JdbcTemplate`) |
| Spring Data REST | Library | 2.5.6.RELEASE | — (removed) |
| Spring Security | Library | — (no security) | 7.2.1 (managed by Spring Boot 4.2.1) |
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
| Logback | Library | 1.1.8 | 1.6.8 |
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
| Playwright | Test library (pages in a real browser) | — | 1.66.1, with the image `mcr.microsoft.com/playwright` of the same version |
| scoverage | Coverage (Scala) | — | 2.5.3 (Gradle plugin 9.1) |
| Kover | Coverage (Kotlin) | — | 0.9.11 |
| scalafmt / scalafix | Code quality (Scala) | — | 3.11.5 / plugin 0.3.1 (SemanticDB 4.17.4) |
| ktlint / detekt | Code quality (Kotlin) | — | 1.8.0 (run by Spotless 8.12.0) / 1.23.8 |
| OSV-Scanner | Dependency audit | — | 2.8.1 (Docker image, `make audit`) |
| Trivy | Security scan (repository and images) | — | installed on the host, 0.77.0 when added (`make trivy`, report only) |
| OpenGrep | Static analysis of our own code | — | installed on the host, 2.3.0 when added (`make sast`, report only); rules: `semgrep-rules` at commit `8e3789b` |
| Gradle Versions Plugin | Build plugin | — | 0.67.0 (`make deps-updates`) |
| mermaid-cli | Check of the diagrams in the documents | — | 12.0.1 (Docker image, `make docs-check`) |
| Docker base image | Infrastructure | openjdk:8-jre-alpine | Paketo buildpacks via `bootBuildImage`: `ubuntu-resolute-builder:0.1.94`, `ubuntu-resolute-run-tiny:0.0.68` |
| Docker Compose file | Infrastructure | format version 2 | Compose Specification |
