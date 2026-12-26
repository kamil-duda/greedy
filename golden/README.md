# Golden corpus

What the 2017 implementation produces, recorded once, so every later implementation can be checked against it. The corpus is plain files: it does not depend on Java, Scala or the legacy build. That build is no longer in the tree; `c6dfebd` is the last commit that has it (`legacy/`, and the `make legacy-*` targets this page mentions). Background: `PLAN.md` (Testing strategy, Behavior-change registry) and `docs/plans/phase-0.md` (Tasks 8–10).

## Layout

| Path | Contents |
|---|---|
| `inputs/fixtures/` | Copies of the legacy test fixtures (`legacy/src/test/resources/files` at `c6dfebd`): `paper-sample`, `complex-sample`, `sample`, `inconsistencies`, `tic-tac-toe` |
| `inputs/public/` | Public categorical datasets from the UCI Machine Learning Repository (attribution below) |
| `inputs/random/` | 100 seeded random small decision tables (`random-001` … `random-100`) |
| `inputs/edge/` | Hand-made edge cases (table below) |
| `outputs/` | Legacy outputs (rewritten where a registry change changed them, see below), the manifest, the nondeterminism report and the list of most-common-decision ties |
| `scripts/` | The scripts that produced `inputs/public`, `inputs/random` and `outputs/mcd-ties.json` |

An input's **id** is its path under `inputs/` without `.csv`, e.g. `public/lenses`. Every input has a header row with the decision attribute last; all values are read as strings.

## How the inputs were made

```bash
# public: unpack the four UCI archives (URLs below) into an empty directory, then
python3 -I golden/scripts/prepare_public_datasets.py --source-dir <dir> --out golden/inputs/public
# random
python3 -I golden/scripts/generate_random_tables.py --seed 20261027 --count 100 --out golden/inputs/random
# fixtures
for f in paper-sample complex-sample sample inconsistencies tic-tac-toe; do
  git show c6dfebd:legacy/src/test/resources/files/$f.csv > golden/inputs/fixtures/$f.csv
done
```

Public datasets keep their values unchanged; only id columns are dropped (lenses: row number; zoo: `animal_name`; monks: `data_N`), a header is added and, for monks, the class moves to the last column. Random table *i* is drawn from `random.Random(20261027 + i)` (Python 3.15.2): 3–40 rows, 1–5 condition columns `c1…cK` with 2–4 values from `0 1 2 3`, decision `d` with 2–3 values from `a b c`, and with probability 0.1 one empty cell. The committed files are the reference; a different Python version may draw differently.

### Edge inputs

| File | Content | What it pins |
|---|---|---|
| `empty-file` | 0 bytes | no header at all; pipeline only, since the legacy app refuses a 0-byte upload before any run |
| `header-only` | `a,b,d` | no rows |
| `single-row` | `a,d` / `1,y` | degenerate table |
| `single-decision` | `a,b,d` / `1,2,y` / `2,3,y` | at most one decision value: no rules |
| `single-condition` | `a,d` / `1,y` / `2,n` / `1,n` | one condition column with an inconsistent pair |
| `identical-rows` | `a,b,d` / `1,1,y` ×3 | duplicates only |
| `mcd-tie` | `a,d` / `0,y` / `0,n` / `1,y` / `2,n` | most-common-decision tie (registry #2) |
| `empty-cells` | `a,b,d` / `,1,y` / `,1,n` / `2,2,n` | empty cells in an inconsistent group (registry #10) |
| `quoted-values` | `a,b,d` / `"x,1",p q,y` / `"say ""hi""",p q,n` / `z,r,n` | quotes, commas and spaces inside values |
| `dotted-names` | `a.b,c,d` / `1,1,y` / `2,1,n` | dot in a column name (registry #11) |
| `duplicate-names` | `a,a,d` / `1,2,y` / `2,1,n` | repeated column name (registry #11) |
| `bom-crlf` | UTF-8 BOM, `a,d` / `1,y` / `2,n` with CRLF line ends | Excel-style export |
| `unicode` | `wiek,łzawienie,decyzja` / `młody,tak,ą` / `stary,nie,ę` | non-ASCII names and values |
| `numeric-like` | `a,d` / `01,y` / `1,n` / `1.0,y` | values are strings, not numbers |
| `whitespace` | `a,d` / ` x ,y` / `x,n` | leading and trailing spaces are kept |

## Public datasets: attribution

All from the [UCI Machine Learning Repository](https://archive.ics.uci.edu), licensed [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The `public/` sets were downloaded 2026-10-27; `fixtures/tic-tac-toe` is the legacy test fixture (in the repo since 2017-01-12), copied unchanged, so it has no archive hash; its column names come from that fixture.

| Input | Citation | Archive | SHA-256 of archive | Rows |
|---|---|---|---|---|
| `public/lenses` | Cendrowska, J. (1987). Lenses [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5K88Z | https://archive.ics.uci.edu/static/public/58/lenses.zip | `782e06afbf115ee0802c17a87c6840619450a97d8c66d59f8eb9577989cd7d7b` | 24 |
| `public/zoo` | Forsyth, R. (1990). Zoo [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5R59V | https://archive.ics.uci.edu/static/public/111/zoo.zip | `d49013253628277182bb172f5ab1bf3befad090b54bbb7e52733c9c9534e240a` | 101 |
| `public/car` | Bohanec, M. (1988). Car Evaluation [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5JP48 | https://archive.ics.uci.edu/static/public/19/car+evaluation.zip | `1559d51dcf327f4f8c71b711ceed7fd95a382fc8d8e1998667f4f23b82860403` | 1728 |
| `fixtures/tic-tac-toe` | Aha, D. (1991). Tic-Tac-Toe Endgame [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5688J | https://archive.ics.uci.edu/static/public/101/tic+tac+toe+endgame.zip | – (copied from `legacy/src/test/resources/files/tic-tac-toe.csv`) | 958 |
| `public/monks-1`, `-2`, `-3` (training sets) | Wnek, J. (1993). MONK's Problems [Dataset]. UCI Machine Learning Repository. https://doi.org/10.24432/C5R30R | https://archive.ics.uci.edu/static/public/70/monk+s+problems.zip | `7501acef87251b1d427726d7c381a2488c166fbbf70ac4096e09f05951c30a29` | 124, 169, 122 |

Larger UCI sets (mushroom, nursery) are left out: the legacy code is too slow on them. The new implementation covers them with differential tests instead.

## Outputs and comparison

`make legacy-golden` ran the legacy pipeline (CSV read → decision tables → most-common-decision → heuristic → formatter) for every input × 5 heuristics × 2 modes × 3 formats, twice with different Spark parallelism. The committed `outputs/` came from such a run on 2026-11-07 and has this layout:

- `outputs/<input id>/<mode>-<heuristic><suffix>`: `dt` or `is`; `m`, `rm`, `maxCov`, `poly`, `log`; `.csv`, `.rul` or `-wmetadata.csv`.
- `outputs/manifest.json`: every case with its outputs, or the exception class when the legacy code failed.
- `outputs/nondeterministic.json`: cases whose output differed between the two runs.
- `outputs/mcd-ties.json`: every input and mode whose output depends on a most-common-decision tie, with the tied group and decisions, computed from the inputs by `scripts/find_mcd_ties.py` (it models the legacy semantics; see its docstring). A superset of the cases in `nondeterministic.json`, which `GoldenCorpusTest` checks.

Since Phase 3, `outputs/` is legacy's outputs plus the registry changes (`PLAN.md`, Behavior-change registry): each registry commit rewrites the cases its change affects through `GoldenCorpus.update` (in `test-support`) and records the number in the case's `registry` list in `manifest.json` (absent means unchanged since the legacy run). What legacy produced for a case is in the history: `git show 51cd31b:golden/outputs/<path>`.

Registry changes applied to `outputs/` (regenerated with `make golden-update R=<n>`):

| Registry | Change | Cases | Input-modes |
|---|---|---|---|
| #2 | a most-common-decision tie goes to the smallest decision value (code-point order) | 200 (`dt` 11 and `is` 29 per heuristic) | 40, all in `mcd-ties.json` |
| #10 | an inconsistent group with an empty condition is resolved like any other | 10: `edge/empty-cells`, from legacy's `NoSuchElementException` to outputs (`dt`: an empty rule set; `is`: 4 rules) | 2 |
| #3 | rules in one order: decision attribute (column order), decision, conditions (attributes by column, then values), text by code point | 863: only the order of lines and the csv indices, 2,589 files | – |
| #6 | the csv formats quote a rule that holds a comma, a quote or a line break | 10: `edge/quoted-values`, 20 files (`.csv` and `-wmetadata.csv`) | 2 |
| #7 | csv with metadata of no rules has its header and empty numbers instead of failing | 335: one more file each | 67 |
| #9 | a missing decision takes its row out of the decision table; other missing values are one value | 30, all `is`: `edge/empty-cells` and five random tables. The other six inputs with an empty cell keep their rules, because the empty decision had already lost to that of an equal row | 6 |
| #12 | heuristic scores compared exactly (decimal RM and poly, log ties detected exactly) | 0: on this corpus legacy's Float and double arithmetic never changed a choice | 0 |

Since registry #3 the outputs are in the order the app downloads them, and what the app writes is compared byte for byte. The rules of the engine, which come in no order, and legacy's own outputs are compared order-insensitively: blank lines are ignored; `.rul` as a sorted list of lines (a multiset: repeated lines count); `.csv` with the leading index taken off each line, sorted, plus the set of indices, which must run 0..n−1 across all rules (legacy numbering does, in every golden file); `-wmetadata.csv` the same for rule lines, with the header and the six statistics lines compared verbatim. `GoldenFiles.normalize` (`test-support`) does that.

## Current outputs

Generated 2026-11-07 by `make legacy-golden` from the legacy code (Spark 2.1.0, Scala 2.11.8, JDK 1.8.0_392). Details and the lists behind these counts: `docs/plans/phase-0-notes.md` (Golden corpus run).

| | Count |
|---|---|
| Inputs | 126 (fixtures 5, public 6, random 100, edge 15) |
| Cases (input × mode × heuristic) | 1,260 |
| Cases that fail outright (`error` in the manifest) | 30: `edge/dotted-names`, `edge/empty-cells`, `edge/empty-file`, both modes (`edge/empty-cells` has outputs since registry #10, `edge/dotted-names` since #11, `edge/empty-file` is rejected since #15) |
| Case-formats that fail (`formatErrors`): csvm on an empty rule set | 340, in 68 input-modes (345 since registry #10, 335 since #15, none since #7) |
| Output files | 3,350 (33 MB); 3,355 since registry #15, 3,690 since #7 |
| Nondeterministic cases (`nondeterministic.json`, differ between run A and run B) | 210 cases × 3 formats, in 42 input-modes |
| Run A (`local[4]`, 200 shuffle partitions) / run B (`local[1]`, 1 partition) | 1:30 h / 13 min |

Every nondeterministic case comes from a most-common-decision tie (registry #2). That list is a lower bound: `outputs/mcd-ties.json` lists all 110 input-modes that contain such a tie; only 42 resolved differently in these two runs. A mismatch on a case listed in `mcd-ties.json` may be a tie resolved the other way rather than a regression; check the tied group before concluding either.

To run the legacy code again (JDK 8 and MongoDB 4.4 in Docker), check out `c6dfebd` in a clone of its own; its `AGENTS.md` and `Makefile` describe the commands. Do not copy what it writes over `outputs/`: that would undo the registry changes.

## Runners

`make golden` checks the new code against this corpus (it reads `golden/` through the `greedy.repo.root` system property that every Gradle test task gets); `make golden G=<regex>` runs only the cases whose input id matches (`GoldenSelection`):

- `GoldenRulesSpec` (`spark-rules/src/test/scala/org/kduda/greedy/rules/golden`, Gradle task `:spark-rules:golden`, classic in-process Spark session): one ScalaTest test per manifest case, named by its id (`<input> <mode> <heuristic>`). It reads the input with `InputTables.read`, prepares it once per mode (`DecisionTables.prepare`) and runs the five heuristics on it (`Rounds.run`), which is what `RuleInduction.induce` does per case; it writes the rules as legacy `.rul` lines (an empty value printed as `null`) and compares them with the golden `.rul` through `GoldenFiles.normalize`. A mismatch lists up to 10 missing and 10 extra lines. Cases legacy failed on and cases rejected at upload (`rejected`) are cancelled. It induces 8 cases at a time on `local[8]` (`-Pgolden.threads=<n>`), and while it runs the session uses one partition per stage and no adaptive execution (`GoldenRulesSpec.CorpusSettings`): on these tiny tables Spark's work per query dominates, and those settings do a third less of it; the other suites keep Spark's defaults. Since registry #15: 1,230 pass and 30 are cancelled (Gradle prints cancelled tests as `SKIPPED`); about 6 minutes.
- `OracleGoldenSpec` (same package and task): the reference implementation (`spark-rules/src/test/scala/org/kduda/greedy/rules/oracle`) under legacy semantics, one test per comparable case (1,230: not the rejected inputs). A case passes when, per decision attribute, some legacy most-common-decision ranking (an order of the tied decisions) gives the golden `.rul` lines, or when the oracle throws the golden's exception; a case rewritten by a change to the semantics (`Semantics.RegistryChain`: #2, #10, #12, #9) is compared with the oracle under the semantics after its latest change instead, and one rewritten by a change to reading uploads (#11, #13, #14) with the oracle under the final semantics. All 1,230 pass; before registry #2, 200 of them needed a ranking other than ascending, since then none (the ascending ranking is registry #2's order); about 8 s.
- `WideTablesSpec` (`spark-rules/src/test/scala/org/kduda/greedy/rules/differential`, same task): not the corpus, but the engine against the reference implementation on 100 generated tables (`-Pscalacheck.tests=<n>` through Gradle) that are wider and stranger than the unit tests' (`Generators.wideTables`: up to 7 condition columns and 120 rows, names such as `a.b`, `` `x` ``, ` padded `, values `9`, `10`, `ą`, U+FFFF, 😀, 8 % missing values), 4 at a time (`greedy.scalacheck.workers`); about 1.5 minutes.
- `make golden-update R=<n> [DRY=1]` (`GoldenUpdate`, Gradle task `:spark-rules:goldenUpdate`): rewrites the outputs registry change #n changes, from the reference implementation under the semantics after #n, through `GoldenCorpus.update`. #7 adds the missing csv with metadata to the cases without rules. #3 and #6 write the rules the goldens already hold again instead (#3 sorted), and write nothing unless every output keeps the same lines (#6: apart from the quotes around a csv cell). Every change must be explained by the registry change (for #2 an input-mode in `mcd-ties.json`; for #10, #12 and #9 the semantics before the change still give the golden), or nothing is written. The changes to reading uploads (11, 13, 14, 15; 21 changes none) rewrite only the cases of the inputs listed in `GoldenUpdate.ReadingChanges`: with the rules of the input as it is read now, or, for an input that is now refused, through `GoldenCorpus.reject`, which deletes the outputs and stores the upload problem's code under `rejected` in the manifest. `DRY=1` only reports.
- `GoldenFormatsTest` (`app/src/test/kotlin/org/kduda/greedy/app/export`, part of `:app:test` and `make build` too): parses every golden `.rul`, writes the rules again in each format the manifest lists for the case and compares with the golden files byte for byte.
- The app's integration tests (`app/src/test/kotlin/org/kduda/greedy/app/golden`, part of `make test-it`): `GoldenUploadsIT` stores every input in PostgreSQL and compares columns and rows, or the rejection; `GoldenExportIT` stores the rules of every golden `.rul` in random order and downloads each format, byte for byte the golden file; `EndToEndGoldenIT` takes ten cases, and the three rejected inputs, from an HTTP upload through PostgreSQL and Spark Connect to the download.

`make golden` runs `GoldenRulesSpec`, `OracleGoldenSpec`, `WideTablesSpec` and `GoldenFormatsTest` (Gradle `--continue`, so one failing task does not stop the others). Every Gradle test task declares `golden/` as an input, so a change to the corpus alone reruns the tests that read it, `make build` included.
