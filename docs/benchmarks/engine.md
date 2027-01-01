# What the engine costs

Time and memory of the rule induction on the local Spark services, and how much of it changed. Written by `make benchmark-report` from the numbers in [engine/](engine/), which `make benchmark` measures; not to be edited by hand.

- **before**: commit `1100ced`, 2026-12-26
- **after**: commit `97b9d2f`, 2027-01-01

Docker has 4 processors and 8,307 MB of memory.

Settings of Spark that differ:

| Setting | before | after |
|---|---:|---:|
| `spark.connect.session.planCache.enabled` | not set | false |
| `spark.sql.adaptive.advisoryPartitionSizeInBytes` | not set | 8MB |

How it is measured: the Connect server starts anew before each case, the case runs once to warm up, then three times for the time, of which the one in the middle counts (a case whose first run takes more than two minutes is measured by that run). One more run stops after each round to collect the garbage and to see what is still in use. A run that takes more than 15 minutes is stopped. The rules are the same in all runs, or there is no report.

How to read the memory: *kept* is what Spark holds from round to round, in memory and, where that is full, on disk; *to disk* is what the work of a round did not find room for; *in use* is what is left on a process's heap after collecting the garbage at the end of a round, at most. All of them follow what the engine needs. The peak of the containers, under “What it is made of”, does not: Java keeps memory it has once taken, so the peak is near the limits (heaps of 1 GB and 2 GB) even for small files.

## Real files

Nursery has 12,960 rows and 9 columns, Mushroom 8,124 rows and 23. `dt` finds rules for the last column, `is` for each; `m` and `log` are the ways to choose conditions.

![Real files: files time](engine/files-time.svg)

![Real files: files memory](engine/files-memory.svg)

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

## More rows

Generated tables with 10 columns, rules for the last by `m`. Both scales of the first chart grow by the factor of ten.

![More rows: rows time](engine/rows-time.svg)

![More rows: rows memory](engine/rows-memory.svg)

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

## More columns

Generated tables with 10,000 rows, rules for every column by `m`.

![More columns: columns time](engine/columns-time.svg)

![More columns: columns memory](engine/columns-memory.svg)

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

## Round by round

The run on 1,000,000 rows: what is still in use when a round has ended and the garbage is collected.

![Executor: memory in use after each round](engine/rounds-executor.svg)

![Connect server: memory in use after each round](engine/rounds-driver.svg)

![Kept from round to round, in memory and on disk](engine/rounds-kept.svg)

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
