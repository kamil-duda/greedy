# Operations

For whoever runs the app on their machine (`make up`, or `make run` from the sources).

## Accounts

**The first admin.** On a new database the app creates the account `admin` with the password `admin`, and warns in its log at every start until that password is changed (Change password, after the login). `GREEDY_ADMIN_USERNAME` and `GREEDY_ADMIN_PASSWORD` in `.env` choose others; they count only while there is no admin at all. A password of your own needs at least 12 characters.

**Users.** An admin creates them under Users and passes on the temporary password, which is shown once and has to be changed at the first login. Disabling keeps a user's files and lets their started searches finish; deleting removes the user with everything they have. Admins cannot see other users' files.

**Failed logins.** After 5 wrong passwords in a row the account is locked for 1 minute, then twice as long each time, up to 15 minutes. Resetting the password or enabling the account ends the lock.

**An admin's password is lost.** Another admin can reset it. When there is none, give the account the password `admin` again, as the database's owner; the hash below is that password's:

```bash
docker-compose exec -T postgres psql -U greedy -d greedy <<'SQL'
update users set password_hash = '$2y$10$Ki6.nGwwnNLy..T.Xjsns.jCWY7AYMWmSAMO/DWZrFNXsi1W/gxZC', must_change_password = true, disabled = false,
    failed_logins = 0, locked_until = null, credentials_version = credentials_version + 1
where username = 'admin';
SQL
```

The next login with it asks for a new password at once, and sessions that were open have ended.

**Who did what.** Logins, wrong passwords, locks, changes to accounts and refused requests are lines of the app's log under the name `security`:

```bash
docker-compose logs app | grep ' security '
```

- Accounts appear by their number: `docker-compose exec -T postgres psql -U greedy -d greedy -c 'select id, username from users'` has the names.
- “A stranger: refused …, the form has no valid token” is mostly a page that was open for more than two hours. Many of them are a script.
- “The host name is not one of GREEDY_ALLOWED_HOSTS” also shows up when that setting lacks a name you use yourself.
- No line has a password or what somebody typed as a name. A stranger who is sent to the login page is not in there, nor is an address that does not exist or belongs to another user.
- The log goes with the container: `make down` deletes it.

## Limits

| Setting | Default | What it limits |
|---|---|---|
| `greedy.uploads.max-size` | 4 GB | one file |
| `greedy.limits.files-per-user` | 100 | files a user has, with those arriving and those refused |
| `greedy.limits.storage-per-user` | 10 GB | their size as uploaded; on the disk they take about four times as much (below) |
| `greedy.limits.waiting-searches-per-user` | 5 | searches of a user that have not started |
| `greedy.searches.at-once` | 2 | searches going at the same time, for all users together; users take turns |
| `greedy.downloads.at-once`, `per-user` | 5, 2 | downloads at the same time: each holds a database connection until its client has read it all |
| `greedy.web.max-sessions` | 50,000 | sessions, of people signed in and of strangers together; about 32 MB when all are taken, and 200 MB when somebody fills each as far as it goes |

Any of them can come from the environment, for example `GREEDY_LIMITS_STORAGEPERUSER=20GB` for `make run`; for `make up` add the variable to the service `app` in `compose.yaml`.

What the server takes from anyone, also without a login:

| What | Limit | Set by |
|---|---|---|
| A form | 64 KB, otherwise 413 | `server.tomcat.max-http-form-post-size` |
| A pause between two bytes, in either direction | 20 seconds, then the connection ends; an upload goes on where it stopped | `server.tomcat.connection-timeout` |
| Headers of a request | 8 KB and 100 of them, otherwise 400 | Tomcat |
| Parameters | 1,000 | Tomcat |
| Requests being answered at the same time | 200 | Tomcat |
| Open connections | 8,192 | Tomcat |

**“Too many people have this application open”** (503) means that all sessions are taken. That many people are hardly the reason; a script that asks for pages without keeping its cookie is. Who is signed in goes on. Stop the script; its sessions end after 2 hours, or at once with a restart of the app. A script that holds 200 requests open still makes everybody wait for as long as it runs.

## A restart

- Everyone has to sign in again: sessions live in the app's memory.
- Searches that were going end as failed, "cut short on our side", and have to be started again. Those that wait stay in line.
- When only Spark is restarted, a search that is going fails after about a minute, and the next one starts.
- An upload goes on where it stopped, once its user has signed in again. Uploads not completed within 24 hours are removed.
- Files being read and files or users being deleted are taken up again.

## The address

The app answers only under the names in `GREEDY_ALLOWED_HOSTS` (by default `localhost`, `127.0.0.1` and `[::1]`) and listens on this machine only. It is not made to be reached from other machines: it has no HTTPS, a new installation starts with the password `admin`, and Spark does what anyone who reaches it asks.

## Spark's event logs

Spark writes down what it does in every search, for the pages of searches that are over (<http://localhost:18080>). The rules are not in there. Every start of the Spark services begins a new log, and it grows with every search: eight searches on two files of 12,960 and 8,124 rows took 18 MB.

Every start of the stack deletes the logs that nothing was written to for a week, except the newest, which can belong to a server that is running. The log of a running server only grows, so restart one that has run for months (`make spark-down spark-up`, when no search is going).

- How much room they take: `docker-compose exec spark-history du -sh /opt/spark/events`.
- To keep them longer, change the number of days in `compose.yaml` (service `spark-volumes`, `-mtime -7`) before the next start.

## Disk use of PostgreSQL

Uploaded files live in PostgreSQL twice: the original as a large object (`pg_largeobject`) and its rows in the table `dataset_rows`, which Spark reads. Rules are in `rules`. This page says how much disk that takes and what happens to it after a dataset is deleted.

The figures come from `./gradlew :app:measureStorage` (2026-12-22, owner's MacBook, local stack: PostgreSQL 18.6 in a 4 CPU / 8 GB Docker VM, `shared_buffers=512MB`, `max_wal_size=1GB`): generated CSV files with 20 columns, values of 3 to 6 letters.

### What a dataset takes

| | 4 GiB file (39.0 M rows) | 512 MiB file (4.9 M rows) |
|---|---|---|
| Original (large object) | 3.24 GiB | not measured alone |
| Rows (`dataset_rows`) | 9.96 GiB | 1.24 GiB |
| Their primary key | 1.15 GiB | about 0.14 GiB |
| Together | 14.4 GiB, 3.6 times the file | |
| Time to store the original | 112 s | 14 s |
| Time to prepare the rows | 185 s | 24 s |
| Time to delete | 121 s | 11 s |
| Write-ahead log written: store / prepare / delete | 3.2 / 15.2 / 26.0 GiB | 0.7 / 2.6 / 3.1 GiB |

- Plan for about 4 times the size of the files. Rows with short values cost the most: every value has a 4-byte length, and every row about 70 bytes of headers and key. PostgreSQL compresses originals, so one that does not compress takes its own size and a little more.
- The largest upload allowed is 4 GB (`greedy.uploads.max-size`). While a file is uploaded, and until its original is stored, its parts also take its size on the app's own disk (`GREEDY_UPLOAD_DIR`, volume `uploads` in the stack). Parts that a stop or a failure left behind go within the hour.
- The write-ahead log is written, not kept: PostgreSQL removes or reuses its files after a checkpoint. `max_wal_size` (1 GB in `compose.yaml`) is the size it aims for, not a hard limit, so leave a few GB for it.
- PostgreSQL stops when its disk is full. Check before large uploads: `docker-compose exec postgres df -h /var/lib/postgresql`.

### After a deletion

Deleting a dataset frees space inside PostgreSQL's files; the files do not shrink at once. In the measurement the sizes were the same just after the deletion as before it.

- Autovacuum marks the freed space as reusable, usually within minutes, and later uploads fill it. Until it has run, a new upload makes the files grow: in the measurement, 512 MiB stored right after the deletion added 0.4 GiB to `pg_largeobject`.
- When the end of a table is empty, vacuum also gives it back to the disk. That happens after the newest datasets are deleted, not after old ones in the middle.
- An index never shrinks by itself; its empty pages are reused.

Nothing has to be done as long as uploads and deletions balance.

### Giving space back to the disk

Worth it only after much has been deleted for good. Run as the schema owner `greedy`, by hand, never on a schedule:

```bash
docker-compose exec postgres psql -U greedy -d greedy -c 'REPACK (CONCURRENTLY) dataset_rows'
```

It writes the table and its index again beside the old ones while the app works, so it needs free disk the size of what is left in them. Tried on a small table: with half of the rows deleted, 28 MB became 15 MB.

The originals are in a table of PostgreSQL's own, which it does not write again while others use it: stop the app first, then run `REPACK pg_largeobject`.

### A new major version of PostgreSQL

A major version cannot read the files of another, and the image does not start when it finds them: `make db-up` ends with an error, and the log of the container names the old directory. Without the old data the way is short, because the app makes its tables and the account `admin` anew:

```bash
make down
docker volume rm greedy_pgdata
make up
```

**This deletes every uploaded file, result and account.** To take them along, do this instead:

1. Stop the app, and set the image of the service `postgres` in `compose.yaml` back to the old version. Then write the data out, to a place outside the repository:

   ```bash
   make down
   make db-up
   docker-compose exec -T postgres pg_dump -U greedy -Fc greedy > ~/greedy.dump
   make down
   ```

2. Set the image to the new version again, and read the data into it. The app must not have started on it before:

   ```bash
   docker volume rm greedy_pgdata
   make db-up
   docker-compose exec -T postgres psql -U greedy -d greedy \
     -c 'create role greedy_app' -c 'create role greedy_spark' \
     -c 'revoke create, temporary on database greedy from public' \
     -c 'grant connect on database greedy to greedy_app, greedy_spark'
   docker-compose exec -T postgres pg_restore -U greedy -d greedy < ~/greedy.dump
   make up
   ```

3. Look whether your files are there, then delete `~/greedy.dump`: it holds all of them, and the hash of every password.

The roles and the rights on the database itself are not in the dump, hence the four statements. Tried from 18.7 to 19.0, with one small file.
