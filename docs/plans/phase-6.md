# Phase 6: Frontend — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** approved by the owner on 2026-12-23, to be executed in the session itself with one review at the end, as Phases 4 and 5. No code before Phase 5 is closed.

**Goal:** Turn the plain pages of Phase 5 into an app one can use without instructions: choose a file, see what is in it, click "Find rules", watch the progress, read the rules and save them.

**Architecture:**
- **Pages stay on the server.** Thymeleaf renders whole pages. Where a page changes by itself, htmx asks for the same page again and swaps one part of it (`hx-select`), so there are no fragment routes, no JSON API and nothing new to protect.
- **One script of our own per job,** as plain JavaScript modules without a build step: reading the start of a file (`csv.js`), uploading (`upload.js`).
- **Styles** are built from the templates by the Tailwind program, which Gradle downloads and runs. No Node.
- **The rule table** is a server-rendered table that pages by position (keyset), backed by indexes.

**Tech Stack:** htmx 2.0.11 and tus-js-client 4.3.1 (WebJars); Tailwind CSS 4.3.5 (standalone program) with daisyUI 5.8.3; Playwright 1.66 for Java with Chromium in Docker, for tests only. Everything else as in Phase 5.

**Spec:** `PLAN.md`: UI (Option B) with its user experience principles and screens; Phase 6. Also `docs/plans/phase-5-notes.md`, Open points for Phase 6.

## Owner decisions

Decided on 2026-12-23; the owner changed 6 and 7, added 8 and accepted the rest as proposed:

1. **Fewer libraries than `PLAN.md` proposes: no Alpine.js, Tabulator or ECharts.**
   - Tabulator pages by number ("page 7 of 40,000"), which needs a count and large offsets; `PLAN.md` asks for paging by position because of runs with a million rules. A plain table with htmx does that, works with the strict Content-Security-Policy and can be read by a screen reader.
   - A comparison has at most 10 results of one file. That is a table with bars, drawn by the server as SVG.
   - What Alpine.js would do (preview, upload progress) is in the upload script anyway; dialogs are the browser's own `<dialog>` and `<details>`.
2. **htmx 2, not 4.** Version 4.0.2 is out; it swaps error answers into the page and inherits attributes differently. `PLAN.md` names 2, and the pages use little enough of it to change later.
3. **Gradle downloads the Tailwind program:** `tailwindcss-macos-arm64` (84 MB, or the Linux build of about the same size) and `daisyui.mjs` from their GitHub releases, version and SHA-256 written in the build, kept under `~/.gradle`. The alternative without a downloaded program is Bootstrap 5.3 as a WebJar, which looks more ordinary.
4. **The test browser runs in Docker:** the image `mcr.microsoft.com/playwright:v1.66.0-noble` (about 1 GB to download) and the library `com.microsoft.playwright` (231 MB, tests only). Nothing is installed on the Mac.
5. **The upload starts as soon as the file is chosen** and has passed the first checks. "Find rules" can be clicked at any time; "Choose another file" removes the one that is arriving.
6. **The interface is in Polish and in English (owner).** It speaks the browser's language, English when that is neither, and has a switch in the header, on the login page too. The files with rules are the same in both languages.
7. **The look: a light and a dark style (owner),** as the system says, with a switch in the header. One accent colour, system fonts, no pictures. Screenshots of the login, the upload and a result go to the owner after Task 2 and Task 6; the work does not wait for an answer.
8. **A help page in the application (owner, added on 2026-12-23)** explains rules, the file to upload, the choices, the results and the formats (Task 9).

Choices within "Left to the builder":
- `/` becomes the upload page and the files move to `/files`. After a login one lands on the upload.
- Pages that wait for something ask every 2 seconds and stop asking when it is over.
- The rule table shows 50 rules at a time, the ones that cover most rows first. It sorts by coverage and by length, and searches for a text in the predicted value or in a value of a condition; with rules for every column it also filters by column.
- The language and the style are kept in two cookies, not in the account: the login page needs them as well, and they fit the device.
- Polish sentences avoid forms that depend on a number ("Znalezione reguły: 42"): Java's messages know no Polish plurals, and a library for them would weigh more than it gives.
- Results are compared within one mode: rules for the last column and rules for every column are different questions.

## Global Constraints

- **The Content-Security-Policy of Phase 5 stays as it is:** `default-src 'none'`, everything from the app itself, no inline script or style, no `eval`. A library that cannot live with it is not used.
- **Without JavaScript** everything works but uploading and the pages that refresh themselves.
- **No internals for users,** in scripts, titles and `aria-label`s too (`InternalWords`). All sentences come from `messages.properties` and `messages_pl.properties`, written together from Task 3 on; a script gets its sentences from `data-` attributes.
- **Accessible:** every control works with the keyboard and has a label, changes are announced (`role="status"`), contrast meets WCAG 2.1 AA in both themes, nothing is said by colour alone.
- **Text from files is text:** `th:text` in templates, `textContent` in scripts; `th:utext` and `innerHTML` with data are not used.
- **Ownership and routes:** every new route gets its line in `AuthorizationMatrixIT`; static files are the only addition to what a stranger may read.
- **`spark-rules` and `golden/` stay as they are.** Migrations are added, never edited: this phase adds `V4__rule_listing.sql`.
- **Coverage** as before; what runs in the browser is covered by the browser tests.
- **Versions** of Tailwind, daisyUI, the WebJars and the Playwright image are in `gradle/libs.versions.toml` or next to it, and `make deps-updates` knows them.
- Comments name no phases or tasks; commits as `AGENTS.md` says; long runs in the background with a log.

## Review Focus

1. **The session ends during a long upload** (the app restarts, the password is changed in another tab). Expected: the upload pauses and says so, one logs in again in another tab, clicks Continue, and it goes on from its offset with the new CSRF token.
2. **The page is closed during the upload.** Expected: the browser asks first; choosing the same file again goes on where it stopped, also for a search already asked for.
3. **A file the browser and the server judge differently** (a letter cut in half at the end of the part that was read, a quoted line break in the header, a header longer than the part). Expected: the browser never refuses a file the server would take.
4. **A result with a million rules, or with values of 10,000 letters.** Expected: the page opens in about a second and stays readable.
5. **A sentence that stays in the other language,** or loses its number: an error page, the answer of a refused upload, a reason stored with a file before the language was switched. Expected: everything on a page is in the language chosen now.
6. **Names and values made to break pages** (`<script>`, quotes, very long words, right-to-left letters) in the preview, which a script draws. Expected: text, inside its cell.

---

### Task 1: Styles, libraries and a browser for the tests

**Files:** create `app/src/main/styles/app.css`, `build-logic/src/main/kotlin/…/TailwindBuild.kt` (task type) with its test, `app/src/test/kotlin/org/kduda/greedy/app/{BrowserStack,LibrariesIT}.kt`; modify `app/build.gradle.kts`, `gradle/libs.versions.toml`, lockfiles, `SecurityConfiguration.kt`, `application.yml`, `layout.html`, `deps-updates`.

**Interfaces:**
- Gradle task `:app:styles`: downloads the two files once per version, refuses a wrong SHA-256, and writes `static/app.css` (minified) into the resources of the jar. Inputs: `app.css`, the templates, `static/**/*.js`. Up to date when none has changed; `bootRun` and `make image` contain its result.
- WebJars are served under `/webjars/**` without a version in the address (`webjars-locator-lite`). A stranger may read `/app.css`, `/js/**` and the two library files, nothing else under `/webjars/**`. Static files are cached by the browser and have a hash in their address, so a new version is seen at once.
- `layout.html` loads `app.css`, htmx (`includeIndicatorStyles: false`, `allowEval: false`, `selfRequestsOnly: true`, and `historyCacheSize: 0`, because it would otherwise keep copies of a user's pages in the browser's storage) and `app.js`, which puts the CSRF token into htmx's requests and leads to the login on 401.
- `BrowserStack.page(user?)`: a page of a shared Chromium in a Testcontainers container, which reaches the app under `localhost` (`exposeNetwork`). It collects every console error and CSP violation; a test fails if there is one.

- [ ] **Step 1: Write the tests.** `TailwindBuildTest`: a wrong checksum stops the build and leaves no file. `LibrariesIT`: a test page that polls with htmx and uploads 1 MB with tus-js-client works under the real policy with no violation; an inline script and an `onclick` on the same page do not run. `SecurityConfigurationTest`: who may read which static file.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS. Note the time the browser adds to `make test-it`.
- [ ] **Step 5: Commit** `build(web): build styles with Tailwind and test in a browser`.

### Task 2: The look, the login and the accounts

**Files:** modify `layout.html`, `login.html`, `password.html`, `users.html`, `error.html`, `app.css`, `messages.properties`; tests `web/PagesIT.kt`.

**Interfaces:** theme tokens (colours, spacing, type) for both styles in `app.css`; template fragments `field`, `problem`, `dialog` that the later tasks use; `POST /settings` (`theme` = `system`, `light` or `dark`), open to strangers, sets a cookie for a year and leads back to the page it came from (only an address of this app). The server writes the style into `<html data-theme>`, so a page never flashes in the other one. Use the skill `frontend-design` for the direction, once, before the first page.

- Users: a temporary password with a button that copies it; deleting in a `<dialog>`; a narrow screen shows the list as cards.

- [ ] **Step 1: Write the tests.** `PagesIT` opens every page in light and dark, at 375 and 1280 pixels: no horizontal scrolling, no control without a name, contrast ≥ 4.5 : 1 for text (computed in the page), focus visible with the keyboard.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS. Send screenshots to the owner.
- [ ] **Step 5: Commit** `feat(web): give the pages a design`.

### Task 3: Polish and English

**Files:** create `messages_pl.properties`, `web/Languages.kt` (the `LocaleResolver`); modify `Texts.kt`, `Readable.kt`, `Choices.kt`, `Problems.kt`, `UploadController.kt`, `layout.html`, `SettingsController.kt`; tests `web/{TextsTest,ReadableTest,LanguagesIT}.kt`.

**Interfaces:**
- The language of a request: the cookie, else the first of `Accept-Language` that is `pl` or `en`, else English. `POST /settings` takes `language` too.
- `Texts` and `Readable` take the language of the request instead of English: numbers as `1 234,5` and `1,234.5`, sizes and dates to match.
- What is stored stays a code with its arguments, so an old problem is shown in the language chosen now.
- `<html lang>` follows the language.

- [ ] **Step 1: Write the tests.** `TextsTest`, for both languages: the same keys with the same arguments, no sentence with a hole, no internal word (in Polish also `zadanie`, `kolejka`, `zbiór danych`, `tabela`, `baza danych`), and no Polish sentence equal to the English one but for names. `LanguagesIT`: a browser set to `de, pl;q=0.8` gets Polish; the switch works on the login page and lasts after the login; the error page, a refused upload and a file refused earlier speak the chosen language; the downloaded rules are the same bytes in both.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS. Send the Polish sentences to the owner as a list.
- [ ] **Step 5: Commit** `feat(web): speak Polish and English`.

### Task 4: Choosing and uploading a file

**Files:** create `templates/upload.html`, `static/js/{csv,upload}.js`, `web/UploadPageController.kt` (`GET /`); move the list to `GET /files`; tests `web/{CsvPreviewIT,UploadPageIT}.kt`.

**Interfaces:**
- `csv.js`: `preview(file: Blob): Promise<{columns: string[], rows: string[][]} | {problem: string, args: string[]}>`. It reads at most the first 1 MB, with the problem codes of `UploadProblem`, and reports only what the server would refuse too. Whatever it cannot decide from that part it leaves to the server.
- Tomcat reads only 2 MB of a request it refuses and then closes the connection, so a browser may see a broken connection instead of the 401 for a chunk (`docs/plans/phase-5-notes.md`, Final review). If the test shows it, `server.tomcat.max-swallow-size` becomes the size of a chunk. Also to check: whether tus-js-client starts a new upload when its `HEAD` gets a 401.
- `upload.js`: chunks of 32 MB, `removeFingerprintOnSuccess`, retries as tus-js-client does by default but never on 401 and 403. States: checking, sending (percent and time left), paused (Continue), refused (the sentence from the server's 413), done.
- After a 401 or 403 it asks for a page again and takes the new token from it; if that is the login page, it pauses and offers the login in a new tab.
- "Find rules" sends the form by `fetch` to `/files/{key}/results`, with the key from the header `Greedy-File`, and opens the address of the answer once the last chunk has been taken. A search refused by a limit says why and leaves the upload alone.

- [ ] **Step 1: Write the tests.**
  - `CsvPreviewIT`: every file of `golden/inputs` and every refused file of `UploadReaderTest` goes through `csv.js` and `UploadReader`: the same columns and first rows, and no problem in the browser that the server does not have. A file with `;` is told apart from one with a single column.
  - `UploadPageIT`: choose, see the preview, "Find rules" before the upload has ended, result; close and choose the same file again: it goes on from its offset; the session ends half-way: pause, login in a second tab, Continue; "Choose another file" removes the first; a file too large is refused before it is sent; hostile names in the preview.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(web): upload files in the browser`.

### Task 5: My files

**Files:** modify `files.html`, `file.html`, `Views.kt`; tests `web/{FileControllerTest,FilesPageIT}.kt`.

- The part of a page that may still change is one element with an id; it carries `hx-get`, `hx-trigger="every 2s"` and `hx-select` only while something in it is arriving, waiting or going. An open form or dialog is outside it, so refreshing never closes it.
- A file shows its columns (the first 20, the rest on demand), its results, the search form with the explanations, and deletion in a `<dialog>`.

- [ ] **Step 1: Write the tests.** The page asks again while a search waits and stops when it is done; a form that is half filled in survives a refresh; 5,000 columns do not flood the page.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(web): show files as they change`.

### Task 6: The result

**Files:** modify `result.html`, `Views.kt`, `messages.properties`; tests `web/{ResultControllerTest,ResultPageIT}.kt`.

- While it goes: the steps of `PLAN.md` as a list with the current one marked, how many conditions the rules have so far, and Stop. When it is done, the same address shows the summary, the downloads and the rules.
- Next to the CSV formats: how to import the file into a spreadsheet that splits at `;`.

- [ ] **Step 1: Write the tests.** From waiting to done without a reload; Stop from the page; a result without rules says why; a download refused because two are going shows its sentence.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS. Send screenshots to the owner.
- [ ] **Step 5: Commit** `feat(web): show how a search is going and what it found`.

### Task 7: The rule table

**Files:** create `V4__rule_listing.sql`, `export/RuleListing.kt`, `measure/RuleListingMeasurement.kt`; modify `ResultController.kt`, `result.html`; tests `export/RuleListingIT.kt`, `web/RuleTableIT.kt`.

**Interfaces:**
- `V4`: `rules.id bigint generated always as identity`; indexes `(owner_id, run_id, support desc, id)` and `(owner_id, run_id, length, id)`. Spark goes on writing the columns it writes now.
- `RuleListing.page(owner, run, columns, query: RuleQuery): RulePage`, with `RuleQuery(sort: COVERAGE | LENGTH, column: Int?, text: String?, after: Position?)` and `RulePage(rules: List<Rule>, next: Position?)`. `Position(value, id)` is part of the address and is checked like any other input.
- `GET /results/{key}?sort=&column=&text=&after=`: the same page; htmx replaces the table and keeps the address in step, so Back works and a view can be bookmarked.
- A rule reads "IF **age** is young AND **tears** is normal THEN **lenses** is soft", with its coverage and length. A value over 200 letters is cut, with the whole of it on demand.

- [ ] **Step 1: Write the tests.** Walking all pages gives every rule once, in either order, with equal values too; a search finds a text in the decision and in a condition, with `%` and `_` as ordinary letters; a broken position is a 400; another user's result is a 404.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement.**
- [ ] **Step 4: Measure** on 1,000,000 generated rules: the first page, a page in the middle, a search that finds nothing, and what the new column and indexes cost while Spark writes. Aim: a page within 100 ms, a search within 1 s. If a search takes longer, add a trigram index and measure again.
- [ ] **Step 5: Run** `make build`, `make test-it`, `make acceptance`: PASS. **Commit** `feat(web): list rules, sorted and searchable`.

### Task 8: Comparing results

**Files:** create `web/CompareController.kt`, `templates/compare.html`; modify `file.html`; tests `web/{CompareControllerTest,ComparePageIT}.kt`.

- `GET /files/{key}/compare`: the finished results of one file, by mode: number of rules, average length, average coverage, each with a bar on a scale that starts at zero. The numbers are always written; the bars are decoration for a screen reader. Linked from a file that has two or more finished results in one mode.

- [ ] **Step 1: Write the tests.** Averages weigh every rule the same, also over several columns; a result without rules is listed as such; one mode with a single result says what is missing.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 5: Commit** `feat(web): compare the results of a file`.

### Task 9: The help page

**Files:** create `templates/help/{page,en,pl}.html`, `web/HelpController.kt`, `static/assets/example.csv`; modify `layout.html`, `files.html`, `file.html`, `result.html`, both message files, `AuthorizationMatrixIT.kt`; tests `web/{HelpTest,HelpIT}.kt`.

A person who has never heard of decision rules can read it from top to bottom, and one who has finds a single answer in it (owner, 2026-12-23).

**Interfaces:** `GET /help`, for everyone who is signed in, linked in the header of every page. The text is one template for each language, not hundreds of messages. Every section has an address (`/help#formats`), the same in both languages, and the pages link to the section that explains them: the choice of a heuristic, a refused file, the formats, the numbers of a result.

Sections, in this order, with the contents always in view on a wide screen:

1. What the application does, in three sentences, and a small example file to save and try.
2. What a rule is: the example's table, and one rule built from it condition by condition, with the rows that are left after each. Coverage and length are explained there. What happens when rows contradict one another.
3. The file you upload: what it must look like, an example, how to save one from Excel; that numbers are compared as text, so a column of measurements needs ranges first; empty values; the limits; every reason to refuse a file with its remedy.
4. What to look for: the last column, or every column.
5. The heuristics: what each prefers, on the example's table; which to begin with.
6. The result: the numbers, the table of rules, comparing.
7. The formats, each with the example's rules as they are in the file, and which program reads it.
8. How long it takes, waiting, stopping, what is deleted and when, who sees what.
9. The words used, in alphabetical order.

- [ ] **Step 1: Write the tests.** `HelpTest`: both languages have the same sections, the same examples and no internal word; every heuristic, mode, format and reason to refuse a file is on the page, so a new one cannot be forgotten; the limits are the ones that are set. `HelpIT`: the example file goes through the application, and the rules, numbers and files on the page are what comes out; every link to a section leads to one; the page works at 375 pixels and with the keyboard, as in Task 2.
- [ ] **Step 2: Run.** Expected: FAIL. **Step 3: Implement. Step 4: Run** `make build`, `make test-it`: PASS. Review the text with the skill `design:ux-copy`; send screenshots to the owner.
- [ ] **Step 5: Commit** `feat(web): explain rules, files and formats on a help page`.

### Task 10: The whole way, and every sentence

**Files:** create `web/JourneyIT.kt`; modify `messages.properties`, `TextsTest.kt`, `StorageLimits.kt`, `application.yml`.

Deferred minors of Phase 5 that belong here: a file over 4 GB is refused with a sentence, as the other limits are; a header with empty names says that columns have no name; the session cookie gets a name of its own, because another app on `localhost` may also use `JSESSIONID`.

- [ ] **Step 1: Write `JourneyIT`:** an admin creates a user; the user logs in, changes the temporary password, uploads `public/lenses`, finds rules with the defaults, reads them, saves the CSV (byte for byte the golden file), compares two heuristics and deletes the file. Once in English and light, once in Polish and dark; with the keyboard only, and with no CSP violation anywhere.
- [ ] **Step 2: Review every sentence** in both languages with the skill `design:ux-copy`: what happened, what to do next, no internal words. A key that nothing uses fails `TextsTest`.
- [ ] **Step 3: Run** `make build`, `make test-it`: PASS.
- [ ] **Step 4: Commit** `test(web): walk the whole way through the app in a browser`.

### Task 11: Docs and final verification

**Files:** create `docs/plans/phase-6-notes.md`; modify `PLAN.md`, `README.md` (directories, versions), `AGENTS.md`, `docs/operations.md`.

- [ ] **Step 1: Docs,** with the measurements of Tasks 1 and 7 and the open points for Phase 7.
- [ ] **Step 2: Final verification,** each in its own invocation: `make clean build`; `make test-it`; `make golden` with 0 failures; `make lint`; `make coverage`; `make acceptance`; `make audit` and `make trivy`; `make up` and the way of `JourneyIT` by hand in a real browser. No orphaned `caffeinate`, no `greedy-` containers.
- [ ] **Step 3: Commit** `docs(plan): record Phase 6`.
