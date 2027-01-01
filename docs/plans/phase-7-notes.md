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
