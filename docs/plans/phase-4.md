# Phase 4: Storage and exports — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Store uploads in PostgreSQL and run the engine on them over JDBC through Spark Connect. Uploads arrive over tus into large objects and are streamed into `dataset_rows`. Rule downloads stream in the legacy formats. The phase also applies the Phase 4 registry changes with their goldens, adds UCI Mushroom to acceptance and ends by deleting `legacy/`.

**Architecture:**
- **Database.** The app runs the Flyway migrations at startup as the schema owner. All its other work uses the role `greedy_app`; Spark uses `greedy_spark`. Every repository method that touches user data takes the owner and filters by it.
- **Uploads.** tus chunks land on local disk. A background hand-over streams the finished file into a large object. A background ingestion then decodes strict UTF-8, parses with FastCSV and checks the header and every row, and a single `COPY` into `dataset_rows` runs in the transaction that marks the dataset READY. At startup, work left in STORING, PREPARING or DELETING resumes.
- **Runs.** `RunExecutor` executes one run in the calling thread:
  1. opens a Spark Connect session tagged `run-<id>`;
  2. `JdbcDatasets.read` → `RuleInduction.induce` → `JdbcRules.append` → `RuleStatistics.summarize`;
  3. closes the session.

  Phase 5 puts the queue, cancel and progress in front of it.
- **Exports.** `ExportService` streams a run's rules from PostgreSQL, in registry #3 order, through `LegacyFormats` into an `OutputStream`. The format is chosen per download.
- **No production HTTP route** (owner decision 1). Phase 5 adds controllers and Spring Security on top of these services; Phase 4 tests reach tus through a controller that exists only in test code.

**Tech Stack:**
- Kotlin 2.3.21, Spring Boot 4.1.2 with Spring JDBC and Flyway (Boot's starter and `flyway-database-postgresql`, versions from Boot's BOM; check the starter's name in Boot 4.1 before adding it).
- pgjdbc 42.7.14, moved to `implementation` because the code uses its `CopyManager` and large-object API.
- tus-java-server 1.0.0-3.3, the Phase 1 version; check for a newer 1.0.0-3.x before adding it. FastCSV 4.4.0.
- Spark 4.3.0: the JDBC data source and `spark-sql-api` in `spark-rules`, the Connect client in `app`.
- PostgreSQL 18.6; Testcontainers 2.0.5 (`testcontainers-postgresql` in `test-support`); Gradle 9.9.0.

**Spec:** `PLAN.md`, these sections:
- Phase 4.
- Architecture: Modules, Spark runtime, PostgreSQL data model, Uploaded data, Upload and run flow, Downloads, Security.
- Testing strategy.
- Behavior-change registry: #3, #4, #5, #11, #13–#21.
- UX principles: upload validation.
- Risks: 4 GB uploads, Disk, JDBC.

Also `docs/plans/phase-1-notes.md` (tus, large objects, the `COPY` line format, `fetchsize`, `driver`), `docs/plans/phase-3-notes.md` (Open points for Phase 4) and `golden/README.md`.

## Owner decisions (2026-12-12)

1. **No production HTTP routes in Phase 4 (owner).** Uploads, storage, runs and exports are services that take the owner (`OwnerId`) as a parameter. Tests drive the tus protocol through `TestUploadController`, which exists only in test sources and takes the owner from header `X-Test-Owner`. Phase 5 adds the real controllers behind Spring Security, so between the phases no route answers without a login.
2. **No row-level security (owner).** Ownership is enforced in the app:
   - every repository method on user data takes an `OwnerId` and filters by `owner_id`;
   - `dataset_rows` is reached only through a dataset whose owner was checked first;
   - Spark gets a dataset id only after that check.

   Phase 5's authorization matrix is the test.
3. **Migrations run at app startup (owner).**
   - Flyway connects as the schema owner (`spring.flyway.user`, the Compose user `greedy`).
   - The datasource connects as `greedy_app`, which cannot run DDL.
   - Migration V1 creates `greedy_app` and `greedy_spark` without login. The `afterMigrate` callback gives both their login passwords from configuration on every start.
   - The app process therefore knows the owner's password. Accepted for one machine.
4. **#3 goldens are rewritten in the new order** (builder's call: the owner left it open; it changes no behaviour, only how much the tests check). `make golden-update R=3` rewrites every output in #3 order, with the content of each file unchanged as a multiset. From then on, the export path is compared byte for byte, including the csv index.
5. **Registry #21 approved (owner):** files with fewer than two columns are rejected at upload. Legacy accepted them and produced no rules.
6. **The app stays on port 8081 (owner)** after `legacy/` is deleted.
7. **The golden corpus through the new path (owner):**
   - every case runs through each stage on its own: upload reading for all 126 inputs, the engine as today, and the export from PostgreSQL for all 1,260 cases;
   - about 10 cases run end to end (tus → PostgreSQL → Spark Connect → export) in `make test-it`.
8. **Mushroom:** the owner put it in Phase 4. The download itself is asked for in Task 16, with its size.

Choices this plan makes within "Left to the builder" (`PLAN.md`); the owner can override them at review:
- **`rules` columns.** `decision_attr int`, `condition_attrs int[]`, `condition_values text[] COLLATE "C"`, `decision text COLLATE "C"`, `support bigint`, `length int`, plus `run_id` and `owner_id`. The ints are positions in `datasets.columns`, which hold names exactly as uploaded. Statistics go into `run_statistics`, one row per decision attribute.
- **Registry #3 order.**
  - Order by decision attribute position, then decision, then `condition_attrs` (element by element, a prefix before its extensions), then `condition_values`.
  - Strings sort in code-point order (`COLLATE "C"`), the order of registry #2.
  - Conditions inside a rule keep the order in which they were chosen.
- **Row numbers in messages.** A row is numbered by the line on which its CSV record starts, with the header on line 1. That equals the spreadsheet row whenever no value contains a line break. For invalid bytes or NUL, the number is the line that holds the byte.
- **Blank lines are skipped**, as FastCSV does by default. Task 3 confirms that legacy skipped them too.
- **`dataset_rows` has no foreign key**, for `COPY` speed. The delete job removes the rows before the dataset.
- **`greedy_spark` may read `rules`.** It needs `SELECT` on `rules` as well as on `dataset_rows`, because Spark's JDBC writer reads the target table's schema before appending. Spark Connect has no authentication and counts as trusted infrastructure on one machine (`PLAN.md`, Security, Scope), so this exposes nothing new. It still cannot read `users`, `datasets`, `runs`, `run_statistics` or large objects.
- **Registry entries without a commit of their own.** Some changes come with the new path, so the commit that builds the path names them, and its tests pin them:
  - #14, #19 and #20 come with reading uploads (Task 3);
  - #16 and #17 come with tus (Task 9);
  - #4 and #18 come with the download API (Task 12).

  The registry changes that alter golden outputs, or a rule of their own, each get their own commit: #13, #11, #15, #21, #5 and #3.

## Global Constraints

- **Files that must not change.**
  - `legacy/src/**` stays unchanged until Task 17 deletes `legacy/`.
  - `golden/inputs/**` stays byte-identical.
  - `golden/outputs/**` changes only in the registry commits (Tasks 3–6, 14), only for the cases `GoldenUpdate` attributes to that item. The files stay UTF-8 with `\n` and no BOM.
- **`spark-rules` rules still hold.** It compiles against `spark-sql-api` only: no RDDs, no UDFs, nothing on the collect-guard allowlist (it stays empty). Public signatures are Java-friendly (`Array[String]`, `Long`, `Int`, no Scala collections).
- **JDBC options.** Every read and write names `driver=org.postgresql.Driver`. Every read sets `fetchsize`, default 10,000.
- **Roles and connections.**
  - `greedy` (Compose superuser, schema owner): migrations only.
  - `greedy_app`: what the app does at runtime; DML, no DDL, no `TEMPORARY`.
  - `greedy_spark`: `SELECT` on `dataset_rows` and `rules`, `INSERT` on `rules`.
  - Every app integration test connects as `greedy_app`; tests read back as the container superuser only to inspect.
- **Nothing large in memory.** No upload, original, dataset or rule set is held in memory. Use streams, `COPY`, the large-object API in chunks, and JDBC cursors with a fetch size.
- **Upload names are display text only (#17).** They are never part of a path, a header without encoding, or SQL text.
- **Registry commits** contain the registry change and nothing else: code, tests, golden files, the `golden/README.md` counts, and `PLAN.md`'s registry wording where it changes. They are typed `feat(<scope>)` or `fix(<scope>)`, with "Registry #N" in the body. Scopes used here: `build`, `db`, `upload`, `runs`, `export`, `golden`, `acceptance`, `legacy`, `plan`.
- **Coverage.** Thresholds stay at line ≥ 95 % and branch ≥ 90 % on the unit tests. Kover includes the packages `domain`, `datasets`, `runs`, `export` and `security`, and excludes classes annotated `@CoveredByIntegrationTests`. That annotation is only for classes that talk only to PostgreSQL or Spark; ITs cover them. scoverage covers `spark-rules` as before.
- **Long runs** go to the background with a log and `caffeinate -di -w <make pid>` (`AGENTS.md`): `make golden`, `make test-it` (now with PostgreSQL), `make acceptance` and the storage measurement. Measured durations go into `docs/plans/phase-4-notes.md`.
- **New dependencies** come from the catalog. `make lock` records them, and the lockfiles are committed with the change.
- **Comments** describe the code as it is: no phase or task numbers (`AGENTS.md`). `registry #N` references are allowed.

## Review Focus

1. **String order under PostgreSQL's default collation.** `postgres:18.6` sorts with `en_US.utf8`, where `a` < `B`. Registry #3, like #2, uses code-point order. Expected: decisions `9`, `10`, `Z`, `a`, `ą`, U+FFFF and 😀 are exported in the order `10`, `9`, `Z`, `a`, `ą`, U+FFFF, 😀. Pinned in Task 2 (column collation) and Task 14.
2. **Hostile upload names.** Examples: `../../etc/passwd`, `C:\temp\x.csv`, `a"b.csv`, a name with CR LF, `żółw.csv`, 300 characters, no `filename` metadata at all.
   - Expected on upload: the name is stored verbatim as display text and never becomes part of a path.
   - Expected on download: `/`, `\`, `"` and control characters become `_` in the download name, and the `Content-Disposition` header is RFC 6266-encoded and parses back to that name.
   - Pinned in Tasks 9 and 12.
3. **Values with a meaning in COPY, arrays or SQL.** Examples: `NULL`, `\N`, `{a,b}`, `"`, `\`, `,`, `'`, a quoted line break, a lone CR, leading and trailing spaces, an empty cell. Expected: Spark reads exactly the uploaded strings, and the legacy formats print them as legacy did (an empty value as `null`). Pinned in Tasks 3, 8 and 11.
4. **A run that fails after Spark started writing its rules.** Expected: the run is FAILED, none of its rules are left, and its download is not found. Pinned in Task 11.
5. **The app stopping in STORING, PREPARING or DELETING.** Expected at the next start: the work resumes, each dataset has exactly one large object, the row count equals the file's rows, and nothing of a deleted dataset is left. Pinned in Tasks 9 and 10.

---

### Task 1: Gradle build cache and configuration cache

**Files:**
- Modify:
  - `gradle.properties`;
  - `build-logic/src/main/kotlin/org/kduda/greedy/build/Conventions.kt` (`applyGreedyTestDefaults`, `applyGreedyIntegrationTestDefaults`);
  - `build-logic/src/main/kotlin/greedy.scala.gradle.kts` (the scoverage measurements become an output of `test`);
  - `spark-rules/build.gradle.kts` (`acceptance`); `app/build.gradle.kts` if Kover needs the same.
- Create: `docs/plans/phase-4-notes.md` (section "Gradle caches").
- Test: `build-logic/src/test/kotlin/org/kduda/greedy/build/TestDefaultsTest.kt`.

**Interfaces:**
- `org.gradle.caching=true`.
- Never cached, with the reason given to `outputs.cacheIf`:
  - every `integrationTest` (`"uses Docker images and containers, which are not declared inputs"`);
  - every `acceptance` (`"measures a shared server"`);
  - every Test task in `-PtestOne` mode (next to its `upToDateWhen { false }`).
- A `test` restored from the cache restores the scoverage measurements and Kover's binary report too, so `make coverage` reports the same figures after a cache hit.

- [ ] **Step 1: Write the test.** `TestDefaultsTest` checks that a `Test` task configured by `applyGreedyIntegrationTestDefaults`, and one configured by `applyGreedyTestDefaults` with `testOne` set, is not cacheable. Check this the way Gradle's own API allows, e.g. `outputs.cacheIf` specs evaluated through `TaskOutputsInternal`; if no public or internal hook works under `ProjectBuilder`, drop this step and rely on Step 4's command evidence.
- [ ] **Step 2: Measure before.** `make clean build` and `make build` (warm) times; `make test-it` and `make golden` times. Record them.
- [ ] **Step 3: Implement** the build cache settings above.
- [ ] **Step 4: Verify.**
  - `make clean build` twice. In the second run, `--console=plain` lists every compile and `test` task as `FROM-CACHE`.
  - `make coverage` prints the same scoverage and Kover figures as after the first run.
  - `make test-it` twice: `integrationTest` runs both times.
  - `make test-one T='*ModeAndHeuristicSpec'` twice: it runs both times.
  - Record the times.
- [ ] **Step 5: Commit** `build: enable the Gradle build cache`.
- [ ] **Step 6: Try the configuration cache.** Run `./gradlew build`, `integrationTest` and `:spark-rules:golden` with `--configuration-cache --configuration-cache-problems=warn`. List every problem with its source.
  - Fix the problems in this build's own scripts and in `build-logic`.
  - Enable it (`org.gradle.configuration-cache=true`) only if no problem of this build's own remains and at most a handful come from third-party plugins without changing the results. `make build`, `make test-it` and `make golden` must stay green with it, and `make lock` must still work: `resolveAndLockAll` is marked incompatible.
  - Otherwise leave it off.
  - Record the problems, the decision and the times before and after in the notes.
- [ ] **Step 7: Commit** `build: enable the configuration cache` if enabled; otherwise the notes go with Task 18.

### Task 2: Schema, roles and database access

**Files:**
- Create:
  - `app/src/main/resources/db/migration/V1__schema.sql`, `app/src/main/resources/db/migration/afterMigrate.sql`;
  - under `app/src/main/kotlin/org/kduda/greedy/app/`: `GreedyProperties.kt`, `CoveredByIntegrationTests.kt`, `domain/Ids.kt`, `DatabasePasswords.kt` (a `FlywayConfigurationCustomizer` that checks the placeholders);
  - `test-support/src/main/kotlin/org/kduda/greedy/testing/containers/TestStack.kt`;
  - `app/src/test/kotlin/org/kduda/greedy/app/TestUsers.kt`.
- Test: `app/src/test/kotlin/org/kduda/greedy/app/SchemaIT.kt`.
- Modify:
  - tests: `ApplicationIT.kt` (`TestStack` instead of `@ServiceConnection`), `ActuatorExposureTest.kt` (`spring.flyway.enabled=false`);
  - build: `app/build.gradle.kts` (Flyway, pgjdbc `implementation`, the Kover filter), `test-support/build.gradle.kts` (`api(libs.testcontainers.postgresql)`), `gradle/libs.versions.toml`, the lockfiles;
  - config: `app/src/main/resources/application.yml`, `compose.yaml` (the app's environment);
  - stack: `.env.example`, `docker/stack/make-env.sh`, `Makefile`.

**Interfaces:**
- `domain/Ids.kt`: `@JvmInline value class OwnerId(val value: Long)`, `DatasetId(val value: Long)`, `RunId(val value: Long)`.
- **Tables** (`V1`); every `id` is `bigint generated always as identity primary key`; statuses are `text` with a `check`:
  - `users`: as `PLAN.md`.
  - `datasets(id, owner_id → users, name text, source_format text default 'csv', columns text[], row_count bigint, size_bytes bigint, status, error_code text, error_args text[] not null default '{}', upload_id text unique, original_oid oid, uploaded_at timestamptz)`. Status is one of `UPLOADING|STORING|PREPARING|READY|FAILED|DELETING`. Index `(owner_id, uploaded_at)`.
  - `dataset_rows(dataset_id bigint, row_no bigint, vals text[] not null, primary key (dataset_id, row_no))`, with no foreign key.
  - `runs(id, owner_id → users, dataset_id → datasets, heuristic, mode, status, progress int default 0, error_code text, created_at, started_at, finished_at)`. Heuristic is checked against the codes of `Heuristic`, mode against `dt|is`.
  - `run_statistics(run_id → runs, owner_id, decision_attr int, rules, coverage_min, coverage_max, coverage_sum, length_min, length_max, length_sum (all bigint), primary key (run_id, decision_attr))`.
  - `rules(run_id → runs, owner_id, decision_attr int, condition_attrs int[], condition_values text[] COLLATE "C", decision text COLLATE "C", support bigint, length int)`, all `not null`. Index `(owner_id, run_id)`; Task 14 replaces it with the order index.
- **Roles and grants** (`V1`, roles created only if missing):
  - `greedy_app`: DML on `users`, `datasets`, `runs` and `run_statistics`; `SELECT, DELETE` on `rules`; `INSERT, DELETE` and column `SELECT (dataset_id, row_no)` on `dataset_rows`; `MAINTAIN` on `dataset_rows` (for `ANALYZE`); whatever identity inserts need on the sequences.
  - `greedy_spark`: `SELECT` on `dataset_rows` and `rules`, `INSERT` on `rules`.
  - Revoke `CREATE` and `TEMPORARY` on `current_database()` from `PUBLIC`, and grant `CONNECT` to both roles (a `DO` block with `format`).
- **`afterMigrate.sql`:** `ALTER ROLE greedy_app LOGIN PASSWORD '${appPassword}'`, and the same for `greedy_spark` with `${sparkPassword}`. `DatabasePasswords` rejects a placeholder that is not `[A-Za-z0-9]{16,}` before Flyway runs.
- **`GreedyProperties`** (`@ConfigurationProperties("greedy")`):
  - `spark`: `connectUrl`, `jdbcUrl`, `jdbcUser = "greedy_spark"`, `jdbcPassword`, `fetchSize = 10_000`, `bytesPerReadPartition = 128 MiB`, `maxReadPartitions = 32`, `writePartitions = 4`, `writeBatchSize = 10_000`;
  - `uploads`: `directory`, `uri = "/uploads"`, `maxSize = 4 GB`, `expiration = 24 h`, `headerLimit = 1 MiB`;
  - `storage`: `workers = 2`, `deleteBatchRows = 100_000`.
- **Configuration from the environment** (`application.yml`, `.env`, `compose.yaml`):
  - `GREEDY_DB_PASSWORD` (owner; Flyway);
  - `GREEDY_APP_DB_PASSWORD`, `GREEDY_SPARK_DB_PASSWORD`;
  - `GREEDY_SPARK_CONNECT_URL` (default `sc://localhost:15002`);
  - `GREEDY_SPARK_JDBC_URL` (default `jdbc:postgresql://postgres:5432/greedy`, the address executors use);
  - `GREEDY_UPLOAD_DIR` (default `${java.io.tmpdir}/greedy/uploads`; the container gets a volume in Task 9).
- **`make-env.sh --complete <file>`** appends every key of `.env.example` that the file lacks, with a fresh `openssl rand -hex 16` value where the key is a password. It never changes an existing line. The Makefile's `.env` users run it after creating the file.
- **`TestStack`** (test-support):
  - `network`;
  - `postgres`: `PostgreSQLContainer("postgres:18.6")` on `network` with alias `postgres`, started once per JVM;
  - `APP_PASSWORD` and `SPARK_PASSWORD`;
  - `fun appProperties(): Map<String, String>`: datasource as `greedy_app`, Flyway as the container's superuser, the placeholders, and `greedy.spark.jdbc-url = jdbc:postgresql://postgres:5432/<db>`;
  - `fun superuser(): java.sql.Connection` for inspection.
- **`TestUsers.create(jdbc: JdbcTemplate, name: String): OwnerId`** inserts a `USER` with a placeholder hash.

- [ ] **Step 1: Write `SchemaIT`**, a Spring context on `TestStack`:
  - Flyway applied V1.
  - As `greedy_app`:
    - `create table x(i int)` and `create temp table y(i int)` fail with `permission denied`;
    - insert, select, update and delete work on `users`, `datasets` and `runs`;
    - a `COPY` into `dataset_rows` works and `analyze dataset_rows` works;
    - `select vals from dataset_rows` fails.
  - As `greedy_spark`:
    - `select vals from dataset_rows` and `insert into rules …` work;
    - `select` on `users`, `datasets` and `runs` fails;
    - `update rules` and `delete from rules` fail;
    - `lo_get` of a large object created by `greedy_app` fails.
  - `select decision from rules where run_id = r order by decision` returns `B` before `a` (collation `C`).
  - A placeholder password `abc'd` stops startup with a message naming the property.
  - `ApplicationIT`: health is UP with the datasource as `greedy_app`.
- [ ] **Step 2: Run `make test-one T='*SchemaIT'`.** Expected: FAIL, because there is no schema.
- [ ] **Step 3: Implement** the files above; run `make lock`.
- [ ] **Step 4: Run** `make build` (Kover with the new filter) and `make test-it` (background): PASS.
  - With the owner's existing `.env`, `make db-up` appends the two new keys and leaves `GREEDY_DB_PASSWORD` as it was.
  - `make run` in the background answers `/actuator/health` with UP; then stop it by its PID.
- [ ] **Step 5: Commit** `feat(db): add the PostgreSQL schema and database roles`.

### Task 3: Reading uploads — Registry #14, #19, #20

**Files:**
- Create, under `app/src/main/kotlin/org/kduda/greedy/app/datasets/`: `Utf8Lines.kt`, `UploadReader.kt`, `UploadProblem.kt`, `HeaderChecks.kt`, `CopyLines.kt`.
- Test, under `app/src/test/kotlin/org/kduda/greedy/app/datasets/`: `UploadReaderTest.kt`, `Utf8LinesTest.kt`, `CopyLinesTest.kt`.
- Golden tooling:
  - `test-support/.../golden/GoldenCorpus.kt` (`GoldenCase.rejected`, `reject`), `GoldenManifestTest.kt`, `GoldenCorpusTest.kt`;
  - `app/src/test/kotlin/org/kduda/greedy/app/export/GoldenFormatsTest.kt` (skips rejected cases);
  - `spark-rules/.../golden/{GoldenUpdate,GoldenSelection,GoldenRulesSpec,OracleGoldenSpec}.scala`;
  - `golden/outputs/edge/quoted-values/*`, `golden/outputs/manifest.json`, `golden/README.md`.

**Interfaces:**
- **`UploadProblem`**: `sealed interface UploadProblem { val code: String; val args: List<String>; fun message(): String }`. Messages are plain English for logs and tests (Phase 6 owns the UI copy).
  - `NotUtf8(line)`, code `not-utf8`, "Row 3 contains bytes that are not UTF-8 text."
  - `NulCharacter(line)`, code `nul-character`.
  - `RaggedRow(line, values, columns)`, code `ragged-row`, "Row 4 has 2 values, but the header has 3 columns."
  - `HeaderTooLong(limitBytes)`, code `header-too-long`.
  - `class UploadRejected(val problem: UploadProblem) : RuntimeException(problem.message())`.
  - Tasks 4–7 add `DuplicateColumns(names)`, `EmptyFile`, `HeaderOnly` and `TooFewColumns(count)`.
- **`Utf8Lines(input: InputStream) : FilterInputStream`** passes the bytes through unchanged.
  - It throws `UploadRejected(NotUtf8(line))` on malformed UTF-8: an invalid lead or continuation byte, overlong forms, surrogates, code points above U+10FFFF, or a sequence cut off at the end.
  - It throws `UploadRejected(NulCharacter(line))` on a 0x00 byte.
  - Lines are counted the way FastCSV counts them: `\n`, `\r\n` or a lone `\r` ends a line.
- **`UploadReader.open(input: InputStream, headerLimit: Int): UploadTable`**, where `UploadTable : AutoCloseable { val columns: List<String>; fun rows(): Sequence<UploadRow> }` and `data class UploadRow(val number: Long, val line: Long, val values: List<String>)`.
  - `number` runs 1..n over data rows; `line` is the record's starting line, with the header on line 1.
  - The reader is FastCSV over `Utf8Lines`, decoded as UTF-8, with every field count let through and empty lines skipped. `UploadReader` checks the count itself (#20).
  - `HeaderChecks.validate(columns: List<String>)` holds the header rules; it is empty in this task.
  - Behaviour as legacy until the later tasks: a BOM stays in the first name, and duplicate names, header-only and one-column files are accepted. A 0-byte input opens with no columns and no rows.
- **`HeaderChecks.firstRecord(prefix: ByteArray, complete: Boolean, limit: Int): List<String>?`** (used by Task 9 on the first bytes of an upload). It returns the header when FastCSV yields a second record, or when `complete` is true. It returns null when more bytes are needed. It throws `HeaderTooLong` when `prefix.size >= limit` without a complete header.
- **`CopyLines.line(datasetId: Long, rowNo: Long, values: List<String>): String`**, the Phase 1 format (`PLAN.md`, Uploaded data): `<id>,<row_no>,"<literal>"\n`.
  - The literal is `{` + the values, each wrapped in `"` with `\` and `"` backslash-escaped, joined by `,` + `}`.
  - The whole literal is then CSV-quoted, with `"` doubled.
- **Golden tooling.**
  - `GoldenCase.rejected: String?` comes from manifest key `rejected`, the `UploadProblem` code.
  - `GoldenCorpus.reject(case, code: String, registry: Int)` writes `outputs` `{}`, `error` null, `formatErrors` `{}`, `rejected` the code, and adds the registry number. It deletes the case's output files and leaves every other byte of the manifest as it was.
  - `GoldenUpdate` gets reading changes, `ReadingChanges: Map[Int, Set[String]]`:
    - #14 → `edge/quoted-values`;
    - #13 → `edge/bom-crlf`;
    - #11 → `edge/dotted-names`, `edge/duplicate-names`;
    - #15 → `edge/empty-file`, `edge/header-only`;
    - #21 → none.

    For these, a case of a listed input is rewritten from `Oracle.induce(InputTables.read(…), …, Semantics.Target)`, or rejected with the code in `Rejections` (`edge/duplicate-names` → `duplicate-column-names`, `edge/header-only` → `header-only`, `edge/empty-file` → `empty-file`). A change to any other case aborts before anything is written.
    Reading changes go over every case of their listed inputs, comparable or not: `edge/empty-file` and `edge/dotted-names` are not comparable before their change.
  - `GoldenSelection.comparable` leaves out `rejected` cases, and keeps leaving out the `AnalysisException` cases until their `registry` list holds 11.
  - `GoldenFormatsTest` (app) skips `rejected` cases. `GoldenCorpusTest` accepts a case with outputs, an error or a rejection.
  - `OracleGoldenSpec` compares a case whose `registry` list holds 11, 13 or 14 under `Semantics.Target`. Otherwise it uses `afterRegistry` of its highest entry among 2, 10 and 12, and otherwise the legacy rankings. Entries 3, 5 and 21 are ignored, since they change no rule set.

- [ ] **Step 1: Write the tests.**
  - **`UploadReaderTest`:**
    - `"x,1"` and `"say ""hi"""` read as `x,1` and `say "hi"` (#14).
    - A quoted line break is kept; leading and trailing spaces are kept; `a,,b` gives an empty middle value.
    - CRLF works, a final line without a newline works, and blank lines are skipped.
    - A ragged row on line 4, after a value spanning lines 2–3, gives `RaggedRow(4, 2, 3)` with the message above; an extra value gives `RaggedRow(…, 4, 3)` (#20).
    - A BOM stays in the first name; duplicate names, a header-only file and a one-column file are accepted.
    - A 0-byte input has no columns.
    - A 2,000-column header works.
    - A header longer than the limit gives `HeaderTooLong`.
    - Rows are produced lazily: reading the first row of a generated 10 GB stream returns at once.
  - **`Utf8LinesTest`:** `C3 28`, `C0 AF`, `ED A0 80`, `F4 90 80 80` and a cut-off `E2 82` on line 3 each give `NotUtf8(3)`; a NUL on line 2 gives `NulCharacter(2)` (#19). A lone CR and CRLF count as one line break each. Valid input passes byte for byte.
  - **`CopyLinesTest`:** `[ "", "NULL", "\\N", "a,b", "{x}", "say \"hi\"", "back\\slash", "line\nbreak", "ł'" ]` gives the exact expected line, written out in the test (Review Focus 3).
  - **`GoldenManifestTest`:** `reject` on a corpus copy writes the node and deletes the files, and no other manifest byte changes.
  - A scratch legacy test confirms that legacy skipped blank lines inside a file: `make legacy-test-one T=ScratchCheckTest`, then delete the file. If legacy did not, ask before going on.
- [ ] **Step 2: Run `make test-one T='*UploadReaderTest'`.** Expected: compile failure.
- [ ] **Step 3: Implement the golden tooling.** `make golden-update R=14 DRY=1` lists exactly the 10 cases of `edge/quoted-values`.
- [ ] **Step 4: Commit** `test(golden): rewrite or reject golden cases for changes in reading uploads`.
- [ ] **Step 5: Implement the reader;** run `make golden-update R=14`. Remove `edge/quoted-values` from `GoldenCorpus.KNOWN_DIFFERENCES`.
- [ ] **Step 6: Run.** `make build`: PASS. `make golden` (background): 0 failures, and `edge/quoted-values` is compared now.
- [ ] **Step 7: Commit** `feat(upload): read uploads as RFC 4180 CSV in strict UTF-8`. Body: "Registry #14, #19, #20", and that `make golden-update R=14` regenerated the `edge/quoted-values` goldens.

### Task 4: Registry #13 — a byte order mark is dropped

**Files:** `UploadReader.kt`, `HeaderChecks.kt`, `UploadReaderTest.kt`, `HeaderChecksTest.kt`, `GoldenCorpus.kt` (`KNOWN_DIFFERENCES`), `golden/outputs/edge/bom-crlf/*`, `manifest.json`, `golden/README.md`.

- [ ] **Step 1: Test.** `EF BB BF a,d\r\n1,y\r\n2,n\r\n` reads with columns `a`, `d` and two rows. A U+FEFF anywhere else is kept. The same holds for a quoted first name (`EF BB BF "a",d`), and for `HeaderChecks.firstRecord`: both parse the header, and a mark left in front of a quote makes the CSV malformed.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement** (drop one leading U+FEFF), then `make golden-update R=13`. Expected: the 10 `edge/bom-crlf` cases.
- [ ] **Step 4: Run** `make build` and `make golden`: 0 failures.
- [ ] **Step 5: Commit** `feat(upload): drop a byte order mark at the start of an upload`. Body: "Registry #13".

### Task 5: Registry #11 — dotted names work, duplicate names are rejected

**Files:** `HeaderChecks.kt`, `UploadProblem.kt` (`DuplicateColumns`), `UploadReaderTest.kt`, `GoldenCorpus.kt` and `GoldenSelection.scala` (both `KnownDifferences` go, with the cancelling in `GoldenRulesSpec`), `golden/outputs/edge/{dotted-names,duplicate-names}/*`, `manifest.json`, `golden/README.md`.

**Interfaces:** `DuplicateColumns(names: List<String>)`, code `duplicate-column-names`: "Column names must be unique; `a` appears more than once." Names compare as exact strings.

- [ ] **Step 1: Test.** `a,a,d` and `x,y,x,d` are rejected with the repeated names; `a,A,d` and `a.b,c,d` are accepted.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement,** then `make golden-update R=11`:
  - `edge/dotted-names` moves from `AnalysisException` to outputs. The engine renames columns by position, so dots have worked since the engine was built; this commit records it.
  - `edge/duplicate-names` is rejected.
  - Both `KnownDifferences` are now empty; remove them.
- [ ] **Step 4: Run** `make build` and `make golden`: 0 failures; `edge/dotted-names` is compared now.
- [ ] **Step 5: Commit** `feat(upload): reject duplicate column names`. Body: "Registry #11".

### Task 6: Registry #15 — empty and header-only files are rejected

**Files:** `UploadReader.kt`, `UploadProblem.kt` (`EmptyFile` code `empty-file`, `HeaderOnly` code `header-only`), `HeaderChecks.firstRecord` (header-only when `complete` and a single record), `UploadReaderTest.kt`, `golden/outputs/edge/{empty-file,header-only}/*`, `manifest.json`, `golden/README.md`.

- [ ] **Step 1: Test.** These inputs are rejected:
  - 0 bytes, and a file of only blank lines: `EmptyFile`.
  - `a,b,d`, `a,b,d\n` and `a,b,d\n\n`: `HeaderOnly`.

  `HeaderChecks.firstRecord("a,b,d\n", complete = true)` throws `HeaderOnly`.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement,** then `make golden-update R=15`. Expected: 20 cases, all rejected.
- [ ] **Step 4: Run** `make build` and `make golden`: 0 failures.
- [ ] **Step 5: Commit** `feat(upload): reject empty and header-only files`. Body: "Registry #15".

### Task 7: Registry #21 — fewer than two columns are rejected

**Files:** `HeaderChecks.kt`, `UploadProblem.kt` (`TooFewColumns(count)`, code `too-few-columns`), `UploadReaderTest.kt`, `golden/README.md` (registry table).

- [ ] **Step 1: Test.** `d\ny\nn\n` is rejected with `TooFewColumns(1)`; `a,d` is accepted.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.** `make golden-update R=21 DRY=1` reports 0 cases: no golden input has one column.
- [ ] **Step 4: Run** `make build`: PASS.
- [ ] **Step 5: Commit** `feat(upload): reject files with fewer than two columns`. Body: "Registry #21, approved by the owner on 2026-12-12".

### Task 8: Originals and rows in PostgreSQL

**Files:**
- Create, under `app/src/main/kotlin/org/kduda/greedy/app/datasets/`:
  - `Dataset.kt`: `Dataset` and `DatasetStatus`;
  - `DatasetRepository.kt`, `LargeObjects.kt`, `RowCopy.kt`: these three are `@CoveredByIntegrationTests`;
  - `DatasetStore.kt`, `Ingestion.kt`.
- Test: `IngestionTest.kt` (MockK), `IngestionIT.kt`, `app/src/test/kotlin/org/kduda/greedy/app/golden/GoldenUploadsIT.kt`.

**Interfaces:**
- **`DatasetStore`:**
  - `fun create(owner: OwnerId, name: String, sizeBytes: Long, uploadId: String?): DatasetId` creates the dataset in status `UPLOADING` when `uploadId` is given (tus), and in `STORING` when it is null (`store` below).
  - `fun storeOriginal(id: DatasetId, input: InputStream)` streams `input` into a new large object in 1 MiB chunks. In the same transaction it sets `original_oid` and `size_bytes`, and changes status `STORING → PREPARING` with a conditional update. If that update finds no `STORING` row, the transaction rolls back, and with it the large object.
  - `fun find(owner: OwnerId, id: DatasetId): Dataset?` returns null for another owner's dataset.
  - `fun openOriginal(owner: OwnerId, id: DatasetId): InputStream?` streams the large object inside a read-only transaction that closes with the stream.
- **`Ingestion.prepare(id: DatasetId)`** (background) runs in one transaction:
  1. reads the large object through `UploadReader`;
  2. streams the `CopyLines` of every row into `COPY dataset_rows (dataset_id, row_no, vals) FROM STDIN (FORMAT csv)` (`RowCopy`, pgjdbc `CopyManager`);
  3. sets `columns`, `row_count` and status `PREPARING → READY` with a conditional update.

  Then `ANALYZE dataset_rows`, outside that transaction. On `UploadRejected`, the copy is cancelled, the transaction rolls back, and the dataset becomes `FAILED` with `error_code` and `error_args`. On any other exception the dataset is `FAILED` with `internal`, and the details go only to the log.
- **For tests and acceptance:** `DatasetStore.store(owner, name, input): DatasetId` = `create` + `storeOriginal` + `Ingestion.prepare`, in the calling thread.

- [ ] **Step 1: Write the tests.**
  - **`IngestionTest`:** a rejected upload ends `FAILED` with its problem and never `READY`; an internal error stores `internal`.
  - **`IngestionIT`**, as `greedy_app`:
    - The Review Focus 3 values, a quoted line break, U+FFFF, 😀 and 2,000 columns come back unchanged as `vals`, read as the superuser.
    - `row_no` runs 1..n with no gap.
    - A ragged row at row 30,001 of a generated 50,000-row stream leaves the dataset `FAILED (ragged-row, 30001, …)` with no rows.
    - A 6 MiB file is read completely (#16).
    - **Several datasets:** with three datasets loaded, `EXPLAIN` of `select row_no, vals from (select row_no, vals from dataset_rows where dataset_id = <2nd>) as t where row_no >= 1 and row_no < 1001` uses `dataset_rows_pkey`.
    - The original comes back byte for byte through `openOriginal`.
    - Another owner gets null from `find` and `openOriginal`.
  - **`GoldenUploadsIT`:** every golden input goes through `DatasetStore.store`. Its columns and rows, read back in `row_no` order, equal `InputTables.read` of the file. A case with `rejected` in the manifest must be rejected with that code.
- [ ] **Step 2: Run `make test-one T='*IngestionIT'`.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `make build` and `make test-it`: PASS. Record `GoldenUploadsIT`'s time.
- [ ] **Step 5: Commit** `feat(upload): store originals and rows in PostgreSQL`.

### Task 9: tus uploads, background hand-over, recovery

**Files:**
- Create, under `app/src/main/kotlin/org/kduda/greedy/app/datasets/`: `UploadService.kt`, `TusConfiguration.kt`, `StorageJobs.kt` (executor, recovery, expiry).
- Test, under `app/src/test/kotlin/org/kduda/greedy/app/datasets/`:
  - helpers: `TestUploadController.kt` (a `@TestConfiguration` with the controller, imported only where used), `TusTestClient.kt` (HttpClient, plus a raw socket for broken chunks), `HandOverGate.kt` (a test bean that can hold hand-overs and counts them);
  - tests: `UploadServiceTest.kt`, `UploadProtocolIT.kt`, `StorageRecoveryIT.kt`.
- Modify: `compose.yaml` (volume `uploads` for the app at `GREEDY_UPLOAD_DIR`), `gradle/libs.versions.toml` (tus-java-server), the lockfiles.

**Interfaces:**
- **`UploadService.process(request: HttpServletRequest, response: HttpServletResponse, owner: OwnerId)`** passes the request to `TusFileUploadService.process(…, ownerKey = owner.value.toString())`. The tus service is configured with the upload URI `greedy.uploads.uri`, its directory, maximum size and expiration. Then:
  - **Creation (201):** `DatasetStore.create(owner, filename metadata or "upload", Upload-Length, upload id)`. The name is display text (#17).
  - **After a PATCH** (also a POST with `X-HTTP-Method-Override: PATCH`):
    - While the header is unchecked, `HeaderChecks.firstRecord` runs on the uploaded prefix, and `HeaderChecks.validate` on the result. On `UploadRejected`, the dataset becomes `FAILED` with the problem and the tus upload is deleted, so the next request gets 404.
    - An `Upload-Length` of 0 is complete at creation, and no PATCH follows: the dataset is `FAILED (empty-file)` at once and the tus upload is deleted.
    - When the upload is complete, `UPLOADING → STORING` is a conditional update on owner and upload id. Only the request that changes the row submits `StorageJobs.handOver(id)`.
- **`StorageJobs`:**
  - `handOver` runs `storeOriginal` from tus's bytes, deletes the tus upload, then runs `Ingestion.prepare`.
  - `recover()` runs on `ApplicationReadyEvent`:
    - `STORING` with the tus upload complete: hand over again. Without the tus upload: `FAILED (upload-lost)`.
    - `PREPARING`: prepare again.
    - `UPLOADING` with the tus upload complete: the app stopped between tus writing the last byte and the status change. The client sees the full offset and sends nothing more, so `recover()` changes the status and hands over.
    - `DELETING`: Task 10.
  - `expire()` is `@Scheduled` hourly. It runs tus `cleanup()` and deletes `UPLOADING` datasets older than `expiration`.
  - The executor is a `ThreadPoolTaskExecutor` with `greedy.storage.workers` threads.

- [ ] **Step 1: Write the tests.**
  - **`UploadServiceTest`** (MockK): only the request that completes the upload changes the status and submits the hand-over; a rejected header deletes the upload.
  - **`UploadProtocolIT`** (`RANDOM_PORT`, `TestStack`, `TestUploadController`, `HandOverGate`):
    1. A 5 MiB file in 1 MiB chunks: the dataset becomes `READY`, the original is byte-identical, and the row count is right (#16).
    2. The connection drops inside the last chunk: headers for 1 MiB, 512 KiB sent, hang up. `HEAD` gives the offset; resume. Expected: one hand-over (`HandOverGate.count == 1`), one large object of `greedy_app` (`pg_largeobject_metadata`), dataset `READY`.
    3. While the gate holds the hand-over (`STORING`), the final chunk is sent again. Expected: answered 409 or 404, one hand-over, one large object.
    4. Owner B's `HEAD`, `PATCH` and `DELETE` on owner A's upload are answered 404; `DatasetStore.find(B, A's id)` is null.
    5. An `Upload-Length` over `maxSize` is answered 413.
    6. A first chunk `a,a,d\n1,` leaves the dataset `FAILED (duplicate-column-names)`, and the next `PATCH` is answered 404.
    7. An upload of length 0 ends `FAILED (empty-file)` without a PATCH.
    8. The Review Focus 2 names are stored verbatim. The upload directory then holds only tus's own entries (no path built from a name) (#17).
  - **`StorageRecoveryIT`** (Review Focus 5). The test sets the states in the database and on disk, then calls `recover()`:
    - `STORING` with a complete tus upload ends `READY` with one large object.
    - `STORING` with the tus upload gone ends `FAILED (upload-lost)`.
    - `UPLOADING` with a complete tus upload ends `READY`; with an incomplete one it stays `UPLOADING`.
    - `PREPARING` after a crash before the commit (no rows) ends `READY` with the right row count.
    - An expired `UPLOADING` dataset is gone after `expire()`.
- [ ] **Step 2: Run `make test-one T='*UploadProtocolIT'`.** Expected: compile failure.
- [ ] **Step 3: Implement;** add tus-java-server to the catalog and run `make lock`.
- [ ] **Step 4: Run** `make build` and `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(upload): take uploads over tus and store them in the background`. Body: "Registry #16, #17" (the new path reads every file completely and never uses the upload name as a path; the tests above pin both).

### Task 10: Deleting datasets

**Files:**
- Create:
  - `app/src/main/kotlin/org/kduda/greedy/app/datasets/DatasetDeletion.kt` and `DeletionRepository.kt` (`@CoveredByIntegrationTests`);
  - the measurement, a Gradle task `measureStorage` in `app/build.gradle.kts` running package `org.kduda.greedy.app.measure` against the local stack, never cached and outside every other test task: `app/src/test/kotlin/org/kduda/greedy/app/measure/LargeDatasetMeasurement.kt`;
  - `docs/operations.md`.
- Test: `DatasetDeletionTest.kt` (MockK), `DatasetDeletionIT.kt`.
- Modify: `StorageJobs.kt` (`DELETING` in `recover()`), `README.md` (Directories: `docs/operations.md`).

**Interfaces:**
- **`DatasetDeletion.request(owner: OwnerId, id: DatasetId): Boolean`** sets the status to `DELETING` with a conditional update from any status. It returns false for another owner's dataset or an unknown one. If the dataset was `UPLOADING`, the tus upload is deleted, then the job is submitted.
- **The job:**
  1. per run of the dataset: its rules, its `run_statistics`, the run;
  2. `dataset_rows` in `row_no` ranges of `deleteBatchRows`, each in its own transaction;
  3. `lo_unlink(original_oid)`;
  4. the dataset row.

  Each step can be repeated, so `recover()` resumes a `DELETING` dataset.
- `Ingestion` and `storeOriginal` see a `DELETING` row through their conditional updates and stop.
- **Runs of a dataset being deleted.** The job first sets its `QUEUED` runs to `CANCELLED`. While one is `RUNNING`, the job ends without deleting anything: Spark could still commit rules, and the foreign key from `rules` to `runs` would then fail the delete. `RunExecutor` submits the job again when that run ends (Task 11). Phase 5 interrupts the run instead of waiting for it.

- [ ] **Step 1: Write the tests.**
  - **`DatasetDeletionIT`:**
    - A dataset with 250,000 rows, two runs with rules and statistics: everything is gone, and owner B's identical dataset is untouched.
    - A delete interrupted after 2 batches (test hook) and resumed by `recover()` completes.
    - Owner B's request returns false.
    - Deleting during `UPLOADING` removes the tus upload.
    - With a `QUEUED` and a `RUNNING` run, the first is `CANCELLED` and nothing is deleted; once the second is `FAILED` and the job is submitted again, everything is gone.
  - **`DatasetDeletionTest`:** the order of the steps, and the batching.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `make build` and `make test-it`: PASS.
- [ ] **Step 5: Measure** (background, caffeinate; `make db-up`, Testcontainers idle). `./gradlew :app:measureStorage` runs a 4 GiB CSV stream generated on the fly (20 columns, values like Phase 1's synthetic file) through `DatasetStore.store` as `greedy_app`, then a second upload of 512 MiB, then deletes both. Record:
  - time to store and to prepare;
  - the size of the table with its index and of the large object (`pg_total_relation_size`, `pg_largeobject`);
  - time and WAL bytes (`pg_wal_lsn_diff`) of the delete;
  - whether the second upload reused the space.

  Clean up its datasets afterwards.
- [ ] **Step 6: Write `docs/operations.md`.** Disk use per dataset, from the measurement. Space reuse after deletes. Optional reclaim (`REINDEX INDEX CONCURRENTLY dataset_rows_pkey`, `pg_repack`; both as the owner, not on a schedule). `max_wal_size`.
- [ ] **Step 7: Commit** `feat(upload): delete datasets in the background`.

### Task 11: Spark reads and writes PostgreSQL; `RunExecutor`

**Files:**
- `spark-rules`:
  - create, under `spark-rules/src/main/scala/org/kduda/greedy/rules/`: `JdbcSource.scala`, `JdbcDatasets.scala`, `JdbcRules.scala`;
  - test: `JdbcDatasetsSpec.scala`, `JdbcRulesSpec.scala` (classic and Connect; no database).
- `app`:
  - create, under `app/src/main/kotlin/org/kduda/greedy/app/runs/`: `Run.kt` (`Run`, `RunStatus`), `RunRepository.kt` (`@CoveredByIntegrationTests`), `SparkSessions.kt` (`@CoveredByIntegrationTests`), `RunExecutor.kt`;
  - create `app/src/main/kotlin/org/kduda/greedy/app/domain/Errors.kt`: `class NotFound : RuntimeException` and `class NotReady : RuntimeException`, which `ExportService` and Phase 5's controllers use too;
  - test: `RunExecutorTest.kt` (MockK), `RunExecutorIT.kt`, `JdbcCancelIT.kt`, `JdbcWriteIT.kt`.
- Modify: `test-support/.../containers/SparkConnectContainer.kt` (joins `TestStack.network`), `compose.yaml` (the app's `GREEDY_SPARK_CONNECT_URL=sc://spark-connect:15002`).

**Interfaces:**
- **`spark-rules`:**
  - `final class JdbcSource(val url: String, val user: String, val password: String, val fetchSize: Int)`.
  - `JdbcDatasets.read(spark: SparkSession, source: JdbcSource, datasetId: Long, columns: Array[String], rowCount: Long, partitions: Int): DataFrame` reads with:
    - `dbtable` = `(select row_no, vals from dataset_rows where dataset_id = <id>) as t`;
    - `partitionColumn` = `row_no`, `lowerBound` = 1, `upperBound` = `rowCount + 1`, `numPartitions` = `partitions`;
    - `fetchsize` and `driver`.

    It returns `named(...)` of the result.
  - `JdbcDatasets.named(rows: DataFrame, columns: Array[String]): DataFrame` gives one string column per name, in order, named verbatim; element *i* of `vals` becomes column *i*.
  - `JdbcRules.stored(rules: DataFrame, columns: Array[String], runId: Long, ownerId: Long): DataFrame` gives the `rules` table's columns. Positions come from `array_position(lit(columns), name) - 1`; the arrays come from `transform` over `conditions`; `length` is `size(conditions)`.
  - `JdbcRules.append(rules: DataFrame, source: JdbcSource, columns: Array[String], runId: Long, ownerId: Long, partitions: Int, batchSize: Int): Unit` writes with the URL plus `reWriteBatchedInserts=true`, `dbtable=rules`, `batchsize`, `driver`, mode Append, after `coalesce(partitions)`.
  - `JdbcDatasets.options` and `JdbcRules.options`, the option maps, are public for the tests.
- **`app`:**
  - **`SparkSessions.open(runId: RunId): SparkSession`** creates a new Connect session with an id derived from the run's (a name-based UUID; the client accepts a session id) and adds the tag `run-<id>`. **`SparkSessions.release(runId: RunId)`** ends that session on the server from any process: tags and interrupts work only inside their own session, so this is how a restarted app stops what the old one left running.
  - **`RunExecutor.create(owner, dataset: DatasetId, mode: Mode, heuristic: Heuristic): RunId`** creates the run as `QUEUED`. It throws `NotFound` for an unknown or foreign dataset and `NotReady` unless the dataset is `READY`.
  - **`RunExecutor.execute(owner, run: RunId)`:**
    1. `QUEUED → RUNNING` (conditional, `started_at`), in a transaction that locks the dataset's row (`for share`) and requires it `READY`, so a delete and a run cannot both start;
    2. open the session;
    3. read: `partitions = clamp(ceil(size_bytes / bytesPerReadPartition), 1, maxReadPartitions)`;
    4. `induce`, then `append`;
    5. `summarize`: its rows go into `run_statistics`; the number of rules stored for the run must equal the number summarized, otherwise the run fails (Spark can write a partition twice when a task is retried after its commit);
    6. `SUCCEEDED` (`finished_at`);
    7. close the session in `finally`.

    On any exception after step 2: first interrupt the run's tag and close the session, so that no task goes on writing, then delete the run's rules and statistics, set `FAILED (internal)`, log the cause, rethrow nothing. At the end of every run, a dataset found `DELETING` gets its deletion job submitted again. Run tags and plain errors only; cancel and progress come in Phase 5.
  - **`RunExecutor.recover()`**, on `ApplicationReadyEvent` before `StorageJobs.recover()`: every run left `RUNNING` by the previous process has its session released, its rules and statistics deleted, and becomes `FAILED (interrupted)`. Otherwise it would block its dataset's deletion for good.

- [ ] **Step 1: Write the tests.**
  - **`JdbcDatasetsSpec`:** `named` keeps `a.b`, `` `x` ``, ` padded ` and `łzawienie` verbatim and maps the elements in order. The read option map has exactly the keys and values above, `fetchsize` included.
  - **`JdbcRulesSpec`:** `stored` on a hand-built rules DataFrame gives the positions, the arrays in chosen order, `length`, `run_id` and `owner_id`. The write options include `reWriteBatchedInserts=true` and `driver`.
  - **`RunExecutorTest`:** step order on success; a failure after the write started closes the session, then deletes rules and statistics, then sets `FAILED`, in that order; a stored count other than the summarized one fails the run; a run that is not `QUEUED` is refused; a foreign run gives `NotFound`.
  - **`RunExecutorIT`** (`TestStack` plus a Connect container on its network):
    - `fixtures/paper-sample` and the Review Focus 3 table are stored, then executed in both modes with M. The stored rules, mapped back to names, equal `RuleInduction.induce` on a DataFrame of `InputTables.read` of the same file, in the same Connect server.
    - The statistics match `RuleStatistics.summarize`.
    - With `INSERT` on `rules` revoked from `greedy_spark` in the test, the run ends `FAILED` with 0 rules (Review Focus 4).
    - A run left `RUNNING`, with its session open and a query going, ends `FAILED (interrupted)` after `recover()`; the query is gone from the server and the run has no rules.
    - A dataset deleted while its run is going is gone after the run ends, its rules included.
  - **`JdbcCancelIT`:** 3 M rows, generated by the superuser with `generate_series`, are counted through `JdbcDatasets.read` on a tagged session. `interruptTag` after 3 s ends the job within 15 s, and no `greedy_spark` backend remains in `pg_stat_activity` within 30 s.
  - **`JdbcWriteIT`:** 200,000 generated rules appended. Record rules per second; assert only that the count is right.
- [ ] **Step 2: Run `make test-one T='*JdbcDatasetsSpec'`.** Expected: compile failure.
- [ ] **Step 3: Implement `spark-rules`;** `make build` PASS (collect guard clean). The `load()` and `save()` calls need a database, so `test` cannot reach them. If scoverage drops below its thresholds because of them, put the two calls between `// $COVERAGE-OFF$` and `// $COVERAGE-ON$` with the reason; the ITs below cover them. **Commit** `feat(rules): read datasets and write rules over JDBC`.
- [ ] **Step 4: Implement `app`;** run `make build` and `make test-it` (background): PASS. Record the cancel time and the write rate.
- [ ] **Step 5: Commit** `feat(runs): run the engine on stored datasets`.

### Task 12: Streaming exports — Registry #4, #18

**Files:**
- Modify, under `app/src/main/kotlin/org/kduda/greedy/app/export/`: `LegacyFormats.kt`, `LegacyFormat.kt` (`fileName`, legacy rule).
- Create: `ExportService.kt`, `Download.kt`, `DownloadNames.kt`, `FormatUnavailable.kt`, `RuleRepository.kt` (`@CoveredByIntegrationTests`).
- Test:
  - remove `@Pending` from `LegacyFormatsTest.kt`, `LegacyFileNamesTest.kt` and `GoldenFormatsTest.kt`;
  - create `ExportServiceTest.kt` (MockK), `DownloadNamesTest.kt`, `app/src/test/kotlin/org/kduda/greedy/app/golden/GoldenExportIT.kt`.

**Interfaces:**
- **`LegacyFormats.write(format, rules: Sequence<Rule>, out: Appendable)`** ports legacy `ToStringParser`, as `LegacyOutputs` in `test-support` does.
  - An empty value is printed as `null`.
  - csv-with-metadata accumulates the statistics while streaming. It throws `UnsupportedOperationException` before writing anything when `rules` is empty.
- **`LegacyFormat.fileName(uploadName, mode, heuristic)`**: the name up to its first dot (legacy, until Task 13), then `DownloadNames.safe`.
- **`DownloadNames.safe(name: String): String`** replaces `/`, `\`, `"` and every character below U+0020 or equal to U+007F with `_`. **`DownloadNames.contentDisposition(fileName: String): String`** is built with Spring's `ContentDisposition.attachment().filename(fileName, UTF_8)`.
- **`data class Download(val fileName: String, val contentType: String, val contentDisposition: String, val writeTo: (OutputStream) -> Unit)`.** `contentType` is `LegacyFormat.contentType` plus `;charset=UTF-8`.
- **`ExportService.download(owner: OwnerId, run: RunId, format: LegacyFormat): Download`.**
  - It throws `NotFound` unless the run is the owner's and `SUCCEEDED`.
  - It throws `FormatUnavailable` for csv-with-metadata when the run has no rules.
  - `writeTo` streams `RuleRepository.stream(owner, run, columns) { rules -> LegacyFormats.write(…) }` through a buffered UTF-8 writer. The stream is a read-only transaction with a fetch size of 10,000 and no `ORDER BY` yet; positions are mapped to names with `datasets.columns`.
  - The format is a parameter of each download (#4); the content type comes from the format (#18).

- [ ] **Step 1: Write the tests.**
  - The pending `LegacyFormatsTest` and `LegacyFileNamesTest` cases are un-pended unchanged.
  - **`GoldenFormatsTest`** (unit) passes on the whole corpus.
  - **`DownloadNamesTest`** (Review Focus 2): every name of the list maps to the expected safe name, written in the test. Each header parses back with `ContentDisposition.parse` to that name and contains no CR or LF. `żółw.csv` keeps its letters in `filename*`.
  - **`ExportServiceTest`:** another owner's run, a `FAILED` run, and csvm with no rules.
  - **`GoldenExportIT`:** for every case with outputs:
    - each input is stored once through `DatasetStore.store` for an owner from `TestUsers`; per case, the superuser inserts a `SUCCEEDED` run and the golden `.rul` rules, shuffled, as its rows (`null` read as `""`, as `GoldenFormatsTest` does);
    - `ExportService` writes each listed format, and the result equals the golden file after `GoldenFiles.normalize`;
    - each `formatErrors` entry gives `FormatUnavailable`.
- [ ] **Step 2: Run `make test-one T='*LegacyFormatsTest'`.** Expected: FAIL (`NotImplementedError`).
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `make build`, `make test-it` and `make golden`: PASS; no `@Pending("Phase 4")` is left (`rg -n 'Pending\("Phase 4' app`).
- [ ] **Step 5: Commit** `feat(export): stream rule downloads in the legacy formats`. Body: "Registry #4, #18" (the format is chosen per download; each format carries its content type).

### Task 13: Registry #5 — download names keep the full base name

**Files:** `LegacyFormat.kt`, `LegacyFileNamesTest.kt`.

**Interfaces:** the base name is the upload name without its last extension. That is the text before the last `.`, when the dot is not the first character; otherwise the whole name.

- [ ] **Step 1: Test.** `my.data.v2.csv` → `my.data.v2-dt-rules-m.csv`; `.hidden.csv` → `.hidden-dt-rules-m.csv`; `.hidden` → `.hidden-dt-rules-m.csv`; `archive.tar.gz` → `archive.tar-is-rules-maxCov.rul`; `data` → `data-dt-rules-m.csv`. The comment about the first dot goes.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `make build`: PASS.
- [ ] **Step 5: Commit** `feat(export): keep the full upload name in download names`. Body: "Registry #5".

### Task 14: Registry #3 — deterministic rule order

**Files:**
- Create: `app/src/main/resources/db/migration/V2__rules_order.sql`, index `rules_order on rules (owner_id, run_id, decision_attr)`; the old index goes. The text and array columns stay out of the index: a B-tree entry holds at most 2,704 bytes, and a rule with longer values could not be stored (checked on PostgreSQL 18.6). PostgreSQL sorts one decision attribute's rules at a time (incremental sort), on disk when they do not fit in `work_mem`.
- Modify:
  - `RuleRepository.kt` (`ORDER BY decision_attr, decision, condition_attrs, condition_values`);
  - `GoldenUpdate.scala` (registry 3);
  - `GoldenExportIT.kt` and `GoldenFormatsTest.kt` (byte-for-byte comparison);
  - `golden/outputs/**` (generated), `golden/README.md`.
- Test: `ExportOrderIT.kt`.

**Interfaces:**
- **`GoldenUpdate` with `R=3`.** For every case with outputs:
  - parse the golden `.rul`, reading `null` as `""`;
  - sort by the #3 key, with positions from the input's header (`InputTables.read`);
  - rewrite through `GoldenCorpus.update`.

  It asserts that every rewritten file equals the old one after `GoldenFiles.normalize`, and aborts before writing otherwise. The `registry` lists get 3.
- **After this task:** `GoldenFormatsTest` compares the written text with the golden text byte for byte, and so does `GoldenExportIT`, whose inserted rules stay shuffled. Engine comparisons (`GoldenRulesSpec`, `OracleGoldenSpec`) stay order-insensitive.

- [ ] **Step 1: Write `ExportOrderIT`** (Review Focus 1). Decisions `9`, `10`, `Z`, `a`, `ą`, U+FFFF and 😀 are exported in code-point order. Rules of decision attribute 2 come after those of attribute 0. Conditions `[(0,b)]` come before `[(0,b),(1,a)]`, which come before `[(1,a)]`. A rule with a decision and a condition value of 10,000 random characters each is stored and exported.
- [ ] **Step 2: Run.** Expected: FAIL.
- [ ] **Step 3: Implement,** then `make golden-update R=3 DRY=1` and `make golden-update R=3`. Record the count of cases and files.
- [ ] **Step 4: Run** `make build`, `make test-it` and `make golden`: PASS. `git diff --stat golden/` changes only `outputs`, and every file changed only its line order (the assert in `GoldenUpdate`).
- [ ] **Step 5: Commit** `feat(export): order rules by attribute, decision and conditions`. Body: "Registry #3", the counts, the order, and that `make golden-update R=3` rewrote the goldens.

### Task 15: Golden cases end to end

**Files:** Test: `app/src/test/kotlin/org/kduda/greedy/app/golden/EndToEndGoldenIT.kt` (`RANDOM_PORT`, `TestStack` with Connect, `TestUploadController`).

- [ ] **Step 1: Write the test.** Each case is uploaded through `TusTestClient` in 1 KiB chunks, waits for `READY`, runs through `RunExecutor` and is exported in every listed format. Each output equals its golden byte for byte. Cases:
  - `fixtures/paper-sample` is M;
  - `fixtures/tic-tac-toe` dt maxCov;
  - `public/lenses` dt log;
  - `edge/mcd-tie` dt RM (#2);
  - `edge/empty-cells` is M (#10);
  - `edge/quoted-values` dt poly (#14);
  - `edge/bom-crlf` is maxCov (#13);
  - `edge/dotted-names` dt M (#11);
  - `edge/unicode` is log;
  - one random input with an empty cell, dt RM.

  `edge/duplicate-names`, `edge/header-only` and `edge/empty-file` end `FAILED` with their manifest codes.
- [ ] **Step 2: Run** `make test-it`: PASS; record the test's time (expected about 2 minutes). It passes at once, because it checks only what the earlier tasks built.
- [ ] **Step 3: Commit** `test(golden): run golden cases end to end through PostgreSQL and Spark Connect`.

### Task 16: Acceptance — UCI Mushroom and the PostgreSQL path

**Files:**
- Create:
  - `datasets/uci/mushroom.csv`;
  - `app/src/test/kotlin/org/kduda/greedy/app/acceptance/StackAcceptanceTest.kt`;
  - in `app/build.gradle.kts`: task `acceptance` for package `acceptance` against the local stack, never cached; `test` and `integrationTest` leave the package out.
- Modify:
  - `golden/scripts/prepare_public_datasets.py` (`--datasets mushroom`: `agaricus-lepiota.data`, with the class moved from first to last and the header from `agaricus-lepiota.names`);
  - `datasets/README.md`, `AcceptanceSpec.scala`;
  - `Makefile` (`acceptance: db-up spark-up`; it sources `.env` and runs `:spark-rules:acceptance` and `:app:acceptance`).

- [ ] **Step 1: Ask the owner before downloading** `https://archive.ics.uci.edu/static/public/73/mushroom.zip` (UCI, CC BY 4.0); state its size from a `HEAD` request. Prepare the CSV: 8,124 rows, 22 attributes plus `class` last, `?` kept as a value until registry #9. Record the archive's SHA-256 and the attribution in `datasets/README.md`.
- [ ] **Step 2: Extend `AcceptanceSpec`.** Mushroom runs in `dt` with every heuristic and in `is` with M and log. Its rules must equal `Oracle.induce(…, Semantics.Target)`. Record the times and the oracle's time. If an `is` run exceeds 10 minutes, record it and ask before keeping it.
- [ ] **Step 3: Write `StackAcceptanceTest`** against `make db-up spark-up`. It connects to PostgreSQL as `greedy_app` with the `.env` passwords; the executors connect at `postgres:5432`.
  - It stores nursery and Mushroom through `DatasetStore.store` and executes runs `dt` M and `is` maxCov through `RunExecutor`.
  - It exports rses and compares it, as a set of lines, with `RuleInduction.induce` on the CSV's DataFrame over the same server.
  - It records the time to store, to prepare, to read and induce, to write, and in total. It records the rules written per second on nursery `is` maxCov (9,094 rules), and on an append of 1,000,000 generated rules.
  - It deletes its own users and datasets at the end.
- [ ] **Step 4: Run `make acceptance`** (background, caffeinate; Testcontainers idle). Record every number in `docs/plans/phase-4-notes.md`. Then `make spark-down db-down`.
- [ ] **Step 5: Commit** `test(acceptance): add UCI Mushroom and runs through PostgreSQL`.

### Task 17: Delete `legacy/`

**Files:**
- Delete: `legacy/`.
- Modify:
  - build: `Makefile` (the `legacy-*` targets and variables; `trivy --skip-dirs legacy`), `.gitignore` (the legacy entries), `.editorconfig` (`[golden/**]`);
  - docs: `AGENTS.md` (Layout, Toolchain, Commands, Architecture of the legacy code, Tests, Gotchas; the "Keep the Mac awake" checks of `greedy-legacy-mvn`), `README.md` (Directories; the versions table keeps its legacy column as history), `PLAN.md` (the references to `legacy/src/...` point to the last commit that has them), `golden/README.md` (how the outputs were generated, with that commit), `docs/plans/phase-0-notes.md` (untouched; history);
  - code docs: the KDoc of `GoldenFiles`, and `application.yml`'s port comment (8081 stays, owner decision 6).

- [ ] **Step 1: Check the precondition.** `GoldenCorpus.KNOWN_DIFFERENCES` and `GoldenSelection.KnownDifferences` are gone (Task 5), and `make golden` has 0 failures. Record `git rev-parse HEAD` as the last commit with `legacy/`.
- [ ] **Step 2: Delete and edit.** `git rm -r legacy`, then the edits above. `rg -n 'legacy/|legacy-|LEGACY_' --glob '!docs/plans/**' --glob '!golden/outputs/**'` finds only intended history notes.
- [ ] **Step 3: Run** `make clean build`, `make test-it` and `make golden`: PASS; `make help` lists no `legacy-*` target.
- [ ] **Step 4: Commit** `build(legacy)!: delete the legacy Maven project`, with a `BREAKING CHANGE:` footer saying the `legacy-*` targets are gone and naming the last commit that has `legacy/`.
- [ ] **Step 5: Remove the local Docker leftovers** (owner decision of 2026-12-12). Remove only images that no container uses (`docker ps -a --filter ancestor=<image>`): `maven:3.8.8-eclipse-temurin-8`, `eclipse-temurin:8-jre`, `mongo:4.4`; and the volume `greedy-legacy-m2`. Report what was removed.

### Task 18: Docs and final verification

**Files:**
- Create: `docs/plans/phase-4-ledger.md` (a copy of the execution ledger, if one was kept).
- Modify: `docs/plans/phase-4-notes.md`, `PLAN.md`, `README.md`, `AGENTS.md`, `golden/README.md`.

- [ ] **Step 1: `phase-4-notes.md`:**
  - what was built (task, commit, what), the schema and roles;
  - the registry counts per item;
  - timings: `make build`, `make test-it`, `make golden`, `make acceptance`, the storage measurement, the cancel time, write rates;
  - the Gradle cache results;
  - open points for Phase 5: the queue in front of `RunExecutor`, interrupting the run of a dataset being deleted, a download that fails half-way (abort the connection, so that the browser does not keep a cut-off file as complete), a limit on concurrent downloads (each holds a database connection while the client reads), progress through `RoundListener`, error codes to messages, controllers for `UploadService` and `ExportService`, per-user limits.
- [ ] **Step 2: Docs.**
  - `PLAN.md`: tick Phase 4. Record the data model as built and the role grants (including `greedy_spark`'s `SELECT` on `rules` and why). Record decisions 1–3 and 6 in Architecture.
  - `README.md`: Directories (`docs/operations.md`, `datasets/uci/mushroom.csv`); versions (Flyway, tus-java-server).
  - `AGENTS.md`:
    - the roles and the `.env` keys; `make acceptance` (now with `db-up`) and `:app:measureStorage`;
    - the new tests (`TestStack`, test-only controllers, `@CoveredByIntegrationTests`);
    - the durations.
  - `golden/README.md`: the registry table (#3, #11, #13, #14, #15, #21), the `rejected` key, `GoldenUploadsIT`, `GoldenExportIT` and `EndToEndGoldenIT`, and byte-for-byte comparison since #3.
- [ ] **Step 3: Final verification**, each `make` target in its own invocation:
  - `make clean build`, then `make build` again (everything `UP-TO-DATE`);
  - `make test-it`, and `make golden` with 0 failures;
  - `make lint` and `make coverage`: line ≥ 95 %, branch ≥ 90 %, figures recorded;
  - the collect guard's allowlist is still empty;
  - `make acceptance` PASS, then `make spark-down db-down`;
  - `make up`: health UP, then `make down`;
  - `git diff <Phase 4 start> -- golden/inputs` is empty;
  - no orphaned `caffeinate`, and no `greedy-` containers left.
- [ ] **Step 4: Commit** `docs(plan): record Phase 4`.
