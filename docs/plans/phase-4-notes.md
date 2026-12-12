# Phase 4 notes: measurements and findings

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB) for the Testcontainers runs. Task numbers refer to `docs/plans/phase-4.md`.

## Gradle caches

The local build cache is on (`org.gradle.caching=true` in `gradle.properties`; Gradle keeps it in `~/.gradle/caches/build-cache-1`). These tasks never use it:

- `integrationTest` in both modules. They run against Docker images and containers, which are not declared inputs. For the same reason they are never up to date either, so `make test-it` always runs. Before, a second `make test-it` with nothing changed was `UP-TO-DATE`.
- `acceptance`: it measures a shared server.
- Every Test task in `-PtestOne` mode (`make test-one`).

The scoverage plugin needed two changes (`greedy.scala.gradle.kts`, `ScoverageMeasurements` in `build-logic`):

- The instrumented classes write their measurements into the plugin's data directory, which is not an output of `test`. So a `test` taken from the cache would have left the report without them. Now `test` saves a copy as its own output (`build/scoverage-test-measurements`), and `reportTestScoverage` puts that copy in place of whatever the data directory holds. That also keeps an `integrationTest` run's measurements out of the unit-test report.
- The plugin adds an `upToDateWhen` check to every Test task: "the data directory holds a measurement file". After `clean` it holds none, and Gradle then runs `test` again even when the cache key matches a stored entry (`--info`: "Task.upToDateWhen is false"). `compileScoverageScala` now leaves an empty `scoverage.measurements.placeholder` there as a declared output, and the cache restores it with `scoverage.coverage`. The report reads the placeholder as no measurements.

Kover declares its binary report as an output of `test`, so the app needed nothing.

| Run | Before | With the build cache |
|---|---|---|
| `make clean build`, cache not yet filled | 218 s | 205 s |
| `make clean build` again | 218 s | 5.7 s: every compile and `test` task `FROM-CACHE` (24 tasks from the cache) |
| `make build` warm, nothing changed | 2.6 s | 2.7 s |
| `make build` after a change in `build-logic` | — | 194 s: the change reaches every task's implementation, so every cache key changes |
| `make coverage` after a cache hit | scoverage 100 % statements and branches; Kover 100 % | the same: 533 of 533 statements, 100 % branches; Kover 100 % |
| `make test-it`, twice | 2 min 46 s (Phase 3 final run); the second run up to date | 168 s and 158 s: both ran |
| `make test-one T='*ModeAndHeuristicSpec'`, twice | always ran (`upToDateWhen { false }`) | ran both times, 3.7 s each |
| `make golden` | 470 s (`d6f1c62`) | see the configuration cache below |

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
- `:spark-rules:golden --rerun` with `GoldenFormatsTest`: 460 s, against 470 s before. It had one failure, `public/monks-2 dt log`: Spark's "Not enough memory to build and broadcast the table". That is the failure Phase 3 saw once with 4 cases at a time in 2 GB. Now 8 cases run at a time in 4 GB (`d6f1c62`). It does not come from the configuration cache: the test JVM's settings are the same with or without it. Later `make golden` runs show whether it comes back.

Worth trying again when scoverage's Gradle plugin and Spotless's ktlint step support the configuration cache. `resolveAndLockAll` (`make lock`) would then need `notCompatibleWithConfigurationCache`.
