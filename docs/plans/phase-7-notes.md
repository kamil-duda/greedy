# Phase 7 notes: what was built, measured and decided

Measured on the owner's MacBook (Apple Silicon, JDK 21), Gradle daemon warm, Colima profile `docker` (4 CPUs, 8 GB). Task numbers refer to `docs/plans/phase-7.md`; the engine's optimization (part 2) has a plan of its own, `docs/plans/phase-7-engine.md`.

## What was built

| Task | Commit | What |
|---|---|---|
| 1 | `f7212a5` | Libraries and PostgreSQL 18.7 without the vulnerabilities that have a fix; the register |
| 2, 3 | `1c4922f`, `67263e1`, `ffd6837`, `8974a5b`, `15c05a6` | The small things put off in Phase 6: messages of an upload, the way back after a login, messages of the rule table |
| 4 | `a6b29be` | Registry #7: the CSV with statistics of a result without rules |
| 4 | `08e3645`, `b02a675` | Registry #9: every way to write a missing value is one value, in the engine, the downloads and on the pages |
| 5 | `19036ed`, `cfec425` | What kind of values each column has, found while a file is prepared |
| 6 | `177d863` | Registry #8: a download that RSES 2.2 reads, one complete rule set for each decision |
| 7 | `5d5d386` | Data files of RSES (`.tab`) as uploads |
| Clean-up | `a5ee992` | What detekt had found since Task 2 |
| 8 | `1100ced`, `75a460a` | `make benchmark`, `make benchmark-report`, `docs/benchmarks/engine.md` (since part 2 `engine-optimizations.md`); the plan of part 2 |
| Review | `d4c8f66`, `75a460a` | Fixes of the final review (below) |

## How it works

- **Missing values.** `MissingValues` holds the one list of words and its expression for Spark; the reader, the engine and the reference implementation use the same. In a condition a missing value is a value like any other; a row without a decision gives no rule and does not count.
- **Kinds of columns.** `ColumnKinds` looks at every value while a file is prepared: a column is numeric when each value that is there is a number of at most 15 digits, and it knows the most digits after the point. A longer number is text, because RSES would keep it as a double and mix up identifiers. The kinds are stored with the file (`columnDigits`); a file prepared before has none, and its columns are written as text.
- **Rule sets of RSES.** `RsesRuleSet` writes them as Appendix A of the User's Guide defines. The names of attributes and values are in the encoding of the uploaded file. In `is` mode there is one file for each decision attribute, in a zip archive, whose entries carry the time of the search, so the same result gives the same bytes.
- **Data files of RSES.** `TabReader` reads one row at a time, like the CSV reader, and refuses a file that is not what its header says, with the line. The kinds that the file declares are kept. The browser shows no preview of a `.tab`; when the server refuses the first part of an upload it says so in the header `Greedy-Refused`, and the page goes to the page of the file.

## What was not checked

- Nobody has opened the rule sets in RSES itself. They are checked with a strict parser written from Appendix A (`RsesRuleSetFile`).
- A decision that no rule has is not in `DECISION_VALUES`: the list comes from the rules, not from the file. A decision can be without rules when it lost in every group of equal rows.
- No screen reader was tried on the pages that changed; names, order and announcements are checked in a browser.

## Measured

| What | Result |
|---|---|
| Preparing a file of 192 MB (1.8 million rows), four times with and without looking for the kinds | 7.5 s and 7.2 s on average: 4 % longer |
| Looking for the kinds, for each value | 14 ns for a number, 17 ns for a text |
| Golden files after registry #9 (`make golden`) | 520 s, 2,462 passed, 33 skipped |
| The whole verification of the final code (2026-12-26): build, lint, coverage, image, integration tests with golden (12 min), acceptance (12 min 34 s), the stack, Trivy, smoke | all passed, 30 min in all; `make audit` and Trivy report nothing that the register does not have |
| `make benchmark` with the engine before its optimization | 61 min; [docs/benchmarks/engine-optimizations.md](../benchmarks/engine-optimizations.md) |

## The final review

A fresh reviewer read `230437c..1100ced`: nothing critical, two important findings, nine minor ones; ready with fixes. Fixed:

- A column without a name was shown as "(missing)" in the rules; it is "(no name)" now, everywhere on the pages.
- The benchmark's memory charts showed the peak of the containers, which follows Java's limits and not what the engine needs; they show what Spark keeps from round to round now, and the report says how to read each number.
- The benchmark threw good times away when its last run was over the limit, and named one commit for a series measured in parts.
- In `dt` mode the downloads "RSES" and "RSES, rules only" had the same file name; the second ends in `-rules-only.rul` now (owner, 2026-12-26).
- The sentence about a search without rules and one in the help did not fit registry #9; the help says what to do with a file in Windows-1250.

Left for later:

- The name inside a rule set loses letters that the file's encoding does not have, such as Cyrillic ones; it is only a label.
- A connection that stalls without breaking says nothing while more rules are loading: htmx has no time limit set, so the handler for it never runs.
- The help does not say that uploading an old file again gives its rule sets the kinds of its columns.

## Part 2: a faster engine that needs less memory

Executed from 2026-12-26 to 2027-01-01 by the plan `docs/plans/phase-7-engine.md`. What was slow, what changed, why it helps and all numbers: [docs/benchmarks/engine-optimizations.md](../benchmarks/engine-optimizations.md).

| Step | Commit | What |
|---|---|---|
| 1 | `c4d95e2` | Rows carry their values, and candidates are counted once |
| 2 | `1aad4e7` | A node is a number |
| 3 | `b2a61e9` | Only the rows that move on are copied; not in the approved plan, added because steps 1 and 2 kept more with many columns |
| 4 | `14db323`, `0b2da41` | The tables of old rounds are released while a search goes on |
| 5 | `c936fa7` | The preparation reads the table fewer times |
| 6 | `97b9d2f` | Parts of at most 8 MB, so that a table with many columns does not run out of memory |
| Report | `ecfc0bc`, `dd411a5` | The report compares the steps; one page for the numbers and the optimizations |
| Scans | `029e9db` | `make sast`; [docs/static-analysis.md](../static-analysis.md) |

With a million rows a search takes 100 seconds instead of 412, and Spark keeps 0.9 GB from round to round instead of 2.5 GB. The rules are the same one for one, and no golden file changed.

### Decisions on the way

- Step 3 kept 19 % more with 100,000 rows than step 2, over the limit of 5 %. The owner accepted it (2026-12-31); step 4 took it away again.
- No setting is fitted to the tables it was measured with (owner, 2027-01-01). Fewer shuffle partitions would have made Nursery a tenth faster and were left out; the parts of 8 MB are a size and not a number, and follow the data.
- Spark's plan cache is off: nothing in the engine is sent twice, and it kept the tables of the last 16 queries.
- The executor keeps its 2 GB, although a million rows fit into 1 GB: the files people bring may have another shape.
- The bound for the jobs of a round is taken from the first 300 rows of Nursery. It was a table with 3 rows, whose only round is also its last and makes nothing for a next one.
- The rules of `make sast` come from `semgrep-rules`, at a pinned commit, and not from `opengrep-rules`, which has been archived since November 2025 and stands at January 2025. They find the same in this project. Their license allows internal use and no distribution, so they are fetched into `build/`.

### Found on the way

- The benchmark's case with 40 columns ran out of memory after step 5, where the engine at first had finished. The steps had been measured with 20 columns only. Step 6 repairs it, and an acceptance test holds it.
- Closing the lid of the Mac stops Spark for good: the worker counts as lost when the Mac wakes up, and its checkpoints are gone. `caffeinate` does not prevent that. Two runs were lost to it and repeated.
- Two runs of the same engine differ by up to 7 % within a day and by more across days on small files. Small differences were measured again within the same hour.

### The final review

A fresh reviewer read `cb58b45..029e9db`, compared the old and the new algorithm by hand and on 16,000 random runs, and found nothing critical and no change of a rule: ready with fixes. Fixed:

- The two seconds between two garbage collections held for each search by itself; all searches share one clock now.
- The page named one number that did not get better and left others out; it did not explain why its tables show some small files as slower.
- The acceptance tests were weaker than they could be about released tables and the jobs of later rounds. The first stricter version of the one about released tables failed once: on a warm server several rounds of Nursery fit into the two seconds between two collections, so how many tables were left was a matter of luck. Each round waits two seconds there now, and the test begins with an empty server; before, tables left by the run before it let the test pass even without the engine's collections.
- `make sast` ended on a deleted file, and a broken fetch could leave an empty directory in place of the rules.
- A column of numbers that are all different had not been measured. It was: with 100,000 rows 50 seconds instead of 208, and 169 MB kept instead of 1,849.

### The whole verification

On 2027-01-01, on the final engine, about 40 minutes: `make sast` 13 findings, all explained; `make audit` 50 and Trivy 1,080 findings and one secret, all in the register; build, lint, coverage and the image; integration tests and golden 2,835 passed, 34 skipped, none failed; the stack with the app and its smoke test; `make acceptance` passed in full once the test above was repaired.

### What was not checked

- A table with both very many columns and very many rows. Spark splits what goes between two stages into 200 parts at most, so beyond 1.6 GB the parts of step 6 grow again.
- How long a garbage collection stops the app when many people use it: at most 94 milliseconds were measured in its container, during one search.
