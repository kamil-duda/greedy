-- The app's schema and its two database roles. Run by Flyway at app startup as the schema owner (the local stack's
-- superuser `greedy`). Every table of user data carries owner_id, which the app's repositories always filter by; there
-- is no row-level security. dataset_rows is the exception: it is reached through its dataset.

-- Roles: the app at runtime (greedy_app) and Spark's executors over JDBC (greedy_spark). Created without a password and
-- without LOGIN; afterMigrate.sql gives them both, from the placeholders, on every start.
do $$
begin
    if not exists (select from pg_roles where rolname = 'greedy_app') then
        create role greedy_app;
    end if;
    if not exists (select from pg_roles where rolname = 'greedy_spark') then
        create role greedy_spark;
    end if;
    -- No role but the owner creates objects, temporary tables included
    execute format('revoke create, temporary on database %I from public', current_database());
    execute format('grant connect on database %I to greedy_app, greedy_spark', current_database());
end
$$;

revoke create on schema public from public;

create table users (
    id                   bigint generated always as identity primary key,
    username             text        not null unique,
    password_hash        text        not null,
    role                 text        not null check (role in ('ADMIN', 'USER')),
    must_change_password boolean     not null default true,
    disabled             boolean     not null default false,
    failed_logins        int         not null default 0,
    locked_until         timestamptz,
    created_at           timestamptz not null default now(),
    created_by           bigint references users (id) on delete set null
);

-- An upload: its file as received (original_oid, a large object) and, once prepared, its rows in dataset_rows. Column
-- names are kept as uploaded and never used as SQL identifiers.
create table datasets (
    id            bigint generated always as identity primary key,
    owner_id      bigint      not null references users (id),
    name          text        not null,
    source_format text        not null default 'csv' check (source_format in ('csv', 'tab')),
    columns       text[],
    row_count     bigint,
    size_bytes    bigint,
    status        text        not null
        check (status in ('UPLOADING', 'STORING', 'PREPARING', 'READY', 'FAILED', 'DELETING')),
    error_code    text,
    error_args    text[]      not null default '{}',
    upload_id     text unique,
    original_oid  oid,
    uploaded_at   timestamptz not null default now()
);

create index datasets_owner_uploaded on datasets (owner_id, uploaded_at);

-- Every dataset's rows in one table: values as text in column order, empty cells as empty strings. No foreign key:
-- a dataset's rows go in a background job, in batches, before the dataset itself.
create table dataset_rows (
    dataset_id bigint not null,
    row_no     bigint not null,
    vals       text[] not null,
    primary key (dataset_id, row_no)
);

create table runs (
    id          bigint generated always as identity primary key,
    owner_id    bigint      not null references users (id),
    dataset_id  bigint      not null references datasets (id),
    heuristic   text        not null check (heuristic in ('m', 'rm', 'maxCov', 'poly', 'log')),
    mode        text        not null check (mode in ('dt', 'is')),
    status      text        not null check (status in ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    progress    int         not null default 0,
    error_code  text,
    created_at  timestamptz not null default now(),
    started_at  timestamptz,
    finished_at timestamptz
);

-- Per decision attribute: the rule count and the coverage and length of its rules (the csvm footer)
create table run_statistics (
    run_id        bigint not null references runs (id),
    owner_id      bigint not null,
    decision_attr int    not null,
    rules         bigint not null,
    coverage_min  bigint not null,
    coverage_max  bigint not null,
    coverage_sum  bigint not null,
    length_min    bigint not null,
    length_max    bigint not null,
    length_sum    bigint not null,
    primary key (run_id, decision_attr)
);

-- Written by Spark over JDBC. Attributes are column positions; values and decisions compare by code point (collation
-- "C"), whatever the database's collation, so every listing and export has one order.
create table rules (
    run_id           bigint not null references runs (id),
    owner_id         bigint not null,
    decision_attr    int    not null,
    condition_attrs  int[]  not null,
    condition_values text[] collate "C" not null,
    decision         text collate "C" not null,
    support          bigint not null,
    length           int    not null
);

create index rules_owner_run on rules (owner_id, run_id);

grant select, insert, update, delete on users, datasets, runs, run_statistics to greedy_app;
grant select, delete on rules to greedy_app;
-- The app copies rows in, analyzes and deletes them, and never reads their values (Spark does)
grant insert, delete, maintain on dataset_rows to greedy_app;
grant select (dataset_id, row_no) on dataset_rows to greedy_app;

grant select on dataset_rows, rules to greedy_spark;
grant insert on rules to greedy_spark;
