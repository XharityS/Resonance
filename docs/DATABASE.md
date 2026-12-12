# Local SQLite database

SQLDelight generates the query interface from `composeApp/src/commonMain/sqldelight/echostats/db/History.sq`.

- `listening_event` stores event metadata in a wide row. The composite primary key is fingerprint and occurrence.
- `import_batch` records aggregate import outcomes and timestamps. Original names and paths are excluded.
- `preference` stores application settings as key/value strings.
- Indexes cover time, track, artist, album, platform, source, content type and country. History uses stable chronological ordering with fingerprint and occurrence as tie breakers.

On first launch the current schema is created. Existing databases migrate using SQLite `user_version`. Migration 1 adds preferences to the version-one table layout. Tests exercise migration and reopen the database to verify data persistence.

Import runs within one transaction. The matching read cursor streams directly into the analytics accumulator. Clear removes events and batch history atomically while preserving preferences. Backup uses `VACUUM INTO` to create a consistent snapshot at a new destination. Keep the application closed before replacing its database with a backup. The normalized JSON export is intended for analysis and is separate from the SQLite backup format.

## Reproduce the synthetic performance test

```sh
ECHOSTATS_BENCHMARK_ROWS=100000 ./gradlew :composeApp:desktopTest --tests 'echostats.PerformanceTest' --rerun
```

Supported sizes are 10,000 (default), 100,000, 500,000 and 1,000,000. The test validates counts and time and records timings for import, analytics and the last History page. The Gradle HTML test report includes timings for the test machine.

## Resonance compatibility

The rename requires no schema migration. The Android application ID and
macOS bundle ID stay stable. Desktop uses the original database in place if
the Resonance path does not exist. The new JVM path override takes precedence
over the original one. SQLite backup export is unchanged. An in-app restore
workflow with schema validation, rollback and WAL handling is still pending.
