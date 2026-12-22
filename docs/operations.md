# Operations: disk use of PostgreSQL

Uploaded files live in PostgreSQL twice: the original as a large object (`pg_largeobject`) and its rows in the table `dataset_rows`, which Spark reads. Rules are in `rules`. This page says how much disk that takes and what happens to it after a dataset is deleted.

The figures come from `./gradlew :app:measureStorage` (2026-12-22, owner's MacBook, local stack: PostgreSQL 18.6 in a 4 CPU / 8 GB Docker VM, `shared_buffers=512MB`, `max_wal_size=1GB`): generated CSV files with 20 columns, values of 3 to 6 letters.

## What a dataset takes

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

## After a deletion

Deleting a dataset frees space inside PostgreSQL's files; the files do not shrink at once. In the measurement the sizes were the same just after the deletion as before it.

- Autovacuum marks the freed space as reusable, usually within minutes, and later uploads fill it. Until it has run, a new upload makes the files grow: in the measurement, 512 MiB stored right after the deletion added 0.4 GiB to `pg_largeobject`.
- When the end of a table is empty, vacuum also gives it back to the disk. That happens after the newest datasets are deleted, not after old ones in the middle.
- An index never shrinks by itself; its empty pages are reused.

Nothing has to be done as long as uploads and deletions balance.

## Giving space back to the disk

Worth it only after much has been deleted for good. Run as the schema owner `greedy`, by hand, never on a schedule:

```bash
docker-compose exec postgres psql -U greedy -d greedy -c 'REINDEX INDEX CONCURRENTLY dataset_rows_pkey'
```

It rebuilds the index beside the old one while the app works, so it needs free disk the size of the new index.

`VACUUM FULL dataset_rows` and `VACUUM FULL pg_largeobject` rewrite a whole table. They lock it until they finish, so stop the app first, and need free disk the size of what is left in the table. `pg_repack` does the same without the lock, but is not in the `postgres` image and cannot handle `pg_largeobject`.
