# How the app works, in diagrams

Each diagram names the files it is taken from. Whoever changes what a diagram shows changes the diagram in the same commit; `make docs-check` finds diagrams that cannot be drawn and links that lead nowhere. Why things are built this way is in [PLAN.md](../PLAN.md), how to run them in [operations.md](operations.md).

In the code an uploaded file is a dataset and a search is a run. The pages say file, search and result.

## The running system

During a search no data pass through the app: Spark reads the rows of the file from PostgreSQL and writes the rules back, and the app only tells it what to do. Uploads and downloads do go through the app, as streams, so their size does not matter for its memory. Every port is open on `127.0.0.1` only, and each part signs in to the database as a role with no more rights than it needs.

```mermaid
flowchart TB
    browser["Browser"]
    app["app<br/>127.0.0.1:8081"]
    connect["spark-connect<br/>the driver of every search<br/>gRPC 15002, pages 4040"]
    master["spark-master<br/>pages 8090"]
    worker["spark-worker, with the executor<br/>pages 8091"]
    history["spark-history<br/>pages 18080"]
    db[("postgres<br/>5432")]
    uploads[/"volume uploads<br/>files still on their way"/]
    events[/"volume spark-events<br/>event logs"/]

    browser -->|"pages, uploads, downloads"| app
    app -->|"what to compute, over Spark Connect"| connect
    app -->|"greedy_app: all but reading cells and writing rules<br/>greedy: migrations at the start"| db
    app --> uploads
    connect -->|"asks for executors"| master
    master -->|"starts the executor"| worker
    connect -->|"tasks"| worker
    worker -->|"greedy_spark: reads rows, writes rules"| db
    connect -->|"greedy_spark: looks the tables up"| db
    connect --> events
    events --> history
```

From [compose.yaml](../compose.yaml), [application.yml](../app/src/main/resources/application.yml) and the grants in [V1__schema.sql](../app/src/main/resources/db/migration/V1__schema.sql).

## An upload

A file arrives in chunks (the tus protocol), so a broken connection goes on where it stopped. The header is checked as soon as it is there, the rest after the last chunk, in the background. The rows and the status `READY` are written in one transaction: a file has all its rows or none.

```mermaid
sequenceDiagram
    participant B as Browser
    participant U as UploadService
    participant D as Disk (uploads)
    participant J as StorageJobs
    participant P as PostgreSQL

    B->>U: POST, the name and the length
    U->>P: does it fit the limits?
    U->>D: new upload
    U->>P: new dataset, UPLOADING
    U-->>B: address of the upload, key of the file
    loop until every byte has arrived
        B->>U: PATCH, the next chunk
        U->>D: append
        opt the chunk begins within the header
            U->>U: check the header
            Note over U,P: a wrong header: FAILED, and the parts are deleted
        end
    end
    U->>P: UPLOADING becomes STORING
    U->>J: submit
    J->>D: read the parts
    J->>P: large object with the file, PREPARING
    J->>D: delete the parts
    J->>P: read the file, check every row
    J->>P: COPY into dataset_rows, READY
    Note over J,P: a wrong row: nothing is copied,<br/>FAILED with the row's number
    J->>J: DatasetReady, the queue looks for a search to start
```

From [UploadService](../app/src/main/kotlin/org/kduda/greedy/app/datasets/UploadService.kt), [StorageJobs](../app/src/main/kotlin/org/kduda/greedy/app/datasets/StorageJobs.kt), [DatasetStore](../app/src/main/kotlin/org/kduda/greedy/app/datasets/DatasetStore.kt) and [Ingestion](../app/src/main/kotlin/org/kduda/greedy/app/datasets/Ingestion.kt).

## A search

The queue is the table `runs`. A few searches go at once for the whole installation, and users take turns. Every search has a Spark session of its own, which is how it can be stopped without touching the others.

```mermaid
sequenceDiagram
    participant B as Browser
    participant R as RunRequests
    participant Q as RunQueue
    participant E as RunExecutor
    participant S as Spark
    participant P as PostgreSQL

    B->>R: search this file, with this heuristic
    R->>P: new run, QUEUED
    R->>Q: dispatch
    R-->>B: the page of the result
    Q->>P: whose turn is it?
    Q->>P: QUEUED becomes RUNNING, if the file is READY
    Q->>E: execute, in a thread of its own
    E->>S: open a session
    E->>S: read the rows, prepare the decision tables
    S->>P: rows, in ranges of row numbers
    loop until every rule is finished
        E->>S: one round, one more condition for each rule
        E->>P: progress
    end
    E->>S: write the rules, then count them
    S->>P: rules
    S-->>E: statistics, one row for each decision column
    E->>S: close the session
    E->>P: as many rules stored as found?
    E->>P: statistics, SUCCEEDED
    E->>Q: the place is free, dispatch
    loop every 2 seconds, while the search waits or goes
        B->>P: how far is it? (through the app)
    end
```

From [RunRequests](../app/src/main/kotlin/org/kduda/greedy/app/runs/RunRequests.kt), [RunQueue](../app/src/main/kotlin/org/kduda/greedy/app/runs/RunQueue.kt), [RunExecutor](../app/src/main/kotlin/org/kduda/greedy/app/runs/RunExecutor.kt) and [StoredInduction](../app/src/main/kotlin/org/kduda/greedy/app/runs/StoredInduction.kt).

## The statuses of a file

Every change but the one to `DELETING` is one conditional `UPDATE` that names the status before it, so two threads cannot both make it; a file can be deleted in any status. After a restart the app takes up every file that is not `READY` or `FAILED`.

```mermaid
stateDiagram-v2
    [*] --> UPLOADING: an upload begins
    UPLOADING --> STORING: the last byte is there
    UPLOADING --> FAILED: the header is wrong, or the file is empty
    UPLOADING --> [*]: given up, or not continued in time
    STORING --> PREPARING: the file is in the database
    STORING --> FAILED: its parts are lost, or an error
    PREPARING --> READY: every row is in the database
    PREPARING --> FAILED: a row is wrong, or an error
    READY --> DELETING
    FAILED --> DELETING
    note right of DELETING: from every status, when the owner deletes the file or an admin the account
    DELETING --> [*]: no search is going on it any more
```

From [DatasetStatus](../app/src/main/kotlin/org/kduda/greedy/app/datasets/Dataset.kt), [DatasetProgress](../app/src/main/kotlin/org/kduda/greedy/app/datasets/DatasetProgress.kt), [DatasetRepository](../app/src/main/kotlin/org/kduda/greedy/app/datasets/DatasetRepository.kt) and [UploadExpiry](../app/src/main/kotlin/org/kduda/greedy/app/datasets/UploadExpiry.kt).

## The statuses of a search

Only a search that has `SUCCEEDED` keeps rules. Any other end deletes what was written so far, in the same transaction. A search goes only with its file: when that is deleted, or its upload given up.

```mermaid
stateDiagram-v2
    [*] --> QUEUED: a user starts a search
    QUEUED --> RUNNING: its turn, and the file is READY
    QUEUED --> CANCELLED: stopped, or the file is refused or deleted
    RUNNING --> SUCCEEDED: every rule is stored
    RUNNING --> CANCELLED: stopped, or the file is deleted
    RUNNING --> FAILED: an error, or the app was restarted
```

From [RunStatus](../app/src/main/kotlin/org/kduda/greedy/app/runs/Run.kt), [RunProgress](../app/src/main/kotlin/org/kduda/greedy/app/runs/RunProgress.kt), [DatasetProgress](../app/src/main/kotlin/org/kduda/greedy/app/datasets/DatasetProgress.kt) and [DeletionRepository](../app/src/main/kotlin/org/kduda/greedy/app/datasets/DeletionRepository.kt).

## The tables

Columns that only the app's own bookkeeping needs are left out. `dataset_rows` has no foreign key, because checking one for millions of rows takes time; `original_oid` points to a large object, which PostgreSQL does not check either. In `rules` and `run_statistics` a column of the file is its position in `datasets.columns`.

```mermaid
erDiagram
    users ||--o{ datasets : owns
    users ||--o{ runs : owns
    datasets ||--o{ dataset_rows : "has, without a foreign key"
    datasets ||--o{ runs : "is searched by"
    runs ||--o{ run_statistics : has
    runs ||--o{ rules : finds

    users {
        bigint id PK
        text username UK
        text password_hash
        text role "ADMIN or USER"
        boolean must_change_password
        boolean disabled
        boolean deleting
        int credentials_version "open sessions end when it goes up"
    }
    datasets {
        bigint id PK
        uuid key UK "in addresses"
        bigint owner_id FK
        text name
        text source_format "csv or tab"
        text_array columns
        bigint row_count
        text status
        text error_code
        oid original_oid "the file as uploaded"
    }
    dataset_rows {
        bigint dataset_id PK
        bigint row_no PK
        text_array vals
    }
    runs {
        bigint id PK
        uuid key UK "in addresses"
        bigint owner_id FK
        bigint dataset_id FK
        text heuristic
        text mode "dt or is"
        text status
        int progress "rounds"
        text error_code
    }
    run_statistics {
        bigint run_id PK
        int decision_attr PK
        bigint owner_id
        bigint rules
        bigint coverage "min, max, sum"
        bigint length "min, max, sum"
    }
    rules {
        bigint id
        bigint run_id FK
        bigint owner_id
        int decision_attr
        int_array condition_attrs
        text_array condition_values
        text decision
        bigint support
        int length
    }
```

From the migrations in [db/migration](../app/src/main/resources/db/migration).

## The Gradle modules

The engine knows neither Spring nor the database driver, and it is compiled against the part of Spark that both kinds of session share. That is why the same code runs inside a test and over Spark Connect.

```mermaid
flowchart LR
    app["app<br/>Kotlin, Spring Boot"]
    rules["spark-rules<br/>Scala, the engine"]
    support["test-support<br/>Kotlin, golden files and test containers"]
    logic["build-logic<br/>plugins of the build, pinned versions"]
    client["spark-connect-client"]
    api["spark-sql-api"]
    classic["spark-sql, in tests only"]

    app --> rules
    app --> client
    app -.->|tests| support
    rules -->|compiled against| api
    rules -.->|tests| support
    rules -.->|tests| classic
    logic -.->|builds| app
    logic -.->|builds| rules
    logic -.->|builds| support
```

From [settings.gradle.kts](../settings.gradle.kts) and the build files of [app](../app/build.gradle.kts), [spark-rules](../spark-rules/build.gradle.kts) and [test-support](../test-support/build.gradle.kts).

## One round of the engine

All rules of all decision tables grow at once, by one condition each round. Rules with the same conditions so far are at the same node and share its rows and counts. What a round leaves is written to checkpoints, so that the plan of the next one starts small and the tables of the last one can go.

```mermaid
flowchart TB
    start["Each row is a rule without conditions,<br/>at the only node of its table"]
    count["Count the rows behind each node<br/>by column, value and decision"]
    best["For each rule, the best condition of its own row:<br/>lowest score, then the column furthest left"]
    done{"Do all rows that are left<br/>have the rule's decision?"}
    finished["The rule is finished,<br/>its support is the number of these rows"]
    move["New nodes, one for each table and set of conditions;<br/>rules and rows move to them<br/>without the value just used"]
    more{"Is any rule unfinished?"}
    names["Put the finished rules together,<br/>drop the repeated ones, give columns their names"]

    start --> count --> best --> done
    done -->|yes| finished --> more
    done -->|no| move --> more
    more -->|"yes, the next round"| count
    more -->|no| names
```

From [Rounds.scala](../spark-rules/src/main/scala/org/kduda/greedy/rules/Rounds.scala); the scores are in [Scores.scala](../spark-rules/src/main/scala/org/kduda/greedy/rules/Scores.scala).
