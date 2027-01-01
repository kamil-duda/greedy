# How the engine got faster

Finding the rules of a table with a million rows took 412 seconds and takes 100 now, a quarter of the time. What Spark keeps from round to round went down from 2.5 GB to 0.9 GB, and what does not fit into memory and goes to disk from 2.7 GB to 0.1 GB. With real files of around ten thousand rows, the time is 17 to 59 % shorter and less than two thirds of the memory is kept.

Not every number got better. With many columns Spark keeps as much as before (20 columns: 510 and 517 MB) or somewhat more (40 columns: 1,051 and 1,213 MB), while the search takes 44 and 36 % of the time. In the two largest cases more is in use in the executor when a round ends: 1,080 MB instead of 725 with 40 columns, 1,115 instead of 998 with a million rows. And a task works with some 200 MB even on a small file, where it was often less.

The rules are the same, one for one: every step was checked against the reference implementation and against all golden files. No library was added, and Spark has the same processors and the same memory as before.

![Time to find the rules, step by step](engine/steps-time.svg)

![Most kept from round to round, step by step](engine/steps-memory.svg)

The numbers of that search, on a generated table with 1,000,000 rows and 10 columns, rules for the last column by `m`:

<!-- numbers of the largest case -->

| After | seconds | processor time, s | kept, MB | working memory of a task, MB | between stages, MB | to disk, MB | Spark jobs |
|---|---:|---:|---:|---:|---:|---:|---:|
| before | 412 | 888 | 2,497 | 1,063 | 9,060 | 2,728 | 256 |
| rows-with-values | 199 | 457 | 1,602 | 654 | 4,324 | 1,495 | 148 |
| numbered-nodes | 127 | 297 | 1,667 | 654 | 2,981 | 775 | 189 |
| rows-that-move-on | 107 | 242 | 1,268 | 654 | 1,959 | 867 | 198 |
| released-rounds | 112 | 253 | 733 | 654 | 2,070 | 837 | 199 |
| preparation | 97 | 226 | 759 | 570 | 1,959 | 849 | 203 |
| smaller-parts | 100 | 241 | 938 | 437 | 2,482 | 101 | 204 |

<!-- end of numbers -->

*Kept* is what Spark holds from round to round, in memory and, where that is full, on disk. *Between stages* is what Spark sorts by a key, writes to files and reads again to bring rows with the same key together; most of the time of a large search goes there. *To disk* is what the work of a round did not find room for in memory.

[All cases before and after](#all-cases-before-and-after) and [how it was measured](#how-it-was-measured) are at the end of this page. Its text is written by hand; `make benchmark-report` writes the tables between the marks and draws the charts, from the numbers in [engine/](engine/), which `make benchmark` measures. The numbers of single trials are in [engine/trials/](engine/trials/).

## What the engine does

Every row of the table grows a rule of its own. A rule starts without conditions and gets one more in each round, the best of those its row offers, until all rows that match it have the same decision. All rules grow at the same time, so there are only as many rounds as the longest rule has conditions.

To choose a condition, a round has to know for every candidate how many of the matching rows it would leave, and how many of them have the rule's decision. Rules with the same conditions match the same rows, so these rows are counted once for all of them. Such a group is called a *node* below, and the rows behind it are its *members*. A row can be a member of many nodes at once: with 100,000 rows, the third round has 179,000 members.

The examples below use this table:

| row | outlook | wind | trip |
|---:|---|---|---|
| 1 | sunny | weak | yes |
| 2 | sunny | strong | no |
| 3 | rain | weak | no |

## 1. Rows carry their values, and candidates are counted once

**What was slow.** The table was kept as single cells, one row for each value:

| row | column | value |
|---:|---|---|
| 1 | outlook | sunny |
| 1 | wind | weak |
| 2 | outlook | sunny |
| … | … | … |

A round had to join its members with this table to learn their values, and with the table of decisions to learn those. It did that twice, once to count the rows of each candidate and once to count those of each decision, and a third time to find the members of the next round. The rules were joined with the cells too, and then with both counts. With 100,000 rows and 10 columns, the third round computed the same 1.6 million cells three times.

**How it was seen.** By counting the rows of every step of a round, and in Spark's list of stages: the same join stood in it three times. Every join means that both sides go between stages.

**What changed.**

- A row has its values with it, as a list: `1 | yes | [sunny, weak]`. A round takes the list apart where the row is, without a join.
- The number of rows with a candidate is the sum of its rows with each decision, so the second count follows from the first, and the members are read once.
- Two rules can come to the same conditions in another order, one by `outlook` first, the other by `wind`. The rows behind them are the same whichever way they come, so one of the ways is enough. Before, all ways brought their rows, and Spark compared all of them to remove those that came twice.
- Whether a rule is stuck and how many rules are left is one question to Spark instead of two.

**Why it helps.** The most expensive thing in Spark is to bring rows together that lie apart. A round did it for the members' cells three times, and now does it once to count and once to move on.

![Time, in percent of the engine at first](engine/rows-with-values-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/rows-with-values-memory.svg)

<!-- numbers of rows-with-values -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 12 | 9.3 | -20 % | 67 | 100 | +50 % | 72 | 86 | +19 % | 0 | 0 | – |
| nursery dt log | 14 | 12 | -17 % | 63 | 73 | +16 % | 69 | 83 | +20 % | 0 | 0 | – |
| nursery is m | 20 | 14 | -31 % | 231 | 244 | +5 % | 319 | 237 | -26 % | 0 | 0 | – |
| nursery is log | 23 | 17 | -29 % | 222 | 246 | +11 % | 293 | 229 | -22 % | 0 | 0 | – |
| 10,000 rows | 9.3 | 7.2 | -22 % | 44 | 33 | -24 % | 53 | 43 | -18 % | 0 | 0 | – |
| 100,000 rows | 35 | 23 | -36 % | 600 | 562 | -6 % | 780 | 522 | -33 % | 0 | 0 | – |
| 1,000,000 rows | 412 | 199 | -52 % | 2,497 | 1,602 | -36 % | 9,060 | 4,324 | -52 % | 2,728 | 1,495 | -45 % |
| 20 columns | 84 | 68 | -19 % | 510 | 761 | +49 % | 1,834 | 2,705 | +47 % | 725 | 717 | -1 % |

- 1,000,000 rows, without it: measured once, by the first run after the start
- 1,000,000 rows, with it: measured once, by the first run after the start

<!-- end of numbers -->

## 2. A node is a number

**What was slow.** A node was known by the list of its conditions, such as `[(outlook, sunny), (wind, weak)]`. This list stood in every member and every rule, and it was part of the key of every join and every count. Spark compares keys all the time: when it sorts, when it looks up a group, when it joins.

**How it was seen.** Java Flight Recorder, which looks at what a process is doing many times a second, found the executor comparing lists in 22 % of its samples on the table with a million rows, more than anything else. About half of the memory the executor asked for was for reading these lists.

**What changed.** At the end of a round the new nodes are found once, by their lists, and each gets a number. The next round uses nothing but the number. A value that the node has a condition on is taken out of the row, so a member does not need the list either to know which candidates are left:

| | node | values |
|---|---|---|
| before | `[(outlook, sunny)]` | `[sunny, weak]` |
| now | `17` | `[–, weak]` |

**Why it helps.** Two numbers are compared in one instruction, two lists in hundreds. The rows are smaller as well, and get smaller with every round, so less goes between stages and less is kept.

![Time, in percent of the engine at first](engine/numbered-nodes-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/numbered-nodes-memory.svg)

<!-- numbers of numbered-nodes -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 9.3 | 8.9 | -4 % | 100 | 60 | -40 % | 86 | 70 | -18 % | 0 | 0 | – |
| nursery dt log | 12 | 11 | -3 % | 73 | 49 | -33 % | 83 | 68 | -18 % | 0 | 0 | – |
| nursery is m | 14 | 13 | -6 % | 244 | 244 | -0 % | 237 | 180 | -24 % | 0 | 0 | – |
| nursery is log | 17 | 16 | -4 % | 246 | 247 | +0 % | 229 | 183 | -20 % | 0 | 0 | – |
| 10,000 rows | 7.2 | 6.8 | -6 % | 33 | 43 | +29 % | 43 | 31 | -29 % | 0 | 0 | – |
| 100,000 rows | 23 | 20 | -13 % | 562 | 445 | -21 % | 522 | 354 | -32 % | 0 | 0 | – |
| 1,000,000 rows | 199 | 127 | -36 % | 1,602 | 1,667 | +4 % | 4,324 | 2,981 | -31 % | 1,495 | 775 | -48 % |
| 20 columns | 68 | 49 | -28 % | 761 | 966 | +27 % | 2,705 | 2,282 | -16 % | 717 | 295 | -59 % |

- 1,000,000 rows, without it: measured once, by the first run after the start
- 1,000,000 rows, with it: measured once, by the first run after the start

<!-- end of numbers -->

## 3. Only the rows that move on are copied

**What was large.** The first step had a price that small tables hide. To find the members of the next round, a round took every member apart into its values and gave each of them a copy of the whole row, because the row is needed where it arrives. With 20 columns that is 19 copies of 19 values for each member, and most of them were thrown away: a row moves on only by a value that some rule of its node has chosen.

**How it was seen.** In the benchmark with 20 columns, step 1 made the search faster, but let more go between stages and kept more than the engine at first.

**What changed.** Before a row is taken apart, a round looks up which columns the rules of its node chose, often two or three of them, and takes out only these values. A node without a rule that goes on has no such columns, so its rows are not copied at all.

**Why it helps.** The number of copies follows the choices of the rules and no longer the number of columns.

**What it cost.** With 100,000 rows, Spark kept up to 530 MB at this point, 19 % more than after the step before, for 11 % less time. The next step takes that away again.

![Time, in percent of the engine at first](engine/rows-that-move-on-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/rows-that-move-on-memory.svg)

<!-- numbers of rows-that-move-on -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 8.9 | 8.7 | -3 % | 60 | 76 | +27 % | 70 | 29 | -58 % | 0 | 0 | – |
| nursery dt log | 11 | 11 | -3 % | 49 | 64 | +30 % | 68 | 36 | -47 % | 0 | 0 | – |
| nursery is m | 13 | 12 | -6 % | 244 | 214 | -12 % | 180 | 88 | -51 % | 0 | 0 | – |
| nursery is log | 16 | 16 | -2 % | 247 | 247 | +0 % | 183 | 88 | -52 % | 0 | 0 | – |
| 10,000 rows | 6.8 | 6.8 | -1 % | 43 | 40 | -7 % | 31 | 18 | -42 % | 0 | 0 | – |
| 100,000 rows | 20 | 18 | -11 % | 445 | 530 | +19 % | 354 | 231 | -35 % | 0 | 0 | – |
| 1,000,000 rows | 127 | 107 | -16 % | 1,667 | 1,268 | -24 % | 2,981 | 1,959 | -34 % | 775 | 867 | +12 % |
| 20 columns | 49 | 40 | -18 % | 966 | 732 | -24 % | 2,282 | 918 | -60 % | 295 | 397 | +35 % |

- 1,000,000 rows, without it: measured once, by the first run after the start

<!-- end of numbers -->

## 4. What a round no longer needs is released

**What was large.** Each round leaves its result with the executors, because the next one is computed from it. The one after that does not need it any more, but it stayed: with a million rows, Spark kept up to 2.5 GB, of which only a small part was still of use. When the memory is full Spark writes what it keeps to disk, and the work of the rounds has less room.

**How it was seen.** The list of stored tables in Spark's own pages grew from round to round and never got shorter. Three things held on to them:

- Spark's server remembers the last 16 queries of a session, to save the analysis if one comes again. Each of them holds its tables.
- Spark lets go of a table when the program that asked for it no longer refers to it, which only Java's garbage collection finds out. A process that waits for Spark makes little garbage, so it may not collect for minutes.
- The engine itself held on to the prepared table until the end, although only the first round reads it.

**What changed.** The server no longer remembers queries (`spark.connect.session.planCache.enabled` in `docker/spark/spark-defaults.conf`; the engine never sends the same one twice). After a round, at most every two seconds for all searches together, the engine asks Java to collect, once nothing refers to the round before. And it lets go of the prepared table after the first round.

**Why it helps.** Each of the first two alone keeps the tables, so only both together free them. For Nursery, the most that was kept and what was left after the last round:

| | at most, MB | at the end, MB |
|---|---:|---:|
| as it was | 67 | 49 |
| the server forgets queries | 71 | 12 |
| the engine asks for a collection | 49 | 31 |
| both | 44 | 13 |

(Measured with a prototype that did not yet let go of the prepared table.)

**What it costs.** A collection stops the process that asks for it, and in the app that is the one that serves the pages. In its container there were five in a search on Nursery (`is`, `m`), half of them shorter than 85 milliseconds and the longest 94, no longer than those that Java makes by itself.

Small files are not slower, although the table below says so, for `dt m` by 20 %: its two columns were measured on different days. Measured again within the same hour, `dt m` took 9.1 seconds without this step and 9.3 with it, and 100,000 rows 18.3 and 17.9.

![Time, in percent of the engine at first](engine/released-rounds-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/released-rounds-memory.svg)

<!-- numbers of released-rounds -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 8.7 | 10 | +20 % | 76 | 33 | -57 % | 29 | 29 | +0 % | 0 | 0 | – |
| nursery dt log | 11 | 12 | +12 % | 64 | 29 | -55 % | 36 | 36 | +0 % | 0 | 0 | – |
| nursery is m | 12 | 13 | +6 % | 214 | 86 | -60 % | 88 | 88 | -0 % | 0 | 0 | – |
| nursery is log | 16 | 15 | -3 % | 247 | 92 | -63 % | 88 | 85 | -4 % | 0 | 0 | – |
| 10,000 rows | 6.8 | 6.9 | +2 % | 40 | 13 | -68 % | 18 | 18 | +0 % | 0 | 0 | – |
| 100,000 rows | 18 | 17 | -6 % | 530 | 157 | -70 % | 231 | 231 | +0 % | 0 | 0 | – |
| 1,000,000 rows | 107 | 112 | +5 % | 1,268 | 733 | -42 % | 1,959 | 2,070 | +6 % | 867 | 837 | -3 % |
| 20 columns | 40 | 38 | -4 % | 732 | 517 | -29 % | 918 | 1,025 | +12 % | 397 | 394 | -1 % |

<!-- end of numbers -->

## 5. A shorter preparation

**What was slow.** Before the first round, rows with equal conditions and different decisions are replaced by one row with the most common decision. The preparation split the table in rows that have such a twin and rows that do not, treated them differently and put them together again, and read the table for each part. Last it left out the tables in which only one decision remained, by a join on the number of the table. In a search for one column there is only one such number, so this join sent all rows to the same place, and from then on one processor worked on them while the other had nothing to do.

**How it was seen.** In the first round, one task had all the rows and the others none.

**What changed.** Every group of rows with equal conditions takes its most common decision in the same way; a group of one row has only one to choose from. And the rows are kept before the join by the number of the table, not after it, so they stay spread over all processors.

**Why it helps.** The table is read fewer times, and both processors work from the first round on.

The 6 % that 100,000 rows seem to lose in the table below are chance as well: within the same hour it was 17.9 seconds without this step, and 16.5 and 17.7 with it.

![Time, in percent of the engine at first](engine/preparation-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/preparation-memory.svg)

<!-- numbers of preparation -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 10 | 8.4 | -19 % | 33 | 41 | +26 % | 29 | 25 | -16 % | 0 | 0 | – |
| nursery dt log | 12 | 11 | -11 % | 29 | 28 | -2 % | 36 | 25 | -30 % | 0 | 0 | – |
| nursery is m | 13 | 11 | -16 % | 86 | 86 | -0 % | 88 | 83 | -5 % | 0 | 0 | – |
| nursery is log | 15 | 14 | -6 % | 92 | 91 | -0 % | 85 | 84 | -0 % | 0 | 0 | – |
| 10,000 rows | 6.9 | 7 | +1 % | 13 | 13 | +0 % | 18 | 17 | -4 % | 0 | 0 | – |
| 100,000 rows | 17 | 18 | +6 % | 157 | 157 | -0 % | 231 | 236 | +2 % | 0 | 0 | – |
| 1,000,000 rows | 112 | 97 | -14 % | 733 | 759 | +3 % | 2,070 | 1,959 | -5 % | 837 | 849 | +1 % |
| 20 columns | 38 | 38 | -1 % | 517 | 517 | -0 % | 1,025 | 949 | -7 % | 394 | 395 | +0 % |
| 40 columns | – | – | – | – | – | – | – | – | – | – | – | – |

- 40 columns: not measured without it
- 40 columns, with it: org.apache.spark.SparkException: [CHECKPOINT_RDD_BLOCK_ID_NOT_FOUND] Checkpoint block rdd_180_0 not found!

<!-- end of numbers -->

## 6. Smaller parts, for tables with many columns

**What was wrong.** With 40 columns the engine of the first five steps did not get faster, it failed: the executor ran out of memory, where the engine at first had needed seven minutes and finished.

**How it was seen.** In the last run of the benchmark, which has a case with 40 columns; the steps had been measured with 20. The executor's log named the place: a task was merging 133 files of counts that it had put on disk, each with a buffer that Spark does not count as memory in use.

Spark decides how many tasks share the work by the size of the data, compressed, and puts up to 64 MB into one. That was right when the data were single cells. Rows that carry their values are small: in the second round, 782,000 rows had 75 MB and went to three tasks. But the round takes them apart, and each task had ten million values to count.

**What changed.** A part has at most 8 MB (`spark.sql.adaptive.advisoryPartitionSizeInBytes` in `docker/spark/spark-defaults.conf`), and the engine itself stayed as it was. The number of tasks still follows from the size of the data: more rows or columns make more tasks, not larger ones, up to the 200 that Spark splits data into at most.

**Why it helps.** What a task needs no longer depends on how wide the table is. It has room for about 500 MB here:

| | 40 columns, parts of 8 MB | 40 columns, 16 MB | 80 columns, 8 MB |
|---|---:|---:|---:|
| seconds | 150 | 159 | 495 |
| working memory of a task, MB | 288 | 436 | 237 |
| to disk, MB | 69 | 661 | 741 |

**What it costs.** With a million rows, Spark keeps 938 MB instead of 759 MB and moves 2.5 GB between stages instead of 2.0 GB, probably because smaller parts compress less well. The time is the same, and what goes to disk falls from 849 to 101 MB.

Small files are not slower, although the table below says so for Nursery: its two columns were measured hours apart. Measured again within half an hour, `dt m` took 8.7 seconds with parts of 64 MB and 8.4 with 8 MB, `is log` 14.4 and 14.3.

![Time, in percent of the engine at first](engine/smaller-parts-time.svg)

![Most kept from round to round, in percent of the engine at first](engine/smaller-parts-memory.svg)

<!-- numbers of smaller-parts -->

| Case | seconds, without it | seconds, with it | change | kept, MB, without it | kept, MB, with it | change | between stages, MB, without it | between stages, MB, with it | change | to disk, MB, without it | to disk, MB, with it | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 8.4 | 9.2 | +9 % | 41 | 41 | -0 % | 25 | 22 | -11 % | 0 | 0 | – |
| nursery dt log | 11 | 12 | +6 % | 28 | 28 | +0 % | 25 | 25 | +0 % | 0 | 0 | – |
| nursery is m | 11 | 11 | +1 % | 86 | 86 | +0 % | 83 | 83 | -0 % | 0 | 0 | – |
| nursery is log | 14 | 16 | +11 % | 91 | 91 | +0 % | 84 | 79 | -6 % | 0 | 0 | – |
| 10,000 rows | 7 | 6.9 | -1 % | 13 | 13 | +0 % | 17 | 17 | +0 % | 0 | 0 | – |
| 100,000 rows | 18 | 18 | +1 % | 157 | 157 | +0 % | 236 | 239 | +1 % | 0 | 0 | – |
| 1,000,000 rows | 97 | 100 | +3 % | 759 | 938 | +24 % | 1,959 | 2,482 | +27 % | 849 | 101 | -88 % |
| 20 columns | 38 | 37 | -3 % | 517 | 517 | -0 % | 949 | 1,067 | +12 % | 395 | 0 | -100 % |
| 40 columns | – | 149 | – | – | 1,213 | – | – | 5,270 | – | – | 70 | – |

- 40 columns, without it: org.apache.spark.SparkException: [CHECKPOINT_RDD_BLOCK_ID_NOT_FOUND] Checkpoint block rdd_180_0 not found!
- 40 columns, with it: measured once, by the first run after the start

<!-- end of numbers -->

## How little memory is enough

The same table with 1,000,000 rows, and an executor that gets less memory than the 2 GB it has in this project:

| Memory of the executor | seconds, before | seconds, now | to disk, before, MB | to disk, now, MB |
|---|---:|---:|---:|---:|
| 2 GB | 412 | 100 | 2,728 | 101 |
| 1.5 GB | 430 | 99 | 4,309 | 88 |
| 1 GB | 444 | 109 | 5,319 | 270 |

Both engines finish with 1 GB, because Spark writes to disk what does not fit, and both find the same rules. With 1 GB each takes 8 to 9 % longer than with 2 GB. The difference is in what that takes: the engine at first wrote 5.3 GB to disk, the engine now 0.3 GB. This is room to spare, not advice to give it less: the files people bring may be larger or of another shape than this one, so the executor keeps its 2 GB.

## Settings of Spark and Java

Each was tried alone, on the engine after step 5. Two runs of the very same engine and settings, an hour apart, differed by up to 7 %, so a smaller difference says nothing.

| | Nursery `dt m`, s | 100,000 rows, s |
|---|---:|---:|
| as it is, at the start and at the end of the trials | 8.6, 8.4 | 16.5, 17.7 |
| 8 shuffle partitions instead of 200 | 7.6 | 16.1 |
| 32 shuffle partitions | 7.7 | 16.3 |
| no adaptive execution, 8 partitions | 10.6 | 18.6 |
| no generated code | 9.5 | 19.5 |
| parallel garbage collector for the executor instead of G1 | 8.3 | 17.1 |
| generational ZGC for the executor | 8.7 | 17.9 |
| 0.8 of the heap for Spark's work and tables instead of 0.6 | 8.4 | 16.3 |
| the server looks for released tables every 10 s instead of every minute | 8.5 | 17.9 |
| 512 MB for the server instead of 1 GB | 8.6 | 17.1 |

Adaptive execution and generated code earn their place and stay on. The collectors, the share of the heap and the server's memory make no difference that can be told from chance, so they stay as they are.

Fewer shuffle partitions would make Nursery about a tenth faster, which is less than a second. They are left at 200 all the same, because that number is also the most tasks Spark can split a large table into: with 32, the parts of a table with many columns could not stay small, which is what step 6 is about. Nobody knows what files the app will get, so no setting is fitted to the ones measured here.

## What was tried and left out

- **Telling Spark which tables are small.** The tables with one row per decision table could be sent to every task instead of being joined through files. 109 s instead of 111 s with a million rows, no more than two runs differ by: Spark finds it out by itself while it runs.
- **A cheaper way to compute `log`.** Its powers take 2.5 % of the executor's time on Nursery, not enough for a second way to compute the same number.
- **Numbers instead of texts for the values,** and another format for what is kept. Both need one more pass over the data, and the memory is no longer what limits a search.

## What is left

Small files gain least. A search on a file of a few thousand rows is mostly planning: every round is six queries and some twenty Spark jobs, however small the table is, and Spark plans and starts each of them. That cannot be made much shorter with Spark.

For very large tables with many columns the parts of step 6 do not stay small for ever. Spark splits what goes between two stages into 200 parts at most, which is 1.6 GB in parts of 8 MB; beyond that the parts grow again. The widest table tried had 80 columns and 10,000 rows, the longest 10 columns and a million rows. A table that is both has not been tried.

## All cases, before and after

*Kept* and *to disk* are what they are in the first table. *In use* is what is left on a process's heap after collecting the garbage at the end of a round, at most. All of them follow what the engine needs. The peak of the containers, under “What it is made of”, does not: Java keeps memory it has once taken, so the peak is near the limits (heaps of 1 GB and 2 GB) even for small files.

### Real files

Nursery has 12,960 rows and 9 columns, Mushroom 8,124 rows and 23. `dt` finds rules for the last column, `is` for each; `m` and `log` are the ways to choose conditions.

![Time to find the rules](engine/files-time.svg)

![Executor: most memory in use after a round](engine/files-memory.svg)

<!-- numbers of files -->

| Case | seconds, before | seconds, after | change | kept, MB, before | kept, MB, after | change | to disk, MB, before | to disk, MB, after | change | executor in use, MB, before | executor in use, MB, after | change | server in use, MB, before | server in use, MB, after | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | 12 | 9.2 | -20 % | 67 | 41 | -38 % | 0 | 0 | – | 124 | 98 | -21 % | 161 | 142 | -12 % |
| nursery dt log | 14 | 12 | -17 % | 63 | 28 | -56 % | 0 | 0 | – | 123 | 86 | -30 % | 172 | 154 | -11 % |
| nursery is m | 20 | 11 | -45 % | 231 | 86 | -63 % | 0 | 0 | – | 290 | 143 | -51 % | 158 | 141 | -11 % |
| nursery is log | 23 | 16 | -32 % | 222 | 91 | -59 % | 0 | 0 | – | 282 | 151 | -46 % | 173 | 152 | -12 % |
| mushroom dt m | 6.7 | 5.1 | -25 % | 31 | 10 | -66 % | 0 | 0 | – | 87 | 66 | -25 % | 134 | 119 | -11 % |
| mushroom dt log | 8.9 | 6.1 | -31 % | 33 | 10 | -68 % | 0 | 0 | – | 92 | 67 | -27 % | 138 | 123 | -11 % |
| mushroom is m | 23 | 9.4 | -59 % | 519 | 194 | -63 % | 0 | 0 | – | 579 | 250 | -57 % | 140 | 124 | -11 % |
| mushroom is log | 41 | 18 | -55 % | 528 | 233 | -56 % | 0 | 0 | – | 589 | 290 | -51 % | 160 | 139 | -13 % |

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | before | 11 – 13 | 8 | 274 | 277 | 950 | 13 + 15 | 0.7 + 0.2 | 1,867 + 2,300 | 170 | 72 |
| nursery dt m | after | 8 – 10 | 8 | 191 | 192 | 950 | 10 + 12 | 0.2 + 0.3 | 1,527 + 1,611 | 203 | 22 |
| nursery dt log | before | 14 – 15 | 8 | 267 | 270 | 872 | 17 + 20 | 0.8 + 0.3 | 1,743 + 2,192 | 170 | 69 |
| nursery dt log | after | 11 – 12 | 8 | 191 | 198 | 872 | 12 + 16 | 0.4 + 0.2 | 1,352 + 1,978 | 203 | 25 |
| nursery is m | before | 20 – 21 | 8 | 263 | 329 | 4,903 | 14 + 37 | 0.5 + 0.4 | 1,698 + 2,621 | 149 | 319 |
| nursery is m | after | 11 – 12 | 8 | 191 | 239 | 4,903 | 9.7 + 17 | 0.3 + 0.2 | 1,370 + 2,611 | 206 | 83 |
| nursery is log | before | 22 – 24 | 8 | 255 | 318 | 3,590 | 16 + 43 | 0.7 + 0.4 | 1,570 + 2,890 | 242 | 293 |
| nursery is log | after | 14 – 16 | 8 | 193 | 238 | 3,590 | 16 + 25 | 0.4 + 0.4 | 1,301 + 2,195 | 206 | 79 |
| mushroom dt m | before | 6.2 – 7.2 | 3 | 108 | 110 | 65 | 9.6 + 7.9 | 0.4 + 0.1 | 1,712 + 1,840 | 169 | 21 |
| mushroom dt m | after | 4.5 – 5.6 | 3 | 77 | 78 | 65 | 6.3 + 6.3 | 0.1 + 0.1 | 1,206 + 1,441 | 203 | 5.8 |
| mushroom dt log | before | 8.2 – 9.4 | 3 | 113 | 115 | 32 | 11 + 12 | 0.4 + 0.2 | 1,550 + 1,704 | 169 | 24 |
| mushroom dt log | after | 5.8 – 6.9 | 3 | 76 | 77 | 32 | 7 + 8.9 | 0.2 + 0.1 | 1,193 + 1,439 | 203 | 5.7 |
| mushroom is m | before | 21 – 24 | 4 | 140 | 203 | 1,422 | 12 + 47 | 0.4 + 0.5 | 1,658 + 2,811 | 321 | 438 |
| mushroom is m | after | 9.2 – 10 | 4 | 101 | 137 | 1,422 | 6.7 + 17 | 0.2 + 0.3 | 1,389 + 2,254 | 227 | 76 |
| mushroom is log | before | 40 – 42 | 7 | 222 | 320 | 476 | 22 + 84 | 0.9 + 0.8 | 1,803 + 2,901 | 321 | 724 |
| mushroom is log | after | 18 – 19 | 7 | 168 | 217 | 476 | 11 + 34 | 0.5 + 0.5 | 1,387 + 2,512 | 235 | 117 |

</details>

<!-- end of numbers -->

### More rows

Generated tables with 10 columns, rules for the last by `m`. Both scales of the first chart grow by the factor of ten.

![Time as the rows grow](engine/rows-time.svg)

![Kept from round to round as the rows grow](engine/rows-memory.svg)

<!-- numbers of rows -->

| Case | seconds, before | seconds, after | change | kept, MB, before | kept, MB, after | change | to disk, MB, before | to disk, MB, after | change | executor in use, MB, before | executor in use, MB, after | change | server in use, MB, before | server in use, MB, after | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 rows | 5.2 | 4.4 | -15 % | 4 | 1 | -75 % | 0 | 0 | – | 61 | 57 | -5 % | 132 | 121 | -9 % |
| 10,000 rows | 9.3 | 6.9 | -25 % | 44 | 13 | -71 % | 0 | 0 | – | 102 | 70 | -31 % | 145 | 129 | -11 % |
| 100,000 rows | 35 | 18 | -50 % | 600 | 157 | -74 % | 0 | 0 | – | 660 | 215 | -67 % | 142 | 130 | -8 % |
| 1,000,000 rows | 412 | 100 | -76 % | 2,497 | 938 | -62 % | 2,728 | 101 | -96 % | 998 | 1,115 | +12 % | 117 | 122 | +5 % |

- 1,000,000 rows, before: measured once, by the first run after the start

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 rows | before | 4.8 – 5.9 | 4 | 147 | 148 | 798 | 8.6 + 5.8 | 0.2 + 0.1 | 1,150 + 1,687 | 135 | 4.5 |
| 1,000 rows | after | 4.2 – 5.6 | 4 | 100 | 101 | 798 | 6.3 + 3.9 | 0.1 + 0 | 1,089 + 1,517 | 202 | 1.8 |
| 10,000 rows | before | 8.8 – 11 | 6 | 208 | 214 | 7,826 | 10 + 15 | 0.4 + 0.3 | 1,277 + 1,688 | 203 | 53 |
| 10,000 rows | after | 6.6 – 7.8 | 6 | 146 | 147 | 7,826 | 8 + 9.4 | 0.2 + 0.1 | 1,169 + 1,600 | 203 | 17 |
| 100,000 rows | before | 35 – 36 | 8 | 251 | 350 | 67,622 | 12 + 76 | 0.4 + 0.9 | 1,279 + 2,844 | 386 | 780 |
| 100,000 rows | after | 17 – 18 | 8 | 187 | 264 | 67,622 | 8.5 + 35 | 0.2 + 0.4 | 1,294 + 2,746 | 210 | 239 |
| 1,000,000 rows | before | 412 – 412 | 9 | 256 | 479 | 457,386 | 37 + 851 | 1.3 + 14 | 917 + 2,822 | 1,063 | 9,060 |
| 1,000,000 rows | after | 98 – 103 | 9 | 204 | 1,010 | 457,386 | 14 + 227 | 0.6 + 5.7 | 1,086 + 2,915 | 437 | 2,482 |

</details>

<!-- end of numbers -->

### More columns

Generated tables with 10,000 rows, rules for every column by `m`.

![Time as the columns grow](engine/columns-time.svg)

![Kept from round to round as the columns grow](engine/columns-memory.svg)

<!-- numbers of columns -->

| Case | seconds, before | seconds, after | change | kept, MB, before | kept, MB, after | change | to disk, MB, before | to disk, MB, after | change | executor in use, MB, before | executor in use, MB, after | change | server in use, MB, before | server in use, MB, after | change |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 columns | 33 | 17 | -48 % | 472 | 121 | -74 % | 0 | 0 | – | 532 | 178 | -67 % | 148 | 130 | -12 % |
| 20 columns | 84 | 37 | -56 % | 510 | 517 | +1 % | 725 | 0 | -100 % | 752 | 574 | -24 % | 127 | 116 | -9 % |
| 40 columns | 410 | 149 | -64 % | 1,051 | 1,213 | +15 % | 4,886 | 70 | -99 % | 725 | 1,080 | +49 % | 116 | 107 | -8 % |

- 40 columns, before: measured once, by the first run after the start
- 40 columns, after: measured once, by the first run after the start

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 columns | before | 32 – 33 | 8 | 255 | 391 | 86,160 | 17 + 69 | 0.5 + 0.7 | 1,180 + 2,818 | 411 | 719 |
| 10 columns | after | 17 – 21 | 8 | 188 | 269 | 86,160 | 11 + 32 | 0.4 + 0.5 | 1,131 + 2,366 | 206 | 258 |
| 20 columns | before | 83 – 85 | 5 | 159 | 264 | 180,639 | 15 + 185 | 0.5 + 2.1 | 1,100 + 2,876 | 772 | 1,834 |
| 20 columns | after | 36 – 37 | 5 | 121 | 360 | 180,639 | 7.3 + 81 | 0.2 + 1.3 | 1,173 + 2,878 | 237 | 1,067 |
| 40 columns | before | 410 – 410 | 4 | 122 | 353 | 363,551 | 33 + 873 | 1.1 + 11 | 924 + 2,817 | 983 | 7,900 |
| 40 columns | after | 149 – 149 | 4 | 96 | 1,612 | 363,551 | 24 + 336 | 0.5 + 3.4 | 823 + 2,803 | 288 | 5,270 |

</details>

<!-- end of numbers -->

### A column of numbers that are all different

Many files have one, such as the number of a customer. The generated tables have at most 50 values in a column, so this was tried by itself: 10 columns as above and one more in which no value comes twice, rules for every column by `m`. The rules are the same before and after.

| Rows | seconds, before | seconds, after | kept, MB, before | kept, MB, after | to disk, MB, before | to disk, MB, after |
|---|---:|---:|---:|---:|---:|---:|
| 10,000 | 18 | 11 | 367 | 56 | 0 | 0 |
| 100,000 | 208 | 49 | 1,849 | 169 | 1,508 | 0 |

### Round by round

What is still in use when a round has ended and the garbage is collected, in the largest case that every series has.

![Executor: memory in use after each round](engine/rounds-executor.svg)

![Connect server: memory in use after each round](engine/rounds-driver.svg)

![Kept from round to round, in memory and on disk](engine/rounds-kept.svg)

<!-- numbers of the rounds -->

The run on 1,000,000 rows:

| Round | seconds, before | jobs, before | executor, MB, before | server, MB, before | kept, MB, before | seconds, after | jobs, after | executor, MB, after | server, MB, after | kept, MB, after |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 44 | 45 | 424 | 101 | 539 | 18 | 44 | 755 | 117 | 622 |
| 2 | 26 | 26 | 583 | 105 | 938 | 11 | 22 | 678 | 119 | 406 |
| 3 | 34 | 25 | 927 | 105 | 1,594 | 15 | 22 | 1,115 | 121 | 938 |
| 4 | 70 | 26 | 803 | 106 | 1,917 | 19 | 20 | 844 | 122 | 726 |
| 5 | 122 | 26 | 998 | 105 | 2,417 | 21 | 20 | 805 | 122 | 536 |
| 6 | 79 | 26 | 179 | 114 | 2,439 | 10 | 20 | 503 | 119 | 482 |
| 7 | 18 | 24 | 62 | 108 | 2,497 | 1.9 | 22 | 136 | 119 | 115 |
| 8 | 9.9 | 30 | 895 | 112 | 2,127 | 0.7 | 23 | 138 | 119 | 117 |
| 9 | 4.9 | 28 | 885 | 117 | 2,210 | 0.2 | 11 | 139 | 120 | 118 |

<!-- end of numbers -->

## How it was measured

<!-- numbers of the series -->

- **before**: commit `1100ced`, 2026-12-26
- **after**: commit `97b9d2f`, 2027-01-01

Docker has 4 processors and 8,307 MB of memory.

Settings of Spark that differ:

| Setting | before | after |
|---|---:|---:|
| `spark.connect.session.planCache.enabled` | not set | false |
| `spark.sql.adaptive.advisoryPartitionSizeInBytes` | not set | 8MB |

<!-- end of numbers -->

The Connect server starts anew before each case, the case runs once to warm up, then three times for the time, of which the one in the middle counts (a case whose first run takes more than two minutes is measured by that run). One more run stops after each round to collect the garbage and to see what is still in use. A run that takes more than 15 minutes is stopped. The rules are the same in all runs, or there is no report.
