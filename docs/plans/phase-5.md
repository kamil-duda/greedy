# Phase 5: App and security — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Put the services of Phase 4 behind a login. Several users share one installation: each uploads files, starts, watches and stops searches, and downloads rules, and sees only their own data. An admin manages the accounts. The phase starts with CSV quoting (registry #6), before downloads get a public route.

**Architecture:**
- **Security.** One Spring Security filter chain denies everything except the login page and health. Sessions live in memory. On every request a filter reads the user's row again, so disabling a user or changing a password ends their sessions at once.
- **Accounts.** Package `accounts`: the `users` table, password rules, throttled logins, the first admin, and the deletion of a user with all their data in the background.
- **Queue.** `runs` rows in `QUEUED` are the queue. `RunQueue` starts the next one when a slot is free: at most 2 at once, taking turns between users. A search on a file that is not ready yet waits without taking a slot.
- **Web.** Package `web`: controllers over the existing services, which take the owner from the session. Pages are plain Thymeleaf templates without styles or scripts. Phase 6 gives the same routes their design, htmx and the browser upload.

**Tech Stack:**
- Spring Boot 4.1.4 (from 4.1.2; same Kotlin 2.3.21, JUnit 6.0.3 and Flyway 12.4.0), Spring Security 7.1.4, Thymeleaf 3.1.7: `spring-boot-starter-security`, `spring-boot-starter-thymeleaf`, and `spring-boot-starter-security-test` for tests. Versions come from Boot's BOM.
- Everything else as in Phase 4.

**Spec:** `PLAN.md`: Phase 5; Architecture (PostgreSQL data model, Upload and run flow, Downloads, Security); Testing strategy (security tests); UI principles; registry #6. Also `docs/plans/phase-4-notes.md` (Deferred minors, Open points for Phase 5 and later).

## Owner decisions

`PLAN.md` left these open. The owner approved the plan with these answers on 2026-12-23, to be executed in the session itself with one review at the end:

1. **Plain pages now, design later.** Phase 5 builds real pages with forms, unstyled. The alternatives are JSON routes, which Phase 6 would throw away, or no pages, which leaves nothing to test the authorization on. Uploading from a browser needs a script, so it comes with Phase 6; until then the tests upload.
2. **Addresses hold random keys, not numbers.** Files and results are numbered for all users together, so `/files/57` would tell a user that others have files. `PLAN.md` forbids even that. Addresses use a random UUID (`/files/3f0c…`).
3. **Limits per user** (settings): 100 files, 10 GB of uploaded files (about 40 GB of disk, `docs/operations.md`), 5 waiting searches. 2 searches run at once for the whole installation, as `PLAN.md` says.
4. **A session ends after 2 hours without a request.** Phase 6 uploads in chunks, and each chunk counts as a request, so a long upload keeps its session.
5. **Failed logins:** the 5th wrong password in a row locks the account for 1 minute, each further one twice as long, up to 15 minutes. The message is the same for a wrong name, a wrong password, a locked and a disabled account.
6. **The app makes up temporary passwords** (16 letters and digits) and shows them to the admin once.
7. **Searches already started go on when a user is disabled.** Disabling closes the door; deleting stops the work.

Choices within "Left to the builder":
- User names are lower case, `[a-z0-9._-]{1,64}`; what is typed at login is lower-cased first. `Jan` and `jan` are one user.
- Passwords have 12 characters at least (setting) and 72 bytes in UTF-8 at most, which is bcrypt's limit.
- An admin picks the role when creating a user. Changing a role later is not offered.
- An admin cannot disable or delete themself, and one working admin always remains.
- The app answers only requests whose `Host` is `localhost`, `127.0.0.1` or `[::1]` (setting). Without this, a web page the user visits could reach `127.0.0.1:8081` under its own name (DNS rebinding) and log in as `admin`/`admin`.
- **Registry #6 follows RFC 4180:** a cell is quoted when it holds a comma, a quote or a line break. A spreadsheet set to split at `;` (Excel with Polish settings) does not look at such quotes, so the file has to be imported with the comma as separator. Phase 6 says so next to the download.

## Global Constraints

- **Ownership.** Every route takes the owner from the session, never from the request. Someone else's file, result or upload answers 404, for admins too. A route that is missing from the authorization matrix fails the build (Task 13).
- **No internals for users.** No page, message or address says Spark, job, run, dataset, table or database. Addresses use `files` and `results`. No stack trace and no exception text in any response.
- **State changes only by POST** (and tus's PATCH and DELETE), always with a CSRF token.
- **Files that must not change.** `golden/inputs/**`. `golden/outputs/**` changes only in Task 1, for `edge/quoted-values`.
- **`spark-rules` stays as it is:** no change in its main code; the collect-guard allowlist stays empty.
- **Migrations are added, never edited:** this phase adds `V3__accounts_and_keys.sql`.
- **Log no secrets and no typed names:** never a password, a hash, a session id or a CSRF token; a failed login of an unknown name is logged without the name, which may be a password typed into the wrong field.
- **Coverage** stays at line ≥ 95 %, branch ≥ 90 % on unit tests; Kover also includes the packages `accounts` and `web`. SQL-only classes carry `@CoveredByIntegrationTests`.
- **One process runs the app** (`AGENTS.md`): sessions, download slots and the runs being stopped are kept in memory.
- **Comments** name no phases or tasks. Commit messages follow `AGENTS.md`; new scopes: `accounts`, `security`, `web`. New dependencies are recorded with `make lock` in the same commit.
- Long runs go to the background with a log and `caffeinate -di -w <pid>`.

## Review Focus

1. **A password longer than bcrypt takes.** 40 Polish letters are 80 bytes. Expected: setting it is refused with a message that says so; logging in with such a password is an ordinary failed login, not an error page. Pinned in Tasks 4 and 5.
2. **The session ends in the middle of an upload** (2 hours idle, or the app restarts). Expected: the next chunk gets 401, and after logging in again the same upload goes on from its offset. Pinned in Task 5.
3. **A file goes away while a search waits for it:** refused, given up by the client, or expired. Expected: a refused file cancels the search with the file's reason; a given-up or expired one takes the search with it. Nothing stays in the queue. Pinned in Task 9.
4. **"Stop" hits the moment between two steps of a search, or its very end.** Expected: the search is stopped and leaves no rules, or it is complete; never failed, never stuck. Pinned in Task 10.
5. **Deleting a user who is busy:** a search running, another waiting, an upload arriving. Expected: they are logged out, everything is gone after the background work, a restart in between does not matter, and the name can be used again. Pinned in Task 12.

---

### Task 1: Registry #6 — CSV cells are quoted

**Files:**
- Modify: `app/src/main/kotlin/org/kduda/greedy/app/export/LegacyFormats.kt`; `test-support/src/main/kotlin/org/kduda/greedy/testing/golden/LegacyOutputs.kt` (writes the goldens); `spark-rules/src/test/scala/org/kduda/greedy/rules/golden/GoldenUpdate.scala` (change 6); `Makefile` (the help line's numbers).
- Goldens: `golden/outputs/edge/quoted-values/*.csv`, `golden/outputs/manifest.json`, `golden/README.md`.
- Test: `LegacyFormatsTest.kt`, `test-support/.../LegacyOutputsTest.kt`.

**Interfaces:** the rule cell of csv and csvm is quoted when it contains `,`, `"`, CR or LF; a `"` inside is doubled. Every other byte of the formats stays. `rses` does not change. `make golden-update R=6` writes again the csv and csvm files of the rules the goldens hold, and changes only files with such a cell.

- [ ] **Step 1: Write the tests.** In `LegacyFormatsTest`, replacing `csv does not quote values containing commas (registry #6)`:

```kotlin
@Test
fun `csv quotes a rule that holds a comma, a quote or a line break (registry #6)`() {
	fun csv(value: String) = write(CSV, listOf(Rule("D", listOf(Condition("A", value)), "y", 1)))

	csv("a,b") shouldBe "0,\"(A = a,b) -> y\",1\n"
	csv("say \"hi\"") shouldBe "0,\"(A = say \"\"hi\"\") -> y\",1\n"
	csv("two\nlines") shouldBe "0,\"(A = two\nlines) -> y\",1\n"
	csv("x,=1+1") shouldBe "0,\"(A = x,=1+1) -> y\",1\n"
	csv("a;b") shouldBe "0,(A = a;b) -> y,1\n"
}
```

  The same for `CSV_WITH_METADATA` with one value, and for a quote in an attribute name and in a decision. FastCSV reads each file back with 3 (csvm: 4) cells per rule.
- [ ] **Step 2: Run** `make test-one T='*LegacyFormatsTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** in `LegacyFormats` and, independently, in `LegacyOutputs`; add change 6 to `GoldenUpdate`. `make golden-update R=6 DRY=1` lists the 10 cases of `edge/quoted-values` and no others; then run it without `DRY`.
- [ ] **Step 4: Run** `make build` (with `GoldenFormatsTest`) and `make golden`, background: 0 failures. `git diff --stat golden/outputs` names only `edge/quoted-values` and the manifest.
- [ ] **Step 5: Commit** `feat(export)!: quote CSV cells that need it`. Body: "Registry #6" and what breaks for a reader that split lines at commas.

### Task 2: What Phase 4 left for the time users arrive

The deferred minors that a user or an operator could now meet; the other three stay in `phase-4-notes.md`.

**Files:** `DatasetStore.kt`, `DatasetRepository.kt` (`original`), `HeaderChecks.kt`, `GreedyProperties.kt`, `UploadParts.kt`, `UploadExpiry.kt`; their tests.

**Interfaces:**
- `DatasetRepository.original(owner, id)` finds nothing for a dataset in `DELETING`.
- `HeaderChecks.firstRecord` throws `UploadRejected(NotUtf8(line))` when the header's bytes are not UTF-8, before any other check. A character cut off at the end of an incomplete prefix is not an error.
- `GreedyProperties.Spark.toString()` prints `jdbcPassword=***`.
- `UploadParts.complete()` and the hourly clean-up also remove an upload directory whose `info` file cannot be read and whose newest file is older than `greedy.uploads.expiration`.

- [ ] **Step 1: Write the tests.** `HeaderChecksTest`: Windows-1250 `ś,ć,d\n1,2,3\n` (bytes `9C 2C E6 2C 64`) gives `NotUtf8(1)`, not `DuplicateColumns`; a prefix ending in the first byte of `ą` gives null. `DatasetDeletionIT`: the original of a marked dataset is not found. `StorageRecoveryIT`: a directory with a broken `info` file stays while fresh and goes once expired. A unit test for `toString`.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build` and `make test-one T='*StorageRecoveryIT'`: PASS.
- [ ] **Step 5: Commit** `fix(upload): name the encoding as the reason, and clean up unreadable uploads`; the properties and the deleted original in `fix(app): hide the password and originals of deleted files`.

### Task 3: `make deps-updates` says what is out of date

The target exists and works, but its report is about 200 lines long, mostly libraries that plugins bring along, and it leaves out the Docker images, ktlint and scalafmt.

**Files:**
- Create: `build-logic/src/main/kotlin/org/kduda/greedy/build/PinnedVersions.kt` (the comparison and the table, no network) and `PinnedVersionsTask.kt` (reads the files, asks the registries).
- Modify: `build.gradle.kts` (the task `pinnedVersions`; the JSON report next to the text one), `build-logic/build.gradle.kts` (the same JSON report), `Makefile`, `AGENTS.md`, `PLAN.md` (Makefile targets).
- Test: `build-logic/src/test/kotlin/org/kduda/greedy/build/PinnedVersionsTest.kt` (runs in `make build`).

**Interfaces:** `make deps-updates` runs `dependencyUpdates` of build-logic and of the build as today, with their output only on failure, then prints one line for each version this repository pins that has a newer one:

```
                 now      fix      newest
Spring Boot      4.1.2    4.1.4    4.2.1
Kotlin           2.3.21   -        2.5.0    set by Spring Boot
OSV-Scanner      2.7.0    2.7.1    2.8.1    Makefile
Up to date: 14. Not checked: 0. All libraries: build/dependencyUpdates/report.txt, build-logic/build/dependencyUpdates/report.txt
```

- `fix` is the newest version of the same line (the report's `patch`), `newest` the newest stable one. Pre-releases are never offered.
- What is checked:
  - every entry of `[versions]` in the catalog, through its libraries in the two JSON reports; ktlint and scalafmt, which have no library there, through Maven Central's `maven-metadata.xml`;
  - the Gradle wrapper and the versions plugin, from the same reports;
  - the images `postgres` and `apache/spark` (Docker Hub) and OSV-Scanner (`ghcr.io`), read from `compose.yaml`, `docker/spark/Dockerfile`, `Makefile` and `TestStack.kt`. The line names the files, because PostgreSQL's tag is written in two of them. Only tags of the same variant count: `18.6` is compared with `18.7`, not with `18.7-alpine`.
- Kotlin and JUnit carry the remark that Spring Boot sets them. Scala is compared within 2.13 only, which Spark needs.
- It is a report, not a gate: it exits 0 whatever it finds. A registry that does not answer within 10 seconds, or a library the reports do not mention, is listed as "not checked", never as up to date.

- [ ] **Step 1: Write the tests** for `PinnedVersions`: a fix and a newer line; only a newer line (Kotlin); `18.10` is newer than `18.9`; variants and `4.2.0-preview5` are ignored; Scala 3 is not offered; a library missing from the reports and a silent registry are "not checked"; an image with different tags in two files gives two lines.
- [ ] **Step 2: Run** `./gradlew -p build-logic test`. Expected: compile failure. **Step 3: Implement. Step 4: Run** `make build`: PASS; `make deps-updates` in 40 seconds at most, compared line by line with the full reports; once more with `ghcr.io` replaced by a host that does not exist: exit 0, OSV-Scanner "not checked".
- [ ] **Step 5: Commit** `build(make): show outdated versions and images in deps-updates`. The versions it shows are not updated here: they go to the owner as a list.

### Task 4: Accounts in the database

**Files:**
- Create: `app/src/main/resources/db/migration/V3__accounts_and_keys.sql`; under `app/src/main/kotlin/org/kduda/greedy/app/accounts/`: `Account.kt`, `AccountRepository.kt`, `PasswordRules.kt`, `Accounts.kt`, `FirstAdmin.kt`.
- Modify: `GreedyProperties.kt`, `StartupRecovery.kt` (the first admin before anything else), `application.yml`, `compose.yaml`, `gradle/libs.versions.toml` (Boot 4.1.4, and pgjdbc 42.7.15, which it manages), `app/build.gradle.kts` (`spring-security-crypto` for the hashes; Kover packages), lockfiles, `README.md` (versions).
- Test: `accounts/{PasswordRulesTest,AccountsTest,FirstAdminTest,AccountRepositoryIT}.kt`, `SchemaIT.kt`, `TestUsers.kt`.

**Interfaces:**
- **V3:**
  - `users`: `credentials_version int not null default 0`, `deleting boolean not null default false`, `check (username ~ '^[a-z0-9._-]{1,64}$')`;
  - `datasets` and `runs`: `key uuid not null unique default gen_random_uuid()`;
  - indexes `runs (dataset_id)` and `runs (owner_id, status)`.
- `enum class Role { ADMIN, USER }`; `data class Account(val id: OwnerId, val username: String, val role: Role, val mustChangePassword: Boolean, val disabled: Boolean, val deleting: Boolean, val credentialsVersion: Int, val createdAt: Instant)`. The hash is not in it.
- `AccountRepository`: `find(id: OwnerId): Account?`, `all(): List<Account>` by name, `insert(username, hash, role, mustChange, createdBy: OwnerId?): OwnerId?` (null when the name is taken), `setPassword(id, hash, mustChange): Int` (raises `credentials_version`, clears the lock, returns the new version), `setDisabled(id, disabled: Boolean): Boolean` (raises `credentials_version`; see below), and for the login `credentials(username): Credentials?` with hash, `locked: Boolean` by the database's clock and the account, `failedLogin(id)`, `successfulLogin(id)`.
- `failedLogin` counts and locks in one `update`. From the 5th failure on, the lock lasts `least(lock * 2^(failures - 5), maxLock)`; the exponent is capped so that it cannot overflow.
- Whatever takes an admin away (`setDisabled`, later the deletion) first locks the rows of all admins (`select … where role = 'ADMIN' order by id for update`) and does nothing when no other working admin would remain.
- `PasswordRules.problem(password: String): PasswordProblem?` with `TooShort(minimum)` (counted in characters, not UTF-16 units) and `TooLong(maximumBytes = 72)`.
- `Accounts` (service): `create(admin, username, role): NewAccount` (name and temporary password; throws `AccountRefused` with `NameTaken` or `BadName`), `resetPassword(admin, id): String`, `disable(admin, id)`, `enable(admin, id)`, `changePassword(id, current, new)` (throws `AccountRefused` with `WrongPassword`, or the password's problem). Unknown ids are `NotFound`; an admin's own id gives `NotYourself` in all but `changePassword`. Each change is logged with both ids.
- Temporary passwords: 16 characters of `[A-Za-z0-9]` without `0O1lI`, from `SecureRandom`.
- `FirstAdmin.ensure()`: with no `ADMIN` row, creates `greedy.accounts.admin-username` (lower-cased) / `admin-password` with `must_change_password = false`. A password other than the default must pass `PasswordRules`, or the start fails naming `GREEDY_ADMIN_PASSWORD`. While the account's password is `admin`, every start logs a warning.
- `GreedyProperties.Accounts`: `adminUsername = "admin"`, `adminPassword = "admin"`, `minPasswordLength = 12`, `lockAfter = 5`, `lock = 1m`, `maxLock = 15m`; `toString` hides the password. Environment: `GREEDY_ADMIN_USERNAME`, `GREEDY_ADMIN_PASSWORD`; in `compose.yaml` as `${GREEDY_ADMIN_PASSWORD:-admin}`. Not in `.env.example`: `make-env.sh` would fill in a random password that nobody sees.
- `TestUsers.create(jdbc, name)` stays; `TestUsers.withPassword(jdbc, name, role = USER): TestUser(id, username, password)` stores a real hash.

- [ ] **Step 1: Write the tests.**
  - `PasswordRulesTest`: 11 characters are too short, 12 pass; 40 × `ż` is `TooLong(72)`; 12 emoji pass.
  - `AccountsTest`: the refusals above; a temporary password passes the rules and `changePassword` accepts it once.
  - `AccountRepositoryIT` (as `greedy_app`): the 4th failure does not lock, the 5th locks for 1 minute, the 6th for 2, the 20th for 15; a successful login clears both; two admins who disable each other at the same time leave one enabled (two threads, 50 rounds); a taken name gives null; `Jan` is refused by the check.
  - `FirstAdminTest`: created once; not created when any admin exists, disabled ones included; the warning; a short configured password stops the start without printing it.
- [ ] **Step 2: Run.** Expected: compile failure.
- [ ] **Step 3: Implement.** Only `spring-security-crypto` comes in here. The security starter closes every route the moment it is on the classpath, so it comes with the login (Task 5). `ActuatorExposureTest` and `StartupRecoveryTest` start the app without a database and replace `FirstAdmin` as they replace `StorageJobs`.
- [ ] **Step 4: Run** `make lock`, `make build`, `make test-it`: PASS. `make run` once against the owner's existing database: V3 applies, the first admin exists, the warning is logged.
- [ ] **Step 5: Commit** `build: update Spring Boot to 4.1.4`, then `feat(accounts): add accounts and the first admin`.

### Task 5: Login, and uploads behind it

**Files:**
- Create: `security/{SecurityConfiguration,SignedIn,PasswordLogin,Refusals}.kt`, `web/{LoginController,UploadController,Problems}.kt`, `app/src/main/resources/templates/{layout,login,error}.html`, `app/src/main/resources/messages.properties`.
- Delete: `TestUploadController.kt`.
- Modify: `app/build.gradle.kts` (the security, security-test and Thymeleaf starters), lockfiles, `application.yml`, `UploadService.kt`; tests `TusTestClient.kt`, `UploadProtocolIT.kt`, `StorageRecoveryIT.kt`, `EndToEndGoldenIT.kt`, `ApplicationIT.kt`, `ActuatorExposureTest.kt`.
- Test: `security/{PasswordLoginTest,SecurityConfigurationTest,LoginIT}.kt`, `web/ProblemsTest.kt`; helper `Browser.kt` in the test sources.

**Interfaces:**
- `data class SignedIn(val id: OwnerId, val username: String, val role: Role, val credentialsVersion: Int) : java.io.Serializable`, the principal; controllers take it with `@AuthenticationPrincipal`.
- `PasswordLogin : AuthenticationProvider`: lower-cases the name; checks the password also for an unknown, locked, disabled or deleting account (against a fixed hash when there is none), so that all take as long; a locked account counts no further failure. Every refusal is the same `BadCredentialsException`, shown as "Wrong user name or password. After several failed attempts, logging in is blocked for a few minutes."
- **Chain:**
  - open: `GET /login`, `POST /login`, `GET /actuator/health`, error dispatches; `/admin/**` needs `ADMIN`; everything else needs a login;
  - after login: the page asked for, or `/`; `POST /logout` ends the session;
  - headers: `Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'`, `Referrer-Policy: same-origin`, and Spring's defaults (`X-Content-Type-Options`, `X-Frame-Options: DENY`, `Cache-Control: no-store`);
  - session: timeout 2 h, cookie `HttpOnly` and `SameSite=Lax`, cookies only (`server.servlet.session.tracking-modes: cookie`), a new id at login.
- `Refusals` (entry point and access-denied handler): a request without a login, also one whose CSRF token is missing because its session is gone, gets 302 to `/login`; for `/uploads/**` and requests with `HX-Request: true` it gets 401 without a body. A signed-in request with a bad CSRF token, or for an admin page without the role, gets 403 with the error page.
- `StrictHttpFirewall` accepts only the hosts in `greedy.web.allowed-hosts` (default `localhost,127.0.0.1,[::1]`; `GREEDY_ALLOWED_HOSTS`); others get 400.
- `UploadController`: `/uploads` and `/uploads/**` → `UploadService.process(request, response, signedIn.id)`. It refuses `X-HTTP-Method-Override` with 400 unless the request is a POST: a GET is let through without a CSRF token, and tus would carry out the overridden method.
- The answer that creates an upload carries `Greedy-File: <key of its dataset>`, for the search that is started while the file is still arriving.
- `Problems` (`@ControllerAdvice`): `NotFound` → 404, `NotReady` → 409, a bad parameter → 400, anything else → 500; the error page with a sentence from `messages.properties`, the details in the log.
- `Browser(port)` for the tests: `signIn(user)`, `get`, `post(path, form)` with the CSRF token from the last page; `layout.html` puts the token into `<meta name="csrf-token">` and every form. `TusTestClient` works through a signed-in `Browser`.

- [ ] **Step 1: Write the tests.**
  - `PasswordLoginTest`: the right password in any case of the name; the refusals above have one message; the hash is checked for an unknown name too; a password of 100 `ż` is an ordinary refusal; a locked account with the right password is refused and does not count.
  - `SecurityConfigurationTest` (MockMvc, no database): the exact headers; an unknown address gives 302 without a login and 404 with one; `Host: evil.example` gives 400; `Host: [::1]:8081` is accepted; a POST without a token gives 403; a GET with `X-HTTP-Method-Override: DELETE` gives 400.
  - `LoginIT` (real port): sign in, wrong password, 5 failures and a refused right password; the session id changes at login; the old cookie does not work after logout; the cookie's attributes.
  - `UploadProtocolIT` passes through the login; new cases: without a login 401; another user's upload 404; **an upload goes on in a new session**: send half, drop the cookie, the next chunk gets 401, sign in, `HEAD` gives the offset, the rest arrives and the file becomes ready; `Greedy-File` names the dataset's key.
  - `ProblemsTest`: an exception's text never reaches the response.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(security)!: require a login`. Body: how to get in the first time.

### Task 6: Sessions end with the account; changing the password

**Files:** create `security/AccountFilter.kt`, `web/PasswordController.kt`, `templates/password.html`; tests `security/AccountFilterTest.kt`, `web/PasswordControllerTest.kt`, `security/SessionEndIT.kt`.

**Interfaces:**
- `AccountFilter`, before the authorization, on every signed-in request: `AccountRepository.find(id)`.
  - No row, disabled, deleting, another role or another `credentials_version`: the session is ended and the request goes on as one without a login (`Refusals`).
  - `mustChangePassword`: only `/account/password` and `/logout` work; pages get 302 to `/account/password`, `/uploads/**` and htmx requests 403.
- `GET` and `POST /account/password` (`current`, `new`, `repeated`). Afterwards the current session goes on with the new version and a new session id; all others end. A wrong current password counts as a failed login, and a locked account cannot change its password.

- [ ] **Step 1: Write the tests.** `AccountFilterTest`: each case above. `SessionEndIT`: a user with two sessions changes the password: this one stays, the other gets 302 on its next request; a reset, a disable and a row deleted in the database each end a session at the next request, a PATCH to `/uploads` included (401); a temporary password leads to `/account/password` from every address, and the app is usable after the change. `PasswordControllerTest`: too short, too long, not repeated, the same as before, wrong current; each with its sentence.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(security): end sessions when an account changes`.

### Task 7: User management

**Files:** create `web/UserController.kt`, `templates/users.html`; tests `web/UserControllerTest.kt`, `web/UserAdminIT.kt`.

**Interfaces:**
- `GET /admin/users` lists name, role, state (active, temporary password, disabled, being deleted) and creation date. No file names, counts or sizes: admins manage accounts, not data.
- `POST /admin/users` (`username`, `role`), `POST /admin/users/{id}/password`, `/disable`, `/enable`; each answers 303 to the list. A new temporary password is shown once, on the next page, through a flash attribute.
- Task 12 adds `POST /admin/users/{id}/delete`.

- [ ] **Step 1: Write the tests.** The admin creates `ewa`, sees the password once (a reload does not show it), `ewa` signs in and must change it. A taken and a malformed name, and the admin's own row, give their sentences. A `USER` gets 403 on every `/admin` address, and the refusal does not say whether the id exists.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(accounts): let admins manage accounts`.

### Task 8: Limits on files and storage

**Files:** create `datasets/StorageLimits.kt`, `domain/OwnerLocks.kt`; modify `UploadService.kt`, `DatasetRepository.kt` (`usage`), `GreedyProperties.kt`, `domain/Errors.kt`; tests `datasets/StorageLimitsTest.kt`, `UploadServiceTest.kt`, `UploadProtocolIT.kt`.

**Interfaces:**
- `GreedyProperties.Limits`: `filesPerUser = 100`, `storagePerUser = 10 GB`, `waitingSearchesPerUser = 5`.
- `class LimitReached(val limit: Limit, val maximum: String) : RuntimeException`, `enum class Limit { FILES, STORAGE, WAITING_SEARCHES, DOWNLOADS }`.
- `DatasetRepository.usage(owner): Usage(files: Int, bytes: Long)` over all datasets not in `DELETING`; an upload under way counts with its announced length.
- `StorageLimits.check(owner, additionalBytes: Long)` throws `LimitReached`.
- `OwnerLocks.withLock(owner) { … }`: one of 64 locks by owner. `UploadService.create` checks, lets tus create the upload and inserts the dataset inside it, so two uploads at once cannot both take the last place.
- A creation without `Upload-Length` (tus's deferred length) gets 411: its size would be announced only after the check.
- Over a limit: 413 with the sentence as `text/plain`, before anything is written to the disk.

- [ ] **Step 1: Write the tests.** With limits of 3 files and 1 MiB: the 4th file, and a file one byte too large, are refused; exactly the limit passes; two at once for the last place: one passes (20 rounds); deleting makes room at once; another user's files do not count; `Upload-Defer-Length: 1` gets 411; nothing is left in the upload directory after a refusal.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(upload): limit files and storage per user`.

### Task 9: The queue

**Files:** create `runs/RunQueue.kt`; modify `RunRepository.kt`, `RunExecutor.kt` (`create` moves to the queue), `DatasetProgress.kt`, `StorageJobs.kt`, `DeletionRepository.kt`, `StartupRecovery.kt`, `GreedyProperties.kt`, `application.yml` (`spring.task.scheduling.pool.size: 3`); tests `runs/{RunQueueTest,RunQueueIT}.kt`, `datasets/StorageRecoveryIT.kt`.

**Interfaces:**
- `GreedyProperties.Searches(atOnce: Int = 2, recheck = 1m)`.
- `RunQueue`:
  - `submit(owner, dataset: DatasetId, mode, heuristic): RunId`: inside `OwnerLocks`, throws `NotFound` (none, or being deleted), `NotReady` (the file was refused) or `LimitReached(WAITING_SEARCHES)`; then `dispatch()`.
  - `dispatch()`, synchronized: while fewer than `atOnce` runs are going, takes `runs.next()` and executes it on a pool of `atOnce` threads; again when a run ends.
  - `recheck()`, every minute and at the start: a run that is `RUNNING` in the database but not in this process is ended as `RunExecutor.recover` does; then `dispatch()`. This also ends a run whose last update failed because the database was away.
- `RunRepository.create` accepts a dataset in `UPLOADING`, `STORING`, `PREPARING` or `READY`. `next(): Run?` picks among `QUEUED` runs whose dataset is `READY`: first the owner with the fewest running, then the one whose last run started longest ago (never: first), then the oldest run.
- `DatasetProgress.failed` cancels the dataset's `QUEUED` runs in the same transaction, after the dataset's update, with `error_code` = the dataset's. `deleteUploading` deletes them with the dataset: `runs` refers to it, so today the deletion would fail.
- `datasets` does not depend on `runs`: `Ingestion` publishes the Spring event `DatasetReady(id)` after its transaction, and `RunQueue` answers it with `dispatch()`.

- [ ] **Step 1: Write the tests.**
  - `RunQueueTest` (fake executor): never more than 2 at once; a run that throws frees its place; `submit` from many threads starts each run once.
  - `RunQueueIT` (PostgreSQL, a gate instead of Spark): A queues 4, then B queues 1: with one free place B's comes before A's second waiting one. A search on a file that is still arriving waits while a later search on a ready file starts; it starts when the file is ready. A refused file cancels it with the file's code; an upload the client gives up, and an expired one, take it along. The 6th waiting search is refused. Queued runs start after a restart; a `RUNNING` row without a process becomes `FAILED` `interrupted` within a recheck.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(runs): queue searches, fairly across users`.

### Task 10: Stopping a search, and progress

**Files:** create `runs/GoingRuns.kt`; modify `RunQueue.kt`, `RunExecutor.kt`, `StoredInduction.kt`, `RunRepository.kt`, `DatasetDeletion.kt`; tests `runs/{GoingRunsTest,RunExecutorTest,RunExecutorIT}.kt`, `datasets/DatasetDeletionIT.kt`.

**Interfaces:**
- `GoingRuns`: the runs this process executes, registered before `RUNNING` is set. `stop(id): Boolean` marks one; `check(id)` throws `Stopped` for a marked one; every second the sessions of marked runs that are still going are interrupted again (`interruptAll`), because an interrupt that arrives between two operations stops nothing.
- `StoredInduction.induce(session, run, dataset, listener: RoundListener)` checks before writing the rules, before summarizing, and `RunExecutor` once more before `succeeded`. The listener checks after every round and stores the round's number: `RunRepository.progress(id, round)`, only while `RUNNING`.
- `RunQueue.stop(owner, id: RunId)`: `QUEUED` → `CANCELLED` in the database; going → `GoingRuns.stop`; ended → nothing. A stopped run ends as `CANCELLED` without rules, whatever exception the interrupt caused. A run that was complete first stays `SUCCEEDED`.
- `DatasetDeletion.request` publishes `DatasetDeleting(id)`, and `RunQueue` stops the dataset's running run, so the deletion no longer waits for its natural end.

- [ ] **Step 1: Write the tests.** `RunExecutorTest`: the mark is seen at each of the four checks; an exception after a mark means `CANCELLED`, without one `FAILED`; marked after `succeeded` changes nothing. `RunExecutorIT` (Spark): tic-tac-toe in mode `is` stopped after its first round is `CANCELLED` within 15 s with no rules and no Spark job left; stopped at 10 random moments of its run it is each time `CANCELLED` without rules or `SUCCEEDED` with all; the progress grows; a dataset deleted during a run is gone within 15 s.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(runs): stop searches and report their progress`.

### Task 11: Files, results and downloads

**Files:** create `web/{FileController,ResultController,Downloads,Texts}.kt`, `templates/{files,file,result}.html`; modify `DatasetRepository.kt`, `RunRepository.kt` (`find(owner, key: UUID)`, lists), `ExportService.kt`, `messages.properties`, `application.yml` (`spring.datasource.hikari.maximum-pool-size: 20`); tests `web/{FileControllerTest,ResultControllerTest,DownloadsTest,TextsTest}.kt`, `web/DownloadIT.kt`, `golden/EndToEndGoldenIT.kt`.

**Interfaces:**

| Route | Does |
|---|---|
| `GET /` | the user's files, newest first, each with its state and results |
| `GET /files/{key}` | one file: state or the reason it was refused, columns, rows, the form for a search, its results |
| `GET /files/{key}/original` | the file as uploaded, `application/octet-stream`, under its own name |
| `POST /files/{key}/results` (`mode`, `heuristic`) | starts a search; 303 to the result |
| `POST /files/{key}/delete` | deletes in the background; 303 to `/` |
| `GET /results/{key}` | progress in plain steps, or the statistics and the downloads |
| `POST /results/{key}/stop` | stops; 303 to the result |
| `GET /results/{key}/download?format=csv\|csvm\|rses` | the rules |

- A key that is not a UUID is 404. An unknown `mode`, `heuristic` or `format` is 400. A download of an unfinished result is 404. csvm without rules is 409 with a sentence, until registry #7.
- `Texts`: the sentence for every `UploadProblem` code, every run error code, every `Limit`, every heuristic, mode and format, from `messages.properties`. `UploadProblem.message()` stays for logs.
- Steps shown: "Waiting for its turn", "Waiting for your file", "Reading your data" (no round yet), "Finding rules" (from round 1), "Done: 42 rules found", "Stopped".
- `Downloads.send(owner, response, download)`: 5 at once (`greedy.downloads.at-once`), 2 per user; beyond that 503 with `Retry-After: 10`. Each holds a database connection for as long as the client reads. When writing fails half-way the connection is broken off, so that the browser does not keep a cut-off file as complete.

- [ ] **Step 1: Write the tests.**
  - Controllers with MockMvc: each row of the table, its errors, and that no page contains an internal word (`dataset`, `run`, `spark`, `job`, `queue` as whole words in the text).
  - `TextsTest`: every subclass of `UploadProblem` and every enum value has a sentence; hostile file and column names (`<script>`, `"><img src=x>`) come out escaped.
  - `DownloadIT` (real port): a download whose source fails after 1 MiB ends with an error at the client, not with a short file; the 3rd download of a user gets 503, and a place is free again after an aborted one; the original comes back byte for byte.
  - `EndToEndGoldenIT` goes through the login, `POST /files/{key}/results`, the result page and the download, byte for byte as before.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(web): add files, results and downloads`.

### Task 12: Deleting a user

**Files:** create `accounts/AccountDeletion.kt`; modify `AccountRepository.kt`, `UserController.kt`, `users.html`, `DatasetRepository.kt` (`markAllDeleting`), `DeletionJob.kt`, `StartupRecovery.kt`; tests `accounts/{AccountDeletionTest,AccountDeletionIT}.kt`, `web/UserControllerTest.kt`.

**Interfaces:**
- `POST /admin/users/{id}/delete` (`confirmation`): the name typed once more, or a sentence and nothing happens. Not the admin's own account; one working admin remains (Task 4's lock).
- `AccountDeletion.request(admin, id, confirmation)` sets `deleting` and raises `credentials_version`, which ends the sessions; then `advance(id)`.
- `advance(id)`, repeatable: marks all the user's datasets `DELETING`, stops their runs, submits them to `StorageJobs`, and deletes the `users` row once no dataset refers to it. Called by the request, by the event `DatasetDeleted(owner)` that `DeletionJob` publishes, at the start and every 5 minutes. A dataset inserted by a request that was already under way is caught by the next pass.
- The name is free again when the row is gone; until then the list shows "being deleted".

- [ ] **Step 1: Write the tests.** `AccountDeletionIT` (Spark): a user with a ready file, a running search, a waiting one and an upload under way is deleted: the next request of their session gets the login page; within 30 s no row, rule, large object or upload part of theirs is left, others' data is untouched, and a new user can take the name. With the storage executor held (`HandOverGate`) and a new context started, the deletion goes on. A wrong confirmation, the own account and the last admin are refused.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(accounts): delete a user with all their data`.

### Task 13: The authorization matrix

**Files:** create `security/AuthorizationMatrixIT.kt`; modify whatever it finds.

**Interfaces:** a table of every route × who asks: nobody, the owner, another user, an admin who is not the owner, a user with a temporary password. The routes come from `RequestMappingHandlerMapping`; a route without a line in the table fails the test, and so does a line without a route.

- [ ] **Step 1: Write the test.** Expected answers: nobody → 302 to `/login` (401 for uploads); another user and an admin → 404 on every `/files`, `/results` and `/uploads` route, with the same body as for a random key; a user → 403 on `/admin/**`; a temporary password → 302 to `/account/password`. After every refused request the owner's data is unchanged. Every POST, PATCH and DELETE without a CSRF token is refused.
- [ ] **Step 2: Run.** Expected: PASS where the earlier tasks are right. Prove that it can fail: add a route in the test sources, and take the owner out of one repository call; both must turn it red; undo both.
- [ ] **Step 3: Run** `make audit` and `make trivy`; report what this phase's dependencies added.
- [ ] **Step 4: Commit** `test(security): pin who may use which route`.

### Task 14: Docs and final verification

**Files:** create `docs/plans/phase-5-notes.md`; modify `PLAN.md`, `README.md`, `AGENTS.md`, `docs/operations.md`, `golden/README.md`.

- [ ] **Step 1: Docs.** `phase-5-notes.md`: what was built, decisions, measurements, open points for Phase 6 (the design of the pages; tus-js-client with chunks of at most 64 MB, the `X-CSRF-TOKEN` header and 401 handling; the import hint for spreadsheets that split at `;`). `PLAN.md`: tick Phase 5, the accounts, keys, limits and queue as built, registry #6. `AGENTS.md`: the first login, the new scopes, settings and tests. `operations.md`: the first admin, what to do when its password is lost, the limits and their disk, what a restart does to sessions and searches.
- [ ] **Step 2: Final verification,** each in its own invocation: `make clean build`; `make test-it`; `make golden` with 0 failures; `make lint`; `make coverage`; `make acceptance`, then `make spark-down db-down`; `make up`, then sign in with `curl` as `admin`, create a user, and `make down`. `git diff <start> -- golden/inputs` is empty. No orphaned `caffeinate`, no `greedy-` containers.
- [ ] **Step 3: Commit** `docs(plan): record Phase 5`.
