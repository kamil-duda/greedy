# Phase 7, part 2: a faster engine that needs less memory — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** approved by the owner on 2026-12-26 as proposed, to be executed in the session itself with one review at the end, as part 1.

**Goal:** The same rules in a quarter of the time on a table with a million rows, with less than half of what Spark keeps in memory between rounds; and a document that shows how, with charts and numbers.

**Architecture:** The algorithm stays: all rules grow at once, one condition per round. What changes is the form of the data in a round. A row carries its values instead of being joined with a table of single cells, a group of rows is known by a number instead of its list of conditions, and what a round no longer needs is released before the next one ends.

**Tech Stack:** as it is. No new libraries, no change of Spark's version or of the containers.

**Spec:** `PLAN.md`, Phase 7, "Engine optimization"; decisions 10 and 11 in `docs/plans/phase-7.md`.

## What a run costs today

`n` rows, `c` columns. In `dt` mode there is one decision table, in `is` mode `c` of them, so `N` = `n` or `n·c` prepared rows, each with `A = c − 1` conditions. A round has `k` unfinished rules and `M` memberships (a row counts once for every group of rows, or node, that it is in). There are at most `A` rounds.

| Step of a round | Rows it handles | How often |
|---|---|---|
| Join the members with the cells, and with the decisions | `M·A` | twice, once for each count |
| Count per node, attribute, value and decision | `M·A` in, up to `M·A` out | twice |
| Join the rules with their cells, then with both counts | `k·A` | three joins |
| The best condition of each rule | `k·A` in, `k` out | once |
| Members of the next round | `M·A` joined with the cells once more | once |
| Is a rule stuck, how many are unfinished | `k` | two queries |

So a round costs about `3·M·A + 4·k·A` rows, most of them moved between stages, and memory holds the cells (`N·A` rows) for the whole run. Measured in round 3 of the table with 100,000 rows and 10 columns: `M` = 179,169, `M·A` = 1,612,521, computed three times; `k·A` = 685,909, moved three times.

**Where the time goes**

- *Large tables: the executor.* With a million rows, 851 of 888 seconds of processor time are the executor's. Java Flight Recorder: 22 % of its samples compare arrays, because a node is identified by its sorted list of conditions, and that list is part of the key of every join and count; about half of what it allocates is made for reading those lists. 9.1 GB go between stages, and 2.7 GB of what the rounds work on goes to disk.
- *Small tables: the driver.* Nursery needs 30 to 53 Spark jobs per round. Its two processes use about the same processor time (13 and 15 s for a run of 11.5 s), and the executor's two threads work about 60 % of the time; for the rest they wait for the next plan.
- *Not the score of `log`.* `Math.pow` takes 2.5 % of the executor's samples on nursery with `log`, although it costs many times more than the other scores.

**Where the memory goes**

- Spark keeps up to 2.5 GB between rounds with a million rows, of which 0.66 GB are the cells. The rest is what rounds leave: their tables stay until both the client and the server have collected their garbage, and the server also remembers the last 16 plans of a session, which hold their tables.
- The work of a round takes up to 1.1 GB for each task, more than the executor has for it, hence the 2.7 GB on disk.

## What was tried

Prototypes outside the repository, measured with `make benchmark`'s program on the same machine, the same data and the same settings; all gave the same rules as the engine, and passed `EngineOracleSpec`.

Each prototype adds to the one before: **A** rows carry their values, candidates are counted once (Task 2); **B** nodes are numbers and old tables are released (Tasks 3 and 4); **C** a shorter preparation (Task 5).

| | Today | A | B | C | Today → C |
|---|---:|---:|---:|---:|---:|
| **1,000,000 rows, `dt m`:** seconds | 412 | 205 | 129 | 111 | −73 % |
| processor time, s | 888 | 468 | 300 | 242 | −73 % |
| kept by Spark, at most, MB | 2,497 | 1,759 | 949 | 923 | −63 % |
| kept after the last round, MB | 2,210 | 1,759 | 226 | 225 | −90 % |
| working memory of a task, MB | 1,063 | 654 | 654 | 570 | −46 % |
| moved between stages, GB | 9.06 | 4.75 | 2.98 | 2.91 | −68 % |
| put on disk for lack of memory, GB | 2.73 | 1.66 | 0.76 | 0.74 | −73 % |
| **100,000 rows, `dt m`:** seconds | 35.5 | 22.4 | 20.0 | | −44 % (B) |
| kept by Spark, at most, MB | 600 | 518 | 294 | | −51 % (B) |
| executor's heap in use after a round, at most, MB | 660 | 577 | 352 | | −47 % (B) |
| **Nursery, `dt m`:** seconds | 11.5 | 9.1 | 9.1 | 8.7 | −24 % |
| Spark jobs | 274 | 143 | 174 | 178 | −35 % |
| kept by Spark, at most, MB | 67 | 102 | 44 | 44 | −34 % |

Two things to know before reading more into it:

- **The peak of the containers hardly changes** (3.7 GB with a million rows today, 3.9 GB with C). Java takes the memory it is allowed to have and gives little back, so the peak shows the limit, not the need. The need shows in what is still in use after a collection, in what goes to disk, and in how little memory a search can do with; the last is measured in Task 6.
- **Small files gain least.** Nursery's 8.7 s are mostly planning and starting 178 jobs. Fewer than that needs an engine without Spark, which is Phase 12.

Tried and left out: telling Spark that the tables with one row per decision table are small (`broadcast`): 109 s instead of 111 s, no more than runs differ by; Spark finds out by itself.

## Owner decisions

Accepted by the owner on 2026-12-26 as proposed.

1. **Order: what pays most comes first,** and each step is a commit of its own that stays only if its numbers are better in time or in memory and not worse in the other by more than 5 %. For the step that copies only the rows that move on, which was added during the work, a slight growth of what Spark keeps is accepted (owner, 2026-12-31): 530 MB instead of 445 MB with 100,000 rows, for 11 % less time.
2. **The limit for "worse" on small files:** nothing gets slower by more than 5 %. A search on a file of a few rows takes under 2 seconds today, most of it Spark's own start.
3. **`log` keeps its score as it is.** 2.5 % of the time is not worth a second way to compute it.
4. **Not in this part:** numbers instead of texts for the values, and another storage format for what is kept. Both need an extra pass over the data; they are tried only if a step below leaves memory as the limit.
5. **The document** `docs/benchmarks/engine-optimizations.md`, which also has the comparison before and after that was planned as `engine.md` (owner, 2027-01-01), is in English, like everything else in `docs/`.

## Global Constraints

- The rules stay equal to those of the reference implementation: `EngineOracleSpec`, `WideTablesSpec` and all golden files pass after every step, without a change to a golden file. This is no behavior change, so there is no registry number.
- `spark-rules` compiles against Spark's public API only, and brings no uploaded data to the driver (`collect-guard.txt`; one row of counts per round is the one exception, with its reason).
- The benchmark's cases, data and settings stay as they are between `before` and `after`; the report refuses anything else.
- Memory is measured after every step, not only time.
- Code and comments name no phases, tasks or steps.
- Commits as in part 1: `perf(rules): …`, on `master-ai`, no attribution.

## Review Focus

- **Two nodes with the same conditions reached in another order** have to stay one node with one number, or their rows are counted twice as often and the work grows with every round.
- **An empty text is a value** (a missing one, registry #9), a null in the row means "used already": the two must never be mixed up, also when all values of a row are used.
- **A rule set with ties**: the earliest column wins, as before; the number of a node must not take part in any choice.
- **`is` mode with columns that have one value only** (no rules for them) and with a decision in the first, a middle and the last column: positions in a row are not positions in the file.
- **Interrupting a run** between the queries of a round still stops it, and a stuck rule still gives the message with the names of its decision attributes.

---

### Task 1: The state before

- [x] `make benchmark L=before` with the engine as it is (2026-12-26, 61 min); `docs/benchmarks/engine-optimizations.md` with one side.

### Task 2: Rows carry their values, and candidates are counted once

**Files:** `spark-rules/src/main/scala/org/kduda/greedy/rules/{DecisionTables,Rounds}.scala`, `spark-rules/collect-guard.txt`; tests `DecisionTablesSpec`, `RoundsSpec`.

**Interfaces:** `Prepared(rows: DataFrame, tables: Vector[TableSpec])` with `rows`: `table int, row long, decision string, vals array<string>`; `cells` is gone.

- [ ] **Step 1: Failing tests.** `DecisionTablesSpec`: the prepared rows of a small table in both modes, with their values in the order of the condition columns. `RoundsSpec`: rules that reach the same conditions in another order share one group of members, and each of its rows is there once (seen in the counts of the round after).
- [ ] **Step 2:** Members and rules hold `vals`; a round takes them apart with `posexplode`, without the attributes that the node uses already. The count per decision is summed up per value with a window, so the members are read once. One way into a new node is enough, because its rows are the same from everywhere: `min` over the ways instead of `distinct` over the members. Stuck and unfinished rules are counted in one query of one row.
- [ ] **Step 3:** `make test-one T='*EngineOracleSpec'`, `make golden`, `make benchmark L=rows-with-values CASES='nursery|10000|columns: 20'`; the section in `engine-optimizations.md` with its charts. Commit `perf(rules): …`.

Expected: time with 100,000 rows −35 %, with a million −50 %, nursery −20 %; what goes between stages with a million rows −45 %; jobs per round from 31 to 16. What is kept grows for small tables until Task 4.

### Task 3: A node is a number

- [ ] **Step 1: Failing test.** `RoundsSpec`: two rules with the conditions A then B and B then A are in the same node in round 3.
- [ ] **Step 2:** The new nodes of a round are found by their sorted conditions once, get a number each, and that number is the only key of the joins and counts of the next round. A value that a node uses is taken out of the row (null), so the members need no list of conditions.
- [ ] **Step 3:** The same checks and measurements (`L=numbered-nodes`), section, commit.

Expected, together with Task 4: time with a million rows from 205 to 129 s; what goes between stages from 4.8 to 3.0 GB.

### Task 4: What a round no longer needs is released

**Files:** `Rounds.scala`; `docker/spark/spark-defaults.conf`; `AcceptanceSpec` (checkpoints during a run).

- [ ] **Step 1: Failing test** in `AcceptanceSpec`: once a search on nursery has ended and before its session closes, Spark keeps no more than the finished rules and the tables of the last two rounds.
- [ ] **Step 2:** Two things hold on to old tables, and both have to go. For nursery, at most and after the last round: 67 and 49 MB today, 71 and 12 MB when only the first is dealt with, 49 and 31 MB when only the second is, 44 and 13 MB with both.
  - The server remembers the last 16 plans of a session with all their tables. `spark.connect.session.planCache.enabled false` in `docker/spark/spark-defaults.conf`; the engine never sends the same plan twice, so nothing is lost.
  - The client tells the server that a table is no longer needed when its own garbage collector finds the reference gone, which in a quiet JVM may take minutes. Spark has no call to release a checkpoint. `Rounds` asks for a collection after a round, at most every 2 seconds; how long it takes in the app's container is measured (expected: under 100 ms).
- [ ] **Step 3:** The same checks and measurements (`L=released-rounds`), section, commit.

Expected: at most 0.95 GB kept with a million rows instead of 2.5 GB, 44 MB instead of 67 MB for nursery.

### Task 5: The preparation reads the table fewer times

- [ ] **Step 1:** `DecisionTablesSpec` covers groups of equal rows, ties and columns with one value already; add a table where every row is in such a group, and one in `is` mode where only the middle column has two decisions.
- [ ] **Step 2:** Every group of equal conditions takes its most common decision in one aggregation (a group of one row is no special case); tables with fewer than two decisions are left out after the rows are kept, not before. Today the kept rows of a decision table all end up in one part, which one processor works on, because the last step joins them by the number of their table; keeping them before that step leaves them spread.
- [ ] **Step 3:** The same checks and measurements (`L=preparation`), section, commit.

Expected: the first round with a million rows from 32 to 18 s.

### Task 6: The state after, and the document

- [ ] **Step 1:** The report draws the charts of a step from its series and the one before (`engine/<step>-time.svg`, `engine/<step>-memory.svg`); failing tests in `BenchmarkReportSpec` first.
- [ ] **Step 2:** `make benchmark L=after` on all cases, `make benchmark-report`: both sides in `docs/benchmarks/engine-optimizations.md`.
- [ ] **Step 3:** How little memory is enough: the case with a million rows with an executor of 2, 1.5 and 1 GB, with the engine of before and of after; seconds and what goes to disk, or that it fails. Both in the document.
- [ ] **Step 4:** `docs/benchmarks/engine-optimizations.md`: first the result in one chart for time and one for memory; then for each optimization what was slow or large and how that was seen, what was changed, with a small example, why it helps, its charts and numbers; last what was tried and left out. Linked from `README.md` and `engine.md`.
- [ ] **Step 5:** `AcceptanceSpec` takes the new numbers as its limits: jobs per round, tables kept during a run.
- [ ] **Step 6:** The whole verification (audit, build, integration tests, golden, acceptance, trivy, smoke), the register of vulnerabilities, notes, `PLAN.md`; one review by a fresh reviewer; `make down`.
