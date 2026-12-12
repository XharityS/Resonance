# Local SQLite database

SQLDelight generates the query interface from `composeApp/src/commonMain/sqldelight/echostats/db/History.sq`.

- `listening_event` stores event metadata in a wide row. The composite primary key is fingerprint and occurrence.
- `import_batch` records aggregate import outcomes and timestamps. Original names and paths are excluded.
- `preference` stores application settings as key/value strings.
- Indexes cover time, track, artist, album, platform, source, content type and country. History uses stable chronological ordering with fingerprint and occurrence as tie breakers.

On first launch the current schema is created. Existing databases migrate using SQLite `user_version`. Migration 1 adds preferences to the version-one table layout. Tests exercise migration and reopen the database to verify data persistence.

Import runs within one transaction. The matching read cursor streams directly into the analytics accumulator. Clear removes events and batch history atomically while preserving preferences. Backup uses `VACUUM INTO` to create a consistent snapshot at a new destination. Prefer the in-app restore process below. The normalized JSON export is intended for analysis and is separate from the SQLite backup format.

## Reproduce the synthetic performance test

```sh
ECHOSTATS_BENCHMARK_ROWS=100000 ./gradlew :composeApp:desktopTest --tests 'echostats.PerformanceTest' --rerun
```

Supported sizes are 10,000 (default), 100,000, 500,000 and 1,000,000. The test validates counts and time and records timings for import, analytics and the last History page. The Gradle HTML test report includes timings for the test machine.

## Resonance compatibility

The rename requires no schema migration. The Android application ID and
macOS bundle ID stay stable. Desktop uses the original database in place if
the Resonance path does not exist. The new JVM path override takes precedence
over the original one. SQLite backup export is unchanged.

## Restore and recovery

Use a complete, trusted SQLite backup from Resonance. JSON, CSV, a live
database copied without its journal, or a ZIP import cannot substitute for
a snapshot. Keep an independent backup and close other app instances first.
Allow space for the staged input, a full copy of the current data and
SQLite journals. Large restores can take time.

1. Choose Restore backup in Settings. Desktop reads the selected file and
   Android reads a document stream. Only a temporary copy beside the live
   database is migrated. Schema 1 gains preferences. Schema 2 is current.
   Missing or newer versions, mismatched application tables, triggers, views,
   failed integrity or foreign key checks and invalid event types are rejected.
2. Check the original schema, import count and event count. Cancel to leave
   the live database alone. Confirmation replaces history, import batches
   and SQLite preferences. Language stays with the platform.
3. Resonance checks the staged SHA-256 digest and schema again, copies the
   current tables into a separate database, renames it atomically and checks
   it before updating live rows. Only the known columns are bound into the
   existing schema. SQLite retains ownership of the live WAL and SHM files.
   An exception before commit rolls back the replacement. If refresh fails
   after commit, restart the app.
4. To undo, select Review previous database in Settings. The newest matching
   recovery file is available after restart. Each attempt that finishes the
   recovery step can leave a new copy, even if the final write fails.

Files named `before-restore-*.db` contain private history. Clearing history
does not delete them. Keep or remove older copies separately with the app
closed. Android keeps them in app-private storage and currently has no
individual deletion UI. A forced exit can leave `restore-stage-*` files.
Validation checks compatibility and integrity, not authorship. The digest
only checks for changes since review. Desktop tests cover a simulated
pre-commit failure, invalid files, migration, cache refresh and reopen.
Power loss, disk exhaustion and Android provider failures still need device tests.
