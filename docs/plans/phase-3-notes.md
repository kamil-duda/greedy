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
