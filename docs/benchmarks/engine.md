# What the engine costs

Time and memory of the rule induction on the local Spark services. Written by `make benchmark-report` from the numbers in [engine/](engine/), which `make benchmark` measures; not to be edited by hand.

- **before**: commit `1100ced`, 2026-12-26

Docker has 4 processors and 8,307 MB of memory.

How it is measured: the Connect server starts anew before each case, the case runs once to warm up, then three times for the time, of which the one in the middle counts (a case whose first run takes more than two minutes is measured by that run). One more run stops after each round to collect the garbage and to see what is still in use. A run that takes more than 15 minutes is stopped. The rules are the same in all runs, or there is no report.

How to read the memory: *kept* is what Spark holds from round to round, in memory and, where that is full, on disk; *to disk* is what the work of a round did not find room for; *in use* is what is left on a process's heap after collecting the garbage at the end of a round, at most. All of them follow what the engine needs. The peak of the containers, under “What it is made of”, does not: Java keeps memory it has once taken, so the peak is near the limits (heaps of 1 GB and 2 GB) even for small files.

## Real files

Nursery has 12,960 rows and 9 columns, Mushroom 8,124 rows and 23. `dt` finds rules for the last column, `is` for each; `m` and `log` are the ways to choose conditions.

![Real files: files time](engine/files-time.svg)

![Real files: files memory](engine/files-memory.svg)

| Case | seconds, before | kept, MB, before | to disk, MB, before | executor in use, MB, before | server in use, MB, before |
|---|---:|---:|---:|---:|---:|
| nursery dt m | 12 | 67 | 0 | 124 | 161 |
| nursery dt log | 14 | 63 | 0 | 123 | 172 |
| nursery is m | 20 | 231 | 0 | 290 | 158 |
| nursery is log | 23 | 222 | 0 | 282 | 173 |
| mushroom dt m | 6.7 | 31 | 0 | 87 | 134 |
| mushroom dt log | 8.9 | 33 | 0 | 92 | 138 |
| mushroom is m | 23 | 519 | 0 | 579 | 140 |
| mushroom is log | 41 | 528 | 0 | 589 | 160 |

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| nursery dt m | before | 11 – 13 | 8 | 274 | 277 | 950 | 13 + 15 | 0.7 + 0.2 | 1,867 + 2,300 | 170 | 72 |
| nursery dt log | before | 14 – 15 | 8 | 267 | 270 | 872 | 17 + 20 | 0.8 + 0.3 | 1,743 + 2,192 | 170 | 69 |
| nursery is m | before | 20 – 21 | 8 | 263 | 329 | 4,903 | 14 + 37 | 0.5 + 0.4 | 1,698 + 2,621 | 149 | 319 |
| nursery is log | before | 22 – 24 | 8 | 255 | 318 | 3,590 | 16 + 43 | 0.7 + 0.4 | 1,570 + 2,890 | 242 | 293 |
| mushroom dt m | before | 6.2 – 7.2 | 3 | 108 | 110 | 65 | 9.6 + 7.9 | 0.4 + 0.1 | 1,712 + 1,840 | 169 | 21 |
| mushroom dt log | before | 8.2 – 9.4 | 3 | 113 | 115 | 32 | 11 + 12 | 0.4 + 0.2 | 1,550 + 1,704 | 169 | 24 |
| mushroom is m | before | 21 – 24 | 4 | 140 | 203 | 1,422 | 12 + 47 | 0.4 + 0.5 | 1,658 + 2,811 | 321 | 438 |
| mushroom is log | before | 40 – 42 | 7 | 222 | 320 | 476 | 22 + 84 | 0.9 + 0.8 | 1,803 + 2,901 | 321 | 724 |

</details>

## More rows

Generated tables with 10 columns, rules for the last by `m`. Both scales of the first chart grow by the factor of ten.

![More rows: rows time](engine/rows-time.svg)

![More rows: rows memory](engine/rows-memory.svg)

| Case | seconds, before | kept, MB, before | to disk, MB, before | executor in use, MB, before | server in use, MB, before |
|---|---:|---:|---:|---:|---:|
| 1,000 rows | 5.2 | 4 | 0 | 61 | 132 |
| 10,000 rows | 9.3 | 44 | 0 | 102 | 145 |
| 100,000 rows | 35 | 600 | 0 | 660 | 142 |
| 1,000,000 rows | 412 | 2,497 | 2,728 | 998 | 117 |

- 1,000,000 rows, before: measured once, by the first run after the start

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 rows | before | 4.8 – 5.9 | 4 | 147 | 148 | 798 | 8.6 + 5.8 | 0.2 + 0.1 | 1,150 + 1,687 | 135 | 4.5 |
| 10,000 rows | before | 8.8 – 11 | 6 | 208 | 214 | 7,826 | 10 + 15 | 0.4 + 0.3 | 1,277 + 1,688 | 203 | 53 |
| 100,000 rows | before | 35 – 36 | 8 | 251 | 350 | 67,622 | 12 + 76 | 0.4 + 0.9 | 1,279 + 2,844 | 386 | 780 |
| 1,000,000 rows | before | 412 – 412 | 9 | 256 | 479 | 457,386 | 37 + 851 | 1.3 + 14 | 917 + 2,822 | 1,063 | 9,060 |

</details>

## More columns

Generated tables with 10,000 rows, rules for every column by `m`.

![More columns: columns time](engine/columns-time.svg)

![More columns: columns memory](engine/columns-memory.svg)

| Case | seconds, before | kept, MB, before | to disk, MB, before | executor in use, MB, before | server in use, MB, before |
|---|---:|---:|---:|---:|---:|
| 10 columns | 33 | 472 | 0 | 532 | 148 |
| 20 columns | 84 | 510 | 725 | 752 | 127 |
| 40 columns | 410 | 1,051 | 4,886 | 725 | 116 |

- 40 columns, before: measured once, by the first run after the start

<details>
<summary>What it is made of</summary>

| Case | Series | Seconds, least to most | Rounds | Jobs | Tasks | Rules | Processor time, server + executor, s | Collecting garbage, s | Peak of the containers, server + executor, MB | Working memory of a task, MB | Between stages, MB |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 columns | before | 32 – 33 | 8 | 255 | 391 | 86,160 | 17 + 69 | 0.5 + 0.7 | 1,180 + 2,818 | 411 | 719 |
| 20 columns | before | 83 – 85 | 5 | 159 | 264 | 180,639 | 15 + 185 | 0.5 + 2.1 | 1,100 + 2,876 | 772 | 1,834 |
| 40 columns | before | 410 – 410 | 4 | 122 | 353 | 363,551 | 33 + 873 | 1.1 + 11 | 924 + 2,817 | 983 | 7,900 |

</details>

## Round by round

The run on 1,000,000 rows: what is still in use when a round has ended and the garbage is collected.

![Executor: memory in use after each round](engine/rounds-executor.svg)

![Connect server: memory in use after each round](engine/rounds-driver.svg)

![Kept from round to round, in memory and on disk](engine/rounds-kept.svg)

| Round | seconds, before | jobs, before | executor, MB, before | server, MB, before | kept, MB, before |
|---|---:|---:|---:|---:|---:|
| 1 | 44 | 45 | 424 | 101 | 539 |
| 2 | 26 | 26 | 583 | 105 | 938 |
| 3 | 34 | 25 | 927 | 105 | 1,594 |
| 4 | 70 | 26 | 803 | 106 | 1,917 |
| 5 | 122 | 26 | 998 | 105 | 2,417 |
| 6 | 79 | 26 | 179 | 114 | 2,439 |
| 7 | 18 | 24 | 62 | 108 | 2,497 |
| 8 | 9.9 | 30 | 895 | 112 | 2,127 |
| 9 | 4.9 | 28 | 885 | 117 | 2,210 |
