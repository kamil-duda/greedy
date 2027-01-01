# Phase 9: Security hardening and loose ends — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** approved by the owner on 2027-01-01 as proposed, to be executed in the session itself with one review at the end, as Phases 4 to 8. Open: whether the owner has RSES 2.2 (decision 9).

**Goal:** A script that talks to the app without its pages can neither stop it for everybody nor get an answer that no test knows, and whoever runs the app can read afterwards who signed in and what was refused.

**Architecture:** Nothing in how rules are found, stored or shown changes: no registry change, no golden file, no migration. The server gets smaller limits for what a stranger may send and for the sessions of strangers. A table of direct requests becomes a test. One class writes everything about accounts and refusals into the log, under a name of its own. The containers lose the rights they do not need, and only one of the five Spark services builds their image.

**Tech Stack:** as in Phase 8. No new library, no new image, nothing on the host.

**Spec:** `PLAN.md`: Phase 9, How a phase ends, Architecture (Security).

## What was found

Tried on 2027-01-01 with the app of `864090a` (heap 512 MB) on the local stack, by scripts that do not use the pages:

| What | Result |
|---|---|
| 200 forms to `/login` that never arrive in full, without an account | Nobody gets an answer until Tomcat gives up after 60 s: each holds one of its 200 threads |
| The same, each announcing 2 MB | The heap grows to 473 of 512 MB, because Tomcat makes room for the whole form at once |
| 1,000 connections with unfinished headers | Others are answered in 12 ms |
| Form of 3 MB, header of 9 KB, 150 headers | Refused: 413, 400, 400 |
| 60,000 requests for the login page without a cookie | Each makes a session that stays for 2 hours: 38 MB, at 5,900 requests a second. That fills the heap in about two minutes |
| Every route with ten methods, signed in | 405, 404 or 400 where a route does not have the method; no failure |
| About 150 altered parameters, ids, headers and tokens | One failure: a `multipart/form-data` request without a boundary gets 500. The app uses no such requests anywhere |
| Tokens of another user, of a stranger, from before the login | 403 |
| A line break in a parameter, to forge a line of the log | Spring takes it out |
| Containers without root, capabilities and a writable file system | PostgreSQL, Spark's master, worker and History Server start (without a search). `/tmp` has to allow programs, or Netty cannot load its library |
| One Spark service that builds the image instead of five | Three starts in a row leave all containers alone; built by each service as today, two of three starts replaced them all |
| Logs of the containers | No limit of size: Docker keeps them until the container goes |
| `app-volumes` | Uses PostgreSQL's image, which brings a volume of its own: `make down` leaves it behind, empty and without a name (seen with trial containers of that image) |
| `make docs-check` with a deleted file that git still has | `awk` stops at it: diagrams in files after it are not drawn, and the check passes. Links to the file are found |
| Help: equal rows count once | Already there, in both languages, since `8454e40` ("Rows that are the same in every column count as one") |

With a limit of 64 KB for forms and a timeout of 10 s, the same attack held the app for 10 s and the heap stayed at 85 MB. Virtual threads answered others during 200 unfinished forms, but not during 1,500.

## Owner decisions

Accepted by the owner on 2027-01-01 as proposed, except for the question in decision 9, which is still open:

1. **Limits of the server:** forms up to 64 KB (today 2 MB), 20 s without a byte end a connection (today 60 s), requests with `multipart/form-data` are not read at all. A script that keeps at it can still take all threads for as long as it runs. Only a limit per address would stop that, and you have ruled it out, because every client is on this machine.
2. **At most 50,000 sessions** (about 32 MB). When they are used up, a stranger gets 503, and who is signed in goes on. It ends when the sessions do, after 2 hours, or with a restart. Without the limit the app runs out of memory and stops for everybody.
3. **No virtual threads.** They raise the number of slow requests the app bears, but not by enough to matter, and they would take away the limits of Spring's own pools.
4. **The security log is part of the app's log,** under the name `security`, so that `docker-compose logs app | grep ' security '` shows it. No file of its own: it would need a place, rotation and rights. Like the rest of the log, it goes with the container at `make down`.
5. **Not in the security log:** a stranger who is sent to the login page, because every visit begins so, and a 404, because the app does not find out whether a key belongs to somebody else.
6. **Two exceptions for the containers.** Spark's worker keeps a writable file system, because its searches put gigabytes into `/tmp`, and in memory that would be too much. `app-volumes` stays root with the one right to change owners, because the app's image has no directory that the volume could take its owner from.
7. **Logs of containers:** at most 5 files of 10 MB each, for every service.
8. **The help does not mention files from before columns had kinds.** There are none: the database is new, and every file uploaded since 2026-12-26 has them. The point goes from `PLAN.md`.
9. **RSES itself:** I prepare the files and a list of what to look at, you open them (Task 6). Do you have RSES 2.2 on a machine? If not, the point moves to "Later".

## Global Constraints

- **No rule changes and no golden file changes.**
- **The app stays on `127.0.0.1`;** nothing here is for other machines (owner, 2027-01-01).
- **No limits per address and no softer lock of accounts** (owner, 2027-01-01).
- **No limits of memory or CPU for the Spark services** (owner, 2027-01-01).
- **No password, token, session id or unknown name as typed in any log line.**
- **Code and comments name no phases, tasks or plans.**
- **`make up` on today's `.env` and volumes starts without a manual step.**
- Every problem a user can meet has its sentence in both languages (`TextsTest`), without the words of `InternalWords`.
- Commits as `AGENTS.md` says; long runs in the background with a log.

## Review Focus

1. **Somebody pauses while the browser saves a large original,** or the disk stalls: the client reads nothing for 15 s. Expected: the download goes on. (Task 1)
2. **An upload stalls for longer than 20 s.** Expected: the page goes on by itself where the upload stopped. (Task 1)
3. **The stack of somebody who already has files,** started for the first time with the new `compose.yaml`. Expected: no error about rights, and the files are there. (Task 4)
4. **A search that needs much disk** on the worker, and a driver whose `/tmp` is in memory. Expected: the million rows of the benchmark pass, and the driver's `/tmp` stays small. (Task 4)
5. **A lock that ends while somebody types:** the right password after the lock. Expected: a login in the log, and no lock. (Task 3)

---

### Task 1: Slow, oversized and too many requests

**Files:** `app/src/main/resources/application.yml` (`server.tomcat`, `spring.servlet.multipart`), `GreedyProperties.kt` (`Web.maxSessions: Int = 50_000`); create `app/src/main/kotlin/org/kduda/greedy/app/security/SessionLimit.kt`; `docs/operations.md` (Limits); tests: create `app/src/test/kotlin/org/kduda/greedy/app/security/{SlowRequestsIT,SessionLimitIT}.kt`

**Interfaces:** `SessionLimit` is a configuration with a `WebServerFactoryCustomizer<TomcatServletWebServerFactory>`, which sets `ManagerBase.maxActiveSessions`, and a filter in front of Spring Security, which answers 503 when a session could not be made (`TooManyActiveSessionsException`, also as a cause).

- [ ] **Step 1: Failing tests, `SlowRequestsIT`** (`server.tomcat.connection-timeout=2s` in the test, sockets written by hand as in `LoginIT.raw`):
  - `a form larger than any the pages send is refused`: 65 KB to `/login` → 413
  - `forms that never arrive hold the app up only until their time is over`: 200 connections with `Content-Length: 100` and two bytes; `GET /login` is answered within 10 s
  - `a request in parts is no failure`: signed in, with the token, `Content-Type: multipart/form-data` without a boundary to `/files/{key}/results` → 400
  - `a download waits for a reader who pauses`: an original of 20 MB, read by a socket that stops for 1 s in the middle → complete, byte for byte
  - `an upload that stalls goes on by itself`: the page sends a file in chunks, the browser's container is paused for 5 s (`pauseContainerCmd`) and goes on → the file arrives, and nobody had to click
- [ ] **Step 2: Failing test, `SessionLimitIT`** (`greedy.web.max-sessions=3`): one user signs in; strangers ask for `/login` until one gets 503 with `Retry-After`; the user's `GET /files` is still 200; the log has no stack trace.
- [ ] **Step 3:** `application.yml`, each with a comment that gives the reason: `server.tomcat.max-http-form-post-size: 64KB`, `server.tomcat.connection-timeout: 20s`, `spring.servlet.multipart.enabled: false`. Then `SessionLimit`. Both classes pass.
- [ ] **Step 4:** `docs/operations.md`, Limits: a table of what the server allows, the values left at Tomcat's defaults among them (header 8 KB, 100 headers, 1,000 parameters, 200 threads, 8,192 connections), and what to do when newcomers get 503.
- [ ] **Step 5:** Commit `feat(security): bear slow forms and floods of sessions`.

### Task 2: Every route, called directly

**Files:** create `app/src/test/kotlin/org/kduda/greedy/app/security/{OwnThings,AlteredRequestsIT}.kt`; modify `AuthorizationMatrixIT.kt`

**Interfaces:** `OwnThings` takes `Things`, `thingsOf` and `state` out of `AuthorizationMatrixIT`, unchanged, for both classes.

- [ ] **Step 1:** Move the helpers; `AuthorizationMatrixIT` passes as before.
- [ ] **Step 2: `AuthorizationMatrixIT`, two tests more:**
  - `a method that a route does not have is refused and changes nothing`: for every line and every one of GET, POST, PUT, PATCH and DELETE that no line gives its path, with a token, as somebody who may use the path (the owner, or an admin under `/admin`) → 405; `TRACE` → 405; a made-up method → 400; `state(owner)` is the same after all of them. Left out are `/uploads`, where tus answers itself, and `POST /login`, which is Spring Security's.
  - `a token of somebody else does not count`: for every line that changes something, the token of another user, of a stranger, and the owner's own from before the login → 403, and nothing has changed.
- [ ] **Step 3: `AlteredRequestsIT`,** a table of path, form and expected status; after each line the page holds none of `LoginIT.INSIDES`, and at the end `state(owner)` is the same:
  - keys: not a UUID → 404; `%00`, `..%2f`, `;b=c` and `//` in the path → 400
  - results: `sort=x`, `sort=`, `column=x`, a `column` of 30 digits, `after=x`, `text=%ff` → 400; `column=-1`, `column=99999`, `text=%00`, a text of 7,000 letters → 200
  - search and download: `mode=x`, `mode=DT`, `heuristic=`, `format=CSV`, no `format`, `format` twice → 400
  - accounts, as an admin: `role=ROOT`, an id of 30 digits, `1.5` → 400; an id nobody has → 404; no `confirmation` → 400
  - `/files/problem`: no `code` → 400; an unknown code, `count=-1`, arguments of the wrong kind → 404
  - ways around `/admin`: `/admin/users/` → 403; `/help/..;/admin/users`, `/admin;x/users`, `/admin%2Fusers`, `//admin/users` → 400; `/ADMIN/users` → 404
  - uploads: `Upload-Length` of `-1` → 400, of `x` and of 30 digits → 411; `Upload-Offset` of `-1`, `x` and none → 409
- [ ] **Step 4:** Both pass. These are the answers of today, so a line that fails is either a mistake in the table or a bug; a bug gets its fix in this task. Commit `test(security): call every route directly`.

### Task 3: The security log

**Files:** create `app/src/main/kotlin/org/kduda/greedy/app/domain/SecurityLog.kt`; modify `LoginRepository.kt`, `PasswordCheck.kt`, `Accounts.kt`, `AccountDeletion.kt`, `Refusals.kt`, `SecurityConfiguration.kt`; `docs/operations.md`; tests: create `SecurityLogTest.kt`, `SecurityLogIT.kt`; modify `PasswordCheckTest.kt`, `AccountRepositoryIT.kt`, `AccountsTest.kt`

**Interfaces:**
- `LoginRepository.countAttempt(id: OwnerId): Attempt?` instead of `Boolean`; null while the account is locked. `class Attempt(val inARow: Int, val lockedFor: Duration?)`, from `update … returning`.
- `@Component class SecurityLog`, logger `security`, one function per row:

| Function | Level | Line |
|---|---|---|
| `signedIn(id)` | info | `Account 7 signed in` |
| `signedOut(id)` | info | `Account 7 signed out` |
| `wrongPassword(id, inARow)` | warn | `Account 7: wrong password, 3 in a row` |
| `locked(id, duration)` | warn | `Account 7 is locked for 60 s: wrong password, 5 in a row` |
| `refusedLocked(id)`, `refusedDisabled(id)` | warn | `Account 7: refused, it is locked` / `… it is disabled` |
| `unknownName()` | warn | `Refused a name that has no account` |
| `created(admin, id, role)`, `passwordReset`, `disabled`, `enabled`, `deletionAsked` (admin, id), `deleted(id)`, `passwordChanged(id)` | info | the sentences of today |
| `refusedToken(id?, method, path)` | warn | `Account 7: refused POST /files, the form has no valid token` |
| `notAllowed(id, method, path)` | warn | `Account 7: refused GET /admin/users, only for admins` |
| `refusedAddress(reason)` | warn | `Refused a request: host name not allowed` / `… address, header or method not allowed` |

  `path` is `requestURI`, which Tomcat takes only without control characters, cut after 200 characters. A stranger is `A stranger`. `refusedAddress` does not repeat what was sent.
- `refusedDisabled` is for the right password; a wrong one is `wrongPassword`, whatever the account's state.
- The check of the current password in `Accounts.changePassword` is no login: `PasswordCheck.check` stays for it, and `signedIn` is written by `PasswordLogin`.

- [ ] **Step 1: Failing tests:** `SecurityLogTest` holds every line above; `PasswordCheckTest` (with a mock of `SecurityLog`): the 3rd wrong password, the 5th, which locks, the right one while locked, a disabled account, an unknown name, and **the right password after a lock has ended**, which is no lock (Review Focus 5). `AccountRepositoryIT` gets the new type.
- [ ] **Step 2:** `Attempt`, `SecurityLog` and its use in the four account classes. The old lines go; none is written twice.
- [ ] **Step 3: Failing test, `SecurityLogIT`** (a list appender on the logger `security`): a form without a token, a user at `/admin/users`, a foreign host name, a logout. Each writes one line, and no line of all tests holds the password, the token, the session id or the name that was typed.
- [ ] **Step 4:** `Refusals` tells `CsrfException` from the rest; a `RequestRejectedHandler` and a logout handler in `SecurityConfiguration`. The answers stay as they are: 400 without a page for the firewall, as `LoginIT` checks.
- [ ] **Step 5:** `docs/operations.md`, a section on the log: how to see it, what is in it, what is not (decisions 4 and 5), and that the message about `GREEDY_ALLOWED_HOSTS` is the one on the host name. Commit `feat(security): log logins, locks and refused requests in one place`.

### Task 4: The containers

**Files:** `compose.yaml`, `docker/spark/Dockerfile`, `docker/stack/check.sh`, `docs/operations.md`, `docs/architecture.md` if a diagram shows what changes, `AGENTS.md` (the Gotcha on `make spark-up`)

- [ ] **Step 1: One builder.** `build: docker/spark` only at `spark-volumes`, `pull_policy: never` at the other four. `make spark-up` three times in a row: the ids of the containers are the same (`docker ps --format '{{.Names}} {{.ID}}'`). Then once more with a search going, which ends with its rules. Commit `build(make): leave running Spark services alone`.
- [ ] **Step 2: `spark-volumes` without root:** the Dockerfile makes `/opt/spark/events` for `spark`, from which a new volume takes its owner; the service loses `user: root`, `mkdir` and `chown`, and keeps deleting old logs. Try with a new volume and with one from before.
- [ ] **Step 3: A block for all services:** `cap_drop: [ALL]`, `security_opt: ["no-new-privileges:true"]`, `read_only: true`, and `logging` with driver `local`, `max-size: 10m`, `max-file: "5"`. On top of it:
  - `postgres`: `user: postgres`, tmpfs `/tmp` and `/run/postgresql:uid=999,gid=999,mode=2775`
  - Spark's master, Connect server and History Server: tmpfs `/tmp:exec`
  - `spark-worker`: `read_only: false`, with the reason
  - `app`: tmpfs `/tmp:exec`
  - `app-volumes`: the image `greedy-spark:4.3.0` instead of PostgreSQL's, `user: root`, `cap_add: [CHOWN]`
- [ ] **Step 4: `check.sh`, seen failing first** on a stack without these settings: a line per running service that it has no root user, no capability and a read-only file system, the worker without the last (`docker inspect`: `Config.User`, `HostConfig.CapDrop`, `HostConfig.ReadonlyRootfs`).
- [ ] **Step 5: With volumes that hold data** (Review Focus 3): `make up` from `864090a` in a clone under `COMPOSE_PROJECT_NAME=greedy-try`, upload a file, `make down`, then the new `compose.yaml` on the same volumes: the file is there and a search works. Afterwards only the `greedy-try_*` volumes are deleted.
- [ ] **Step 6:** `make up`, `make stack-check`, `make smoke`, `make acceptance`, and `make benchmark L=hardened CASES='1000000 rows'` (Review Focus 4): the same rule hashes, within 10 % of `docs/benchmarks/engine/after.json`. Right after it, `du -sh /tmp` in `spark-connect`. And 200 unfinished forms of 64 KB against the app in its container: it answers again after 20 s and has not been started anew. `hardened.json` is not kept.
- [ ] **Step 7:** `docs/operations.md`: how large the logs get, and that `docker-compose logs` works as before. Commit `build(make): run the containers without the rights they do not need`.

### Task 5: Loose ends

**Files:** `Makefile` (`docs-check`), `config/check-links.py`, `build-logic/src/main/kotlin/greedy.kotlin.gradle.kts`, `PLAN.md`

- [ ] **Step 1: `make docs-check`, seen failing first** in a clone: delete a Markdown file that comes before another with a broken diagram. Today the check passes. Then it names the deleted file (`docs/x.md: deleted, but still in git`), which alone is no failure, goes on with the others, finds the broken diagram and fails. The list of files comes from one place for both halves of the check.
- [ ] **Step 2:** `excludeTags("fixture")` and its comment go; `make build` runs as many tests as before.
- [ ] **Step 3:** `PLAN.md`: the two points on the help, one done since `8454e40`, one dropped (decision 8). Commits `build(make): check the documents after a deleted one too` and `build: drop a test tag that nothing uses`.

### Task 6: A rule set in RSES itself

**Files:** `docs/plans/phase-9-notes.md` (new)

- [ ] **Step 1:** In `build/rses/` (out of git): a small table with Polish letters, a name with a space, a numeric column with decimals, and a missing value, as `.tab`; its rule set from M in `dt` mode, and the zip from `is` mode, both downloaded from the running app.
- [ ] **Step 2: For the owner,** a list of what to do and what should be seen: both files open without a message; the number of rules is the one on the page; names, letters and decimals are right; classifying the table with its own rules gets every consistent row right.
- [ ] **Step 3:** What was seen goes into the notes. A difference is a bug of the export: a failing test in `RsesRuleSetTest` first, then the fix.

### Task 7: The end of the phase

- [ ] **Step 1:** `make audit`, `make trivy`, `make sast`, next to each other; registers up to date.
- [ ] **Step 2:** One review of the whole phase by a fresh reviewer; fixes.
- [ ] **Step 3:** `make verify` once after the last change, and `make docs-check`. No `make golden`: the engine does not change.
- [ ] **Step 4:** Notes, `PLAN.md` (Architecture, Security: the limits and the log), `AGENTS.md`, `make down`.
