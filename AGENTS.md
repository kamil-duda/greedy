# AGENTS.md

This file provides guidance to AI coding agents working with code in this repository.

## What this is

A Spring Boot web app that induces decision rules from tabular data with greedy heuristics (M, RM, maxCov, poly, log), in the rough-set tradition of RSES. A user uploads a CSV or an RSES data file (`.tab`), picks a heuristic, a data interpretation and an output format, and downloads the generated rule file.

The repository holds the rewrite of a 2017 Maven project ("legacy" in the docs and the code). That project is gone from the tree; `c6dfebd` is the last commit that has it (`legacy/`), with its commands and architecture in that commit's `AGENTS.md`: `git show c6dfebd:AGENTS.md`. What it produced is in `golden/`.

## Current state: modernization in progress

`PLAN.md` is the source of truth for the rewrite (Gradle/Kotlin app, Scala 2.13 + Spark 4.3 via Spark Connect, multi-user security). Read it before changing anything:
- Every intended change to rule output goes into the behavior-change registry in `PLAN.md` and is delivered as a separate, self-contained change with its updated golden files, so the owner can commit it on its own.
- Comments explain the code as it is, not the rewrite: new code and comments do not refer to phases or tasks (`Phase N`, `Task N`); a `registry #N` reference names the behavior change it implements. Phase 8 removes the existing phase and task references.
- Tick `PLAN.md` checkboxes as work lands; keep the legacy-vs-current versions table in `README.md` current. `README.md`'s Directories section lists every important directory (`path` and one line on what it is); update it in the same commit that adds, moves or removes one.

## Agents work with the superpowers skills

Work in this repository is done with the skills of the `superpowers` plugin **(owner, 2027-01-01)**: before starting on something, check which one fits and follow it. Most used here: `brainstorming` and `writing-plans` before anything new (plans go to `docs/plans/`), `executing-plans` or `subagent-driven-development` to carry a plan out, `test-driven-development` for every feature and fix, `systematic-debugging` for every bug or failing test, `requesting-code-review` and `receiving-code-review` at the end of a phase, and `verification-before-completion` before saying that something works. Where a skill and this file or the owner disagree, this file and the owner win: `finishing-a-development-branch`, for one, offers a merge or a pull request, which the next section rules out.

## Git: agents commit on `master-ai`, the owner pushes

Agents may commit, but only on branch `master-ai` (check with `git status -sb`; on any other branch, stop and ask). `master-ai` is the long-lived branch for this work and is never merged into `master`; do not offer a merge or a pull request against `master`. Agents never run `git push` or `git pull` and never rewrite or move history (`commit --amend`, `reset`, `rebase`, `checkout`, `switch`, `branch`, `tag`, `update-ref`, …); deny rules in `.claude/settings.json` block all of these, so a fix to an earlier commit is a new commit, or a `git revert`. If the owner asks for history to be rewritten, build the new commits with `git commit-tree` (same trees, authors and dates), then give the owner the `git update-ref` and `git push --force-with-lease` commands to run. Run git as plain `git <command>`: no global options (`-c`, `-P`/`--no-pager`, `--git-dir`, `--work-tree`), no absolute path to the binary and no wrappers (`env`, `command`, `xargs`); the deny list blocks those forms too, and where a prefix rule cannot reach, this paragraph is the policy. When commits are ready to go out, ask the owner to push. Allowed: `git add`, `git commit`, `git mv`, `git rm`, `git revert`, `git fetch` and read-only commands (`git status`, `git diff`, `git log`, `git show`, `git blame`, `git rev-parse`). `git restore`, `git stash`, `git worktree` and `git apply` ask the owner first (an `ask` rule), because they can discard work. Commit only files you changed or generated; leave the owner's unstaged edits out unless asked. A behavior change from the registry in `PLAN.md` is always its own commit with its updated golden files.

Commit messages on `master-ai` follow [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/): `<type>(<optional scope>): <subject>`, the subject imperative, starting in lower case (names and acronyms keep theirs: `docs: convert the RSES overview to Markdown`), no full stop; a body that says why; no `Co-Authored-By` trailer or other attribution to an agent (owner, 2026-12-12). Types: `feat` and `fix` for changes to the application's behavior (a registry change names its number, e.g. `feat(rules): …` with "Registry #2" in the body), `test` for tests, test helpers and the golden corpus, `build` for the Makefile, Gradle and Docker, `docs` for documentation, `chore` for agent and repo configuration, plus `refactor`, `perf`, `style`, `ci` and `revert`. Mark a breaking change with `!` after the type or a `BREAKING CHANGE:` footer. Scopes in use: `golden`, `make`, `rules`, `upload`, `runs`, `export`, `accounts`, `security`, `web`, `app`, `acceptance`, `plan`. Commits before `master-ai` branched off (`d0e3e76` and older) predate the rule.

## Long-running work: check on it

Anything that runs for minutes (full suite, golden corpus, Docker builds) runs in the background with output redirected to a log file, and the agent checks on it periodically instead of waiting for the end. Every few minutes: is the log still growing (`ls -la <log>`, `tail`), is the container using CPU (`docker stats --no-stream`)? If nothing has been written for about 5 minutes and the step is not known to be that slow, treat it as stuck: take a thread dump (see Gotchas), find the cause, and say so. Never sit on a silent job. Expected durations: `make build` about 3 min, `make test-it` 3–4 min, `make golden` about 8 min, all three in one Gradle call (`./gradlew --parallel --continue build integrationTest :spark-rules:golden`) 11–15 min, the last two without `build` about 12 min (then scoverage does not instrument them), `make acceptance` about 12 min (the stack started first), `./gradlew :app:measureStorage` about 10 min.

### Keep the Mac awake, and leave nothing behind

The owner's MacBook idle-sleeps 1 minute after the display turns off (`pmset -g`: `sleep 1`, `displaysleep 5`); a dark screen alone is only display sleep, real sleep shows in `pmset -g log | rg 'Entering Sleep|Wake from'`. Claude Code's own `caffeinate -i -t 300` covers only the minutes when the agent is active: on 2026-11-07 the Mac slept between monitor events and paused the golden run for 331 s. So every long job gets its own `caffeinate` tied to it: start the job in the background, take the PID of its `make` process (`pgrep -fl 'make '`), then run `caffeinate -di -w <pid>` in the background (`-d` keeps the display on too, at the owner's request; `-i` alone lets it go dark and lock); it exits with the job. Never start `caffeinate` without `-w <pid>` or `-t <seconds>`. Closing the lid still sleeps the Mac (except in clamshell mode on AC).

Orphaned `caffeinate` processes have kept the Mac awake with no Claude session running. At session start, when a long job ends and before stopping work, check `ps -A -o pid,ppid,etime,args | awk '$4 == "caffeinate"'` (and `pmset -g assertions | rg -A1 caffeinate`). Expected: `caffeinate -i -t 300` whose parent is a live `claude` process, and `caffeinate -di -w <pid>` while `<pid>` runs. Anything else (no `-t`/`-w`, a `-w` PID that is gone, a parent that is gone past its `-t`) is an orphan: `kill` it and tell the owner. Likewise, with no job running `docker ps` shows none of this project's containers (`greedy-*`, Testcontainers). When stopping work, stop only this project's jobs and containers (`make down`), never Colima or containers that belong to other projects.

## Layout

- The Gradle build (root `settings.gradle.kts`, wrapper 9.9.4, on the host's JDK 21): `spark-rules` (Scala 2.13, the engine, compiled against `spark-sql-api` only, so the same code runs on a classic session and over Spark Connect), `test-support` (Kotlin, test code shared by both suites: golden corpus access, `@Pending`, the Spark Connect test container), `app` (Kotlin, Spring Boot 4.1, `127.0.0.1:8081`) and the included build `build-logic` (convention plugins `greedy.kotlin`, `greedy.scala`, `greedy.collect-guard`; every third-party Gradle plugin is its dependency, so module build files apply plugins by id without a version). Versions live in `gradle/libs.versions.toml`.
- `golden/`: the corpus the code is tested against (`golden/README.md`). `compose.yaml` and `docker/`: the local stack (PostgreSQL 18.7, Spark master, worker, Connect server, History Server, and the app in Compose profile `app`).

## Environment

Agents do not install software on the host (Homebrew packages, SDKs, CLI tools, profilers): when a missing tool is needed, ask the owner, who installs it. Adding a tool to an image under `docker/` is asked about first too. Dependencies the build declares (Gradle and Maven dependencies, the images the Makefile pulls) are not installs.

Docker runs in Colima profile **`docker`** (4 CPUs, 8 GB), which is where `DOCKER_HOST` points. After a reboot start it with `colima start docker`; plain `colima start` starts the small `default` profile instead. The host has only JDK 21. OpenGrep (`make sast`, `~/.local/bin/opengrep`) and Trivy (`make trivy`, Homebrew, `/opt/homebrew/bin/trivy`) run on the host, not in Docker; Trivy reads the local images through `DOCKER_HOST` and skips the stack's images that have not been built or pulled yet. Not every container on this Docker host is this project's: `elasticsearch` is stopped to save memory, and its `on-failure` restart policy can bring it back after a Colima restart (`docker stop elasticsearch` stops it again).

Testcontainers (the `integrationTest` tasks: `make test-it`, `make test`, a matching `make test-one`) uses the same Docker. With `DOCKER_HOST` at Colima's host socket, its Ryuk container would mount that host path and fails (`mkdir /Users/…/.colima/docker/docker.sock: operation not supported`); the integration test tasks therefore set `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock` (the socket inside the VM) when `DOCKER_HOST` contains `/.colima/` and the variable is unset (`applyGreedyIntegrationTestDefaults` in `build-logic`), so plain `./gradlew integrationTest` works as well. The Spark Connect test image `greedy-spark:4.3.0-test` is built from `docker/spark/Dockerfile` and kept between runs; Ryuk removes the containers when the test JVM exits. Run the integration tests with the Compose stack down, to leave the VM's memory to them.

The local stack runs through `$(COMPOSE)`: `docker compose`, or the standalone `docker-compose` when the plugin is missing (the case on this machine). Its secrets live in the generated, git-ignored `.env`: `GREEDY_DB_PASSWORD` for the schema owner `greedy` (the PostgreSQL superuser, which runs the migrations), `GREEDY_APP_DB_PASSWORD` and `GREEDY_SPARK_DB_PASSWORD` for the roles `greedy_app` (the app at runtime) and `greedy_spark` (Spark's executors over JDBC), which the app's migrations set at every start. `docker/stack/make-env.sh` writes it once from `.env.example` (`.env.example` is committed), and the targets that read it (`make db-up`, `spark-up`, `up`, `trivy`) append keys added to `.env.example` later, never changing a line; never print `.env`. Deleting `.env` gives new passwords, but the `greedy_pgdata` volume keeps the owner's old one; `make stack-check` reports the mismatch. Memory on the 8 GB VM: worker 3 GB, Connect driver 1 GB, executor 2 GB, PostgreSQL 1.5 GB, app 1 GB.

## Toolchain

Gradle 9.9.4 (wrapper) on JDK 21, Scala 2.13.18, Kotlin 2.3.21, Spring Boot 4.1.4, Spark 4.3.0 (`spark-sql-api` to compile, classic `spark-sql` for the unit tests, the Connect client for the integration tests and the app). Dependency locking is strict: a new dependency, or a plugin that adds a configuration, fails the build until `make lock` records it; commit the changed lockfiles with the change. The Gradle build cache and configuration cache are off (owner, 2026-12-12; `docs/plans/phase-4-notes.md`). `integrationTest` is never up to date, so `make test-it` always runs.

## Commands

Run from the repo root; `make` lists all targets. The Docker recipes live in the `Makefile`.

Timings are warm, with the Gradle daemon running:

```bash
make build                    # compile, lint, collect guard, unit tests, coverage thresholds; no Docker; about 3 min
make test-it                  # spark-rules specs over Spark Connect, app *IT against PostgreSQL (Testcontainers); 2-3 min
make test-one T='*RulesSpec'  # matching tests, unit and integration, in every module (ScalaTest: by class); no match fails
make golden                   # golden corpus against the new code and the reference implementation; G='^fixtures/' filters input ids; about 8 min
make golden-update R=3 DRY=1  # rewrite the goldens a registry change changes, from the reference implementation; DRY=1 reports only
make acceptance               # db-up and spark-up, then the engine alone over Spark Connect (AcceptanceSpec) and runs through PostgreSQL (StackAcceptanceTest); about 12 min
make benchmark L=before       # time and memory of the engine on the local Spark services, into docs/benchmarks/engine/<L>.json; CASES=<regex> picks cases; about an hour, with nothing else running
make benchmark-report         # the charts of docs/benchmarks/engine-optimizations.md and its tables, between the marks; its text is written by hand
make lint                     # check only; make format applies scalafmt, scalafix and ktlint
make coverage                 # scoverage (spark-rules) and Kover (app): reports and thresholds
make lock                     # rewrite the lockfiles after a dependency or plugin change
make audit                    # OSV-Scanner over the lockfiles (Docker); fails on findings
make trivy                    # Trivy on the host, Medium and up: repository, then the stack's images; a report, exits 0 with findings
make sast                     # OpenGrep on the host: static analysis of our own code, tests included; about 5 s; a report, exits 0 with findings
make deps-updates             # the pinned versions, Docker images included, that have a newer stable one; about 10 s; a report, exits 0
make db-up spark-up           # local stack; make stack-check checks it, make spark-down db-down stops it
make run                      # the app from Gradle against the local stack (started first); make run-dev: profile dev
make up                       # the whole stack with the app image (make image builds it); make down stops it
make smoke                    # after make up: the app in its container as a user meets it, downloads compared with golden; about 15 s
```

Linters (`make lint`, part of `make build`; `make format` applies scalafmt, scalafix and ktlint): Kotlin and `*.gradle.kts` use tabs (ktlint through `.editorconfig`), Scala scalafmt's two spaces, line length 120; `config/detekt.yml` holds detekt's overrides.

After `make audit` or `make trivy`, and after updating a library or an image that has findings, update the register `docs/vulnerabilities.md` (its last section says how): every finding has an entry with whether it is a false positive, how severe it is for this app, and why **(owner, 2026-12-26)**. Check what an entry claims in the code, the settings or the jar; what was not checked is marked so. After `make sast`, fix what it found or explain it in `docs/static-analysis.md` **(owner, 2026-12-31)**. Each phase ends with this step (`PLAN.md`).

Do not add symlinks to the repository. When code needs a path elsewhere in the repo, pass it as configuration (a system property, a Make variable).

Search text with `rg` (ripgrep), never `grep`: `grep`, `egrep`, `fgrep`, `zgrep` and `git grep` are denied in `.claude/settings.json`. `rg` takes extended regexes by default (no `-E`), skips git-ignored files such as `target/` unless given `--no-ignore` or an explicit path, and also works at the end of a pipe (`docker ps | rg greedy`). `pgrep` looks up processes, not text, and stays allowed. The Makefile's `help` target still uses `grep` internally; that is fine.

The app is on `http://localhost:8081`. A new database starts with the account `admin`, password `admin` (`GREEDY_ADMIN_USERNAME`, `GREEDY_ADMIN_PASSWORD`; `docs/operations.md`); everything but the login page and `/actuator/health` needs a login. It answers only under the host names in `GREEDY_ALLOWED_HOSTS`. Its help page is `/help`.

Profiles of the app (`app/src/main/resources`): default (listens on `127.0.0.1:8081`), `dev` (devtools restarts, DEBUG for `org.kduda.greedy`; `make run-dev`), `container` (listens on `0.0.0.0` inside the app container; `make up`).

The design is in `PLAN.md` (Architecture).

## Tests

Run what a change can break, not always everything **(owner, 2027-01-01)**. The lockfiles say on which classpath a library is, so in which module and whether only its tests or tools use it. `make build` always runs; besides it:

| Changed | Besides `make build` |
|---|---|
| Spring Boot, a library of the app, SQL of the app | `./gradlew :app:integrationTest`. Spring Boot brings Kotlin and JUnit, and in the app it sets versions that Spark's client uses (log4j, commons) |
| Pages, htmx, tus-js-client, Tailwind, daisyUI, Playwright | `./gradlew :app:integrationTest --tests '*.app.web.*'` |
| PostgreSQL, its JDBC driver (in the catalog and in `docker/spark/Dockerfile`, the same version) | `./gradlew :app:integrationTest :spark-rules:integrationTest --tests '*.Jdbc*Spec'`, `make acceptance` |
| The engine, Scala, Spark and its image | `./gradlew :spark-rules:integrationTest`, `make golden`, and the app's tests that search on Spark: `./gradlew :app:integrationTest --tests '*.app.runs.*' --tests '*.SparkConnectIT' --tests '*.EndToEndGoldenIT' --tests '*.JourneyIT'`; `make acceptance` for Spark itself |
| FastCSV | `./gradlew :app:integrationTest` and `make golden G='^fixtures/'`, which reads its inputs with it |
| ScalaTest, ScalaCheck | `./gradlew :spark-rules:integrationTest`, `make golden G='^fixtures/'` |
| Testcontainers | `make test-it` |
| The image of the app | `make image up smoke` |
| ktlint, detekt, scalafmt, scalafix, scoverage, Kover, scanners | nothing; for a scanner its own target |
| The JDK, Gradle | everything |

The lockfiles do not show Docker images, the JDK, Gradle, ktlint, scalafmt and scoverage. What fits no row, or several, runs everything that could notice it. At the end of a phase everything runs once, golden included.

- `spark-rules` specs (ScalaTest on JUnit Platform) run twice: `test` on an in-process classic session, `integrationTest` over Spark Connect against a server in a Testcontainers container; system property `greedy.spark.session` (`classic`, `connect`, `remote`) picks the session in `TestSpark`. `acceptance` (`make acceptance`) runs only package `rules/acceptance`, in mode `remote` against the local Spark services (`sc://localhost:15002`, the driver's REST API on `localhost:4040`), and reads `datasets/uci/nursery.csv` and `mushroom.csv`; run it with Testcontainers idle, since it measures the shared server. `app` runs `*IT` classes only in `integrationTest`, against PostgreSQL and Spark Connect containers that one test JVM shares (`TestStack` in `test-support`, `SparkStack` in the app's tests); they go through HTTP as a signed-in user, with `Browser` (cookies, CSRF token, redirects not followed), `TestUsers` and `TusTestClient`. Page tests without a database extend `WithoutDatabase` (MockMvc). Tests in a real browser go through `BrowserStack` (Chromium in the container `greedy-browser:<version>-test`, built on first use); each fails on any error the page reports, so also on what the Content-Security-Policy blocks. `PagesIT` opens every page in both languages, light and dark, at 375 and 1,280 pixels, and leaves pictures in `app/build/pages`; a new page needs a line there. What stands one under another has to line up **(owner, 2026-12-23)**: `alignment-checks.js` measures it, and the pictures show what it cannot see. `TestStack` sets `greedy.searches.at-once` to 0, because the test contexts share a database: a test that needs the queue sets it itself. Its packages `acceptance` and `measure` need the local stack and the passwords from `.env`; each has a task of its own (`:app:acceptance` through `make acceptance`; `set -a; . ./.env; set +a; ./gradlew :app:measureStorage` after `make db-up`, about 10 min and 15 GB of disk) and stays out of every other test task.
- Ported tests whose code arrives in a later phase are pending (`PLAN.md`, Testing strategy): Kotlin tests carry `@Pending("Phase N")`; Gradle prints them as SKIPPED, and one that starts passing fails until its marker is removed, in the change that makes it pass. In `spark-rules` the engine runs since Phase 3; a behaviour test named `registry #N` runs through `pendingUntilFixed` on an inducer that does not implement that registry change yet (`Inducer.pendingRegistry`): pending while it fails there, failing once it passes.
- The engine's specs share their tables and expectations with the reference implementation (`spark-rules/src/test/scala/.../rules/oracle`): behaviours in `.../rules/behaviours` take an `Inducer`, and `EngineOracleSpec` compares engine and oracle on ScalaCheck tables (`Generators`, `greedy.scalacheck.tests` samples per property: 25 in `test`, 5 in `integrationTest`); the `golden` task adds `WideTablesSpec` (package `rules/differential`), the same comparison on 100 wider tables with awkward names and values.
- The golden runners (`GoldenRulesSpec`, `GoldenFormatsTest`, `make golden`) are described in `golden/README.md`.
- A new route needs a line in `AuthorizationMatrixIT` (who gets which answer), or that test fails; a new enum value or problem code needs its sentence in `messages.properties` (`TextsTest`). No text a user can read says Spark, job, run, dataset, queue, table or database (`InternalWords`).
- Coverage (`check`, `make coverage`): scoverage on `spark-rules` and Kover on the app's `accounts`, `domain`, `datasets`, `runs`, `export`, `security` and `web` packages, line >= 95%, branch >= 90%, measured on the unit tests only. A class whose work is SQL or Spark carries `@CoveredByIntegrationTests`, which takes it out of Kover's count; an `*IT` must cover it.
- `golden/` is the language-independent corpus (see `golden/README.md`): 126 inputs (fixtures, public UCI sets, 100 seeded random tables, 15 edge cases) and the rules for every input × mode × heuristic × format, as the 2017 code produced them, rewritten where a registry change changed them (each case lists the numbers under `registry` in `outputs/manifest.json`). `golden/.gitattributes` stops git from converting line endings, because `golden/inputs/edge/bom-crlf.csv` must keep CRLF.

## Gotchas

- scoverage plugin 9.1 needs the wiring in `greedy.scala.gradle.kts`: its `reportScoverage` would run every Test task (Docker, golden), was left up to date after new test runs, and never removed old measurements. The convention limits it to `reportTestScoverage`, declares the measurement directory as its input and clears measurements before each `test`. Keep scoverage applied before scalafix, which ignores the instrumented `scoverage` source set (no SemanticDB there).
- Spring Boot 4.1 turns the liveness and readiness health groups on by default; `management.endpoint.health.probes.enabled: false` keeps `/actuator/health` the only endpoint (`ActuatorExposureTest`, `ApplicationIT`).
- detekt 1.23.8 runs only with Kotlin 2.0.21 on its own configuration (pinned in `greedy.kotlin`) and checks module sources only, not `*.gradle.kts` or `build-logic` (ktlint formats those).
- `make test-one` with ScalaTest selects by class; a pattern starting with `*` can make the ScalaTest engine report filtered suites in `TEST-Gradle-Test-Run-*.xml`, which the recipe ignores when it checks that something matched.
- The versions plugin is a settings plugin (`io.github.ben-manes.versions`); a settings `plugins` block cannot read the version catalog, so its version is written in `settings.gradle.kts` and `build-logic/settings.gradle.kts`. OSV-Scanner recognizes `gradle.lockfile` by name but not `settings-gradle.lockfile`, so `make audit` passes every lockfile with its type.
- The Spark Connect server frees a closed session's local-checkpoint blocks only at its driver's next GC (Spark's `ContextCleaner`); `compose.yaml` sets `spark.cleaner.periodicGC.interval=1min` on it, against a 30-minute default. To see what is held, read the driver's REST API `/storage/rdd`; the executors' `memoryUsed` drifts (it read 3.6 GB on a driver with 455 MB of storage memory). Within an open session two more things keep them: the server's plan cache (the last 16 plans), which `docker/spark/spark-defaults.conf` turns off, and the client, which lets go of a checkpoint only when its own garbage collector finds the DataFrame gone. `Rounds` therefore asks for a collection after a round, at most every 2 seconds; a variable, a parameter or a closure that still refers to an old round's DataFrame when it asks keeps that round's tables.
- Spark Connect: a tag (`addTag`) belongs to the thread that set it and to threads created later, so `interruptTag` misses a query submitted from an older pool thread. A run has a session of its own; stop it with `interruptAll` (`SparkSessions.interrupt`). An interrupt that comes between two queries is lost, so `GoingRuns` repeats it every second until the run has ended. The server never reopens a closed session id.
- Spark's size estimates before a query runs do not see that the engine multiplies rows (one copy per decision table, one row per cell), so it could broadcast millions of rows and run the driver out of memory. `docker/spark/spark-defaults.conf` lets the services choose joins from measured sizes only; keep both settings when changing that file.
- One process runs the app: sessions, the searches that are going (`GoingRuns`), the places for downloads (`Downloads`) and the datasets that have a job (`StorageJobs`) are kept in memory, and `StartupRecovery` treats every unfinished run and dataset as left by the previous process. Test contexts share the database, so `TestStack` turns the regular rechecks off.
- The Connect server records the statements it is sent, JDBC options included: in the event log and UI, and as a whole plan in its log when it abandons an execution. `docker/spark/spark-defaults.conf` and `docker/spark/log4j2.properties` mask the value of `"password"` in both; `RunExecutorIT` and `JdbcCancelIT` check it. A secret passed under another option name is not masked.
- Thread dump of a hanging test: `jps -l | rg GradleWorkerMain` lists the test JVMs on the host, `jstack <pid>` dumps one. In a container of the stack: `docker exec <container> jps`, then `jstack` the same way.

## RSES

Download `rul` (`RsesRuleSet`) is a complete rule set of RSES 2.2, one per decision attribute, zipped in `is` mode; download `rses` (`LegacyFormats`) holds only the rule lines, as legacy's did, and in `is` mode several decision attributes in one file. `rses-overview.md` describes both, and the `.tab` files the app reads (`TabReader`). Appendix A of the RSES 2.2 User's Guide defines the `.tab` data and `.rul` rule formats; a copy is in the repo root (`RSES_2.2_User’s_Guide.pdf`); the original is at https://www.mimuw.edu.pl/~szczuka/rses/RSES_doc_eng.pdf. That server answers 403 to curl/WebFetch, but a headless browser such as `playwright-cli` can fetch it. RSES has not been developed since 2005; its maintained successor is Rseslib 3 (https://github.com/awojna/Rseslib).
