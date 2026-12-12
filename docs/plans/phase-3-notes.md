# Phase 3 notes: measurements and findings

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB) for the Testcontainers runs. Task numbers refer to `docs/plans/phase-3.md`.

## What was built

| Task | Commit | What |
|---|---|---|
| 1 | `6f99204` | Reference implementation (oracle, test code) with switchable semantics (`Semantics`: legacy or exact arithmetic, MCD tie order, empty conditions in MCD); ScalaCheck generators; behaviours shared by oracle and engine (`behaviours/`, `Inducer`) |
| 2 | `85334d9` | Legacy output writers (`LegacyOutputs`: rses, csv, csvm) and manifest updates (`GoldenCorpus.update`, the `registry` key) in `test-support` |
| 3 | `c0f8f7d` | `OracleGoldenSpec` (oracle vs goldens, legacy rankings), `make golden G=<regex>`, `make golden-update R=<n> [DRY=1]` |
| 4 | `c974e3b` | `DecisionTables.prepare`: `dt`/`is` tables, de-duplication, MCD, long form (`rows`, `cells`), all in Spark |
| 5 | `fb3dc04` | `Scores`: the five heuristic keys as Spark columns, legacy arithmetic |
| 6 | `0995892` | `Rounds`: induction in rounds; `RuleInduction.induce` runs; `RoundListener`; the golden runner induces 4 cases at a time |
| 7 | `d5965af` | `RuleStatistics.summarize` (coverage and length per decision attribute), checked against every csvm golden |
| 8 | `4e6fb04` | Registry #2: MCD ties to the smallest decision value; 200 goldens regenerated |
| 9 | `a7b4f44` | Registry #10: groups with an empty condition resolved; 10 goldens (`edge/empty-cells`) |
| 10 | `4d8529c` | Registry #12: exact score comparison; no golden changed |
| 11 | `3e617c9` | Registry #1: holds by construction; `RuleSetSpec` and the proof |
| 12 | `6daa3bf` | `make acceptance` on the local Spark services; `datasets/uci/nursery.csv`; periodic GC on the Connect server |

## The engine

- Preparation (`DecisionTables`): columns renamed by position (`c0`…), nulls read as `""`, the row as one array, `distinct`, one copy per decision table (`explode` over table indices), MCD by group-by and join (`min(struct(-count, decision))`), tables with fewer than two decisions dropped by a join. The prepared tables are long: `rows(table, row, decision)` and `cells(table, row, attr, value)`, row ids frozen by one eager `localCheckpoint`.
- Rounds (`Rounds`): every unfinished rule of every table grows at once. A rule is `(table, rule, decision, node, conditions, nT, nTd)`, where `node` is its condition set (sorted), and rows reach nodes through `members(table, node, row)`, so rules with equal condition sets share one subtable. Each round: counts `N(T(a))`, `N(T(a),d)` by group-by over members ⋈ cells ⋈ rows; the candidate's key (`Scores.key`), filtered by `Scores.eligible`; the winner per rule `min(struct(key, attr, value, …))` (ties to the earliest attribute); a rule whose `N(T(a)) = N(T(a),d)` is finished with support `N(T(a),d)`. A rule with no eligible candidate fails the run with `IllegalStateException` naming the decision attributes. Every round's state, finished rules and memberships are re-rooted in fresh local checkpoints, so nothing references the previous round.
- No RDDs, no UDFs, no `collect` in `spark-rules` (the collect guard's allowlist is empty); the code compiles against `spark-sql-api` only and runs unchanged on a classic session and over Spark Connect.
- Exact comparison (registry #12): M and maxCov are counts; RM and poly are `decimal(20,0)` quotients, typed `decimal(38,18)` or wider under both `allowPrecisionLoss` settings, exact below 10^9 rows; log decomposes `alpha + 2 = c^k` (`c` not a perfect power, exact below 2^53) and keys on `(beta / k) / log2(c)`, so equal scores give bitwise-equal keys; untied scores closer than double precision (roughly 10^7 rows behind one rule) follow double arithmetic (owner decision 3).

## Registry changes

| Registry | Cases changed | Notes |
|---|---|---|
| #1 conditions as a set | 0 | holds by construction (0 permutation duplicates in 78,767 golden rule lines) |
| #2 MCD ties by value | 200 in 40 input-modes | all in `mcd-ties.json`; equals the Task 3 dry run |
| #10 empty conditions in MCD | 10 (`edge/empty-cells`) | from legacy's `NoSuchElementException` to outputs |
| #12 exact comparison | 0 | legacy's Float and double rounding never changed a choice on the corpus |

## What the oracle confirmed about legacy

- All 1,210 comparable golden cases are reproduced under legacy semantics: counts subtracted in `Float`, RM and poly divided in `Float`, maxCov counts in `Float`, log with `StrictMath.log10` in double. No oracle fix was needed.
- An empty decision never wins an MCD group (legacy's `collect_set` dropped the null), and a group with an empty condition is never merged (the join never matched null), which made `edge/empty-cells` throw.
- MCD ties followed hash order: 200 cases needed a ranking other than ascending; `mcd-ties.json` (110 input-modes) is exactly where ties occur.
- RM keeps a condition that does not narrow the table when its score is best (pinned as Review Focus 4 against the legacy code).

## Spark Connect gaps Phase 1 left, now answered

- Local checkpoints per run work over Connect and are released: a closed session's blocks go at the Connect driver's next GC, so the Connect server needs `spark.cleaner.periodicGC.interval` well below the 30-minute default (`compose.yaml`: 1 min).
- Joins at nursery scale: 12,960 rows × 9 attributes in `is` mode (9 tables) completes in 18–41 s; jobs per round do not depend on rows (22–33).
- Concurrent sessions: two runs at once give the rules each gives alone.
- No UDFs were needed: the exact log key uses built-in `pow`, `rint` and `log2`.

## Open points for Phase 4 and later

- Partition sizing: AQE's coalescing was enough for a 3-row file (1.75 s); the app need not size shuffle partitions for small inputs. Large inputs were not measured beyond nursery.
- Rule-write throughput: rules arrive as a DataFrame in `RuleColumns`; writing nursery's 9,094 maxCov rules to PostgreSQL is Phase 4's to measure.
- The `KnownDifferences` goldens (`edge/bom-crlf` #13, `edge/quoted-values` #14, `edge/duplicate-names` #11) are updated with the upload path in Phase 4.
- The log key still costs about 10–20 times the CPU of the other keys per candidate after the final review's fix (see Final review); on nursery that is 1.3 times the slowest other heuristic in `dt`, 1.03 in `is`. Engine optimization is a Phase 7 item (PLAN.md).
- Spark's per-job overhead dominates small and medium inputs: about 25 jobs a round, so nursery takes 10–21 s where the in-memory reference takes under 1.2 s.
- Connect sessions in the app (Phase 5): a closed session's checkpoints are released at the server's next GC. Within a live session, a run's frames go only after a client GC and then a server GC, and the server's plan cache (16 resolved plans per session) keeps the checkpoints of the last plans alive until the session closes (see Follow-ups to the review). The app should use one session per run and close it after reading the rules, as `AcceptanceSpec` does. `RuleInduction.induce` is eager, and the DataFrame it returns reads local checkpoints valid only while its session lives.

## Reference implementation against the golden corpus (Task 3)

- `OracleGoldenSpec` (legacy semantics, all 1,210 comparable cases): 1,210 pass with `StrictMath.log10`, no oracle fix needed; 7.5 s.
- 200 cases pass only with a legacy MCD ranking other than ascending.
- `make golden-update R=2 DRY=1`: 200 cases change, in 40 input-modes (`dt`: 11 per heuristic, `is`: 29 per heuristic), all listed in `mcd-ties.json`.

## Engine with legacy semantics (Task 6)

| Run | Time | Result |
|---|---|---|
| `make build` | 2 min 53 s (was 15–35 s before the engine ran) | green; `registry #2` and `registry #10` pending on the engine |
| `make test-it` | 2 min 12 s | green |
| `make golden`, one case at a time (`local[2]`) | 27 min 27 s | `OracleGoldenSpec` 1,210/1,210; `GoldenRulesSpec` 790 pass, 410 fail, 60 cancelled |
| `make golden`, 4 cases at a time (`local[4]`) | 14 min 38 s | `OracleGoldenSpec` 1,210/1,210; `GoldenRulesSpec` 800 pass, 400 fail, 60 cancelled |

Every `GoldenRulesSpec` failure carries the MCD-tie note and lies in an input-mode of `mcd-ties.json` (82 and 80 input-modes in the two runs): the interim engine breaks MCD ties with `max_by`, whose choice is unspecified, as legacy's was. Registry #2 (Task 8) makes the order defined.

Slowest engine specs on the classic session: `HeuristicChoiceSpec` 43 s, `EngineOracleSpec` 38 s (25 generated tables), `RulePropertiesSpec` 30 s, `RuleInductionSpec` 16 s. A small induction takes about 0.3 s on `local[2]`.

## Statistics and the golden heap (Task 7)

- `GoldenRulesSpec` checks the statistics of every passing case that has a csv-with-metadata golden (629 cases): coverage and length min, max and Float average all match legacy's.
- `make golden` with statistics: 14 min 56 s; 799 pass, 400 MCD-tie failures, 60 cancelled, and one `SparkException: Not enough memory to build and broadcast the table` (`fixtures/tic-tac-toe is poly`, which passed in the two runs before). Four concurrent cases share the test JVM's 2 GB with the local-checkpoint blocks, which are freed only when the garbage collector notices them; the `golden` task now has a 4 GB heap. Task 12 checks whether checkpoints are released during a long session.

## Registry #2: MCD ties by decision value (Task 8)

- `make golden-update R=2`: 200 cases in 40 input-modes (`dt` 11 and `is` 29 per heuristic), as the Task 3 dry run said; 600 output files and `manifest.json` changed, all inside `mcd-ties.json`; 10 s.
- `make golden`: `GoldenRulesSpec` 1,200 pass, 0 fail, 60 cancelled; `OracleGoldenSpec` 1,210/1,210, and no case needs a ranking other than ascending any more (200 before); 12 min 59 s.
- `make test-it`: 2 min 9 s.

## Registry #10: empty conditions in MCD (Task 9)

- `make golden-update R=10`: 10 cases, all `edge/empty-cells` (legacy's `NoSuchElementException`), as the plan expected; `dt` gets an empty rule set (csvm a format error), `is` 4 rules. No other golden input has an inconsistent group with an empty condition.
- `make golden`: `GoldenRulesSpec` 1,210 pass, 0 fail, 50 cancelled (`edge/empty-cells` is compared now); `OracleGoldenSpec` 1,210/1,210, the `edge/empty-cells` cases under `Semantics.afterRegistry(10)`; 12 min 31 s.
- `make test-it`: 2 min 19 s.

## Registry #12: exact score comparison (Task 10)

- RM and poly keys are `decimal(20,0)` quotients; Spark types them `decimal(38,18)` or wider under both settings of `spark.sql.decimalOperations.allowPrecisionLoss` (`ScoresSpec`), exact below 10^9 rows.
- log keys tie exactly where the scores are equal (`alpha + 2 = c^k` decomposition, exact below 2^53). Untied scores closer than double precision, which takes roughly 10^7 rows behind one rule, follow double arithmetic and may differ from the exact order (owner decision 3).
- `make golden-update R=12`: 0 cases. Over all 1,210 comparable cases, legacy's Float and double rounding never changed a choice, so the commit has no golden files.
- `make golden`: 0 failures (1,210 pass, 50 cancelled), 12 min 47 s, no slower than with legacy keys; `make test-it` 2 min 16 s; `make build` 2 min 44 s.

## Registry #1: conditions as a set (Task 11)

Holds by construction (proof in `RulePropertiesBehaviour`'s Scaladoc); `RuleSetSpec` passed at once on its first run, 5 heuristics × 2 modes on one generated table (35 s classic, 45 s over Connect). `make build` 3 min 15 s, `make test-it` 3 min 11 s, `make golden` 0 failures in 13 min 8 s.

## Acceptance on the local Spark services (Task 12)

`make acceptance` (`AcceptanceSpec` over Spark Connect against `make spark-up`: worker 2 cores / 3 GB, Connect driver 1 GB, executor 2 GB, on Colima `docker`, 4 CPUs / 8 GB): 5/5 in 6 min 18 s. Every run has its own Connect session tagged `greedy-acceptance-<uuid>`; the driver's REST API carries the tag in `jobTags`, so jobs are counted per run.

Job counts (mode `is`, M; `paper-sample`'s decision column is constant, so in `dt` it has no rounds):

| Input | Preparation | Per round | Reading the rules | Total | Time | Rules |
|---|---|---|---|---|---|---|
| `fixtures/paper-sample` (3 rows) | 11 | 28 | 2 | 41 | 9.7 s with job polling | 5 |
| nursery, first 300 rows | 12 | 33 26 25 25 25 22 | 2 | 170 | 10.6 s | 124 |
| nursery (12,960 rows) | 12 | 32 25 25 25 24 26 26 23 | 2 | 220 | 23.5 s | 4,903 |

Per round 22–33 jobs whatever the rows; the test's bound is the 3-row round (28) plus a margin of 5, and total ≤ (rounds + 2) × bound.

Speed: `paper-sample` is/M 1.98 s on the first run, 1.75 s on the second (bound 5 s), with the default shuffle partitions (AQE coalesces them); Phase 5 need not size partitions for small files.

Nursery (`datasets/uci/nursery.csv`), every heuristic in both modes, rules equal to `Oracle.induce(…, Semantics.Target)` in all ten:

| Mode | M | RM | maxCov | poly | log |
|---|---|---|---|---|---|
| `dt` time / rules | 10.1 s / 950 | 9.9 s / 855 | 9.9 s / 1,981 | 9.5 s / 973 | 23.2 s / 872 |
| `is` time / rules | 18.0 s / 4,903 | 17.8 s / 3,615 | 20.2 s / 9,094 | 18.3 s / 4,090 | 41.3 s / 3,590 |
| reference implementation, `dt` / `is` | 0.4 s / 0.8 s | 0.3 s / 0.9 s | 0.3 s / 0.9 s | 0.2 s / 0.9 s | 0.4 s / 1.1 s |

At this size Spark's per-job overhead (about 25 jobs a round) dominates; the in-memory reference is 20–40 times faster. log took about twice as long as the other heuristics; the final review traced it to the exact log key's cost per candidate and its fix brought log to 13.1 s (`dt`) and 20.6 s (`is`) (see Final review).

Checkpoint release: persisted RDDs (`/storage/rdd`) went from 0 before the runs to 33 RDDs / 225 MB after them, and back to 0 within 50 s. Blocks of a closed session are freed only at the Connect driver's next GC: in the first run, without a setting, 71 RDDs stayed through 3 idle minutes and one forced GC (`jcmd 1 GC.run`) freed 70 of them (one 12.5 KB RDD stayed; it did not recur). `compose.yaml` now sets `spark.cleaner.periodicGC.interval=1min` on the Connect server; a deployment outside Compose needs the same. The executors' `memoryUsed` in the REST API is no measure: it read 3.6 GB on a driver with 455 MB of storage memory.

Concurrency: nursery `dt` RM and poly on two sessions at once took 15.0 s each, 15.1 s together (about 10 s each alone), with the same rules as alone.

## Final verification (Task 13)

Each target in its own `make` invocation, on 2026-12-12:

| Step | Result | Time |
|---|---|---|
| `make clean build` | pass | 3 min 30 s |
| `make test-it` | pass | 2 min 46 s |
| `make golden` | 0 failures: `GoldenRulesSpec` 1,210 pass, 50 cancelled; `OracleGoldenSpec` 1,210/1,210; `GoldenFormatsTest` | 13 min 4 s |
| `make lint` | pass | 19 s |
| `make coverage` | `spark-rules` (scoverage) 100 % statements, 100 % branches; `app` (Kover) 100 % lines, 100 % branches | 12 s (reports from the build) |
| `make acceptance` | 5/5; per-round bound 33; `paper-sample` 1.66 s warm; storage 32 RDDs / 133 MB back to 0 in 5 s; two concurrent nursery runs 14.2 s | 5 min 16 s |
| `make spark-down` | pass | 2 s |

The collect guard's allowlist is empty; `git diff a92cff3 -- legacy/src golden/inputs` is empty; no `greedy-` containers or `caffeinate` processes were left.

## Final review

A fresh reviewer (Opus) reviewed `a92cff3..15a88d6`: 0 Critical, 1 Important, 7 Minor, verdict "With fixes". All five Review Focus items held, also in its own probes: null cells and awkward names end to end, degenerate tables, RM's non-narrowing condition, and the #2 order in a harsher engine-vs-oracle differential of 200 tables with 0 failures. Its 12,000 log and 3,000 RM key pairs matched exact `BigInt` arithmetic.

The Important finding: the exact log key cost about 27 µs of CPU per scored candidate against 0.2 µs for the other keys. Each of its 61 branches ran `pow`, `round` (which allocates a `BigDecimal`) and `pow` again. The struct of `c` and `k` also made Spark run the whole chain once per field. The notes had called this "about twice as slow"; at the large-input target it would cost core-hours per round.

The fix keeps every key bitwise equal: identical for every `alpha + 2` from 2 to 2,000,001 and for values near 2^52, and the golden corpus is unchanged. It has three parts:
- a guard `x >= 2^k` in front of each branch, so a value tries only the exponents its size allows;
- `rint` instead of `round`;
- no struct: each branch computes its own key, and the prime exponents alone decide whether a value is a perfect power, so the full chain runs only for those.

| Log key, 3M candidates twice (classic `local[2]`) | Time |
|---|---|
| before the review | about 80 s |
| guard and `rint` | 14.6 s |
| no struct | 7.3 s |
| prime gate (committed) | 3.8 s |
| M key, for comparison | 0.2 s |

`AcceptanceSpec` now checks that log takes at most 1.5 times as long as the slowest other heuristic on nursery. It failed before the fix (`dt` 22.2 s against 10.0 s) and passes after it: `dt` 13.1 s against 10.0 s, `is` 20.6 s against 20.0 s.

The seven minors are deferred (`phase-3-ledger.md`): storage sampled per round in `AcceptanceSpec`, the join order in `Rounds.nextMembers`, `induce`'s unreachable `@throws`, stale docs, the `RoundListener` and `induce` Scaladoc, a deadline for `settledJobs`, and a larger generator in the golden task.

## Follow-ups to the review (2026-12-12)

The seven deferred minors, done at the owner's request:

| Minor | Change | Evidence |
|---|---|---|
| Release during a run unseen | `AcceptanceSpec`: "while its session is open, a run holds only the checkpoints its rules read: one per round" | nursery `is` M: 35 RDDs at the end, 8 (13 MB) after 46 s; a mutation that keeps each round's frame holds 16 |
| Join order in `nextMembers` | cells first, then transitions (at most members × attributes rows) | rules unchanged (engine specs, `WideTablesSpec`, golden); nursery `is` 5–10 % faster (16.8–19.6 s against 18.1–20.6 s), dt unchanged; 214 jobs against 220 |
| Unreachable `@throws` | `RuleInduction.induce` documents it as a broken invariant | Scaladoc |
| Stale docs | `PLAN.md` pending tests, two spec headers, `golden/README.md`, `README.md` | registry tests now fail once they pass (`pendingUntilFixed`), `InducerSuiteSpec` |
| `RoundListener` and `induce` docs | not called without rules; eager; result reads session-scoped checkpoints | Scaladoc |
| `settledJobs` without deadline | `testing/Polling.settle`, 2 minutes | `PollingSpec` (the old loop hung until `failAfter`) |
| Small generator | `Generators.wideTables` and `differential/WideTablesSpec`, 100 tables in the `golden` task (about 3 minutes; 200 took 365 s) | a mutation that trims attribute names fails it and passes `EngineOracleSpec` |

The new release check found what the old one could not: with Spark Connect's plan cache on (the default), the same run held 25 RDDs / 107 MB for as long as its session stayed open. The cache keeps the resolved plans of the session's last 16 queries, and those reference their checkpoints. With `spark.connect.session.planCache.enabled=false` (a session setting) only the 8 checkpoints of the finished rules remain, so `Rounds` itself holds nothing; the check turns the cache off for its session. For the app, `PLAN.md` (Architecture) now says why each run's session is closed once its rules are read.

The job-count margin went from 5 to 8: the first round of a larger table plans 5–6 more jobs than the 3-row table's only round (27–28 against 32–33). In Task 12 the full nursery's first round sat exactly at the old bound, and one job less in the 3-row round made the bound fail; no round grew.

## A faster `make golden` (2026-12-12)

At the owner's request, without dropping a case: `make golden` went from 970 s to 470 s (`GoldenRulesSpec` 760 s → 355 s, `WideTablesSpec` 190 s → 89 s, `OracleGoldenSpec` 5 s).

Where the time went: the corpus's tables are tiny, so the work per Spark query dominates, not the data. A Java Flight Recorder profile of the runner showed it: Spark's `ClosureCleaner` reading class files out of jars (ASM `ClassReader`, zip lookups), compiling generated code (Janino, `stripMargin`), and Catalyst's tree work. The run is CPU-bound, with a large kernel share (39 % system time with three JVMs).

Measured on 190 cases (20 random inputs), one JVM unless stated:

| Setting | Time of the cases |
|---|---|
| 4 threads, Spark defaults (adaptive execution, 4 partitions), prepared once per input and mode | 102 s |
| 3 JVMs × 4 threads, the same cases split by input | 124 s wall (each JVM 108–118 s) |
| 8 threads | 82 s |
| 8 threads, one partition and parallelism 1 | 81 s |
| 8 threads, adaptive execution off, 4 partitions | 116 s |
| 8 threads, one partition, parallelism 1, adaptive execution off | 65 s |
| 10 threads, the same | 61 s |

Kept:
- `GoldenRulesSpec` prepares each input once per mode and runs the five heuristics on it.
- It runs 8 cases at a time on `local[8]` (`-Pgolden.threads`).
- While it runs, the session uses one partition per stage and no adaptive execution (`CorpusSettings`, restored afterwards). Unit and integration tests, acceptance and `WideTablesSpec` keep Spark's defaults, so adaptive execution and several partitions stay covered on generated, wide and nursery tables.
- `WideTablesSpec` checks 4 tables at a time (ScalaCheck workers).

Dropped after measuring: parallel test JVMs with the corpus split between them. They did not help, because one JVM already uses the CPU. `-Pgolden.jvmArgs` passes JVM arguments, e.g. `-XX:StartFlightRecording=...`, for the next profile.
