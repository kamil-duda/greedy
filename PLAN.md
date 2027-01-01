# Modernization Plan

Tracking document for modernizing this project. Tick boxes as work lands. Decisions marked **(owner)** were made by the project owner; decisions marked **(proposed)** are the planner's defaults and can be overridden.

## Intent

The project is a 2017 Spring Boot app that induces decision rules with five greedy heuristics (M, RM, maxCov, poly, log). It no longer builds on a current JDK, and it uses Spark badly: every heuristic calls `collect()` and computes rules row by row on the driver, and one run on a 3-row file takes about 23 s (17 Spark jobs × 200 shuffle partitions, all inside the HTTP request). It also has no security. The goal is to bring it onto a current stack, make Spark do the whole calculation, make it safe for several users, and do all of that without silently changing what the algorithm produces.

### Goals
- Current toolchain: Gradle (Kotlin DSL), Kotlin for the app, Scala 2.13 for Spark, latest Spark. **(owner)**
- The rule-induction algorithm runs entirely as Spark transformations; no data rows are collected to the driver. **(owner)**
- Spark runs as its own local service (cluster manager, worker, dashboards) that the app connects to, so all running work can be watched in Spark's own UIs. **(owner)**
- A test safety net covering the current behavior exists **before** any algorithm or logic change, and every later change is checked against it. **(owner)**
- High test coverage of business logic and of the Spark algorithms, enforced by the build. **(owner)**
- PostgreSQL is the database, replacing MongoDB: it is what most modern apps use, and the data model is simple (uploaded files, their data, runs and rules) with no need for document-database features. **(owner, 2026-11-07)**
- Ready for big inputs and big deployments, though neither is expected soon: uploads of up to 4 GB per file are stored reliably; finding rules scales with the Spark resources available and is best effort for very large files on the local machine; the app runs on one machine now and must be able to move to a large Spark cluster later without redesign. **(owner, 2026-11-07/08)**
- Several users share one installation; each user sees and manages only their own data. **(owner)**
- Accounts are created by an admin; there is no self sign-up. **(owner)**
- Security is part of the rewrite: login, per-user authorization on every route and query, no open admin or diagnostic endpoints. **(owner)**
- A modern server-rendered UI (Option B below). **(owner)**
- A user-friendly UI: for users, this is an app where they upload data and get rules back. Spark, jobs, the database and other internals are invisible to them. **(owner)**
- Scores are compared with exact math; legacy rounding artifacts are not reproduced. **(owner)**
- All common tasks run through a `Makefile` wrapping Gradle. **(owner)**

### Non-goals
- GitHub Actions or any other CI. **(owner)**
- Dropping Spark or replacing it with an in-memory implementation. **(owner)** Phase 12 adds an engine without Spark next to it, for the user to choose **(owner, 2026-12-26)**.
- A single-page app (React/Vue/etc.) or Vaadin. **(owner)**
- Running on a remote or production cluster now: everything runs on one machine for the time being. The design must not rule a large cluster out (see Goals). **(owner)**
- Migrating data from a legacy deployment: there is none; the new app starts empty. **(owner)**

### Anti-goals (would make this a failure even if it works)
- Any difference between old and new rule output that is not listed in the [behavior-change registry](#behavior-change-registry).
- Driver-side collection of data in the algorithm module.
- Algorithm or logic code changed before Phase 0 is finished and reviewed.
- A user seeing, downloading, changing or even learning of the existence of another user's data.
- The UI exposing implementation details (Spark, jobs, stages, database tables, stack traces) or requiring users to understand them.

## Target stack

Versions checked on 2026-10-27 (PostgreSQL rows on 2026-11-07). Phase 2 pinned the exact versions in `gradle/libs.versions.toml` (Gradle 9.9.0 in the wrapper, PostgreSQL 18.7 in `compose.yaml` since Phase 7); the README has the full legacy-vs-current version table.

| Component | Version | Notes |
|---|---|---|
| Apache Spark | 4.3.x (4.3.0 released 2026-10-30) | **(owner)** "newest Spark supports"; 4.3.0 replaced 4.2.1 on 2026-11-08 under that rule. 4.3.0 starts a quarterly feature-release cadence. |
| Spark runtime | Official `apache/spark` 4.3.x image (`4.3.0-scala2.13-java21-ubuntu`; Hadoop 3.5.0, Connect server bundled) via Docker Compose | **(owner)** separate local Spark; service layout below **(proposed)**. |
| Spark Connect client | 4.3.x, Scala 2.13 | The app's only link to Spark **(proposed)**. |
| Scala | 2.13.18 (the patch version Spark 4.3.0 is built with) | Spark 4 supports only 2.13. **(owner)** Spark code stays in Scala. |
| JDK | 21 | **(proposed)** Spark 4.3 images exist for Java 17, 21 and 25; 21 is installed locally. |
| Spring Boot | 4.1.x (4.1.4 current) | Includes Spring Security. |
| Kotlin | 2.3.x | Version Spring Boot 4.1 targets. |
| Gradle | 9.x, Kotlin DSL, wrapper, version catalog | **(owner)** |
| PostgreSQL | 18.7 (`postgres:18.7`; 18.6 until Phase 7), password authentication | **(owner)** replaces MongoDB. 18 was the current major when Phase 2 started. |
| PostgreSQL JDBC driver | 42.7.x (42.7.15 current) | In the app, and on the Spark Connect server's classpath for Spark's built-in JDBC data source; no separate Spark connector. |
| Schema migrations | Flyway, version managed by Spring Boot | **(proposed)**; run by the app at startup as the schema owner, while every other connection of the app uses the least-privilege role **(owner, 2026-12-12)** |
| Upload storage | PostgreSQL only: originals as large objects, rows in one shared table **(owner, Phase 1)** | No object store (see the data model and `docs/plans/phase-1-notes.md`). |
| Uploads | tus 1.0 via tus-java-server 1.0.0-3.x | **(proposed, Phase 1)** Resumable chunked uploads. |
| CSV parsing in the app | FastCSV 4.x | **(proposed, Phase 1)** RFC 4180, streaming. |
| Templates / UI | Thymeleaf + htmx 2 + Tailwind CSS 4 + daisyUI 5 | **(owner)** Option B; Alpine.js, Tabulator and Apache ECharts dropped **(owner, 2026-12-23)**. |

## Architecture

### Modules
- `spark-rules` (Scala 2.13): data preparation, the rule-induction engine, the five heuristics, run statistics. No Spring. Uses only Spark's shared DataFrame / Column API (no RDDs, no `SparkContext`, no Scala UDFs unless unavoidable) so the same code runs over Spark Connect in the app and on an in-process session in tests. The database is read and written through Spark's built-in JDBC data source, so `spark-rules` has no database driver as a compile dependency. Public API is Java-friendly: takes a `SparkSession` and parameters, returns DataFrames; no Scala collections in signatures. **(proposed)**
- `app` (Kotlin, Spring Boot): web UI, security, upload ingestion, PostgreSQL access, run queue, exports. Depends on the Spark Connect client, not on Spark itself. Listens on `127.0.0.1:8081`, also now that `legacy/` (which used 8080) is deleted **(owner, 2026-12-12)**; the container profile binds `0.0.0.0` inside its container.
- `test-support` (Kotlin, test code only): what both test suites share: golden corpus access, the legacy rule-line parser, the order-insensitive comparison, the Spark Connect test container and the JUnit `@Pending` extension. Declares JUnit `compileOnly`, so it never puts JUnit 6 on the `spark-rules` test classpath. (Phase 2)
- `build-logic` (Gradle included build): the convention plugins `greedy.kotlin`, `greedy.scala` and `greedy.collect-guard`, and the collect guard itself. Every third-party Gradle plugin is its dependency, so module build files apply plugins by id without a version. (Phase 2)
- `legacy/`: the 2017 Maven project, moved here in Phase 2 and deleted at the end of Phase 4 **(owner, 2026-12-12)**; `c6dfebd` is the last commit that has it, and every reference to `legacy/src/...` in this plan means that commit. Its outputs are in `golden/`, and the reference implementation reproduces its semantics (`Semantics.legacy`).

### Spark runtime
Spark runs as its own services on the same machine, independent of the app **(owner)**. Layout **(proposed)**, all in Docker Compose, ports bound to `127.0.0.1` only:

| Service | What it is | Local URL |
|---|---|---|
| `spark-master` | Standalone cluster manager | UI http://localhost:8090 |
| `spark-worker` | Executor host (1 by default; cores and memory configurable) | UI http://localhost:8091 |
| `spark-connect` | Spark Connect server, a long-running Spark application on the master with the PostgreSQL JDBC driver on its classpath; event logging on | gRPC `sc://localhost:15002`, driver UI (Jobs, Stages, SQL, Connect tabs) http://localhost:4040 |
| `spark-history` | History Server reading event logs from a shared volume, so finished work stays inspectable after restarts | UI http://localhost:18080 |

The app connects through Spark Connect and is never a Spark driver itself **(proposed)**:
- Spark's dependencies stay out of the Spring Boot classpath (thin client).
- One Spark Connect session per run; every operation is tagged with the run id, so each run's jobs, stages and SQL plans are identifiable in the UI, and a run can be cancelled by interrupting its tag. The session is closed once the run's rules are read: until then the server keeps the run's checkpoints, and its plan cache (16 resolved plans per session) keeps the checkpoints of the last plans alive; a nursery `is` run held 25 RDDs / 107 MB in an open session, 8 / 13 MB with the plan cache off (`docs/plans/phase-3-notes.md`).
- The Connect server uses the FAIR scheduler so concurrent runs share executors.
- Data never passes through the app: executors read the uploaded rows from PostgreSQL over JDBC in parallel row-number ranges and write rules back over JDBC. Every JDBC read and write names `driver=org.postgresql.Driver` (jars added to the Connect server are invisible to `DriverManager`), and every read sets `fetchsize` (e.g. 10,000): with Spark's default of 0, pgjdbc loads a partition's whole result into executor memory before returning the first row, and a cancel cannot stop the scan.
- The app's JVM needs `--add-opens=java.base/java.nio=ALL-UNNAMED` (Arrow), and the client's `log4j-slf4j2-impl` is excluded in favour of Spring Boot's logging (Phase 1).

Spark Connect **(proposed, Phase 1)**: everything Phase 1 tested worked: a window function, cache, local checkpoints and group/count on small data, parallel JDBC reads and writes, run tags, cancel by tag on a long `range` job. Not tested: many local checkpoints per run and when their blocks are released, joins at scale, concurrent sessions under the FAIR scheduler, Scala UDFs (their classes must be uploaded to the server as artifacts). If Phase 3 hits a gap, the contingency is one Spark application per run on the same standalone master (`spark-submit` / `SparkLauncher` with a `spark-rules` main class), equally visible in the master UI and the History Server.

Exact UI ports may move if they clash; `make spark-ui` prints them.

Nothing assumes that the app, PostgreSQL and Spark share a machine **(owner)**: the Spark Connect address and the JDBC URLs (one for the app, one for the executors) are configuration; executors reach data over the network, never through local files; worker count and memory are configuration. Moving to a larger cluster changes settings, not code.

### PostgreSQL data model
Built in Phase 4: `app/src/main/resources/db/migration`. Flyway migrations, run by the app at startup as the schema owner **(owner, 2026-12-12)**, manage the schema and two roles without DDL rights: `greedy_app` (the app at runtime) and `greedy_spark` (Spark's executors). Every table that holds user data has `owner_id`; repository methods take the current user and always filter by it, so an unscoped query cannot be written by accident. No PostgreSQL row-level security **(owner, 2026-12-12)**: ownership is enforced by the repositories, and the authorization matrix (Phase 5) tests it. Exception: `dataset_rows` has no `owner_id`. Its rows are reached only through their dataset, whose ownership the app checks before any read or run; Spark reads by the dataset id the app hands it after that check and connects with its own role `greedy_spark`, limited to reading `dataset_rows`, inserting into `rules` and reading `rules` (Spark's JDBC writer reads the target table's schema before it appends; `docs/plans/phase-4.md`).

- `users`: `id, username (unique, lower case), password_hash, role (ADMIN|USER), must_change_password, disabled, deleting, credentials_version (goes up when the user's open sessions must end), failed_logins, locked_until, created_at, created_by`.
- `datasets`: `id, key (a random UUID, which stands for the file in addresses), owner_id, name, source_format (csv|tab), columns (ordered column names), row_count, size_bytes, status (UPLOADING|STORING|PREPARING|READY|FAILED|DELETING), error_code, error_args, upload_id, uploaded_at`. Column names are kept exactly as uploaded and never used as SQL identifiers.
- `datasets` also holds `original_oid`, the large object with the uploaded file as received, used for "download original" and for preparation.
- `dataset_rows(dataset_id, row_no, vals text[], primary key (dataset_id, row_no))`: every upload's rows in one table **(owner, Phase 1)**, values as text in column order, empty cells as empty strings.
- `runs`: `id, key (as for datasets), owner_id, dataset_id, heuristic, mode (dt|is), status (QUEUED|RUNNING|SUCCEEDED|FAILED|CANCELLED), progress, error_code, created_at, started_at, finished_at`; the statistics per decision attribute (rule count, coverage and length min/max/sum) are in the child table `run_statistics`.
- `rules`: `run_id, owner_id, decision_attr, condition_attrs int[], condition_values text[], decision, support, length`, attributes as column positions and texts compared by code point (collation `C`), written by Spark over JDBC. Indexed on `owner_id, run_id, decision_attr`. Values and decisions stay out of the index: a B-tree entry holds at most 2,704 bytes, so a longer value would fail the run. PostgreSQL sorts a run's rules when they are read (5,000 rules in 16 ms among 2 million).
- Deleting a dataset removes its runs, rules, rows and original in a background job: the rows with an explicit `DELETE` on `dataset_rows` (a cascade over millions of rows would run inside the user's request), the original with `lo_unlink`. A 4 GiB dataset takes 14.4 GiB of disk and 2 minutes to delete (`docs/operations.md`).

#### Uploaded data (decided in Phase 1)
Uploads are CSV files with a header row, each with its own columns; the algorithm treats every value as text, so an upload is "a list of column names plus rows of text values", up to 4 GB **(owner)**. Decided after the Phase 1 measurements (`docs/plans/phase-1-notes.md`):

- PostgreSQL only **(owner)**: no object store, so one system to run, secure and back up; an object store measured about 1.8× faster and 2.4× smaller for originals (its disk figure from the first run; it deduplicates).
- The original is a large object (a `bytea` value caps at 1 GB): streamed in, never held in memory; 1 GiB stores in ~15 s and takes ~0.48 GB on disk (the spike's synthetic CSV compresses well; incompressible data takes close to its own size). The large object and `original_oid` are written in one transaction, so a crash leaves no orphaned large object.
- Rows go into the one shared `dataset_rows` table **(owner)**, not a table per upload, which would snowball and cap uploads at 1,599 columns. Fixed schema, no DDL at runtime, no column limit found (2,000 columns tested). 1 GiB (9.9 M rows) loads with `COPY` in ~33 s and takes ~3 GB with its index; Spark counts it over JDBC in ~7 s (measured with that one dataset in the table).
- Loading: the app decodes UTF-8 strictly (invalid bytes or a NUL character reject the file, #19), drops a BOM (#13) and parses with FastCSV (RFC 4180; a row whose field count differs from the header's is rejected with its row number, #20). It streams `COPY dataset_rows (dataset_id, row_no, vals) FROM STDIN (FORMAT csv)` lines of the form `<id>,<row_no>,"<vals>"`: `<vals>` is a `text[]` literal whose every element is in double quotes with `\` and `"` backslash-escaped, and the whole literal is CSV-quoted with `"` doubled. Quoting every element keeps empty cells as empty strings and the text `NULL` as text. Errors are reported with the CSV row number, never a COPY line number.
- Reading: Spark reads `(select row_no, vals from dataset_rows where dataset_id = <id>) as t` over JDBC (the numeric id inlined: `dbtable` cannot bind parameters, and `query` cannot be combined with `partitionColumn`) with `partitionColumn=row_no`, bounds 1 and `row_count + 1`, a partition count sized to the data and `fetchsize` set, then turns `vals` back into named columns from `datasets.columns`.
- Deleting: autovacuum frees the deleted rows' space and later uploads reuse it (Phase 1: table plus index grew ~10% after the first delete, then stayed level). The disk is not returned to the operating system; `REINDEX … CONCURRENTLY` or `pg_repack` can reclaim it as an optional operator task, not on a schedule. `VACUUM` and `REINDEX` need table ownership or the `MAINTAIN` privilege (PostgreSQL 17+), and `VACUUM pg_largeobject` needs a superuser, so the app relies on autovacuum. Phase 1 ran as a superuser; Phase 4 tests run as the least-privilege app role.

Retention **(proposed)**: datasets and results are kept until their owner deletes them (or an admin deletes the user); backup and restore are not part of the deliverable.

### Upload and run flow
1. Upload: the browser sends the file in resumable chunks (tus 1.0, chosen in Phase 1), up to 4 GB; a dropped connection resumes instead of restarting. The app keeps the chunks on local disk until the last one arrives, then streams the file into a large object and deletes the chunks, never holding the file in memory; this hand-over runs in the background, not inside the last request. Only the request whose PATCH completed the upload starts it, guarded by a conditional status change on `datasets` (UPLOADING → STORING), so a client that re-sends the last chunk cannot store the file twice. Uploads are scoped to their owner (tus-java-server's owner key); another user's upload id answers 404. What a stop or a failure interrupts is taken up again at the next start and every 5 minutes. The `datasets` row tracks progress.
2. Preparation, in the background: stream-parse the large object (CSV, or RSES `.tab` by the end of the name), validate, and bulk-load the rows into `dataset_rows` with `COPY`. Progress is shown in plain steps; validation errors point at the offending row.
3. Run: the user picks heuristic and mode; the app creates a `runs` row and queues it. Output format is **not** chosen here any more (see registry).
4. Execution: the app opens a Spark Connect session of the run's own and calls `spark-rules`, which reads the dataset over JDBC in parallel row-number ranges, prepares decision tables, induces rules, writes them to `rules` over JDBC, and computes stats with a Spark aggregation (a single result row, read on the driver, which is allowed). The app stores the stats with the run.
5. Queue: the `runs` rows in `QUEUED`. 2 runs at once for the whole installation, users take turns, at most 5 waiting runs per user **(owner, 2026-12-23)**. A run on a file that is not ready waits without taking a place, and is cancelled with the file's error if the file is refused. Users can stop their own runs; a stopped run leaves no rules. Progress is reported per induction round. On app restart, runs left in `RUNNING` are interrupted on the Spark side and marked `FAILED`. The session id is derived from the run's id and creation time, because a new session cannot interrupt another one's work: the restarted app ends the old session by its id (built in Phase 4, because deleting a dataset waits for its running run).

### Downloads
Formats are generated on request from the `rules` table, only for the run's owner: the app queries a run's rules in a fixed order and streams them through a formatter into the HTTP response (`Content-Disposition: attachment` with an RFC 6266-encoded file name, correct `Content-Type`). Memory use is constant regardless of rule count. RSES header data comes from `datasets` (attributes) and `rules` (decision values, rule count). Formats: legacy CSV, legacy CSV with metadata, full RSES `.rul`, in `is` mode a `.zip` with one `.rul` per decision attribute, and legacy RSES (rule lines only). Caching generated files is not planned; add it only if exports prove slow. 5 downloads at once, 2 per user, because each holds a database connection while the client reads; a failure half-way breaks the connection off, so that no cut-off file looks complete.

### Security
Required by the owner; built in Phase 5 (`docs/plans/phase-5-notes.md`):
- Spring Security: everything except the login page and static assets requires login. Local accounts in `users`, passwords hashed with Spring Security's default encoder.
- Accounts are created by an admin, no self sign-up. A user is just a username and a password, stored locally; no email, no other profile data; the app never sends email **(owner)**.
- First admin: username `admin`, password `admin`, created on first start if no admin exists; acceptable because the app runs locally only **(owner)**. Overridable with `GREEDY_ADMIN_USERNAME` / `GREEDY_ADMIN_PASSWORD`; the app logs a warning at startup while the default password is in use, and the app port is bound to `127.0.0.1` by default **(proposed)**.
- Details **(proposed)**:
  - Roles `ADMIN` and `USER`.
  - Admins create users with a temporary password that must be changed at first login, and can disable/enable users, reset passwords and delete users. Deleting a user deletes all their data after explicit confirmation; disabling keeps it.
  - Admins manage accounts, not data: they cannot open other users' files or results.
  - Users can change their own password. Passwords set in the app must meet a configurable minimum length (default 12); the default bootstrap admin is exempt. The 5th wrong password in a row locks the account for 1 minute, each further one twice as long, up to 15 minutes; the message is the same for every reason.
- Authorization: an ownership check on every dataset, run, rule, download and delete. Other users' resources answer 404, not 403, so their existence is not revealed.
- CSRF protection on every state-changing request; htmx sends the token in a header.
- Sessions live in the app's memory and end after 2 hours without a request. The account is read again on every request, so a new password, disabling or deleting ends its sessions at once. Session cookie `HttpOnly`, `SameSite=Lax`, `Secure` behind HTTPS; session fixation protection (Spring default).
- Only requests under a host name of the app are answered (`GREEDY_ALLOWED_HOSTS`, by default the names of this machine), which stops DNS rebinding.
- Security headers: Content-Security-Policy without inline scripts, `X-Content-Type-Options`, `frame-ancestors 'none'`, `Referrer-Policy`.
- Uploads: size limit 4 GB per file **(owner)** (configurable; legacy: 128 MB) and per-user limits: 100 files, 10 GB of files as uploaded, 5 waiting searches **(owner, 2026-12-23)**, settings under `greedy.limits`. tus upload URLs are scoped to their owner. The uploaded file name is display text only, never used as a path.
- Actuator: only `/actuator/health`, without details for anonymous callers; everything else off. Error pages never show stack traces.
- Infrastructure: PostgreSQL with password authentication and a least-privilege role for the app (no superuser, no DDL at runtime); PostgreSQL, Spark Connect (no authentication of its own) and the Spark UIs bound to `127.0.0.1` / the internal Docker network only. The Spark UIs are tools for whoever runs the machine and are never linked from the app. Secrets come from environment variables.
- `make audit`: dependency vulnerability scan (OSV-Scanner against Gradle lockfiles).
- `make trivy`: Trivy scans, with the Trivy installed on the host, of the repository (dependencies in the lockfiles, secrets, misconfigurations in the Dockerfile; Trivy has no scanner for Compose files) and of the stack's images from `compose.yaml` (`greedy-app:dev`, `greedy-spark:4.3.0`, `postgres:18.7`). Report only, never a gate: not part of `make build` or any other target, and findings do not make it fail; acting on them is the owner's call **(owner, 2026-12-06)**. Unlike `make audit`, the image scan also sees libraries shaded into jars and the images' OS packages.
- `make sast`: static analysis of our own code, tests included, with the OpenGrep installed on the host and the rules of `semgrep-rules` at a pinned commit; a report, not a gate. What it found and why that stays: [docs/static-analysis.md](docs/static-analysis.md).
- Scope **(owner)**: one machine, operated by trusted people; app users never get OS accounts on it (Spark Connect has no authentication of its own, so anyone with a shell there could reach every user's data through it). Before the app is reachable from other machines or runs on a cluster, Phase 9 must be done.

### The algorithm as it works today (the behavior to preserve)
Builders must reproduce this exactly unless the registry says otherwise. Reference: `legacy/src/main/scala/org/kduda/greedy/algorithm/**`; executable form: the reference implementation under legacy semantics (`spark-rules/src/test/scala/org/kduda/greedy/rules/oracle`, `Semantics.legacy`), which reproduces every comparable golden case.

- Input CSV has a header row; all values are read as strings.
- Mode `dt`: one decision table, decision = last column. Mode `is`: one decision table per column, that column moved to the end as the decision.
- Each decision table is first de-duplicated (`dropDuplicates()`): **all counts below are over distinct rows**.
- Inconsistency removal (MCD, `DecisionTableFactory.removeInconsistenciesMCD`): decisions are ranked by frequency across the whole de-duplicated table; every group of rows with equal condition values but more than one decision is replaced by a single row carrying the highest-ranked decision among that group's decisions. Ties in frequency currently have no defined order.
- A table with at most one distinct decision yields no rules.
- For each row `r` with decision `d`, starting from `T` = the whole table and no conditions: for every unused condition attribute `a`, let `T(a)` = rows of `T` with `a = r[a]`; `N(X)` = row count, `N(X,d)` = rows with decision `d`, `M(X,d) = N(X) − N(X,d)`. Pick an attribute, add `(a = r[a])` to the rule, set `T = T(a)`, repeat until `T` has one distinct decision.
  - **M**: minimize `M(T(a), d)`.
  - **RM**: minimize `M(T(a), d) / N(T(a))`.
  - **maxCov**: `β = M(T,d) − M(T(a),d)`, `α = N(T,d) − N(T(a),d)`; among attributes with `β > 0`, minimize `α`.
  - **poly**: maximize `β / (α + 1)`.
  - **log**: maximize `β / log2(α + 2)`.
  - Ties: the earliest attribute in original column order wins (stable sort over remaining columns).
  - Arithmetic: M uses integers; RM and poly use 32-bit `Float`; maxCov stores counts in `Float` (exact for counts below 2^24); log uses `Double` with `log10(x) / log10(2)`.
- Support = number of distinct rows matching all conditions with decision `d` (= `N` of the final `T`).
- Rules are de-duplicated as **ordered** condition lists (registry item 1 changes this).
- Output order is hash-map / hash-set order, i.e. effectively arbitrary (registry item 3).
- Formats (`ToStringParser`): `csv` = `index,(a = v)(b = w) -> decision,length` (conditions concatenated with no separator, no header); `rses` = `(a=v)&(b=w)=>(dec=x[s]) s`; `csvm` = header `index,rule,coverage,length`, rows `i,(a = v) & (b = w) -> (dec = x),support,length`, then `coverage` and `length` blocks with `min,avg,max`. Index runs across all decision tables.
- Stored file name: `<upload name up to first dot>-<dt|is>-rules-<heuristic><.csv | .rul | -wmetadata.csv>`.

### Target algorithm design (Spark)
- Rules are induced for **all rows in parallel, one round per added condition**, in the style of level-wise decision-tree growth in Spark MLlib. The number of Spark jobs grows with rule length (bounded by the number of attributes), not with row count.
- State per unfinished rule: source row id, decision, chosen conditions, and the previous round's `N(T)`, `N(T,d)`. Each round: for every unfinished rule and every unused attribute, compute `N(T(a))` and `N(T(a),d)` with group-by/join; compute the heuristic score as a Spark `Column` expression; pick the best attribute per rule with a window function ordered by score then original column index (matches today's tie-break); rules whose new `T` has a single decision are finished.
- Exact math (registry #12) **(owner)**, with built-in Spark functions only:
  - M and maxCov compare integers.
  - RM and poly compare fractions through a `decimal` quotient, which is exact while a decision table has fewer than 10^9 distinct rows **(owner, 2026-12-06)**.
  - log detects ties exactly, by integer arithmetic on the powers behind `log₂(α+2)`, and orders untied scores in `double` precision. When two untied scores of one rule are closer than double precision can tell (roughly 10^7 rows behind one rule), the pick follows double arithmetic, rather than stopping with an error or using a UDF **(owner, 2026-12-06)**.
  - Mechanism: `docs/plans/phase-3.md`, Task 10.
- One engine, five score expressions. MCD and `is` mode are also pure Spark (window functions / aggregations).
- As built in Phase 3 and made faster in Phase 7 (measurements: `docs/plans/phase-3-notes.md`, `docs/benchmarks/engine-optimizations.md`):
  - A prepared row carries its values: `rows(table, row, decision, vals)`; `is` mode puts every decision table in the same frame, so all of them grow in the same rounds.
  - Rules of a table with equal condition sets are at the same `node`, a number, and share one subtable and its counts; the rows behind the nodes are `members(node, decision, vals)`. A value that the node has a condition on is null in `vals`, and a missing value is the empty text. The best candidate per rule is `min(struct(key, attr, …))` (no window function); a rule with no eligible candidate fails the run.
  - Every round's state is re-rooted in fresh local checkpoints. The engine asks for a garbage collection after a round, at most every 2 seconds, and the server's plan cache is off, so the tables of old rounds are released while a run goes on. A closed session's checkpoint blocks are released at the Connect driver's next GC, so the server sets `spark.cleaner.periodicGC.interval` (1 min in `compose.yaml`).
  - Jobs per round, from 300 rows to 12,960: 38–39 in the first, 21–23 in the later ones, 11 in the last; a 3-row file takes under 2 s on a warm server; nursery 8–13 s per heuristic and mode.
- Cache and `localCheckpoint()` per round to keep lineage short (Phase 1: works over Connect with no setup; a reliable `checkpoint()` would need shared checkpoint storage on the Spark side). Adaptive Query Execution on and shuffle partitions sized to the data, so small inputs do not spawn hundreds of tasks.
- Allowed driver-side reads: schema/metadata, single-row aggregates (stats). Everything else is a guard violation.
- Acceptance **(proposed)**: Spark jobs per run do not depend on row count; a 3-row file finishes within a few seconds on a warm Connect server (legacy: 23 s); UCI nursery (12,960 rows × 9 attributes) completes every heuristic in both modes on the local Spark services (4 cores / 8 GB).
- The exact join/grouping strategy is left to the builder, as long as the above holds and it scales with rows.

## Testing strategy

### Phase 0: safety net on the legacy code (before anything else)
The old code builds only on JDK 8 and uses MongoDB Java driver 3.2.2, so legacy work runs in Docker. The commands work in a checkout of `c6dfebd`. Verified on 2026-10-27 with **no source changes**: build in `maven:3.8.8-eclipse-temurin-8` (`./mvnw` is unusable because `.mvn/wrapper/maven-wrapper.jar` was never committed), run on `eclipse-temurin:8-jre` against `mongo:4.4`. Uploading `paper-sample.csv` and running M / information system / RSES through the UI produced exactly `paper-sample-rules.rul`.

```bash
docker run -d --name greedy-legacy-mongo -p 127.0.0.1:27017:27017 -p 127.0.0.1:8080:8080 mongo:4.4
docker run --rm --network container:greedy-legacy-mongo -v "$PWD":/src -v greedy-legacy-m2:/root/.m2 -w /src/legacy \
  maven:3.8.8-eclipse-temurin-8 mvn -B -DskipTests package          # or `mvn -B verify` for unit + integration tests
docker run -d --name greedy-legacy-app --network container:greedy-legacy-mongo -v "$PWD":/src -w /src/legacy \
  eclipse-temurin:8-jre java -jar target/greedy-0.0.1.jar          # http://localhost:8080
docker rm -f greedy-legacy-app greedy-legacy-mongo                 # stop
```

Legacy findings from running it (each gets a characterization test; fixed in the new code):
- One run on a 3-row file takes about 23 s: 17 Spark jobs, 200 shuffle partitions per stage.
- The whole run happens inside the HTTP request; the browser waits until it finishes.
- Rule file downloads are served as `Content-Type: application/json`.
- Actuator `/env`, `/heapdump` and `/dump` are open without authentication in the default profile.

Legacy test suite (`mvn -B verify`, about 13 min): all 53 unit tests pass. `MongoSparkIT` fails under failsafe with `NoClassDefFoundError` because failsafe runs against the Spring Boot-repackaged jar (classes under `BOOT-INF/classes`); it passes when run directly with `mvn test -Dtest=MongoSparkIT`. `SampleIT` has 1 skipped test. In that run `ToStringParserTest` took 667 s, although its setup is identical to `HeuristicsMTest` (11 s); run alone it took 20 s, so the slowdown is intermittent (Spark stages occasionally sit at 0 running tasks).

Phase 0 work:
1. Coverage baseline: add JaCoCo to the legacy build (it instruments both the Java and the Scala bytecode) and record the gap list.
2. Characterization tests in the legacy code for everything uncovered: table extraction, de-duplication, MCD, each heuristic's choice and stop logic, support, all three formatters, file naming, exploration flow, storage and controllers. Edge cases: empty file, header only, single decision value, all rows identical, duplicate rows, inconsistent rows, ties in heuristic scores, ties in MCD frequencies, a single condition column, values containing spaces / commas / dots / quotes, upload names with several dots.
3. Golden corpus (the main asset, language-independent):
   - Inputs: existing fixtures; small and medium public categorical datasets (e.g. UCI lenses, zoo, car, monks-1/2/3, tic-tac-toe, with attribution and license notes in the corpus folder); a few hundred seeded random small tables generated once and committed as CSV.
   - Outputs: for every input × 5 heuristics × 2 modes × 3 formats, produced by the legacy pipeline (CSV read → table extraction → MCD → heuristic → formatter). A handful of cases also go through the real HTTP + MongoDB path to pin naming and content types.
   - Every case is generated twice with different Spark parallelism (`local[1]` and `local[4]`); cases whose output differs are flagged as nondeterministic in the corpus metadata.
   - Comparison is order-insensitive (multiset of lines; the `index` column only has to run 0..n−1), because legacy output order is arbitrary.
   - Large datasets that the legacy code is too slow for are left out of the corpus and covered by differential tests instead.
4. Coverage target **(proposed)**: ≥95% lines in the algorithm, formatter and service code, and every branch of the heuristic choose/stop logic; remaining gaps listed and explicitly accepted by the owner.
5. Owner review (done 2026-11-07; no baseline tag: the owner decided against tagging).

### During and after migration
- Tests move before code: each phase ports its tests first (they fail), then the code, and the phase is done only when its ported tests and the golden corpus pass.
- Pending tests (Phase 2): a ported test whose code arrives in a later phase runs and is reported as pending while it fails, and fails once it passes, so the change that makes it pass also removes the marker. Scala: a behaviour test named after a registry entry runs through ScalaTest's `pendingUntilFixed` on an inducer that lists the entry in `pendingRegistry` (`InducerSuite.registry`); Kotlin: `@Pending("<reason>")` from `test-support`. Gradle reports pending tests as skipped.
- Differential testing: a deliberately simple in-memory reference implementation of the algorithm, written from the definitions above, lives in **test code only** and serves as the oracle. It has two arithmetic modes: legacy-compatible (`Float` for RM/poly, `log10` ratios for log) and exact. The golden corpus validates the oracle's legacy mode against real legacy output; the Spark engine must match the oracle's exact mode; so every golden difference is automatically attributed to registry #12 or flagged. ScalaCheck generates random decision tables for the engine-vs-oracle comparison, which covers what the fixed corpus cannot.
- Property tests: every rule is true on its table, covers its source row, has correct support and length; finished rules have a single decision.
- Spark execution: fast `spark-rules` tests run on an in-process local session; an integration suite runs the same code through Spark Connect against the Spark services started with Testcontainers.
- Security tests: an authorization matrix (a second user, and an admin, get 404 on every route, download and delete for the first user's data; non-admins cannot reach admin pages), forced password change, disabled users cannot log in, login throttling, CSRF, security headers, Actuator exposure, upload limits.
- Tools: ScalaTest + ScalaCheck (Scala), JUnit 5 + Kotest assertions + MockK + Spring MockMvc + Spring Security test (Kotlin), Testcontainers for PostgreSQL and Spark.
- Coverage: scoverage (Scala) and Kover (Kotlin), thresholds enforced by `make coverage` on `spark-rules` and the app's domain / service / security / export packages: ≥95% lines, ≥90% branches **(proposed)**. Both work on Gradle 9.9 (Phase 2: scoverage 2.5.2 with Gradle plugin 9.1, Kover 0.9.11); both checks run in `check` on the unit tests.
- Linters: scalafmt + scalafix, ktlint + detekt. Kotlin and `*.gradle.kts` are indented with tabs (as the repo's Java was), Scala with scalafmt's two spaces; line length 120.
- Collect guard: a build check that fails on driver-side collection (`collect`, `collectAsList`, `toLocalIterator`, `take`, `first`, `head` on Datasets, etc.) in `spark-rules`, with an explicit allowlist. Mechanism (Phase 2): `:spark-rules:collectGuard`, part of `check`, scans the compiled classes with ASM for calls of the forbidden `Dataset` methods (and the one-argument `pivot`); the allowlist `spark-rules/collect-guard.txt` allows a method in one class, each entry with a reason, and reports stale entries.

## Behavior-change registry

Every intended difference from legacy output. Each is delivered as a separate, self-contained change that updates the affected golden files and references the item number, so the owner can commit it on its own. Anything not listed here must match legacy output.

| # | Change | Phase |
|---|---|---|
| 1 | Rule conditions are a set: rules with the same conditions in a different order are one rule. Holds by construction (conditions keep the order they were chosen in, owner decision of 2026-12-06): no code or golden changes; `RuleSetSpec` pins it. | 3 |
| 2 | Deterministic MCD tie-break: frequency descending, then decision value ascending. Heuristic tie-break unchanged (column order). | 3 |
| 3 | Deterministic output order: decision attribute (column order), decision, conditions. | 4 |
| 4 | Output format chosen at download time instead of at run time. | 4 |
| 5 | Stored/downloaded file name keeps the full base name (no truncation at the first dot). | 4 |
| 6 | CSV outputs quote cells that need it (legacy: none, so a value with a comma or a line break starts a new cell, which a spreadsheet may run as a formula: `x,=1+1`). | 5 |
| 7 | CSV-with-metadata no longer crashes on an empty rule set. | 7 |
| 8 | RSES `.rul` gets the full header (`RULE_SET`, `ATTRIBUTES`, `DECISION_VALUES`, `RULES`), quoted names/values with spaces, one rule set per decision attribute (zip in `is` mode), RSES-compatible encoding. Legacy rule-lines-only format kept as an option, saved as `…-rules-only.rul`, so that the two files are told apart **(owner, 2026-12-26)**. | 7 |
| 9 | Missing values: an empty cell and a cell with nothing but `MISSING`, `NULL` or `?` (in any case, per the RSES 2.2 guide) are one value. In a condition it is a value like any other. As a decision it takes the row out of that decision table (legacy: an empty decision gave rules that decide "null", and the words were texts). **(owner, 2026-12-26)** | 7 |
| 10 | Inconsistent rows containing empty cells no longer crash the run (legacy: the MCD join never matches null conditions, so those inconsistent rows are left untouched, then the heuristic loop throws `NoSuchElementException`). | 3 |
| 11 | Column names containing `.` work (legacy: Spark reads them as nested fields and fails); duplicate column names are rejected at upload with a clear message. | 4 |
| 12 | Heuristic scores compared with exact math (**owner**); legacy `Float` rounding in RM/poly and `log10`-ratio rounding in log are not reproduced, so near-equal scores may pick a different attribute than legacy. | 3 |
| 13 | A UTF-8 BOM at the start of an uploaded CSV is dropped (legacy: it stays in the first column name, so rules read `﻿a=1`; golden `edge/bom-crlf`). | 4 |
| 14 | CSV parsing follows RFC 4180: `""` inside a quoted field is one `"` (legacy: Spark 2.1's escape character is `\`, so `"say ""hi"""` stays literally, quotes included; golden `edge/quoted-values`). A file with a quoted value that is never closed, or with text after a closing quote, is rejected with its row number (approved on 2026-12-22). | 4 |
| 15 | Empty and header-only files are rejected at upload with a clear message (legacy: a 0-byte upload is refused with an unhandled `StorageException`, "Failed to store empty file", shown as HTTP 500; a header-only file is accepted and yields empty rule files and a csvm crash; golden `edge/empty-file` (pipeline only), `edge/header-only`). | 4 |
| 16 | Files of any size within the upload limit are read completely (legacy: every file over 4 MiB fails: Spark splits it into several partitions, and `SparkMongo` deletes its temporary copy after reading only the first; `SparkException` caused by `FileNotFoundException`, pinned at 4 MiB ± 1 KiB by `SparkMongoIT`). | 4 |
| 17 | The upload name is display text only (legacy: it is used as a temporary file path, so a name with a directory part makes the run fail with `Path does not exist`). | 4 |
| 18 | Rule downloads carry their format's content type (`text/csv` for csv and csvm, `text/plain` for `.rul`; legacy: `application/json`, pinned by `EndToEndGoldenIT`). | 4 |
| 19 | Uploads must be valid UTF-8 without NUL characters; other files are rejected at upload with a clear message (legacy: Spark 2.1 decodes as UTF-8 and silently replaces invalid bytes; PostgreSQL text can hold neither invalid UTF-8 nor NUL). Other encodings may come later as a separate change. | 4 |
| 20 | A row with more or fewer values than the header is rejected with its row number (legacy: Spark 2.1's permissive CSV mode pads short rows with nulls and drops extra values; not pinned by a golden case). | 4 |
| 21 | Files with fewer than two columns are rejected at upload with a clear message (legacy: a one-column file is accepted and yields no rules; not pinned by a golden case). | 4 |

New registry entries are proposed by the builder and approved by the owner before the change that needs them is built; #13–#18 came from Phase 0 and were approved on 2026-11-07; #19–#20 came with the PostgreSQL upload path and were approved on 2026-11-08; #21 came with the Phase 4 plan (the UX principles' "at least two columns") and was approved on 2026-12-12.

### Decisions from the plan review **(proposed)**
- Empty CSV cells are stored as empty strings, and the words of #9 as they are in the file. In rules every missing value is an empty string; the legacy-compatible formats print it as `null`, as legacy did.
- Condition order inside a rule once conditions are a set (#1): the order in which they were chosen **(owner, 2026-12-06)**. #1 never merges two rules: rows that reach the same condition set with the same decision pick its conditions in the same order (0 such duplicates in the golden corpus), so column order would only have reordered 66,208 golden rule lines (`docs/plans/phase-3.md`).
- Ordering of decision values in outputs: string order.
- CSV-with-metadata numbers keep legacy formatting.

## Makefile targets

| Target | Does |
|---|---|
| `help` | Lists targets (default). |
| `build` | Compile, lint, test, coverage check, package. |
| `test` / `test-unit` / `test-it` | All tests / without Docker / Testcontainers integration tests (PostgreSQL, Spark). |
| `test-one T=<pattern>` | Single test class or method in any module. |
| `golden` / `golden G=<regex>` | Run the golden corpus against the new implementation and the reference implementation (all inputs, or those whose id matches). |
| `golden-update R=<n> [DRY=1]` | Rewrite the goldens registry change `n` changes, from the reference implementation; `DRY=1` reports only. |
| `acceptance` | Start the local PostgreSQL and Spark services, then run the acceptance checks: the engine alone (job counts, speed, nursery, checkpoint release, concurrent runs), then runs through PostgreSQL. |
| `coverage` | Coverage reports for both languages, fail under thresholds. |
| `lint` / `format` | scalafmt, scalafix, ktlint, detekt (check / apply). |
| `audit` | Dependency vulnerability scan. |
| `trivy` | Trivy scans of the repository and the stack's images (Trivy on the host); a report, not a gate. |
| `spark-up` / `spark-down` | Local Spark services (master, worker, Connect server, History Server). |
| `spark-ui` | Print the Spark UI URLs. |
| `db-up` / `db-down` | Local PostgreSQL container. |
| `run` / `run-dev` | Run the app from Gradle against the local PostgreSQL and Spark services (started if not running); `run-dev` uses the dev profile. |
| `image` | App Docker image via `bootBuildImage`. |
| `up` / `down` | Whole stack (app, PostgreSQL, Spark services) via Docker Compose. |
| `deps-updates` | Lists the versions this repository pins (libraries, plugins, Gradle, Docker images) that have a newer stable one; the full reports of the Gradle versions plugin are in `build/dependencyUpdates`. |
| `clean` | Clean all build outputs. |

## UI (Option B)

Server-rendered Thymeleaf pages; htmx for partial updates (run status via polling or the SSE extension); no Alpine.js, small scripts of our own **(owner, 2026-12-23)**; Tailwind CSS 4 + daisyUI 5 built with the Tailwind standalone CLI from a Gradle task, so no Node toolchain **(proposed)**; fallback Bootstrap 5.3 if the standalone CLI cannot load daisyUI. The rule table and the comparison are rendered by the server, without Tabulator and ECharts **(owner, 2026-12-23)**. Browser libraries come from WebJars (`org.webjars.npm`) with pinned versions **(proposed)**.

### User experience principles **(owner)**
- For users the app does one thing: **upload data, get rules back.** Spark, background jobs, the database and the like never appear in the UI, in messages or in errors. "Run" in this document is an internal term; the UI talks about "results".
- The main path works with defaults and as few decisions as possible: choose a file, click "Find rules", watch progress, see and download the rules.
- Every choice is explained in plain words with a sensible default **(proposed)**:
  - Mode: "Predict the last column" (`dt`, default) vs. "Find rules for every column" (`is`).
  - Heuristic: a short plain-language description of each (M, RM, maxCov, poly, log), M as default.
  - Format is chosen when downloading, with a one-line explanation of each (spreadsheet CSV, CSV with statistics, RSES rule file).
- Progress is shown in plain steps ("Reading your data", "Finding rules", "Done: 42 rules found"), not as technical stages. Users can stop a search that is still running.
- Errors explain what is wrong with the user's data and how to fix it ("Row 17 has 5 values but the header has 6 columns"); internal errors show a friendly message, details only in logs.
- Upload validation happens immediately, before any work starts: file present and non-empty, header row, unique column names, at least two columns. For big files **(proposed)**: these header checks run on the first bytes (in the browser, then again on the server); checks on every row (consistent column count and the like) run during background preparation and name the offending row. "Find rules" can be clicked while the upload is still running; the search waits until the data is ready, and if preparation fails the waiting search is cancelled with that message.
- A decision column with a single value is not an upload error **(proposed)**: in "find rules for every column" mode such a file still yields rules for the other columns, as legacy does; a "predict the last column" search on it finishes with no rules and a plain explanation.
- Login and account screens follow the same plain-language rules.
- The interface is in Polish and English, with a light and a dark style; both follow the browser and can be switched **(owner, 2026-12-23)**. The rule files are the same in both languages.

### Screens
1. Login, and change password (forced at first login). Admins also get user management: list users, create a user with a temporary password, disable/enable, reset password, delete (with a clear warning that the user's data goes too).
2. Home / upload: drop or choose a file, see a preview of the first rows and detected columns, pick options (defaults pre-selected), "Find rules".
3. Results: plain-language progress while working, with a stop button; when done, rule count and summary statistics, a paged/sortable/searchable rule table shown as readable "IF … THEN …" rules, download buttons for each format.
4. My data: the user's own uploaded files and their results, download original, delete with confirmation, start another search with different options.
5. Compare (secondary): results for the same file side by side (number of rules, average rule length, average coverage) as table and charts.

## Phases

### Phase 0: Safety net on legacy code
Detailed task plan: [docs/plans/phase-0.md](docs/plans/phase-0.md).

- [x] Run the legacy app as-is in Docker (no source changes); UI smoke test matches `paper-sample-rules.rul`
- [x] `make legacy-up` / `legacy-down` wrapping the commands above
- [x] Legacy test suite runs in Docker: 53/53 unit tests pass
- [x] Fix failsafe so integration tests run against `target/classes` (test-infra change only), then `make legacy-test` passes
- [x] Investigate the intermittent slowdown (`ToStringParserTest`: 667 s in the full suite, 20 s alone) so golden generation is reliable
- [x] JaCoCo coverage baseline and gap list
- [x] Characterization tests for table extraction, de-duplication, MCD
- [x] Characterization tests for each heuristic (M, RM, maxCov, poly, log) incl. ties and stop conditions
- [x] Characterization tests for formatters (csv, rses, csvm) and file naming
- [x] Characterization tests for exploration service, storage, controllers
- [x] Edge-case tests (see list above)
- [x] Golden corpus inputs: fixtures, public datasets with attribution, seeded random tables
- [x] Golden output generator (`make legacy-golden`) for 5 heuristics × 2 modes × 3 formats
- [x] Double-run nondeterminism check; flagged cases recorded
- [x] HTTP + MongoDB end-to-end golden cases
- [x] Coverage target met or gaps accepted by owner
- [x] Owner review (incl. any new registry entries)

### Phase 1: Spike (throwaway)
Detailed task plan: [docs/plans/phase-1.md](docs/plans/phase-1.md).

- [x] Compose: Spark 4.3 master + worker + Connect server (with the PostgreSQL JDBC driver, event logging) + History Server + PostgreSQL; all UIs reachable on localhost
- [x] Spring Boot 4.1 app on JDK 21 with the Spark Connect client: record any classpath conflicts and fixes
- [x] From a Spring bean, run a DataFrame job over Spark Connect that reads from PostgreSQL in parallel over JDBC and writes back over JDBC; job visible in the UIs under its run tag; cancel by tag works
- [x] Resumable chunked upload of a ~1 GB file through Spring Boot (tus or an equivalent); app memory stays flat; a dropped connection resumes
- [x] Upload storage: candidates measured with a small CSV, a ~1 GB CSV and the awkward set (object store dropped for PostgreSQL only); decision: large objects for originals, one shared `dataset_rows` table **(owner)**; numbers in `docs/plans/phase-1-notes.md`
- [x] The same Scala code runs on an in-process local session (test mode) and over Spark Connect, incl. window functions and checkpoint/cache
- [x] Decision recorded here: **Spark Connect** (proposed; one Spark application per run stays as a Phase 3 contingency)
- [x] Spike code deleted

### Phase 2: Skeleton
Detailed task plan: [docs/plans/phase-2.md](docs/plans/phase-2.md).

- [x] Move the Maven project to `legacy/`; legacy targets still work
- [x] Gradle 9 multi-module build (`spark-rules`, `app`), wrapper, version catalog, dependency locking, JDK 21 toolchain
- [x] Compose file for PostgreSQL and the Spark services; `spark-up` / `spark-down` / `spark-ui`, `db-up` / `db-down`
- [x] Makefile with all targets above
- [x] Linters, coverage plugins and thresholds, collect guard, `make audit`
- [x] Golden corpus runner (order-insensitive) and ported characterization tests, failing
- [x] Remove unused legacy-only files from the new build (worksheets, `git.txt`, `logging-levels.txt`, Lombok, Spring Data REST, commons-*)
- [x] `make trivy`: Trivy scans of the repository and the images, report only (added by the owner on 2026-12-06)

### Phase 3: Spark algorithm rewrite
Detailed task plan: [docs/plans/phase-3.md](docs/plans/phase-3.md) (owner decisions at its top, all decided on 2026-12-06: condition order for #1, empty decisions in MCD, the exact-math mechanism for #12).

- [x] Test-only reference implementation (oracle) with legacy and exact arithmetic modes; ScalaCheck differential tests
- [x] Oracle's legacy mode matches the golden corpus
- [x] Property tests
- [x] Data preparation in Spark: table extraction (`dt`, `is`), de-duplication, MCD
- [x] Round-based induction engine with the five score expressions, exact comparison (#12)
- [x] Support and per-run statistics
- [x] Golden corpus passes, every difference attributed to a registry entry
- [x] Registry #1, #2, #10, #12 applied, each as a separate change with its updated goldens
- [x] Integration suite over Spark Connect passes
- [x] Collect guard passes; coverage thresholds met
- [x] Acceptance: job count independent of rows; 3-row file fast; nursery runs on the local Spark services

### Phase 4: Storage and exports
Detailed task plan: [docs/plans/phase-4.md](docs/plans/phase-4.md) (owner decisions at its top, decided on 2026-12-12: no production HTTP routes before Phase 5, no row-level security, migrations at app startup, registry #21, port 8081, the golden corpus checked per stage plus a sample end to end).

- [x] Gradle caches **(owner, 2026-12-12)**: local build cache (`org.gradle.caching=true`) with `outputs.cacheIf { false }` on the tasks that depend on undeclared state (`acceptance`, `integrationTest`), checked by `make clean build` twice (second run `FROM-CACHE`); configuration cache tried in `--configuration-cache-problems=warn` mode on `make build`, `make test-it` and `make golden`, enabled only if the problems are few, with times before and after in the phase notes. Done: both stay off (`docs/plans/phase-4-notes.md`). The build cache worked but paid only after `clean`, and it needed a scoverage workaround: turned off again **(owner, 2026-12-12)**. The configuration cache breaks scoverage's compile and Spotless's ktlint step. `integrationTest` is now never up to date, so `make test-it` always runs
- [x] PostgreSQL schema with Flyway (`users`, `datasets` with `original_oid`, `dataset_rows`, `runs`, `rules`), `owner_id` everywhere, indexes, least-privilege role; no row-level security **(owner, 2026-12-12)**
- [x] tus uploads up to 4 GB into large objects (hand-over in the background); streaming preparation: FastCSV, `COPY` into `dataset_rows`
- [x] Deleting datasets in a background job: rows deleted, large objects unlinked; time and WAL for a 4 GB dataset measured; optional disk reclaim (`REINDEX CONCURRENTLY`, `pg_repack`) documented for operators
- [x] Tests carried over from the Phase 1 review: an interruption inside the last tus chunk and a re-sent final chunk during the hand-over; another user's upload id; cancel during a JDBC scan with `fetchsize` set; everything as the least-privilege app role; values with `\`, `{`, `}`, `,`, `"`, `NULL` and line breaks, and invalid UTF-8, NUL and ragged rows rejected with CSV row numbers; reads from `dataset_rows` holding several datasets (ANALYZE after COPY, primary-key range scans); JDBC write throughput for many rules
- [x] Spark reads `dataset_rows` and writes rules over JDBC
- [x] Streaming exports: legacy csv, csvm, rses; correct `Content-Type`; safe `Content-Disposition`
- [x] Registry #3, #4, #5, #11, #13–#21 applied
- [x] Testcontainers integration tests; golden corpus passes through the export path
- [x] Acceptance on a wide table: UCI Mushroom (8,124 rows × 22 attributes, `?` for missing values) in `datasets/` (CC BY 4.0, archive hash in `datasets/README.md`) and in `AcceptanceSpec`, rules compared with the reference implementation **(owner, 2026-12-12)**
- [x] Delete `legacy/` (golden corpus stays) once the `KnownDifferences` goldens are updated: the `legacy-*` Make targets, the legacy Docker images and volume, and the docs that describe them; `golden/README.md` keeps how the outputs were generated **(owner, 2026-12-12)**

### Phase 5: App and security
Detailed task plan: [docs/plans/phase-5.md](docs/plans/phase-5.md) (the owner's decisions of 2026-12-23 are at its top). What was built, measured and decided, and the open points for Phase 6: [docs/plans/phase-5-notes.md](docs/plans/phase-5-notes.md).

- [x] Kotlin Spring Boot app, `@ConfigurationProperties` for Spark Connect and app settings (landed in Phases 2 and 4)
- [x] Registry #6 (CSV quoting), before the download route exists **(owner, 2026-12-23; was Phase 7)**
- [x] `make deps-updates`: a short table of the pinned versions that have a newer one, with the Docker images, ktlint and scalafmt, which the full report leaves out **(owner, 2026-12-23)**
- [x] Spring Security login with local username/password accounts and roles; first admin `admin`/`admin` (overridable by environment variables, startup warning while default)
- [x] Admin user management (create with temporary password, disable/enable, reset password, delete with data); forced password change; own password change; login throttling
- [x] Disabling a user, resetting a password or changing it ends the user's open sessions at once (a role or a disabled flag read only at login would leave them working)
- [x] Deleting a user: login is refused at once, their runs are cancelled, their datasets go through the background deletion, and the `users` row goes last (`datasets` and `runs` refer to it); resumed after a restart
- [x] Ownership checks on every route, download and delete (404 for others' data)
- [x] CSRF incl. htmx, session cookie settings, security headers / CSP
- [x] Upload size limit and per-user limits (datasets, storage, queued runs)
- [x] Run queue: global concurrency, fairness across users, cancellation (`interruptAll` on the run's session; tags belong to threads, `docs/plans/phase-4-notes.md`), restart handling, progress
- [x] A search started while its file is still uploading or being prepared waits in the queue without taking a place in the concurrency limit, and is cancelled with the file's error when preparation fails (UX principles; Phase 4's `RunExecutor.create` accepts only `READY` datasets)
- [x] tus requests behind login: the CSRF token on every request, and a session that stays valid through an upload that takes hours
- [x] Controllers with proper 404 / validation errors, no stack traces
- [x] Actuator health only
- [x] Authorization matrix and other security tests; coverage thresholds met

### Phase 6: Frontend (Option B)
Detailed task plan: [docs/plans/phase-6.md](docs/plans/phase-6.md) (the owner's decisions of 2026-12-23 are at its top). What was built, measured and decided: [docs/plans/phase-6-notes.md](docs/plans/phase-6-notes.md).

- [x] Tailwind standalone CLI + daisyUI build wired into Gradle
- [x] Resumable upload in the browser with tus-js-client (WebJar)
- [x] The Content-Security-Policy checked with the real libraries before screens are built on them: htmx (its inline indicator styles and `eval`-based features off) and tus-js-client
- [x] Login, change-password and admin user-management screens
- [x] Home / upload screen (immediate validation with actionable messages, preview, options with plain-language explanations and defaults)
- [x] Results screen (plain-language progress, stop button, summary, readable rule table, downloads)
- [x] My data screen (history, download original, delete with confirmation, new search)
- [x] Rule table on large results: the sortable and searchable columns fixed, their queries measured on a run with a million rules, indexes added by migration where needed, keyset paging instead of large offsets
- [x] Compare screen (a table with bars)
- [x] Polish and English, light and dark, each with a switch **(owner, 2026-12-23)**
- [x] A help page: rules, the file to upload, the choices, the results and the formats, with examples that a test compares with the application **(owner, 2026-12-23)**
- [x] UI copy review: no internal terms (Spark, job, run, table, database) anywhere users can see, incl. error pages
- [x] MockMvc tests for pages and htmx fragments
- [x] Browser end-to-end smoke tests: log in, upload, find rules, download, with the Content-Security-Policy on **(owner, 2026-12-22)**

### Phase 7: RSES and other intended changes
Detailed task plan, part 1 (everything but the engine optimization): [docs/plans/phase-7.md](docs/plans/phase-7.md), approved on 2026-12-26; the owner's decisions are at its top. What was built and measured: [docs/plans/phase-7-notes.md](docs/plans/phase-7-notes.md). Part 2, the engine: [docs/plans/phase-7-engine.md](docs/plans/phase-7-engine.md), written from measurements and prototypes and approved on 2026-12-26.

- [x] Raise Jackson and AssertJ in the tests, JLine in the app, and PostgreSQL to 18.7, which shortens the register of vulnerabilities **(owner, 2026-12-26)**
- [x] What Phase 6 put off **(owner, 2026-12-26)**:
  - A file chosen again while it is being stored: "Find rules" stays off.
  - Repeated column names: only three are named, and nothing says that there are more.
  - Several columns without a name are refused as one repeated name.
  - A screen reader may read out every percent of an upload, and does not hear of new rules.
  - "More rules" says nothing when the connection drops or the server fails.
  - Whoever opens the help without a login ends up on the first page after it.
- [x] Registry #7
- [x] Registry #8: full RSES `.rul` export, zip in `is` mode; round-trip parser test
- [x] RSES `.tab` data import
- [x] Registry #9: missing values. Before the engine optimization below, because it changes what the engine must compute; first in the reference implementation, then in the engine
- [x] Engine optimization, time and computational complexity **(owner, 2026-12-12)**. Rules must stay equal to the reference implementation's; the measurements go into `make acceptance`.
  - Analyze and document what a run costs as a function of rows, attributes and distinct values: rounds (at most the number of attributes), Spark jobs per round, the rows each round's joins and aggregations produce, and the score's cost per candidate.
  - Reduce what dominates. Spark jobs per round: about 25 from 3 rows up, so nursery takes 10–21 s per heuristic and mode against under 1.2 s for the in-memory reference implementation. The join order in `Rounds.nextMembers`: joining cells first bounds the intermediate at members × attributes. The log key: still about 10–20 times the CPU of the other keys per candidate; deciding the decomposition once per distinct `alpha + 2` would make it follow distinct values.
  - Benchmark on nursery, Mushroom and generated tables of millions of rows (the large-input target), with time and jobs per round recorded.
  - Before and after **(owner, 2026-12-26)**: the same benchmark on the engine before the changes and after them, for time and for memory (driver and executor), shown as charts and as tables of numbers.
  - A document about the optimizations **(owner, 2026-12-26)**, one with the comparison above **(owner, 2027-01-01)**: `docs/benchmarks/engine-optimizations.md` tells for each one what was slow or large, what was changed and why that helps, with its own charts and numbers before and after, for time and for memory; and what was tried and left out, with its numbers.
  - Tools **(owner, 2026-12-12)**: measure before changing anything. Any profiling, metrics or JVM tool fits. A missing one is asked for: the owner installs it on the host, and adding one to the Spark image (Connect server, driver, executors) waits for the owner's approval. For example:
    - CPU and allocation profiles with async-profiler or Java Flight Recorder (JDK Mission Control), as flame graphs;
    - `jcmd`, `jstat` and GC logs;
    - Spark's UI, REST API, event logs and History Server;
    - Spark's metrics system (JMX or Prometheus).
  - JVM and Spark settings tuned to this workload **(owner, 2026-12-12)**: heap sizes of the Connect driver and the executors, the garbage collector (G1, Parallel, ZGC), Spark's memory fractions, shuffle partitions and AQE, codegen limits. Every setting is kept only with a measurement that shows its effect. None is fitted to the tables it was measured with: nobody knows what files the app will get, so a setting either holds for any size and shape or follows from the size of the data **(owner, 2027-01-01)**.
- [x] `make trivy` reports from Medium up **(owner, 2026-12-31)**: `TRIVY_SEVERITY ?= MEDIUM,HIGH,CRITICAL` in the `Makefile`, before the scans at the end of this phase; the Medium findings get their entries in the register, and its text no longer says that only High and Critical are reported.
- [x] Static analysis of our own code with OpenGrep, `make sast` **(owner, 2026-12-31)**; it runs on the host, where the owner installs it, as Trivy, and no code leaves the machine. Chosen over Semgrep CE because it follows data between the functions of a file; SonarQube is ruled out.
  - First check: that the version in use follows data between functions in Kotlin and Scala, and that the license of the rules allows this use.
  - Rules for Kotlin, Scala, JavaScript and Dockerfiles, pinned to one version so that results repeat; `golden/`, `datasets/` and build outputs are left out.
  - A report, not a gate, as `make trivy`. Every finding of the first scan is fixed or gets an entry with its reason; they live in `docs/static-analysis.md`, since the register is keyed by CVE and package.
  - From then on it is part of the security scans at the end of each phase; `AGENTS.md` (also its rule on what to do after a scan), the versions table in `README.md` and the table of `make` targets here name it.
- [x] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 8: Infra and docs
Detailed task plan: [docs/plans/phase-8.md](docs/plans/phase-8.md), approved on 2027-01-01; the owner's decisions are at its top.

- [ ] The updates that `make deps-updates` lists, the large ones too: Spring Boot 4.2, htmx 4, PostgreSQL 19 **(owner, 2027-01-01)**. The data in the local database may be lost
- [ ] Review of the image and the Compose stack built in Phase 2 (`make image`, `make up`): pinned images, healthchecks, localhost-only ports, memory limits against what Phases 4–7 measured
- [ ] README rewrite (what it does, input formats, heuristics, how to run, Spark UIs, references); keep the versions table current
- [ ] Update `AGENTS.md`
- [ ] Diagrams of the system in the documentation, as text inside Markdown **(owner, 2026-12-22)**, in `docs/architecture.md`, linked from the README:
  - Tool: Mermaid **(owner, 2026-12-22)**, as ```` ```mermaid ```` code blocks. GitHub and GitLab draw them in the page, so there are no image files to regenerate, and a change to a diagram shows in the diff.
  - Diagrams **(proposed)**: the parts of the running system and who connects to whom, with the database roles (flowchart); an upload from the browser to `dataset_rows` and a run from the request to the stored rules (two sequence diagrams); the statuses of a dataset and of a run (state diagrams); the tables (entity-relationship diagram); the Gradle modules (flowchart); one round of the engine (flowchart).
  - Only plain diagram types (flowchart, sequence, state, entity-relationship); GitHub may run an older Mermaid than the newest types need.
  - `make docs-check` **(proposed)**: mermaid-cli from its Docker image, with a pinned version, draws every block and fails on a syntax error; nothing to install on the host.
  - From then on, a change to what a diagram shows updates it in the same commit (a rule for `AGENTS.md`).
- [ ] Retention for Spark's event logs (`spark.history.fs.*` and rolling-log compaction), checked with the long-running Connect server
- [ ] Clean up working comments **(owner, 2026-12-12)**: remove references to phases and tasks from code, tests and build files (`Phase N`, `Task N`, the `@Pending` markers once their phases have landed); move the behavior-change registry to a permanent document (`docs/behavior-changes.md`) so the `registry #N` references in code stay meaningful, or replace them with plain descriptions
- [ ] RSES 2.2 guide: the PDF leaves the repository, a link stays **(owner, 2027-01-01)**
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 9: Security hardening **(owner, 2026-12-23)**
Every endpoint can be called without the pages, by a script with or without an account, so the server must hold on its own. Phase 5 checks login, ownership, roles, limits and CSRF there. This phase adds what is missing before other machines can reach the app ("Beyond one machine"); until it is done, the app stays on `127.0.0.1`. Details marked **(proposed)** are settled in the phase's task plan.

Requests that do not come from the pages:
- [ ] Rate limits **(proposed)**: per address for requests without a login, per user after it, answered with 429 and `Retry-After`. Uploads in chunks and the pages that ask again every 2 seconds must stay within them
- [ ] Guessing passwords across many accounts: failed logins also limited per address, since the lock counts per account only. Someone who knows a user name can keep that account locked; decide how to soften that
- [ ] Slow and oversized requests: timeouts for headers and bodies, limits on form and header size, the number of connections
- [ ] Tests that call every route directly, without the pages: another user's keys, wrong methods, altered parameters, missing or foreign CSRF tokens (extends `AuthorizationMatrixIT`)

Beyond one machine:
- [ ] HTTPS in the app itself (Spring Boot, certificate from the configuration), without a reverse proxy **(owner, 2026-12-23)**; HSTS; the session cookie `Secure`; forwarded headers ignored, because the limits per address depend on the real one
- [ ] No default admin password: the app refuses to start with `admin`/`admin` when it is not local only. The first admin is not made to change the password at the first login **(owner, 2027-01-01)**
- [ ] Only the app is reachable from outside: PostgreSQL, Spark Connect, the Spark UIs and the History Server are not. Spark Connect behind authentication or network isolation; TLS to PostgreSQL
- [ ] Secrets from a secret store, with a documented way to change them

Watching and checking:
- [ ] A security log: logins, failed logins, locks, changes to accounts, refused requests; no passwords, tokens, session ids or unknown names as typed
- [ ] The containers: no root, read-only file systems and dropped capabilities where possible
- [ ] The register of vulnerabilities reviewed for an app that other machines can reach: its own severities assume that only this machine can; every finding fixed or accepted with a reason
- [ ] A dynamic scan of the running app (e.g. OWASP ZAP from its Docker image; the owner is asked first) and a security review of the whole app by a fresh reviewer; findings fixed
- [ ] Backup and restore of PostgreSQL: decide whether it joins the scope (now it does not), including who may read the backups
- [ ] `docs/operations.md`: a checklist to go through before the app is opened to a network
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 10: Admin panel for Spark **(owner, 2026-12-23)**
An admin follows what Spark does without leaving the app: its logs live, and the plans of the jobs that are going and of the last ones as graphs. Old ones disappear by themselves unless they were saved. Details marked **(proposed)** are settled in the phase's task plan.

- [ ] A job is the way of the data from the upload to the rules: a file is brought in and the rules in it are found **(owner, 2026-12-23)**. Its page shows both parts. The app stores the file without Spark, so that part has steps and times but no plan; the search is many Spark queries (one or more for every round), listed with Spark's jobs and stages under each. A second search in the same file is a job of its own that starts from the stored data **(proposed)**
- [ ] A page for admins only: the jobs going now and the last X, with their state, start and duration. X is a setting, 50 **(proposed)**. Spark's own words are allowed here; everywhere else the rule about internal terms stays
- [ ] The plan of a query as a graph: operators, the way of the data, rows, sizes and times; it refreshes while the query runs. Source **(proposed)**: the driver's REST API (`/api/v1/applications/{app}/sql`), read by the app, so Spark's UIs still need not be reachable or linked
- [ ] Spark's logs live: driver, worker and executors, the newest lines first in view, filtered by level and text; and the lines of one job where they can be told apart. The app gets them from rolling files on a volume it can only read **(proposed)**, never through the Docker socket, which would give it the whole machine
- [ ] Graphs and log lines of a finished job are stored in PostgreSQL, because Spark forgets them when it restarts and after a number of queries
- [ ] "Save" keeps a job in the panel until an admin removes the mark. Everything else is deleted automatically: beyond the last X, and earlier when the panel's data exceed a limit in MB **(proposed)**. Saved ones count towards a limit of their own, so that they cannot fill the disk either
- [ ] The panel's deletion never touches the user's files and results. A job whose file its user deletes leaves the panel too, saved or not **(proposed)**
- [ ] What an admin may see: logs and plans can contain names of files and columns, and values. An admin may see them, those of other users too **(owner, 2027-01-01)**. So the promise changes together with the panel: the help page ("Who sees your files", both languages) and `docs/operations.md` say today that an admin cannot see other users' files. Passwords stay masked
- [ ] Shared with the retention of Spark's event logs (Phase 8), so that the same work is not kept twice
- [ ] Tests: every route for admins only (`AuthorizationMatrixIT`), deletion and saving, limits, a job followed live in the browser; the cost for a running search measured
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 11: Progress of a search, for the user **(owner, 2026-12-23)**
Users get a better view of how far the finding of rules is. Not planned yet, on purpose: the phase starts with a brainstorming with the owner, and only then is it decided what to show and how, and the work is planned. Today a result shows its step and the number of conditions so far.

- [ ] Brainstorming with the owner
- [ ] A task plan from its outcome
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 12: A second engine, without Spark **(owner, 2026-12-26)**
Today Spark computes every kind of rules. This phase adds one or more algorithms that compute the same kinds of rules (both modes, all five heuristics) without Spark, in Kotlin on the JVM. Spark stays; the user chooses for each search which algorithm to use and where it runs.

The new engine is a service of its own, with its own process and container **(owner, 2026-12-26)**: a heavy search must not take the pages or the main app down with it. On one laptop this separates only memory and failures, not the processor; in production the two can run on different hosts, so neither may rely on sharing a machine, a disk or memory with the other. Not planned in detail yet, on purpose: research comes first, and its outcome decides the plan.

- [ ] Research, written down with a recommendation for the owner:
  - Whether to use libraries (for example for compact collections, bit sets, data frames or parallel work) or to write it with the JDK and Kotlin alone; for each candidate its licence, upkeep, known vulnerabilities and what it would save
  - How to implement it: how a table is held in memory, how rules grow, what runs in parallel, what a search costs in time and memory, and up to which size of a file it makes sense. Whether one algorithm is enough or several are worth having
  - How the two services work together: how the app hands over a search and learns of its progress and end, how the engine gets the rows and stores the rules (for example a database role of its own, as Spark has; the app's role may not read rows today), how a search is stopped, and how the two prove to each other who they are when a network lies between them
  - What happens when the engine is down, restarts or runs out of memory in the middle of a search: the app keeps working, says so plainly, and no search is left hanging
  - Limits: memory and processors of its container, how many searches at once, and whether several copies of the service may run side by side
  - What the reference implementation in the tests can lend, and how the two stay independent, so that a mistake in one is still found by the other
- [ ] Names for the choice, on the page and in the code **(owner, 2026-12-26)**. On the page "Where to compute": "On one machine" (Polish „Na jednej maszynie”) and "Distributed" („Rozproszenie”), each with a sentence on which files it suits; the pages do not say Spark or JVM. In the code the engines `jvm` and `spark`. Which is the default, and whether the app suggests one by the size of the file, comes out of the research
- [ ] A task plan from the outcome, approved by the owner
- [ ] Implementation: a Gradle module and an image of its own, started with the local stack and covered by its checks; the same rules as the reference implementation and the golden files, whichever engine computes them; the choice on the form, in the list of results and in the comparison; time and memory next to Spark's with the benchmark of Phase 7; a test that kills the engine during a search while the pages go on answering
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Phase 13: REST API and OpenAPI **(owner, 2026-12-26)**
Programs can do what users do on the pages: send a file, start a search, follow it, read the rules and save them. Not planned in detail yet: the task plan is written at the start of the phase and approved by the owner. It needs the limits of Phase 9.

- [ ] A task plan, approved by the owner. To be decided in it: which operations the API offers, how it is versioned, who may use it, and whether its description and a page to try it out are open to everyone who is signed in
- [ ] Tokens of its own instead of the session cookie: made and revoked by their owner, stored only as a hash, with an end date **(proposed)**
- [ ] The API itself, under the same ownership rules, limits and problem codes as the pages; every route in `AuthorizationMatrixIT`
- [ ] An OpenAPI description that a test compares with the routes, so that the two cannot drift apart
- [ ] Security scans at the end of the phase: `make audit`, `make trivy` and `make sast`, and every finding of `make audit` and `make trivy` with an up-to-date entry in [docs/vulnerabilities.md](docs/vulnerabilities.md) **(owner, 2026-12-26)**; every finding of `make sast` is reviewed too, and fixed or explained in an entry of its own **(owner, 2026-12-31)**

### Later (not scheduled)
- [ ] Classify with induced rules (voting by support) and cross-validation, comparable with RSES
- [ ] Rseslib 3 as a test-only reference (check its GPL version against this repo's AGPL-3.0 before any runtime use)
- [ ] Numeric attributes via Spark discretization

## Risks
- Spark Connect must support everything `spark-rules` needs: Phase 1 confirmed window functions, cache, local checkpoints, the JDBC data source, job tags and interruption on small data. Phase 3 confirmed many local checkpoints per run and two concurrent sessions under FAIR. Untested: joins on millions of rows, Scala UDFs over Connect (artifact upload; none are used). Contingency: one Spark application per run.
- Spring Boot 4.1 with the Spark Connect client: Phase 1 found one conflict (log4j binding, excluded) and one required JVM flag (`--add-opens` for Arrow).
- Resource use: app, PostgreSQL and four Spark services on one machine (the local Docker VM has 4 CPUs / 8 GB); worker and driver memory must be sized accordingly.
- Legacy runtime on large datasets is slow and occasionally stalls; the corpus is limited to small and medium datasets.
- Legacy output nondeterminism (MCD ties, ordering): handled by double runs, order-insensitive comparison and registry items 2–3.
- Local checkpoints live on the executors only: losing an executor fails the run (it can be started again). Fine on one machine; on a large cluster with executors that come and go, reliable checkpoints on shared storage are needed.
- The Connect server is one long-running application, so its event log only grows; Phase 8 sets a retention for it.
- Round-based induction on wide tables: the number of (rule, attribute) pairs per round is rows × attributes; Phase 3 measures this.
- 4 GB uploads: browser upload time, chunk resumption, preparation time and about 3× the CSV's size on disk (rows plus original: 3.5 GB for the spike's 1.08 GB synthetic file; data-dependent, plausibly 3–5×); tens of millions of rows for the algorithm. Storing them must work; finding rules on them is best effort on the local machine **(owner)**. Phase 1 measured 1 GiB: ~15 s to store, ~33 s to load as rows, ~0.5 GB + ~3 GB disk; a 4 GB file therefore needs ~14 GB of database disk and a full-width de-duplication took ~1 min per GiB on the 2-core worker; Spark reads only scale linearly once `fetchsize` is set. Phase 3 measures the algorithm.
- Disk: a stored dataset (rows plus original) takes about 3.2× the CSV's size for the spike's synthetic data, more for data that compresses worse, and the first 1 GiB spike run filled the 98 GB Docker VM. Per-user storage limits, `max_wal_size` and disk monitoring are part of Phases 4 and 5.
- JDBC between Spark and PostgreSQL: parallel reads need a numeric partition column and bounds; writing many rules with batched inserts may be slow (pgjdbc `reWriteBatchedInserts`, or a staging table loaded with `COPY`). Phase 1: reads split into exactly the requested partitions; 1 M rows were read and grouped into 3 rows written back in 0.44 s, so rule-write throughput for many rows is still unmeasured (Phases 3 and 4).

## Open questions for the owner
None. Answered on 2026-10-27 **(owner)**: several users with isolated data; accounts created by an admin, username + password only, local, no email, default admin `admin`/`admin`; one machine with a local Spark service the app connects to; exact math; no legacy deployment to migrate. Answered on 2026-11-07 **(owner)**: PostgreSQL replaces MongoDB; uploads up to 4 GB; how uploads are stored is decided by the Phase 1 spike; agents commit on `master-ai` with Conventional Commits and the owner pushes (see `AGENTS.md`). Answered on 2026-11-08 **(owner)**: Phase 1 decisions, PostgreSQL only (no object store) and one shared `dataset_rows` table; very large files are not expected soon, but the app must be ready for them (storing 4 GB works; finding rules on them is best effort locally); one machine now, a large cluster possible later; registry #19–#20 approved.

## Left to the builder
- Join/grouping strategy of the induction engine and the exact-math mechanism, within the design above.
- Column types for `rules.conditions` (array or JSON) and the statistics layout; `dataset_rows.vals` is `text[]` (decided in Phase 1).
- Exact Gradle plugin versions, Docker image tags and the collect-guard mechanism (all decided in Phase 2: `gradle/libs.versions.toml`, `compose.yaml`, `docs/plans/phase-2-notes.md`).
- Seeds, sizes and shapes of the random corpus tables.
- Page layouts and styling details.
