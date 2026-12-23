# Phase 5 notes: what was built, measured and decided

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB) for the Testcontainers runs. Task numbers refer to `docs/plans/phase-5.md`.

## What was built

| Task | Commit | What |
|---|---|---|
| 1 | `c6c513c` | Registry #6: CSV cells quoted as RFC 4180 says |
| 2 | `658de7b`, `b843b46` | Deferred minors of Phase 4: a header that is not UTF-8 is refused as such, uploads with an unreadable `info` file are cleaned up, the Spark password stays out of `toString`, the original of a file being deleted cannot be opened |
| 3 | `a92f8d6` | `make deps-updates`: one short table, Docker images included |
| 4 | `9d127b7`, `b54da1f` | Spring Boot 4.1.4; accounts, password rules, throttled logins, the first admin; migration V3 |
| 5 | `dd0432b` | Login for everything but health, CSRF tokens, security headers, allowed host names; uploads get their route |
| 6 | `be8d0a6`, `63a2de9` | A session ends when its account changes; temporary passwords have to be changed first |
| 7 | `5b2ad21` | User management for admins |
| 8 | `5bbed7d`, `0e30d60` | Limits on files and storage per user |
| 9 | `eb26089` | The queue: 2 searches at once, users take turns; a search may wait for its file |
| 10 | `854f158` | Stopping a search, progress |
| 11 | `897e1a8` | Pages for files and results, downloads |
| 12 | `2586c7a` | Deleting a user with all their data |
| 13 | `e68b051` | `AuthorizationMatrixIT` |
| Review | `f3b8701`, `396d546`, `b3ba382`, `f2118ab` | Fixes of the final review (below) |

## Routes

| Route | Who | What |
|---|---|---|
| `GET /login`, `POST /login`, `POST /logout` | everyone | |
| `GET`, `POST /account/password` | signed in | the only page with a temporary password |
| `GET /` | signed in | the user's files, newest first, with their results |
| `/uploads`, `/uploads/{id}` | signed in, the owner | tus 1.0; the answer to the creation names the file in the header `Greedy-File` |
| `GET /files/{key}`, `GET …/original`, `POST …/results`, `POST …/delete` | the owner | |
| `GET /results/{key}`, `GET …/download?format=csv\|csvm\|rses`, `POST …/stop` | the owner | |
| `GET`, `POST /admin/users`, `POST …/{id}/password`, `…/disable`, `…/enable`, `…/delete` | admins | |
| `GET /actuator/health` | everyone | |

Someone else's file, result or upload gets the same answer as one that does not exist, for admins too. Without a login a page leads to `/login`; a script (an upload, or a request with `HX-Request: true`) gets 401 without a body.

## How it works

- **Sessions.** They live in the app's memory and end after 2 hours without a request, or with the app. `AccountFilter` reads the user's row on every request and compares `credentials_version`, which goes up with a new password, when the account is disabled and when it is deleted. Whoever changes their own password keeps the session they did it in; their others end.
- **Logins.** The attempt is counted before the password is checked, so parallel attempts do not get around the lock. An unknown name costs as much time as a known one.
- **Limits.** Creating a file or a search holds the owner's advisory lock (`OwnerLocks`), so two requests cannot both take the last place. A file counts with the length it announced; a chunk that does not say its length is refused, because it could go past that.
- **The queue** is the rows of `runs` in `QUEUED`. The next search is of the user who has the fewest going and, among those, has waited longest since their last start. A search on a file that is not ready takes no place. A file that is refused cancels the searches waiting for it, with its reason.
- **Stopping.** The request marks the run. From then on Spark is interrupted every second until the run has ended, because an interrupt between two queries is lost; the engine checks the mark after every round, and `RunExecutor` before each later step. The change to `SUCCEEDED` is conditional on `RUNNING`, so a search is stopped or complete, never both.
- **Deleting a user.** `users.deleting` is set first, which ends the sessions. The files go through the background deletion of Phase 4, which stops their searches now; `DatasetDeleted` then removes the account with the last of them. `AccountDeletion.recheck` runs at the start and every 5 minutes.
- **Downloads.** 5 at once, 2 per user, because each holds a database connection for as long as its client reads. The pool has 20. A source that fails half-way breaks the connection off, so a browser reports an error instead of keeping a short file.

## Measured

| What | Result |
|---|---|
| Stopping a search (`RunStopIT`, 13 moments spread over a search of about 1.6 s) | 9 stopped without rules, 4 complete with all their rules; the end came within about 1 to 2 s |
| Deleting a file during its search | gone after about 4 s, the search's start included |
| Deleting a user with a search going, one waiting and an upload arriving (`AccountDeletionIT`) | gone after 1.1 s |
| The app's unit tests and checks (`:app:build`) | 20 to 40 s |
| All integration tests of the app | 3 min 27 s |

### Final verification

On `f2118ab`, except `make golden`, which ran on `e68b051`: the commits between change nothing it tests.

| Command | Result |
|---|---|
| `make clean build` | passed in 206 s, 489 tests |
| `make test-it` | passed in 317 s, 259 tests |
| `make golden` | passed in 461 s, 2,462 cases |
| `make lint`, `make coverage` | passed; the app's unit tests cover 98.9 % of the lines and 92.2 % of the branches |
| `make acceptance` | the engine passed; the app's part failed once and passed after the fix below |
| `make up`, `make smoke` | failed once and passed after the fix below |
| `git diff 36d1d34 -- golden/inputs` | empty |

Two things came to light only here:

- **No search worked in the app's container.** The buildpack shares out the container's 1 GB and leaves Java 10 MB of direct memory; Arrow in the Spark client takes at least 24 MB, and says that it has no access to `sun.misc.Unsafe`. Gradle's test JVMs have no such limit, and until now nothing had searched in the container. The image now gives it 128 MB (`app/build.gradle.kts`), the reserve for threads is smaller instead (`compose.yaml`), and `make smoke` tries the container as a user would.
- **`StackAcceptanceTest` ran its searches past the queue,** so the check for abandoned searches, once a minute, ended one of them. The test now registers them as the queue does; it passed with that check every 5 seconds.

## Security scans

- `make audit`: nothing in the app's 277 packages. The 85 findings are in `spark-rules` (62, libraries of Spark that are on its test classpath), `test-support` (20) and `build-logic` (3); none of them is shipped with the app.
- `make trivy`: nothing in the Ubuntu packages of `greedy-app:dev`. In its Java libraries 14 findings (each listed twice), one of them critical: Netty 4.2.13, Guava and JLine, all brought or repackaged by the Spark Connect client 4.3.0. The app uses them as a client of its own Spark server only and opens no Netty port. `greedy-spark` and `postgres:18.6` have findings in their Debian and Ubuntu packages; both are reachable from this machine only.

## Decisions taken during the work

Beyond the owner's decisions at the top of the plan:

- **Registry #6** quotes and changes nothing else. A value that a spreadsheet takes for a formula stays as it is, in quotes; a reader set to split at `;` does not look at the quotes (open point below).
- **Default admin.** `admin`/`admin` works until it is changed, with a warning at every start (the owner's decision, 2026-10-27). The first admin is not forced to change it.
- **`OPTIONS /uploads`** is answered by Spring, not by tus: tus-js-client does not ask.
- **After a login** the address of the page asked for ends in `?continue`; Spring Security 7.1 cannot turn that off.
- **A POST may carry `X-HTTP-Method-Override`** for tus, a GET may not: it would delete an upload without a CSRF token.
- **`greedy.searches.at-once: 0`** starts no search. The tests use it, because their contexts share a database.
- **A search runs on a daemon thread of its own,** so it does not keep the app from stopping; the next start fails it as `interrupted`.
- **While Spark cannot be reached** a search tries again for a minute and then fails; the client's default is about ten.
- **An error page** may show a sentence of its own for its status (`Problems`), for example that there are no statistics to save.

## Final review

By a fresh reviewer (Opus 5.6) on `36d1d34..e68b051`: "With fixes", nothing critical, no way found to reach another user's data. Each fix has a test that failed before it, except the time zone, which the check of the running stack covers.

| Finding | Fix |
|---|---|
| 1. A browser asks for `/favicon.ico` by itself, which replaced the page asked for: the first login ended at an error page | `f3b8701`: only the addresses of pages are remembered |
| 2. "No rules, because the last column has the same value in every row" was often false: rows that agree in all other columns are merged first | `396d546`: a sentence that is true in both cases |
| 3. With Spark away, a search and its Stop waited 10 to 30 minutes and kept their place in the queue | `b3ba382`: a search gives up after a minute (`greedy.spark.retry-for`), at once when it is to stop |
| 4. A search in a file that had just been refused ended at an error page | `396d546`: it leads to the file, which says why |
| 5. A login page left open for 2 hours swallowed the login without a word | `f3b8701`: `/login?expired` says so |
| 10. Under `make up` the pages showed UTC | `f2118ab`: the Makefile passes the machine's time zone |

Not confirmed: 7, that the 401 for a large chunk may get lost because Tomcat reads only 2 MB of a refused request. A chunk of 32 MB got its 401 in a test with Java's client. A browser may behave differently, so Phase 6 tests it with one.

Deferred minors, all in the plan of Phase 6:

- 6: a file over 4 GB is refused with the status 413 but without a sentence.
- 8: the session cookie is called `JSESSIONID`; another Java app on `localhost` would overwrite it and log the user out.
- 9: a header with several empty names is refused as having the duplicate name “”.

What the reviewer set aside, and why it stands:

- One user may have both places of the queue for hours: the owner decided on 2 at once; the next free place goes to someone else.
- Waiting searches of a disabled user still start: the owner's decision keeps started ones going, and results are there again once the user is enabled.
- A refused file counts with its announced size until its owner deletes it; it can be deleted at once.
- A single result cannot be deleted, only the file with all of them: no route was planned. A question for Phase 6.
- A download that has started goes on after a logout or a deletion.
- Originals are sent without their size, so a browser shows no percentage.

## Open points for Phase 6

- The design of the pages. They are plain HTML now and do not refresh: a result page shows how far the search was when it was opened.
- Uploading in the browser: tus-js-client sends the token of `<meta name="csrf-token">` as `X-CSRF-TOKEN`, uses chunks of at most 64 MB, so that every chunk keeps the session alive, and on 401 leads to the login and resumes from the offset. A refused upload answers 413 with the sentence as plain text.
- The header `Greedy-File` leads from an upload to its page, where rules can be asked for while the file is arriving.
- A hint next to the CSV downloads for spreadsheets that split at `;` (Excel with Polish settings): import the file with the comma as separator. Otherwise a value such as `x;=1+1` becomes a formula. A line `sep=,` or an `.xlsx` download would do it without the user's help.
- Content-Security-Policy: `default-src 'none'`, with scripts, styles, images and connections from the app itself only. The libraries have to work with it.
