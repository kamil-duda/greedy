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
| 16 | `c6dfebd`, `9040d5f` | `StackAcceptanceTest`; `make acceptance` starts PostgreSQL too; UCI Mushroom |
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
| `build`, `integrationTest` and `:spark-rules:golden` in one Gradle call, `--parallel` | 10 min 46 s to 14 min 7 s |
| `build` and `integrationTest` in one call | 3 min 13 s |
| `GoldenUploadsIT` (126 inputs) / `GoldenExportIT` (3,355 outputs) / `EndToEndGoldenIT` (10 cases) | 7–11 s / 34–41 s / 36 s |
| `:spark-rules:acceptance` / `:app:acceptance` | about 5 min / 1 min 14 s; with Mushroom about 7 min / 4 min, `make acceptance` 12 min 24 s |
| `:app:measureStorage` | 9 min 29 s |
| Cancelling a run while Spark reads (`JdbcCancelIT`) | 1.2 s until the read ended and its database connections were gone |

### A run through PostgreSQL

`StackAcceptanceTest` on nursery (12,960 rows), one run each, against the same engine on the file itself. The rules were equal.

| Run | Read and induce | Write | Summarize | In all | Engine alone |
|---|---|---|---|---|---|
| `dt` M, 950 rules | 10.9 s | 0.24 s | 0.23 s | 11.4 s | 9.2 s |
| `is` maxCov, 9,094 rules | 18.6 s | 0.39 s | 0.24 s | 19.3 s | 18.5 s |

Mushroom (8,124 rows, 22 attributes and the class), the same way:

| Run | Read and induce | In all | Engine alone |
|---|---|---|---|
| `dt` M, 65 rules | 4.6 s | 4.9 s | 5.5 s |
| `is` maxCov, 1,474 rules | 86.9 s | 87.7 s | 86.4 s |

A second time, on the final code, `is` maxCov took 95.5 s in all and 83.8 s for the engine alone.

In `AcceptanceSpec`, against the reference implementation (in memory, one thread): Mushroom `dt` takes 5.1 s (M), 5.2 s (RM), 14.9 s (maxCov), 11.5 s (poly) and 6.6 s (log), the reference at most 0.9 s; `is` takes 23.5 s (M) and 41.5 s (log), the reference 2.2 s and 4.0 s. maxCov is the slow one because it picks frequent values, so its rules need more rounds.

Writing 1,000,000 generated rules over 4 connections took 5.9 s, about 170,000 rules a second; 9,094 rules went at about 23,000 a second, because starting the write dominates. Storing and preparing nursery took 0.1 s, downloading its rules at most 0.1 s.

### Storage

A 4 GiB file (39.0 million rows, 20 columns): 112 s to store, 185 s to prepare, 121 s to delete; 14.4 GiB in PostgreSQL; 3.2, 15.2 and 26.0 GiB of write-ahead log. Details and what they mean for whoever runs the app: `docs/operations.md`.

## Found on the way

- A B-tree entry holds at most 2,704 bytes, so an index with a rule's texts would make a run with long values fail. `rules_order` holds the run and the decision attribute only, and PostgreSQL sorts.
- PostgreSQL cannot read a large object on the connection that runs `COPY`, so preparing a dataset holds two connections.
- A tag in Spark Connect belongs to the thread that set it: `interruptTag` missed a query submitted from an older pool thread. A run is stopped with `interruptAll` on its own session.
- Spark records the options of a JDBC read or write, password included, in its event log and, for an abandoned execution, in the server's log. The Spark image masks them; `RunExecutorIT` and `JdbcCancelIT` check it.
- PostgreSQL's error details repeat the values of the row that failed. `logServerErrorDetail: false` keeps them out of the app's log.
- Mushroom in mode `is` failed every time in `AcceptanceSpec` with Spark's "Not enough memory to build and broadcast the table". Before a query runs, Spark estimates sizes, and it does not see that the engine multiplies rows: it took the 3.1 million cells of Mushroom's 23 decision tables for less than 10 MB and broadcast them through the 1 GB Connect driver. Only tables handed over from the client's memory were affected, as the acceptance tests do it. Through PostgreSQL Spark knows no size beforehand and waits for the measured ones: the same run worked in the app before the fix. Now `docker/spark/spark-defaults.conf` turns the early choice off for everyone (`spark.sql.autoBroadcastJoinThreshold=-1`, with `spark.sql.adaptive.autoBroadcastJoinThreshold=10MB`). A round then plans up to 42 Spark jobs instead of 33, at about the same time. `make golden` runs in a session of its own, without adaptive execution, and is not changed; the same error, seen there once on `public/monks-2 dt log`, has not come back, and its cause was not looked into.

## Final review

By a fresh reviewer (Opus 5.6) on `33c1909..958b8b1`: "With fixes", nothing critical. It confirmed most of its findings with probes against the code. Each fix has a test that fails without it. An automated security review of the fixes themselves added the limit in row 4.

| Finding | Fix |
|---|---|
| 1. Recovery ran while the server already took requests; an upload that completed meanwhile was handed over twice, and the second hand-over failed it as `upload-lost` | `StartupRecovery` runs before the server starts. `StorageJobs.submit` keeps one job per dataset, which does what the dataset's status asks for |
| 2. The parts of an upload stayed on the disk when the app stopped after storing it, or when PostgreSQL refused it | Parts go when an upload fails; the hourly clean-up removes complete uploads that no dataset waits for; a failed delete is logged and does not fail the dataset |
| 3. Work interrupted by a failure waited for a restart of the app | `StorageJobs.recheck` takes unfinished datasets up again every 5 minutes (`greedy.storage.recheck`) |
| 4. More than 16,384 columns were refused, as malformed CSV | as many columns as a header of 1 MiB can name; tested with 20,000. A row with more values than that is refused as malformed, so it cannot fill the memory |
| 5. The app and tus read the method override and the upload id differently, so an upload could exist without a dataset | both come from tus's own functions |
| 6. The broadcast failure on Mushroom | above, Found on the way. It did not reach runs in the app |
| Test gap: a run that fails after its rules were written (Review Focus 4) | `RunExecutorIT`; the code was right |

Deferred minors, none of them reachable by users yet:

- A header that is not UTF-8 can be refused as `duplicate-column-names` when two names consist only of such letters (`ś`, `ć` in Windows-1250); ingestion would say `not-utf8`.
- `fetchSize` is 10,000 rows whatever their width: thousands of columns with long values can run an executor out of memory.
- `RunExecutor`, `Ingestion` and `StorageJobs` catch exceptions, not an `OutOfMemoryError`. In the container the app exits on one and recovers at the next start.
- `GreedyProperties.Spark` would print its password in `toString`.
- The original of a dataset in `DELETING` can still be opened.
- An upload whose `info` file cannot be read counts as gone, and its data file stays.
- The 4 GiB measurement starts after tus; the largest upload over HTTP in the tests is 5 MiB.

## Decisions taken during the work

Where the plan left something open or did not fit, beyond what the sections above say:

- **Uploads.** Text after a closing quote, or a quote that is never closed, is refused as `malformed-csv` (approved by the owner as part of registry #14); so is a value over 16 Mi characters, which the parser cannot tell from an unclosed quote. A client may delete only an upload that is still going. A NUL in a file name becomes U+FFFD. An upload expires when tus drops it, so one that is still going after 24 hours survives.
- **Files the app refuses on purpose.** `;`-separated files (as `too-few-columns`) and Windows-1250 (registry #19). The original of a refused file stays until its owner deletes the dataset. The header is checked early only between chunks: a file sent in one piece is checked at its end.
- **Deleting.** A dataset's deletion waits for its running run, because a late commit of Spark's would break it. A run whose dataset is being deleted is not found any more, its downloads included.
- **Runs.** The number of stored rules is compared with the engine's summary before a run succeeds. The Spark session's id comes from the run's id and its creation time, because the server never reopens an id and ids start over in a new database.
- **Schema.** `users.must_change_password` defaults to true; `rules.owner_id` and `run_statistics.owner_id` have no foreign key.
- **Download names** keep bidirectional and other invisible characters, encoded as RFC 5987 says: they cannot break the header, only look odd.
- **Passwords.** The app knows the schema owner's password, because it runs the migrations when it starts. Separating the two is a question for Phase 5.
- **Build.** `make test-it` always runs. Kover and scoverage count unit tests only.

## Open points for Phase 5 and later

- A queue in front of `RunExecutor`, with the limits of PLAN.md; it accepts only `READY` datasets now.
- Cancelling: `interruptAll` on the run's session, not a tag. Deleting a dataset waits for its running run; it should interrupt it.
- Progress: `StoredInduction` calls `RuleInduction.induce` without a `RoundListener`, and `runs.progress` stays 0.
- A download that fails half-way must break the connection, so that a browser does not keep a cut-off file as complete.
- A limit on concurrent downloads: each holds a database connection for as long as the client reads.
- Controllers for `UploadService`, `ExportService` and `DatasetDeletion`; error codes to messages; limits per user (datasets, storage, queued runs).
- A run whose end cannot be written, because the database is away at that moment, stays `RUNNING` until the next start of the app, and the deletion of its dataset waits for it. The queue should end such runs.
- One process runs the app: `StorageJobs` keeps in memory which datasets have a job.
- The legacy csv formats write values as they are. A value with a comma or a line break starts a new cell, and a spreadsheet may run that cell as a formula (`x,=1+1`). That is registry #6, moved from Phase 7 to the start of Phase 5, before the download route exists (owner, 2026-12-23).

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
