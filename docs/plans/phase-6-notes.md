# Phase 6 notes: what was built, measured and decided

Measured on the owner's MacBook (Apple Silicon, JDK 21.0.13), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB). Task numbers refer to `docs/plans/phase-6.md`.

## What was built

| Task | Commit | What |
|---|---|---|
| 1 | `ecc6645` | htmx, tus-js-client, Tailwind and daisyUI in the build; tests in a real browser |
| 2 | `99344c4` | The design, light and dark |
| 3 | `9935f5c` | Polish and English |
| 4 | `2afafbf` | Uploading in the browser |
| 5, 6 | `3a8185a` | The pages of files and results, which follow a search by themselves |
| 7 | `f3d90e1` | The rules of a result, sorted, searched and paged; migration V4 |
| 8 | `1ef86e7`, `0b3c5d1` | Comparing the results of a file |
| Owner's requests on the way | `fec396f`, `34846d0`, `b23a2d7` | Headings in faces that have the Polish letters; the rules of a result before its numbers; what stands one under another lines up |
| 9 | `8454e40` | The help page |
| 10 | `46080df`, `cddb5b9`, `47ba892` | A session cookie with a name of its own; plainer sentences about files; `JourneyIT`, the whole way with the keyboard only |
| Review | `dae709a` | Fixes of the final review (below) |

## Routes that are new or changed

| Route | Who | What |
|---|---|---|
| `GET /` | signed in | a file, what to look for, "Find rules" (was the list of files) |
| `GET /files` | signed in | the user's files, newest first, with their results |
| `GET /files/{key}?columns=all` | the owner | all columns instead of the first 20 |
| `GET /files/{key}/compare` | the owner | the finished results side by side |
| `GET /files/problem?code=&args=` | signed in | the sentence for a problem that the browser has found in a file |
| `GET /results/{key}?sort=&column=&text=&after=` | the owner | 50 rules from there on; `stopping` is for the page itself |
| `POST /settings` | everyone | language and appearance, each in a cookie for a year |
| `GET /help` | signed in | how it works |

## How it works

- **Styles.** Tailwind's standalone program builds `app.css` from `app/src/main/styles/app.css` and the class names in the templates and scripts, with daisyUI as a plugin file. Gradle fetches both from their GitHub releases and checks their SHA-256. No Node.js on the host.
- **Libraries in the browser.** htmx and tus-js-client are copied out of their WebJars to `/assets` at build time. The security policy of Phase 5 is unchanged: no script or style in a page, no `eval`; htmx has both switched off.
- **Uploading.** `csv.js` reads the first megabyte as the server will and refuses only what the server refuses too (`CsvPreviewIT` sends every refused golden file through both). `upload.js` sends parts of 32 MB (`greedy.uploads.chunk-size`), pauses when the connection or the login is lost, and goes on with the same file after a reload.
- **Pages that change.** What may still change is one element, `#live`, which asks for itself every 2 seconds while a file is arriving or a search is waiting or going, and stops when nothing is. Forms and dialogs are outside.
- **The rule table.** A page of rules begins after the last one of the page before (`after=<coverage or length>.<id>`), so a late page costs what the first does.
- **Languages.** `messages.properties` and `messages_pl.properties`; the help page has a template for each language. The language is the cookie's, otherwise the first of the browser's that the app speaks. The files with rules are the same in both.
- **The help page's example** is a file of eight days (`example-en.csv`, `example-pl.csv`). `HelpExample` knows a rule by a row and its columns and computes the rest; `HelpIT` compares all of it with what the app finds.

## Tests in a browser

Chromium runs in a container (`greedy-browser:<version>-test`, built from Microsoft's Playwright image on first use) and reaches the app through Playwright. Every browser test fails on anything a page reports as an error, so also on what the security policy blocks. `PagesIT` opens every page at 375 and 1,280 pixels, light and dark, in both languages, and checks its width, the names of its controls, the contrast (WCAG 2.1 AA), the way of the keyboard and that no text mixes typefaces. It leaves a picture of each page in `app/build/pages`.

`alignment-checks.js` measures in the same test, to a pixel, what stands one under another: edges in a sheet are the same or at least 20 pixels apart, the header and the tables end where the page does, numbers end under their heads, the decisions of listed rules stand in a column, the lines between rows are straight, and links side by side do not touch. It does not see what a style draws before or after an element (`::before`), nor whether a page looks good; that is what the pictures are for.

## Measured

| What | Result |
|---|---|
| The rule table on 1,000,000 rules (PostgreSQL 18.6 with the stack's memory): any page, by coverage or by length | under 5 ms |
| … a search for a text that is nowhere | 0.55 s; for one column 0.18 s |
| … writing them, before and after V4 | 2.6 s and 5.4 s |
| … their size on disk, before and after V4 | 180 MB and 352 MB |
| All checks and tests of the app (`:app:build :app:integrationTest`) | 6 min 15 s to 7 min 41 s |

A trigram index was planned for the search if it took more than a second; it does not.

## Final verification

On `f31f261` (2026-12-26), with the documents and the new check in `make smoke` (the page's styles and scripts) still uncommitted. Steps that do not depend on each other ran at the same time; the whole took 26 minutes.

| Command | Result |
|---|---|
| `make clean build` | passed in 213 s, 590 tests |
| `make lint`, `make coverage` | passed; the app's unit tests cover 98.4 % of the lines and 91.6 % of the branches |
| `./gradlew --continue integrationTest :spark-rules:golden` (`make test-it` and `make golden` in one call) | passed in 739 s: 320 integration tests, 2,462 golden cases |
| `make acceptance` | passed in 747 s |
| `make up`, `make smoke` | passed |
| `git diff 565939c -- golden/inputs` | empty |

`build` stays a call of its own: with a coverage report among the tasks, scoverage instruments every test task, golden included.

The way of `JourneyIT` was also gone by hand in a browser, in the app's container: a new user, the first login with a new password, a file, its rules, sorting, Polish and English, dark, and deleting the user. The three files saved there are equal to the golden ones, and the browser reported no error. The pictures of the pages for users, a file, and a paused and a refused upload were looked at; nothing had to be changed.

## Security scans

`make audit` has 87 findings, none in the app's 286 packages; `make trivy` has 33 in the app's image, all in libraries that Spark's client brings and in a helper of the buildpack. Every finding of both is assessed in the [register of vulnerabilities](../vulnerabilities.md): none is worse than `low` for the app as it runs today.

## Decisions taken during the work

Beyond the owner's decisions at the top of the plan:

- **Faces.** Headings are in Iowan Old Style (macOS), Sitka Text (Windows) or Georgia. Charter, the first choice, lacks ą, ę, ń, ś, ź and ż on macOS, and a browser then mixes two faces in one word. Seen on macOS; Windows is not checked. The browser of the tests has the Liberation faces.
- **Libraries at `/assets`,** copied out of the WebJars at build time, instead of `/webjars/**`: nothing else of the jars can be reached.
- **One order for equal rules:** by `id`, newest first, so that a late page among many equal rules is found through the index.
- **A comparison takes the newest result of each search.** The same search finds the same rules, so an older one adds nothing.
- **The help page has an example file for each language,** and its links from the upload page open a new tab, so that a file on its way is not lost.
- **Sizes** are "4 GB" and "1.5 MB", and below 1 KB "51 B", in both languages.
- **The browser may name another problem than the server** when a file has two, because the server reads ahead. Both refuse it.

Cleared from Phase 5: the 401 for a part of 32 MB reaches the browser (`JourneyIT`, Chromium; Firefox and Safari are not tested).

## Final review

By a fresh reviewer (Opus 5.6) on `565939c..47ba892`: "With fixes", nothing critical, no way found to another user's data, the security policy unchanged, and `csv.js` agreed with the server on 150,000 generated files. All fixes are in `dae709a`, each with a browser test that failed before it, except the texts, the ids and the format of a number.

| Finding | Fix |
|---|---|
| 1. The upload tried again after answers that cannot change (413, 404): a limit was told after 9 seconds, a file deleted meanwhile came back, one refused for its header was sent five times | a refusal ends the upload; a file that is gone leads to its page |
| 2. Continue sent a file that had already arrived once more | it only repeats the search that was asked for |
| 3. A search in a file refused after it had arrived said "Something went wrong" | it leads to the file's page, which has the reason |
| 4. "The search begins as soon as the file has arrived" stayed for the next file | gone with the file |
| 5–7. A needless question when leaving; a late verdict hid the next file; a server that is away counted as logged out | fixed with them |
| 9, 17. Long values were not cut in the preview; "1.5 h" in Polish | 200 letters, as in the rule table; "1,5 h" |
| 11, 14. Links lost the keyboard's focus every 2 seconds; no links to the help on formats, results and refused files | ids; links |
| 12, 18. The help was wrong about empty decisions and ties; the versions table named an unused library | corrected |

Deferred minors:

- 8: when the page is closed while the server is still storing a file, choosing the file again shows "The file has arrived" with "Find rules" disabled. The file is under "Your files".
- 10: of repeated column names only the first three are named, and nothing says that there are more.
- 13: whoever opens the help page without a login lands on the first page after it.
- 15: a screen reader may read out percentages without pause, and is not told when the rules are replaced. Not verified with one.
- 16: "More rules" does nothing, and says nothing, when the connection is lost or the server fails.

What the reviewer set aside, and why it stands: two tabs that send the same file (the server's lock keeps the data right), names of unfinished uploads in the browser's storage (resuming needs them), an error page after switching the language on one that answered a form, a temporary password that is gone after a switch (the page says it is shown once), a second search after a resumed upload, files with thousands of columns searched for every column (not measured).
