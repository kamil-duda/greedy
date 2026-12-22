# Phase 4 notes: measurements and findings

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB) for the Testcontainers runs. Task numbers refer to `docs/plans/phase-4.md`.

## What was built

| Task | Commit | What |
|---|---|---|
| 1 | `a0659ba`, `72f82af` | Gradle caches tried and left off (below) |
| 2 | `fb7c166` | PostgreSQL schema with Flyway, roles `greedy_app` and `greedy_spark`, `.env` keys, Testcontainers stack (`TestStack`) |
| 3 | `d536d36`, `5d9747d` | `GoldenUpdate` for changes in reading uploads; `UploadReader`: RFC 4180, strict UTF-8, ragged rows refused (registry #14, #19, #20) |
| 4–7 | `2ff2b6f`, `3669c0e`, `75ec72e`, `7568a70` | Registry #13, #11, #15, #21 |
| 8 | `8055198` | `DatasetStore` (original into a large object), `Ingestion` (rows through `COPY`) |
| 9 | `12c5670` | tus uploads, hand-over in the background, recovery at startup (registry #16, #17) |
| 10 | `0f8c386`, `2fe0c98` | Deletion in the background; the 4 GiB measurement and `docs/operations.md` |
| 11 | `3b8421c`, `205580b` | `JdbcDatasets`, `JdbcRules`; `RunExecutor`, `SparkSessions` |
| 12 | `744b382` | Streaming downloads in the legacy formats (registry #4, #18) |
| 13 | `19e4c7a` | Registry #5: download names |
| 14 | `0af696b` | Registry #3: rule order; goldens byte for byte |
| 15 | `6774b15` | `EndToEndGoldenIT` |
| 16 | `c6dfebd` | `StackAcceptanceTest`; `make acceptance` starts PostgreSQL too |
| 17 | `d40939b` | `legacy/` deleted; `c6dfebd` is the last commit that has it |

There are no HTTP routes for users yet: the tests reach uploads and downloads through controllers that exist only in the test sources. Phase 5 adds the real ones, behind login.

## Registry changes

| Registry | Golden cases changed | Notes |
|---|---|---|
| #3 rule order | 863 (2,589 files) | order of lines and csv indices only; the other 367 cases were in this order already |
| #4 format at download, #5 names, #18 content types | 0 | tests on `ExportService` and `DownloadNames` |
| #11 names with dots; duplicates refused | 20 | `edge/dotted-names` now has outputs, `edge/duplicate-names` is `rejected` |
| #13 byte order mark | 10 | `edge/bom-crlf` |
| #14 RFC 4180 quoting | 10 | `edge/quoted-values` |
| #15 empty and header-only files refused | 20 | `edge/empty-file`, `edge/header-only` |
| #16 large files, #17 upload name, #19 UTF-8, #20 ragged rows, #21 one column | 0 | no golden input shows them; own tests |

## Timings

| What | Time |
|---|---|
| `build`, `integrationTest` and `:spark-rules:golden` in one Gradle call, `--parallel` | 10 min 46 s to 13 min 55 s |
| `build` and `integrationTest` in one call | 3 min 13 s |
| `GoldenUploadsIT` (126 inputs) / `GoldenExportIT` (3,355 outputs) / `EndToEndGoldenIT` (10 cases) | 7–11 s / 34–41 s / 36 s |
| `:spark-rules:acceptance` / `:app:acceptance` | about 5 min / 1 min 14 s |
| `:app:measureStorage` | 9 min 29 s |
| Cancelling a run while Spark reads (`JdbcCancelIT`) | 1.2 s until the read ended and its database connections were gone |

### A run through PostgreSQL

`StackAcceptanceTest` on nursery (12,960 rows), one run each, against the same engine on the file itself. The rules were equal.

| Run | Read and induce | Write | Summarize | In all | Engine alone |
|---|---|---|---|---|---|
| `dt` M, 950 rules | 10.9 s | 0.24 s | 0.23 s | 11.4 s | 9.2 s |
| `is` maxCov, 9,094 rules | 18.6 s | 0.39 s | 0.24 s | 19.3 s | 18.5 s |

Writing 1,000,000 generated rules over 4 connections took 5.9 s, about 170,000 rules a second; 9,094 rules went at about 23,000 a second, because starting the write dominates. Storing and preparing nursery took 0.1 s, downloading its rules at most 0.1 s.

### Storage

A 4 GiB file (39.0 million rows, 20 columns): 112 s to store, 185 s to prepare, 121 s to delete; 14.4 GiB in PostgreSQL; 3.2, 15.2 and 26.0 GiB of write-ahead log. Details and what they mean for whoever runs the app: `docs/operations.md`.

## Found on the way

- A B-tree entry holds at most 2,704 bytes, so an index with a rule's texts would make a run with long values fail. `rules_order` holds the run and the decision attribute only, and PostgreSQL sorts.
- PostgreSQL cannot read a large object on the connection that runs `COPY`, so preparing a dataset holds two connections.
- A tag in Spark Connect belongs to the thread that set it: `interruptTag` missed a query submitted from an older pool thread. A run is stopped with `interruptAll` on its own session.
- Spark records the options of a JDBC read or write, password included, in its event log and, for an abandoned execution, in the server's log. The Spark image masks them; `RunExecutorIT` and `JdbcCancelIT` check it.
- PostgreSQL's error details repeat the values of the row that failed. `logServerErrorDetail: false` keeps them out of the app's log.
- `make golden` failed once on Spark's "Not enough memory to build and broadcast the table" (during the configuration cache trial). It has not come back in the runs since.

## Open points for Phase 5 and later

- A queue in front of `RunExecutor`, with the limits of PLAN.md; it accepts only `READY` datasets now.
- Cancelling: `interruptAll` on the run's session, not a tag. Deleting a dataset waits for its running run; it should interrupt it.
- Progress: `StoredInduction` calls `RuleInduction.induce` without a `RoundListener`, and `runs.progress` stays 0.
- A download that fails half-way must break the connection, so that a browser does not keep a cut-off file as complete.
- A limit on concurrent downloads: each holds a database connection for as long as the client reads.
- Controllers for `UploadService`, `ExportService` and `DatasetDeletion`; error codes to messages; limits per user (datasets, storage, queued runs).
- A deletion that fails is retried only at the next start of the app.
- The legacy csv formats write values as they are: no quoting, and a value that starts with `=` is a formula to a spreadsheet. That is registry #6, planned for Phase 7; better done before the download route is public.

## Gradle caches

The local build cache was tried and turned off again: the owner's call on 2026-12-12, on the recommendation below. `integrationTest` stays never up to date in both modules. It runs against Docker images and containers, which are not declared inputs, so `make test-it` now always runs. Before, a second `make test-it` with nothing changed was `UP-TO-DATE`.

What the build cache needed and what it gave:

- The scoverage plugin writes its measurements into its data directory, which is not an output of `test`. So `test` had to save a copy as its own output, for the report to put back after a cache hit.
- The plugin also adds an `upToDateWhen` check to every Test task: "the data directory holds a measurement file". After `clean` it holds none, and Gradle then reruns `test` even when the cache key matches a stored entry (`--info`: "Task.upToDateWhen is false"). `compileScoverageScala` had to leave an empty placeholder measurement file there.
- `integrationTest`, `acceptance` and every Test task in `-PtestOne` mode had to stay out of the cache.

| Run | Without the build cache | With it |
|---|---|---|
| `make clean build`, cache not yet filled | 218 s | 205 s |
| `make clean build` again | 218 s | 5.7 s: every compile and `test` task `FROM-CACHE` |
| `make build` warm, nothing changed | 2.6 s | 2.7 s |
| `make build` after a change in `build-logic` | — | 194 s: every cache key changes |
| `make coverage` after a cache hit | scoverage 100 % statements and branches; Kover 100 % | the same: 533 of 533 statements, 100 % branches; Kover 100 % |
| `make test-it`, twice | 2 min 46 s (Phase 3 final run); the second run up to date | 168 s and 158 s, both ran (never up to date) |
| `make test-one T='*ModeAndHeuristicSpec'`, twice | always ran (`upToDateWhen { false }`) | ran both times, 3.7 s each |
| `make golden` | 470 s (`33c1909`) | see the configuration cache below |

Why it was turned off:

- It pays only after `clean` or on returning to an earlier state of the code. An ordinary edit-and-build changes the inputs anyway, and a build with nothing changed is up to date without it.
- With it, `make clean build` no longer guarantees that the tests run.
- In exchange it needed the scoverage workaround above in `build-logic`.

## Configuration cache

Tried with `--configuration-cache --configuration-cache-problems=warn`, and left off: two third-party plugins fail under it. This build's own scripts and `build-logic` raised no problem.

| Source | Problem | Effect |
|---|---|---|
| scoverage 9.1 | Groovy closures hold the `Project`. The closures are: `compileScoverageScala`'s action, the `upToDateWhen` it adds to `test`, and checks on `reportTestScoverage` and `checkScoverage`. Gradle reports 4 problems when storing the entry and 4 when loading it | `compileScoverageScala` fails: "Cannot get property 'configurations' on null object", both on the run that stores the entry and on one that reuses it |
| Spotless 8.11 with ktlint 1.8 | none reported | the root project's `spotlessKotlinCheck` and `spotlessKotlinGradleCheck` fail with ktlint's `NoClassDefFoundError: EditorConfigDefaults`; on reuse, `:test-support:spotlessKotlinGradleCheck` fails with an `InvocationTargetException` |
| versions plugin, Kotlin plugin | configuration inputs only (Gradle properties, `local.properties`), no problem | none |

Times with the configuration cache:

- `clean build --no-build-cache`: failed after 3 s (Spotless).
- `integrationTest`: 163 s, without it 158–168 s.
- `:spark-rules:golden --rerun` with `GoldenFormatsTest`: 460 s, against 470 s before. It had one failure, `public/monks-2 dt log`: Spark's "Not enough memory to build and broadcast the table". That is the failure Phase 3 saw once with 4 cases at a time in 2 GB. Now 8 cases run at a time in 4 GB (`33c1909`). It does not come from the configuration cache: the test JVM's settings are the same with or without it. Later `make golden` runs show whether it comes back.

Worth trying again when scoverage's Gradle plugin and Spotless's ktlint step support the configuration cache. `resolveAndLockAll` (`make lock`) would then need `notCompatibleWithConfigurationCache`.
