# Phase 8 notes: what was changed, measured and decided

Measured on the owner's MacBook (Apple Silicon, JDK 21), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB), on 2027-01-01. Task numbers refer to [phase-8.md](phase-8.md).

## What was done

| Task | Commits | What |
|---|---|---|
| 1 | `be0ba78` | Libraries and tools raised to their newest fix |
| Between | `f481fb3` | Gradle leaves out integration tests that nothing has changed for |
| 2 | `e935577` | Spring Boot 4.2, and with it Kotlin 2.4 |
| 3 | `ac7f8df` | htmx 4 |
| 4 | `31edfb8` | PostgreSQL 19 |
| 7 | `2f6ee39`, `cd424ad` | The registry of behavior changes as a document; comments that say reasons; `@Pending` gone |
| 8 | `edb3b5e` | Eight diagrams, `make docs-check` |
| 5 | `7c3d745` | Fixed versions of the images that build and carry the app; no limits of memory (below) |
| 9 | `7c3d745`, `974c188` | The RSES guide out of git; a new README |
| 6 | the commit with this line | Spark's event logs are deleted after a week, at the start of the stack (below) |

Tasks 7 and 8 came before 5 and 6, because the image that builds the app (4.5 GB) and the one that draws the diagrams (1.9 GB) did not fit on Docker's disk together with the tests.

`7c3d745` also holds the first half of Task 5, the fixed versions of the images that build and carry the app, which its message does not say: those files were already in git's index.

## PostgreSQL 19

- The image refuses to start when the volume has files of another major version. The plan expected a new directory beside the old one. The volume has to be deleted once; `docs/operations.md` has both ways, with and without the data, as they were tried.
- The roles `greedy_app` and `greedy_spark` have to exist before a dump is read in. Without them `pg_restore` goes on past 8 errors and leaves the grants out.
- `REPACK (CONCURRENTLY)` works on `dataset_rows` and not on `pg_largeobject`, which is a table of the system.
- Flyway 12.11 warns at the start that it has not been verified with version 19.

## htmx 4

- Errors are content for it: an answer with status 400 or above would be put into the page, and its address into the browser's history. `app.js` stops that in `htmx:before:swap`. The setting `noSwap` would still have changed the address.
- Attributes reach elements further down only with `:inherited`.
- A request now ends after 60 seconds; htmx 2 had no limit.

## No limits of memory for the Spark services

The owner decided on 2027-01-01 that the Spark services get no limits of memory or CPU: the stack is a local one on a laptop, not a server. What had been measured until then, for whoever needs it later:

| Service | Needed at most in `make acceptance` | With the files the system keeps in memory for it |
|---|---|---|
| `spark-worker`, with the executor | 2,962 MB | 4,221 MB |
| `spark-connect` | 1,885 MB | 1,932 MB |
| `spark-history` | 258 MB | 736 MB |
| `spark-master` | 226 MB | 232 MB |

With limits a fifth above the first column, the two heaviest cases of the benchmark gave the same rules and took 4 % longer (1,000,000 rows: 104 s, before 100 s; 40 columns: 155 s, before 149 s).

## Spark's event logs

A start of the Connect server makes a new log, and nothing deletes any: 154 logs took 1.2 GB, most of them from benchmarks. Two ways were looked at.

- **The History Server's own cleaner** (`spark.history.fs.cleaner.enabled`, 7 days, every hour) works: a log made to look 8 days old was gone within 10 seconds, the others stayed. It also deletes the log of a server that is running and has been idle for a week. Searches go on and find the right rules, but the history does not show them until the server is started again. And once Spark wants to begin the next log file, it reports an error for every event: 3,677 times in two minutes, in the container's log.
- **Deleting at the start**, which the owner chose on 2027-01-01: the container `spark-volumes`, which runs before Spark, deletes logs older than a week, but never the newest. Tried with made-up logs: an old one is gone after `make spark-up`, a fresh one stays, and so does that of the running server when all its files look 8 days old. A search after that gives the right rules.

Compaction (`spark.history.fs.eventLog.rolling.maxFilesToRetain`) was not tried. It throws away finished queries, and a finished search is what the history is for. Phase 10 reads the same logs.

## The disk of the Docker machine

It was full in the middle of a test run (390 MB of 98 GB free). PostgreSQL and a Spark container stopped, and 165 tests failed with lost connections, which looked like a fault of PostgreSQL 19. The tests need about 3 GB of free disk, building the app's image about 5 GB. Images that this repository had left behind took 9 GB and were removed: old test browsers, old app images, versions of tools that had been raised. About 30 GB more belong to another project.
