# Phase 7, part 1: RSES files, missing values, leftovers of Phase 6 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** approved by the owner on 2026-12-26 as proposed, to be executed in the session itself with one review at the end, as Phases 4 to 6.

**Goal:** Rules leave the app as complete RSES files, data comes in from RSES files, missing values mean the same everywhere, and what Phase 6 put off is done.

**Architecture:**
- **What a value is** (missing or not) is decided in `spark-rules`, first in the reference implementation, then in the engine. The app uses the same list of words.
- **What an RSES file needs to know about a column** (number or text, digits, letters) is found while the rows are read in, and kept with the file. The app has no right to read the rows afterwards, and does not get one.
- **A second reader for `.tab`** gives the same `UploadTable` as the one for CSV; everything after it stays as it is.
- **The engine is made faster in part 2,** with a plan of its own (decision 1).

**Tech Stack:** as in Phase 6. Raised: PostgreSQL 18.7, Jackson 2.21.9 and AssertJ 3.27.7 in tests, JLine 3.30.17. No new libraries.

**Spec:** `PLAN.md`: Phase 7, Behavior-change registry (#7, #8, #9), Downloads, Upload and run flow. The RSES 2.2 guide in the repository root, sections 4.1, A.1 and A.3; `rses-overview.md` sums them up.

## Owner decisions

Accepted by the owner on 2026-12-26 as proposed:

1. **Two parts.** This plan covers everything up to the missing values and the files. Making the engine faster gets its own plan, `docs/plans/phase-7-engine.md`: what to change follows from measurements nobody has yet, and #9 changes what the engine computes. Task 8 takes the measurements and writes that plan.
2. **Missing values (#9).** A cell is missing when it is empty or says `MISSING`, `NULL` or `?`, in any case (guide, 4.1). All of these are one and the same value.
   - *In a condition* missing is a value like any other: "If headache is missing". That is one of the guide's four ways, and its own example has such rules (`(temperature=38.3)&(headache=MISSING)=>…`, A.3). Every row still gets a rule.
   - *As a decision* missing says nothing, so rows without a decision are left out of that search. Today they give rules that predict "empty".
   - The price: a column in which the word "missing" is a real answer (present / missing) is read as having gaps. The help page says so.
   - The alternative is RSES's "don't discern with missing values": a missing value is never used in a condition. The rules read better, but some rows cannot be told apart any more and get no rule, and the engine needs a new case for them. It can come later as a choice on the form.
3. **The full `.rul` (#8) is a fourth format, first in line for RSES.** "RSES" becomes the complete file; today's file stays as "RSES, rules only". With rules for every column, "RSES" is a `.zip` with one file per column that has rules.
4. **Numbers or text.** A column of a CSV is `numeric` when every value that is not missing is a plain number and no two spellings mean the same number (`1` and `1.0`); otherwise `symbolic`. A `.tab` keeps the types it declares.
5. **Letters.** RSES reads ISO-8859-1 and ISO-8859-2 only. The `.rul` is written in ISO-8859-2 when all names and values fit, else in ISO-8859-1, else in UTF-8, which RSES may show wrongly. A `.tab` is read as UTF-8 when it is valid UTF-8, else as ISO-8859-2.
6. **No preview for `.tab`** in the browser at first: the server checks the head of the file with the first part that arrives, and says what is wrong. A preview would need the reader a second time, in JavaScript.
7. **CSV with statistics of no rules (#7)** has its headings and empty cells instead of numbers (`,,`). No page offers it, since there is nothing to save; it matters to scripts that ask for the address.
8. **Several columns without a name are still refused,** but with a sentence of their own that says which: "3 columns have no name: 4, 5, 6. Name them or delete them." One column without a name stays allowed.
9. **PostgreSQL 18.7 instead of a fresh 18.6.** The owner agreed to fetch 18.6 again, but that image has not changed since November. 18.7 is there since 2026-12-19: Trivy reports 116 findings in it instead of 185. No dump is needed.

Asked for by the owner on the same day:

10. **The faster engine is shown against the old one (owner, 2026-12-26):** charts and concrete numbers from before and after the changes, for time and for memory. The benchmark of Task 8 measures both sides with the same code, data and settings, and draws the charts from the recorded numbers.
11. **A document about the optimizations (owner, 2026-12-26):** `docs/benchmarks/optimizations.md` (since 2027-01-01 `engine-optimizations.md`, one page with `engine.md`) describes each optimization: what was slow or took memory, what was changed, why it helps, with the charts and numbers before and after it, for time and for memory. It belongs to part 2 and grows with it: every step leaves its series of the benchmark (`docs/benchmarks/engine/<step>.json`), from which the report draws the charts of that step against the one before.

## Global Constraints

- **Every registry change is one commit** with its updated golden files and its number in the body: #7, #9 and #8, in this order.
- **#9 goes through the reference implementation first,** then the engine; `make golden-update R=9 DRY=1` before the goldens are rewritten. `golden/inputs` stays as it is.
- **The other downloads stay byte for byte** (csv, csvm, today's `rses`), missing values included: they print `null`.
- **No internals for users,** sentences in both languages, a new problem code with its entry on the help page (`TextsTest`, `HelpTest`, `InternalWords`).
- **The Content-Security-Policy stays;** text from files goes into pages with `th:text` and `textContent` only.
- **Migrations are added, never edited:** `V5__column_kinds.sql`. Rights of `greedy_app` and `greedy_spark` do not grow.
- **Memory does not grow with the file:** the `.tab` is read and the `.rul` written row by row.
- **Coverage** as before (line ≥ 95 %, branch ≥ 90 %, unit tests); comments name no phases or tasks; long runs in the background with a log.
- **A library or image that changes** gets its entries in `docs/vulnerabilities.md` in the same commit.

## Review Focus

1. **Values made to break a rule file:** `a)&(b=c`, quotes of both kinds, line breaks, an empty column name. Expected: the file parses back to the same rules; what RSES cannot write is replaced as Task 6 says, never left to break a line. (Task 6)
2. **A `.tab` that is not quite right:** fewer rows than announced, an unclosed quote, a name in quotes with spaces, lower-case keywords, a CSV renamed to `.tab`. Expected: read, or refused with the line. (Task 7)
3. **A column where every decision is missing,** or all but one value. Expected: no rules for it, and the search ends well. (Task 4)
4. **A file prepared before this change,** with no kinds of columns stored. Expected: its `.rul` downloads, every column `symbolic`. (Task 6)
5. **The connection drops while "More rules" is loading.** Expected: the rules stay, a sentence says what happened, the next click works. (Task 3)

---

### Task 1: Newer libraries and database

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `test-support/build.gradle.kts`, `spark-rules/build.gradle.kts` (constraints), the lockfiles (`make lock`), `compose.yaml:19,130`, `test-support/src/main/kotlin/org/kduda/greedy/testing/containers/TestStack.kt:22`
- Modify: `README.md`, `PLAN.md`, `AGENTS.md` (version 18.7), `docs/vulnerabilities.md`

- [ ] **Step 1:** Catalog: `jackson = "2.21.9"`, new `assertj = "3.27.7"` and `jline = "3.30.17"`. AssertJ comes with `junit-platform-testkit`, JLine with Spark's client, so both are raised by a Gradle `constraints` entry with a `because`, not added as dependencies: AssertJ in `test-support` and wherever else the lockfiles show 3.27.6, JLine in `app` (`runtimeClasspath`, variant `jdk8` as now). Spark 4.3.0 itself stays on Jackson 2.21.2 in its image; the Scala module accepts any 2.21.
- [ ] **Step 2:** `make lock`; `git diff --stat` shows only these libraries in the lockfiles.
- [ ] **Step 3:** `postgres:18.7` in `compose.yaml` (twice) and `TestStack`. Read the entries of its release notes that name `REINDEX`; if one fits our indexes (b-tree on `bigint`, `int`, `text collate "C"`, arrays), `docs/operations.md` gets the command.
- [ ] **Step 4:** `make build`, `make test-it`; `make db-up` on the existing volume, `make stack-check` is green.
- [ ] **Step 5:** `make image`, then `make audit` and `make trivy` at the same time. Register: entries that are gone are deleted, versions and places updated, Last scans written. Expected gone from the tests: every `jackson-*` finding with a fix up to 2.21.7, CVE-2026-24400; from the app image: CVE-2026-56740, -56741, -77422, -77423.
- [ ] **Step 6:** Two commits: `build: raise Jackson, AssertJ and JLine` and `build: move to PostgreSQL 18.7`, each with its part of the register.

### Task 2: Leftovers on the upload page

Causes, found in the code: the answer to a resumed upload names the file only in the status `UPLOADING` (`UploadService.resume`), so a file that is being stored has no key and "Find rules" stays off. `upload.js` cuts the repeated names to three without saying so. Several empty names count as one repeated name. `#state` is a `role="status"` that changes with every piece sent.

**Files:**
- Modify: `app/src/main/kotlin/org/kduda/greedy/app/datasets/{DatasetRepository,UploadService,HeaderChecks,UploadProblem}.kt`, `web/{Texts,FileController}.kt`
- Modify: `app/src/main/resources/static/assets/{csv,upload}.js`, `templates/upload.html`, `templates/help/{en,pl}.html`, `messages.properties`, `messages_pl.properties`
- Test: `UploadServiceTest`, `UploadProtocolIT`, `HeaderChecksTest`, `TextsTest`, `FileControllerTest`, `CsvPreviewIT`, `UploadPageIT`, `HelpTest`

**Interfaces — Produces:**
- `DatasetRepository.ofUpload(owner: OwnerId, uploadId: String): Dataset?` — any status but `DELETING`; `resume` uses it, `append` and `terminate` keep `uploading`.
- `data class UnnamedColumns(val count: Int, val first: List<Int>) : UploadProblem`, code `unnamed-columns`, args `[count, p1, p2, p3]` (positions from 1, at most three).
- `Texts.problem(code, args, count: Int = args.size)`; `GET /files/problem?code=&args=&count=`.

- [ ] **Step 1: Failing tests, server**
  - `UploadServiceTest`, ``a HEAD names the file as long as it is there``: `ofUpload` returns a dataset in `STORING` → header `Greedy-File` is its key; `null` → no header.
  - `UploadProtocolIT`: an upload whose row is set to `STORING` answers HEAD with the key to its owner and 404 to another user.
  - `HeaderChecksTest`: `a,,,b` → `UnnamedColumns(2, [2, 3])`; `a,,b` passes; `a,a,,` → `UnnamedColumns(2, [3, 4])` (reported before repeated names).
  - `TextsTest`: `DuplicateColumns(listOf("a","b","c","d","e"))` → "Column names must be unique, but “a”, “b”, “c” and 2 more appear more than once."; Polish „Nazwy kolumn nie mogą się powtarzać. Powtórzone nazwy: „a”, „b”, „c” i jeszcze 2.”; a name of 101 letters is cut with "…"; `UnnamedColumns(5, [2, 3, 4])` → "5 columns have no name: 2, 3, 4 and 2 more. Name them or delete them."
  - `FileControllerTest`: `count=5` with three `args` gives the same sentence; `count` below the number of `args`, or no number, answers 404.
- [ ] **Step 2: Failing tests, browser**
  - `CsvPreviewIT`: the cases of `HeaderChecksTest` above, same verdict as the server.
  - `UploadPageIT`, ``a file that is being stored can be searched when it is chosen again``: the page's HEAD is answered by the test with the full offset and the key of a stored file; "Find rules" becomes active and leads to `/results/`.
  - `UploadPageIT`, ``progress is announced in quarters``: a `MutationObserver` on `#announced` during a file of 20 parts records at most "25%", "50%", "75%" and "The file has arrived."; `#state` has no `role`.
- [ ] **Step 3:** Run them; each fails for the cause above.
- [ ] **Step 4:** Implement. The sentence is cut in `Texts` (`SHOWN_NAMES = 3`, `NAME_LETTERS = 100`), so a refusal stored with a file is short too. `#announced` is a `sr-only` `role="status"` next to `#state`. Help entry `refused-unnamed-columns` in both languages: a spreadsheet often leaves empty columns at the end; delete them.
- [ ] **Step 5:** Tests pass; look at the refused upload in both languages at 375 and 1,280 pixels.
- [ ] **Step 6:** Commits: `fix(upload): …` for the resumed file, `fix(upload): …` for the names, `fix(web): …` for the announcements.

### Task 3: Leftovers when reading rules and signing in

**Files:**
- Modify: `app/src/main/kotlin/org/kduda/greedy/app/security/SecurityConfiguration.kt` (`PAGES`), `static/assets/app.js`, `templates/{result,rules}.html`, both message files
- Test: `LoginIT`, `RuleTableIT`, `ResultControllerTest`

**Interfaces — Produces:** on the result page, outside `#rules`: `<p id="rules-shown" role="status" class="sr-only">` and `<p id="rules-trouble" role="alert" class="alert alert-error" hidden>`; on `#rules` the attribute `data-shown` with the sentence `rules.shown`.

- [ ] **Step 1: Failing tests**
  - `LoginIT`, ``whoever opens the help without a login gets there after it``: `GET /help` → `/login`; the login leads to `/help?continue`.
  - `RuleTableIT`, ``new rules are announced, and the keyboard goes on from them``: after "More rules" `#rules-shown` says "Rules shown: 50." and the heading "Rules" has the focus; after a search with Enter the text field keeps the focus and `#rules-shown` says "Rules shown: 2."; a second "More rules" changes `#rules-shown` again (seen by a `MutationObserver`).
  - `RuleTableIT`, ``a lost connection does not go unnoticed``: the request is aborted → the rules stay, `#rules-trouble` says "The rules did not arrive. Check your connection and try again."; the same with an answer 500; the next click works and hides it.
- [ ] **Step 2:** Run them; the login leads to `/`, the other two find no such elements.
- [ ] **Step 3:** Implement: `"/help/"` in `PAGES`. In `app.js`, `htmx:afterSettle` on `#rules` empties `#rules-shown` and fills it 100 ms later (a sentence that stays the same is not read again), and focuses the heading (`tabindex="-1"`) when `#next` or `#first` was followed. `htmx:sendError`, `htmx:timeout` and `htmx:responseError` with the target `#rules` show the trouble; 401 and 404 open the page again. The pages that refresh themselves every 2 seconds stay silent, since they ask again.
- [ ] **Step 4:** Tests pass, `PagesIT` too (alignment, both themes).
- [ ] **Step 5:** Commits: `fix(security): return to the help page after a login`, `fix(web): announce new rules and say when they do not arrive`.

What a screen reader really says is not covered by a test. The notes say so, and the owner can listen with VoiceOver (Cmd+F5) if they like.

### Task 4: Registry #7 and #9

**Files:**
- Create: `spark-rules/src/main/scala/org/kduda/greedy/rules/MissingValues.scala`
- Modify: `spark-rules/.../DecisionTables.scala`; tests `oracle/{Oracle,Semantics}.scala`, `behaviours/PreparationBehaviour.scala`, `testing/Generators.scala`
- Modify: `app/.../export/{LegacyFormats,ExportService}.kt`, `web/{Texts,Problems}.kt`; delete `export/FormatUnavailable.kt` with its sentence, handler and tests
- Modify: `test-support/.../LegacyOutputs.kt`, `golden/outputs`, `golden/README.md`, both message files, `templates/help/{en,pl}.html`

**Interfaces — Produces:**
- `object MissingValues { val Words: Seq[String] = Seq("MISSING", "NULL", "?"); def isMissing(value: String): Boolean }`: empty, or a word in any case; not trimmed (` ?` is a text). A Spark column version, `private[rules] def normalized(value: Column): Column`, gives `""` for missing.
- `Semantics.missingValues: MissingValuesReading` with `Legacy` and `OneValue`; `Semantics.afterRegistry(9)`.
- From here on, `""` in `rules` means missing.

- [ ] **Step 1 (#7): Failing test** in `LegacyFormatsTest`: csvm of no rules is `index,rule,coverage,length\ncoverage\nmin,avg,max\n,,\nlength\nmin,avg,max\n,,\n`; `ExportServiceTest`: the download of a result without rules works.
- [ ] **Step 2 (#7):** Implement in `LegacyFormats` and `LegacyOutputs`, delete `FormatUnavailable`, `make golden-update R=7 DRY=1`, then without `DRY`. Expected: 335 cases lose their csvm format error. `make golden`; commit `feat(export): …`, "Registry #7".
- [ ] **Step 3 (#9): Failing tests** in `PreparationBehaviour`, for oracle and engine alike:
  - `a,d` / `?,y` / `NULL,y` / `missing,y` / `,y` / `1,n` → 2 rows; the rule for `y` has the condition `a = ""`, support 1.
  - `a,d` / `1,y` / `2,n` / `3,?` → the third row is gone; no rule decides `""`.
  - mode `is` on `a,b` / `1,x` / `?,y` / `2,z` → the table for `a` has 2 rows, the one for `b` has 3.
  - a decision column with only missing values, or one other value → no rules, no error.
  - ` ?` and `N/A` are texts.
- [ ] **Step 4 (#9):** `Generators` puts the words and empty cells into values and decisions. Oracle first (`OracleSpec`, `OracleBehavioursSpec` green), then `DecisionTables.prepare`: cells normalized before `distinct`, rows with a missing decision dropped per table. The special case "an empty decision never wins" goes away, because none is left.
- [ ] **Step 5 (#9):** `make golden-update R=9 DRY=1`. Expected: only inputs with empty cells change, at most the 12 that have any (`edge/empty-cells` and 11 random ones; no input has one of the words), in `dt` only `random-030` and `random-062`. Anything else is a mistake. Then rewrite, `make golden`.
- [ ] **Step 6 (#9):** Pages say "(missing)" / „(brak)” instead of "(empty)" / „(puste)”; the help explains what counts as missing and what happens to rows without a decision. Mushroom (`?` in `stalk-root`) goes through `make acceptance` and equals the reference implementation.
- [ ] **Step 7 (#9):** Commit `feat(rules): …`, "Registry #9".

### Task 5: What a file's columns are

**Files:**
- Create: `app/.../datasets/ColumnKinds.kt`, `app/src/main/resources/db/migration/V5__column_kinds.sql`
- Modify: `datasets/{Ingestion,DatasetProgress,Dataset,DatasetRow}.kt`
- Test: `ColumnKindsTest`, `IngestionIT`, `SchemaIT`

**Interfaces — Produces:**
- `class ColumnKinds(width: Int)` with `fun add(values: List<String>)`, `val digits: List<Int?>` (digits after the point, `null` for text) and `val charset: Charset`.
- `datasets.column_digits int[]` (−1 for text) and `datasets.charset text`, both null for files prepared before; `Dataset.columnDigits: List<Int?>?`, `Dataset.charset: Charset?`.

- [ ] **Step 1: Failing test** `ColumnKindsTest`: `1, 2` → 0; `38.7, 36` → 1; `1.0, 1.5` → 1; `1, 1.0` → text; `007`, `+1`, `1e3`, `1,5`, `-0` → text; missing values do not count; only missing values → text; `ąę` → ISO-8859-2, `ñ` → ISO-8859-1, `ą` with `ñ` → UTF-8, plain ASCII → ISO-8859-2; the names of the columns count for the letters.
- [ ] **Step 2:** Implement: a number is `-?(0|[1-9]\d*)(\.\d+)?` but not a zero with a minus, checked letter by letter, since every value of the file goes through it; a column is numeric when all its numbers have the same count of digits, or none ends in a zero after the point. `Ingestion.load` feeds it while the rows go into the copy.
- [ ] **Step 3:** `IngestionIT`: the two columns hold what the test expects; a dataset without them still reads. `./gradlew :app:measureStorage` before and after: preparing 1 GiB takes at most 5 % longer.
- [ ] **Step 4:** Commit `feat(upload): keep what kind of values each column has`.

### Task 6: Registry #8, the full RSES rule set

**Files:**
- Create: `app/.../export/RsesRuleSet.kt` (the writer), `app/.../export/RuleSets.kt` (what each file needs: decisions, counts), `test-support/.../rses/RsesRuleSetParser.kt`
- Modify: `export/{LegacyFormat → RuleFormat,ExportService,RuleRepository}.kt`, `web/{Choices,Texts,HelpExample}.kt`, `templates/{result.html,help/en.html,help/pl.html}`, both message files, `docker/stack/smoke.sh`
- Test: `RsesRuleSetTest`, `ExportServiceTest`, `RuleSetExportIT`, `HelpTest`, `PagesIT`

**Interfaces:**
- Consumes: `Dataset.columnDigits`, `Dataset.charset` (Task 5), `""` as missing (Task 4).
- Produces: enum `RuleFormat` with `CSV`, `CSV_WITH_METADATA`, `RSES("rul")`, `RSES_RULES_ONLY("rses")`; the codes of the old three do not change. File names: `<name>-dt-rules-m.rul`; `<name>-is-rules-m.zip` with `<n>-<column>.rul`, `<n>` the column's position from 1, padded, so that names never clash. Content types `text/plain;charset=<charset>` and `application/zip`.

The file, in the shape of the guide's figure A.3:

```
RULE_SET "lenses, dt, M"
ATTRIBUTES 3
 temperature numeric 1
 "chest pain" symbolic
 disease symbolic
DECISION_VALUES 2
angina
"no idea"
RULES 2
(temperature=38.7)&("chest pain"=MISSING)=>(disease=angina[1]) 1
(temperature=36.6)=>(disease="no idea"[3]) 3
```

- [ ] **Step 1: Failing tests** `RsesRuleSetTest`:
  - the shape above, byte for byte; the decision is the last attribute, also when it is another column of the file;
  - quotes around a text that has white space or one of `()&=[]{},"'`, or is empty; `"` outside, `'` when the text has `"`; a text with both gets `'` for its `"`, a line break becomes a space;
  - missing is `MISSING` without quotes; a file without stored kinds has every attribute `symbolic`;
  - a ScalaCheck-like property over 500 seeded tables of awkward names and values: parsed back, the rules are the same, apart from the two replacements.
- [ ] **Step 2:** `RuleSets` reads per column that has rules: the count from `run_statistics`, the decisions by `select distinct decision from rules where owner_id = ? and run_id = ? and decision_attr = ? order by decision`. A value that lost everywhere to a more common one is not in the list; the help does not need to say so, the notes do.
- [ ] **Step 3:** `ExportService`: one pass over the rules, cut into files where `decision_attr` changes; the zip is written into the answer as it goes.
- [ ] **Step 4:** `RuleSetExportIT`: lenses in `dt` and `is`, downloaded over HTTP, parsed back, equal to the rules of the golden `.rul`; a column without rules has no file; Polish names arrive in ISO-8859-2; 100,000 rules in `is` mode with a heap that does not grow.
- [ ] **Step 5:** Page and help: four formats, lined up in both languages and widths; the example on the help page comes from the writer (`HelpTest`). `smoke.sh` saves the fourth format.
- [ ] **Step 6:** Commit `feat(export): …`, "Registry #8". Nobody has opened the file in RSES itself: the program is from 2005 and not at hand. The notes say so.

### Task 7: Uploads of `.tab` files

**Files:**
- Create: `app/.../datasets/TabReader.kt`
- Modify: `datasets/{UploadReader,UploadService,Ingestion,UploadProblem,DatasetRepository}.kt`, `static/assets/upload.js`, `templates/upload.html`, `templates/help/{en,pl}.html`, both message files
- Test: `TabReaderTest`, `UploadProtocolIT`, `UploadPageIT`, `GoldenUploadsIT`

**Interfaces — Produces:**
- `enum class SourceFormat { CSV, TAB }`, from the name's ending (`.tab` in any case), stored in `datasets.source_format`.
- `TabReader.open(input, headerLimit): UploadTable`; `UploadTable` becomes an interface with `columns`, `declaredDigits: List<Int?>?` and `rows()`.
- New problems: `NotRses(line)` (`not-rses`), `WrongRowCount(announced, found)` (`wrong-row-count`). Rows of the wrong width are the known `RaggedRow`.

- [ ] **Step 1: Failing tests** `TabReaderTest`: the guide's example (figure A.1), names and values in both kinds of quotes, extra spaces and blank lines, keywords in any case; refused with the line: no `TABLE`, an attribute without a type, an unclosed quote, a row that is too short, a count of rows that does not match, a CSV renamed to `.tab`; repeated names and a single column are refused as in a CSV; a file in ISO-8859-2 reads its Polish letters, one in UTF-8 too.
- [ ] **Step 2:** Implement, line by line, never the whole file in memory. Whether a file is valid UTF-8 is found by reading the stored original once before the rows.
- [ ] **Step 3:** `UploadProtocolIT`: a bad head is refused with the first part. `UploadPageIT`: a `.tab` is sent without a preview, its search leads to rules, and a refusal shows the server's sentence. `GoldenUploadsIT`: `public/lenses` written as `.tab` gives the golden rules.
- [ ] **Step 4:** Field and texts say "CSV or RSES (.tab)"; the help shows the shape of a `.tab`. The file dialog (`accept`) offers both, and a `.tab` can be dropped on the field.
- [ ] **Step 5:** Commit `feat(upload): read RSES data files`.

### Task 8: Benchmark of the engine, its state before, and the plan of part 2

The state "before" is the engine after Task 4: registry #9 changes what is computed, so an older state could not be compared.

**Files:**
- Create: `spark-rules/src/test/scala/org/kduda/greedy/rules/benchmark/{EngineBenchmark,GeneratedTables,SparkMeasurements}.scala` with a Gradle task `:spark-rules:benchmark` of its own, outside every other test task
- Create: `docker/stack/benchmark.sh`, `make benchmark L=<label>` and `make benchmark-report`
- Create: `docs/benchmarks/engine/<label>.json` (the numbers), `docs/benchmarks/engine/*.svg` and `docs/benchmarks/engine.md` (written by the report, never by hand)
- Create: `docs/plans/phase-7-notes.md`, `docs/plans/phase-7-engine.md`

**What is measured,** each case after a warm-up run, three times, shown as the median with the smallest and the largest:

| | Cases |
|---|---|
| Real data | nursery and Mushroom, both modes, `m` and `log` |
| Growing rows | generated, 10 columns: 1,000, 10,000, 100,000 and 1,000,000 rows, `dt`, `m` |
| Growing columns | generated, 10,000 rows: 10, 20 and 40 columns, `is`, `m` |

| | Numbers |
|---|---|
| Time | seconds in all and per round; Spark jobs and tasks per round; seconds of CPU |
| Memory, driver and executor apart | peak of the container; heap still in use after a collection, at the end of each round; the largest working memory of a task (`peakExecutionMemory`) |
| What is kept between rounds | bytes of checkpoints, per round |
| What memory costs | time in the garbage collector, bytes spilled to disk, bytes shuffled |

- [ ] **Step 1: Failing tests:** `GeneratedTables` gives the same table for the same seed, with the rows and columns asked for; the report made from two small recorded files has a chart with both labels, the change in percent, and a line for a case that only one of them has.
- [ ] **Step 2:** The benchmark. Each file holds the commit, the date, the settings of Spark and the containers' memory; the report refuses to compare two files whose data or container memory differ, and names Spark settings that do. A run that has not ended after 15 minutes is stopped and recorded as such, not left out. The rules of every case are counted and hashed: faster with other rules is a mistake. The stack is restarted before a series; nothing else runs meanwhile.
- [ ] **Step 3:** The report draws SVG files without a library, readable in light and dark: bars before and after for the real data, lines over rows and over columns for time and for peak memory, and lines per round for one large run (heap in use and checkpoints). Under each chart stands a table with the same numbers and the change in percent. Load the `dataviz` skill before drawing.
- [ ] **Step 4:** `make benchmark L=before`; commit the numbers and the report with one side: `test(rules): measure time and memory of the engine`.
- [ ] **Step 5:** What a run costs, on paper: rounds, jobs per round, rows after each join and aggregation in `Rounds`, as a function of rows, columns and distinct values. Then where time and memory go: Java Flight Recorder in the Connect server and the executor (`jcmd <pid> JFR.start`; the image has `jcmd`, `jfr` and `jstat`, so nothing is installed), once for nursery and once for the largest table that ends.
- [ ] **Step 6:** Write `phase-7-engine.md`: what dominates time and what dominates memory, what to change in which order, and the expected gain of each step. Every step ends with `make benchmark` on the cases it is about and stays only if the numbers are better; the last one is `make benchmark L=after` on all cases and the finished report with both sides, linked from the README. Each step also adds its section to `docs/benchmarks/optimizations.md`, with charts and numbers of its own (decision 11), in the commit that changes the engine. Commit `docs(plan): …`; the owner approves it before the engine changes.

### Task 9: Verification and notes

- [ ] **Step 1:** `AGENTS.md`, `README.md` (Directories, versions), `docs/operations.md`, `PLAN.md` (registry #7–#9 with the semantics as built, check marks), `phase-7-notes.md`.
- [ ] **Step 2:** The whole verification, independent parts at the same time (`final-parallel.sh` of Phase 6): audit, `clean build`, lint, coverage, image, integration tests with golden, acceptance, `make up`, trivy, smoke.
- [ ] **Step 3:** Look at the pictures of `PagesIT` that changed: upload refused, result with four formats, help.
- [ ] **Step 4:** One review of the whole part by a fresh reviewer; fixes; `make down`.

The scans at the end of the phase come with part 2; Task 1 already brings the register up to date for what this part changes.
