# Phase 8: Infra and docs — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** proposed on 2027-01-01, waits for the owner.

**Goal:** Someone who sees the repository for the first time understands it and gets it running from its documents alone, and the local stack neither changes nor fills the disk by itself.

**Architecture:** Nothing in how rules are found or shown changes: no registry change, no golden file, no migration. Three tasks touch what runs (library versions, the image and the stack, Spark's event logs), three touch what is read (registry and comments, diagrams, README with the RSES guide). The last one brings `AGENTS.md` up to date, verifies everything and has it reviewed.

**Tech Stack:** as in Phase 7. New: `minlag/mermaid-cli` as a Docker image for `make docs-check`, nothing on the host.

**Spec:** `PLAN.md`: Phase 8, Behavior-change registry, Architecture, Makefile targets.

## What was found

Looked up on 2027-01-01:

| What | State |
|---|---|
| Images of the stack | `postgres:18.7` and `apache/spark:4.3.0-…` have a version. The app's image is built with `paketobuildpacks/builder-noble-java-tiny:latest`, which had five releases between 24 December and 1 January: the same commit gives another image the next day |
| Ports | all on `127.0.0.1`; nothing to do |
| Health checks | every service has one except the app, whose image has no shell; `make up` asks `/actuator/health` itself |
| Memory limits | PostgreSQL 1.5 GB, app 1 GB; the four Spark services have none. Highest use in the benchmark of Phase 7: Connect server 1.53 GB, worker with its executor 2.91 GB |
| Event logs | 1.1 GB from 143 applications, the oldest of 31 December. Nothing deletes them, and a running application's log only grows |
| References to phases and tasks | 12 places in code, build files and documents, three more in `AGENTS.md`, and the tests of `@Pending`, which no other test uses any more |
| The registry | a table in `PLAN.md`; some 40 files say `registry #N` |
| README | begins with a list of directories and does not say what the app does; its section on development describes an IntelliJ setting for the old project |
| The RSES guide | the PDF is in the repository since `51cd31b`. It says that the program is free for non-commercial use, and nothing about passing on the guide itself |

## Owner decisions

Answered on 2027-01-01:

1. **The remaining patch updates are part of this phase** (Task 1).
2. **No rules of our own for Kotlin** in `make sast`.
3. For later phases, now in `PLAN.md`: the first admin is not made to change the password at the first login (Phase 9), and an admin may see parts of other users' files in Spark's logs and plans (Phase 10).

Proposed, for the owner to accept or change:

4. **Only patch updates.** These stay out, each a change of its own if wanted: Spring Boot 4.2.1 (with Kotlin and JUnit), PostgreSQL 19, htmx 4, Jackson 2.23, Kotest 6.3, ScalaCheck 1.20, Spotless 8.12, OSV-Scanner 2.8.
5. **The builder of the app's image gets a fixed version,** and `make deps-updates` watches it. The price: fixes of the base system no longer arrive by themselves, but with a commit that raises the version. Base images stay pinned by tag, not by digest: a tag like `postgres:18.7` is rebuilt with fixes of its base system, and those are welcome.
6. **No health check inside the app's container.** It would need one more program in the image, and nothing would act on it: Compose does not restart an unhealthy container, and `make up` asks the app already.
7. **The Spark services get memory limits:** the highest use measured plus 20 %. They are ceilings and add up to more than the 8 GB of the virtual machine. What they change is who dies when memory runs out: the service that took too much, and not PostgreSQL.
8. **Event logs are deleted after 7 days,** and the log of a server that keeps running is compacted if Task 3 shows that this helps. Compaction throws away the details of finished queries in the History Server. The 1.1 GB of today go the same way; they come from tests and benchmarks.
9. **`docs/behavior-changes.md` takes over the registry,** and `registry #N` in the code stays as it is. `PLAN.md` keeps a link.
10. **`@Pending` is deleted** with its extension and tests. What is pending by registry number in `spark-rules` (`Inducer.pendingRegistry`) stays: the next behavior change goes into the reference implementation first again.
11. **The RSES guide leaves the repository** and is linked instead. Everything the code needs from it is in `rses-overview.md`. The file stays on the owner's disk, ignored by git. The history keeps it; taking it out of there would mean rewriting every commit since November, which is not proposed.
12. **Seven diagrams** in `docs/architecture.md`, as listed in `PLAN.md`, and `make docs-check`, which draws each of them and looks for links that lead nowhere. It is a command of its own, not part of `make build`, because it needs Docker.
13. **The README is in English** and keeps the directories and the versions table, at its end.
14. **A question:** is there a thesis or a paper on these heuristics that the README should name? Without an answer it names RSES, Rseslib and the UCI data only.

## Global Constraints

- **No rule changes and no golden file changes.** A difference in `make golden` is a mistake of this phase.
- **Code and comments name no phases, tasks or plans;** `registry #N` is allowed.
- **No setting is fitted to particular data sets** (owner, 2027-01-01).
- **Nothing is installed on the host;** new tools come as Docker images with a fixed version.
- **Files and volumes that exist keep working:** `make up` on today's `.env` and volumes starts without a manual step.
- **Documents are in plain English** and say only what was looked up in the code or tried; a number names where it was measured.
- **A library or image that changes** gets its entries in `docs/vulnerabilities.md` in the same commit.
- Commits as `AGENTS.md` says; long runs in the background with a log.

## Review Focus

1. **A server that nobody used for more than 7 days:** the cleaner may delete the log of an application that is still running. Expected: the next search works; its log may be incomplete. (Task 3)
2. **The largest searches under the new limits:** a million rows, and 40 columns. Expected: they pass, as fast as before. (Task 2)
3. **A first start from a fresh clone,** with the README alone. Expected: the app answers and a search gives rules, without a step that the README leaves out. (Task 6)
4. **Links to what has moved:** the registry, the guide, the section on Phase 9 in `docs/operations.md`. Expected: `make docs-check` finds none that is broken. (Task 5)
5. **GitHub draws the diagrams with an older Mermaid.** Expected: only flowchart, sequence, state and entity-relationship diagrams, without newer syntax; the owner looks at the page after the push. (Task 5)

---

### Task 1: Patch updates

**Files:** `gradle/libs.versions.toml`, `gradle/wrapper/*`, the lockfiles, `Makefile` (`OSV_SCANNER_IMAGE`), `README.md` (versions table), `AGENTS.md` (Gradle's version), `docs/vulnerabilities.md`

Versions: ScalaTest 3.2.20 and scalatestplus-scalacheck 3.2.20.0, Kotest 6.2.7, Jackson 2.21.10 (tests), FastCSV 4.4.1, scalafix plugin 0.3.1, scoverage 2.5.3, Playwright 1.66.1, Gradle 9.9.4, OSV-Scanner v2.7.1.

- [ ] **Step 1:** Run `make deps-updates` again; a newer patch in its column "fix" replaces the one above.
- [ ] **Step 2:** Raise the versions, `./gradlew wrapper --gradle-version 9.9.4` twice (the second run uses the new wrapper), `make lock`. `git diff --stat` shows only these libraries and what they bring in the lockfiles.
- [ ] **Step 3:** `make build` and `make audit`, then `make test-it` and `make golden` in one Gradle call. Expected: all pass, no golden file changes.
- [ ] **Step 4:** Entries of the register that are gone are deleted, versions updated. Commit `build: take the patch updates of our libraries and tools`.

### Task 2: The image and the limits of the stack

**Files:** `app/build.gradle.kts` (`bootBuildImage`), `compose.yaml`, `build.gradle.kts:53-66` (`imageFiles` of `pinnedVersions`), `build-logic/src/main/kotlin/org/kduda/greedy/build/PinnedVersions.kt`, `docker/stack/check.sh`, `docs/operations.md`; test: `build-logic/src/test/kotlin/org/kduda/greedy/build/PinnedVersionsTest.kt`

- [ ] **Step 1: Failing test:** `pinnedVersions` reads the builder's version from `app/build.gradle.kts` and lists it as `app-builder`.
- [ ] **Step 2:** `builder.set("paketobuildpacks/builder-noble-java-tiny:0.0.252")`, or the newest version on that day, with a comment on why it is fixed. `make image` twice in a row: the same image id.
- [ ] **Step 3: What master and History Server need:** after `make up` and one acceptance run, the highest `memory.peak` of the two containers (`/sys/fs/cgroup/memory.peak`), and that of the Connect server and the worker next to the numbers above.
- [ ] **Step 4:** `mem_limit` for the four services: the highest value seen plus 20 %, rounded up to 128 MB. With today's numbers that is 1,920 MB for the Connect server and 3,584 MB for the worker.
- [ ] **Step 5:** `docker/stack/check.sh` gets a line per service that fails when a container of the stack has no limit (`docker inspect`, `HostConfig.Memory` is 0). Try it once with a limit taken out.
- [ ] **Step 6:** `make benchmark L=limits CASES='1000000 rows|40 columns'`, whose `docs/benchmarks/engine/limits.json` is deleted after the comparison: both end, with the same rule hashes and within 10 % of the times in `docs/benchmarks/engine/after.json`. If one does not, its limit is raised and the reason written down.
- [ ] **Step 7:** `docs/operations.md`, a section on memory: the table of limits, and what one sees when a service reaches its own. Commits `build(app): build the image with a fixed builder` and `build(make): limit the memory of the Spark services`.

### Task 3: Spark's event logs

**Files:** `compose.yaml` (`SPARK_HISTORY_OPTS`), `docker/stack/check.sh`, `docs/operations.md`, `docs/plans/phase-8-notes.md` (new)

Settings of the History Server: `spark.history.fs.cleaner.enabled=true`, `.cleaner.interval=1h`, `.cleaner.maxAge=7d`, and, if Step 2 speaks for it, `spark.history.fs.eventLog.rolling.maxFilesToRetain=2`.

- [ ] **Step 1: The cleaner, seen failing first:** give the log of an application that has ended a date 8 days back (`touch -d` in the volume) and restart the History Server. Today it stays; with the settings it is gone within a minute, and a log of today stays.
- [ ] **Step 2: Does compaction help?** Connect server with `spark.eventLog.rolling.maxFileSize=10m`, so that files roll early; one run of `AcceptanceSpec`; sizes of the log before and after `maxFilesToRetain=2`. Spark skips it when little would be saved or when a line is longer than `spark.history.fs.eventLog.maxLineLength`, and our queries write long lines. It stays on if the log shrinks to half or less and the History Server still opens the application with its 256 MB. Otherwise it is left out, and `docs/operations.md` says that restarting the Connect server starts a new log.
- [ ] **Step 3: A server idle for more than 7 days:** set the date of the running application's log back by 8 days, wait for the cleaner, then start a search. Expected: it finds its rules. If it does not, the cleaner is not safe for a server that keeps running: stop, and put it to the owner with what was seen.
- [ ] **Step 4:** `docker/stack/check.sh`: a line that the cleaner is on. `docs/operations.md`: how long logs are kept, how much room they take (MB for one search on Nursery, measured), and how to keep them longer. Notes for Phase 10, which shares these logs.
- [ ] **Step 5:** Commit `build(make): delete Spark's event logs after a week`.

### Task 4: The registry and the comments

**Files:** create `docs/behavior-changes.md`; `PLAN.md` (Behavior-change registry), `AGENTS.md`, `golden/README.md`, `README.md`, `docs/operations.md:48`; delete `test-support/src/main/kotlin/org/kduda/greedy/testing/{Pending,PendingExtension}.kt` and `PendingExtensionTest.kt`

- [ ] **Step 1:** `docs/behavior-changes.md`: one paragraph on what the 2017 program is and why differences are listed; then the 21 entries under their numbers, each with what the old program did, what the app does, and who decided it when. The column "Phase" goes. The "Decisions from the plan review" follow as a section. `PLAN.md` keeps the heading with a link and the rule that new entries are approved first.
- [ ] **Step 2: Comments say the reason instead of the phase:** `Scores.scala:26`, `gradle/libs.versions.toml:1`, `app/build.gradle.kts:64`, `spark-rules/build.gradle.kts:142`, `Conventions.kt:55`, `greedy.scala.gradle.kts:97` (which also says that golden fails, and it has not for a long time), `AcceptanceSpec.scala:43`. Where a comment leads to a plan for a measurement, the number moves into the comment.
- [ ] **Step 3:** Delete `@Pending` and its tests; `make build` passes with the coverage thresholds unchanged.
- [ ] **Step 4:** This finds nothing but the line on `docs/plans/` in the README's directories:

```bash
rg -n '\bPhase [0-9]+|\bTasks? [0-9]+|docs/plans' --glob '!docs/plans/**' --glob '!PLAN.md' --glob '!AGENTS.md' --glob '!resume-claude-session.md' .
```

- [ ] **Step 5:** Commits `docs: give the behavior changes a document of their own` and `refactor: let comments say reasons, not phases`.

### Task 5: Diagrams

**Files:** create `docs/architecture.md`, `config/check-links.py`; `Makefile` (`MERMAID_IMAGE`, `docs-check`, `.PHONY`), `PinnedVersions.kt` and its test (the image `mermaid-cli`), `README.md`, `AGENTS.md`

| Diagram | Kind | Taken from |
|---|---|---|
| The running system: browser, app, PostgreSQL, Spark's services, ports, and which database role each one uses | flowchart | `compose.yaml`, `V1__schema.sql`, `V3__accounts_and_keys.sql` |
| An upload, from the browser to `dataset_rows` | sequence | `UploadService`, `DatasetStore`, `Ingestion` |
| A search, from the request to the stored rules | sequence | `RunRequests`, `RunQueue`, `RunExecutor`, `StoredInduction` |
| The statuses of a file and of a search (two) | state | `DatasetStatus`, `RunStatus` and the updates in both repositories |
| The tables | entity-relationship | the migrations |
| The Gradle modules | flowchart | `settings.gradle.kts`, the modules' build files |
| One round of the engine | flowchart | `Rounds.scala` |

- [ ] **Step 1: `make docs-check`, seen failing first:** `minlag/mermaid-cli:12.0.1`, without network, the repository mounted read-only, output thrown away; then `config/check-links.py` (Python's standard library) over every tracked Markdown file, for relative links and the headings they name. With a syntax error in one diagram and with a broken link it must fail and name the file; try both. If this version of the image does not run on ARM, 11.17.1.
- [ ] **Step 2:** The diagrams, each with two or three sentences on what to see in it and the files it is taken from. Every arrow and status is looked up in the code; a state that the code can reach and the diagram leaves out is a mistake.
- [ ] **Step 3:** `make docs-check` passes. Look at the drawn pictures once: nothing overlaps, and they can be read at the width of a GitHub page.
- [ ] **Step 4:** `AGENTS.md`: whoever changes what a diagram shows updates it in the same commit. Commit `docs: draw how the system works`.

### Task 6: README and the RSES guide

**Files:** `README.md`, `.gitignore`, `rses-overview.md:3`, `AGENTS.md` (RSES), `Makefile:120` (the exclusion of PDF files); remove `RSES_2.2_User’s_Guide.pdf` from git with `git rm --cached`

- [ ] **Step 1:** The README in this order: what the app does, with one small table and the rules found in it; how to start it (what has to be installed, `make up`, the address, the first login); what files it reads; the two modes and the five heuristics, each with its formula and when to choose it; the four downloads; the addresses of Spark's pages; how to build and test; the documents; references and the license (`LICENSE.md`); directories; versions. Formulas come from `PLAN.md` ("The algorithm as it works today") and must agree with `Scores.scala`, sentences on when to choose one with the help page.
- [ ] **Step 2:** The IntelliJ section goes. In the versions table "TBD" and the remark on phases go, and every version is compared with `gradle/libs.versions.toml`, `compose.yaml` and the Dockerfile.
- [ ] **Step 3:** The guide out of git and into `.gitignore`; links to <https://www.mimuw.edu.pl/~szczuka/rses/RSES_doc_eng.pdf>. Before that, check that `rses-overview.md` covers all the code rests on: A.1, A.3, 3.3 and the words for missing values in 4.1.
- [ ] **Step 4: Follow the README to the letter** in a fresh clone in the scratch directory, with `COMPOSE_PROJECT_NAME=greedy-try` and the project's own stack down: the app answers, the example gives the rules the README shows. Afterwards remove the containers and volumes of `greedy-try`, and only those.
- [ ] **Step 5:** `make docs-check`. Commits `docs: say what the app does and how to start it` and `docs: link to the RSES guide instead of keeping a copy`.

### Task 7: AGENTS.md, scans, verification

**Files:** `AGENTS.md`, `PLAN.md`, `docs/vulnerabilities.md`, `docs/static-analysis.md`, `docs/plans/phase-8-notes.md`

- [ ] **Step 1: `AGENTS.md`:** every command, path, version, duration and count in it is checked against the repository. What only the rewrite needed goes (`@Pending`, the sentence on Phase 8); new are `docs/architecture.md`, `docs/behavior-changes.md` and `make docs-check`. No rule of the owner is dropped or loosened. It is read at the start of every session, so it must not get longer than today's 26 KB.
- [ ] **Step 2:** The whole verification on the final code (`.superpowers/sdd/phase-7-engine/final-parallel.sh` with its directory changed, about 30 min), and `make docs-check`.
- [ ] **Step 3:** `make audit`, `make trivy`, `make sast`: every finding has an up-to-date entry or is fixed.
- [ ] **Step 4:** One review of the whole phase by a fresh reviewer; fixes; notes; `PLAN.md`; `make down`.
