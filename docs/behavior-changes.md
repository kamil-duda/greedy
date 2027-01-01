# Behavior changes: where the app differs from the 2017 program

The app replaces a program written in 2017. It has to find the same rules and write the same files as that program did, and `golden/` holds what it produced, so that every version of the code can be compared with it ([golden/README.md](../golden/README.md)). This page lists every difference that is intended. A difference that is not on this page is a mistake.

The code and the tests call an entry `registry #N`. `golden/outputs/manifest.json` names, for each case, the changes that rewrote its files, and `make golden-update R=<N>` applies one of them.

## The list

| # | The 2017 program | The app |
|---|---|---|
| 1 | Rules with the same conditions in another order were different rules. | The conditions of a rule are a set, so they are one rule. Nothing had to change for it: rows that come to the same conditions with the same decision choose them in the same order. `RuleSetSpec` checks it. |
| 2 | When equal rows had different decisions, the most common one won, and a tie had no defined winner. | In a tie the decision that comes first as text wins. Between conditions that are equally good, the column further left wins, as before. |
| 3 | Rules came in no defined order. | They are ordered by decision column, decision and conditions. |
| 4 | The format was chosen before the search. | It is chosen for each download. |
| 5 | The name of a result kept the file's name only up to its first dot. | It keeps the whole name without the ending. |
| 6 | Values went into CSV files as they were, so one with a comma or a line break began a new cell, and a spreadsheet could run it as a formula (`x,=1+1`). | Cells that need it are in quotes. |
| 7 | CSV with statistics failed when there were no rules. | It has its headings and empty cells. |
| 8 | The file for RSES held only the rule lines. | It is a complete rule set of RSES 2.2, with the header (`RULE_SET`, `ATTRIBUTES`, `DECISION_VALUES`, `RULES`), names and values with spaces in quotes, and letters that RSES can read. Rules for every column come as a zip archive with one rule set for each. The old form is still there, saved as `…-rules-only.rul`. |
| 9 | An empty decision gave rules that decide "null", and words such as `MISSING` were ordinary values. | An empty cell and a cell with nothing but `MISSING`, `NULL` or `?`, in any case, are one and the same value. In a condition it is a value like any other. As a decision it takes the row out of that decision table; where every column takes its turn, the row stays in the tables of the others. |
| 10 | Rows with empty cells that contradicted each other stopped the search with an error (`NoSuchElementException`). | They are treated like other contradicting rows (#2). |
| 11 | A column with a dot in its name stopped the search, because Spark took the dot for a nested field. | Such names work. Column names that repeat are refused when the file is uploaded. |
| 12 | Scores were rounded: `Float` for RM and poly, a ratio of two `log10` for log. | Scores are compared exactly, so where two are very close another column may be chosen than in 2017. |
| 13 | A byte order mark at the start of a file became part of the first column's name. | It is dropped. Golden case `edge/bom-crlf`. |
| 14 | In a quoted value, `""` stayed two quotes, because Spark 2.1 expects `\"`. | Files are read as RFC 4180 says: `""` is one quote. A quoted value that is never closed, or text after a closing quote, is refused with the number of the row. Golden case `edge/quoted-values`. |
| 15 | An empty file ended in an error page (HTTP 500). A file with nothing but a header gave empty rule files, and an error for CSV with statistics. | Both are refused at upload with a sentence that says why. Golden cases `edge/empty-file` and `edge/header-only`. |
| 16 | Every file over 4 MiB failed, because its temporary copy was deleted after its first part was read. | Files of any size up to the limit for uploads are read completely. |
| 17 | The file's name was used as a path, so a name with a directory in it stopped the search. | The name is only shown, never used as a path. |
| 18 | Every download was sent as `application/json`. | CSV files are sent as `text/csv`, files for RSES as `text/plain` or, in an archive, `application/zip`. |
| 19 | Bytes that are not valid UTF-8 were replaced without a word. | A file must be valid UTF-8 without NUL characters, or it is refused. RSES data files (`.tab`) may also be in ISO-8859-2. |
| 20 | Short rows were filled up with empty cells, and surplus values were dropped. | A row with more or fewer values than the header is refused with its number. |
| 21 | A file with one column was accepted and gave no rules. | A file needs at least two columns. |

Entries 1 to 12 belong to the first plan of October 2026. The owner approved 13 to 18 on 2026-11-07, 19 and 20 on 2026-11-08, 21 on 2026-12-12, what 14 refuses on 2026-12-22, and 8 and 9 in their final form on 2026-12-26.

## What follows from them

- Empty cells are stored as empty text, and the words of #9 as they are in the file. In a rule every missing value is the empty text. The files that keep the form of 2017 print it as `null`, as that program did.
- The conditions of a rule stand in the order in which they were chosen (owner, 2026-12-06).
- Decisions are ordered as text.
- The numbers in CSV with statistics keep the form of 2017.

## Adding one

The owner approves a new entry before it is built. Each one is a change of its own, together with the golden files that it rewrites.
