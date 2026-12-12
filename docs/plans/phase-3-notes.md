# Phase 3 notes: measurements and findings

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB) for the Testcontainers runs. Task numbers refer to `docs/plans/phase-3.md`.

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

At this size Spark's per-job overhead (about 25 jobs a round) dominates; the in-memory reference is 20–40 times faster. log takes about twice as long as the other heuristics, likely the 61-branch exact log key (registry #12, Task 10); a follow-up, not fixed here.

Checkpoint release: persisted RDDs (`/storage/rdd`) went from 0 before the runs to 33 RDDs / 225 MB after them, and back to 0 within 50 s. Blocks of a closed session are freed only at the Connect driver's next GC: in the first run, without a setting, 71 RDDs stayed through 3 idle minutes and one forced GC (`jcmd 1 GC.run`) freed 70 of them (one 12.5 KB RDD stayed; it did not recur). `compose.yaml` now sets `spark.cleaner.periodicGC.interval=1min` on the Connect server; a deployment outside Compose needs the same. The executors' `memoryUsed` in the REST API is no measure: it read 3.6 GB on a driver with 455 MB of storage memory.

Concurrency: nursery `dt` RM and poly on two sessions at once took 15.0 s each, 15.1 s together (about 10 s each alone), with the same rules as alone.
