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
