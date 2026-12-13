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

**Desktop only.** Choose Settings → Restore backup, check the schema and
counts, then cancel or explicitly replace the current library. Use a trusted,
complete SQLite export. Keep an independent backup. A copy of an open
database without its WAL may omit recent data. Close other instances to avoid
contention and stale views. Allow room for staging, a full copy of the
current data, validation and SQLite journals. The file picker accepts neither
a JSON import nor a ZIP as a database.

Android restore is disabled on every API level, including restoration from
a previous local copy. The Android store rejects staging and activation,
the controller refuses inspection and confirmation, and the activity has
no restore picker. Import and export remain available, including backup
export on API 30+. Existing verified copies have the same deletion controls.
Test real SAF permissions, stream failures, the full transaction and restart
on supported devices before enabling restore. Compiling instrumentation
does not verify those workflows.

### Validation

The original is read as a stream. Only an isolated copy of schema 1 is
migrated to schema 2. Version 0, newer versions, nonmatching table definitions,
views, triggers, failed integrity and foreign key checks are rejected.
Compatibility requires the application's table DDL modulo whitespace.
Every column must have its declared SQLite storage class or permitted NULL.
Playback timestamps and batch dates use the import range of −2208988800000
through 253370764799999 UTC milliseconds. Durations use the importer's
0 through 31536000000 ms. File counts fit nonnegative Int values. Other
counters fit nonnegative Long values. Batch IDs and fingerprint occurrences
start at one. Flags are NULL, 0 or 1. Kinds are Music, Podcast or Audiobook.
Fingerprint, source and preference key must be nonempty.

Activation checks SHA-256, sidecars and the schema and data again, holding
the staged read transaction while copying. A digest detects changes after
review and does not authenticate a backup. Only known values are bound
into the existing tables. The copier compares counts and stored bytes in
primary-key order, including NULLs. No supplied DDL runs on the live database.

### Writer exclusion and failure boundaries

1. A synchronous SQLDelight transaction on the live driver issues
   `UPDATE preference SET value=value WHERE 0` before reading the snapshot.
   This acquires SQLite's writer reservation even under deferred BEGIN.
   It spans all three tables, recovery publication and live replacement.
   Busy acquisition aborts. Each driver owns its own transaction, with no
   suspension or manual nested BEGIN. The live file and SQLite journals
   stay attached to the original driver.
2. Copy the live tables into a separate temporary database, verify, commit
   and close it. Require a standalone file, force the file, atomically rename
   it, force both directories where supported and reopen to verify. Windows
   JDK directory channels are unavailable. A failed operation stops replacement.
   A completed copy may remain even after a later failure.
3. Replace and verify the live rows inside the original transaction. Only the
   SQLDelight afterRollback callback confirms that the driver completed rollback.
   A missing rollback acknowledgement or an ambiguous commit blocks reads,
   exports, recovery scans and writes on this store until restart. Check the reopened library and retained
   copies before deciding what to do. After commit, cache invalidation and
   the recorded outcome survive cancellation. A refresh or cleanup error
   calls for restart, without repeating the replacement. Language settings
   remain with the platform.
4. On startup SQLite recovers its own journals. The app checks published
   copies using isolated staging. New `restore-work-*` directories use a
   process lease so cleanup skips active operations. Earlier development
   builds' unleased `restore-stage-*` files cannot safely be attributed to
   an abandoned job and are left alone. They can contain private data.

### Retention and deletion

Clearing history removes active events and import batches. It retains
preferences, external exports and all local recovery files. Settings lists
verified `before-restore-*.db` files for the active database by date and size.
Reviewing one on Desktop follows the same confirmation flow. Choose Delete
this copy and confirm to remove only that file. There is no automatic pruning
or secure erasure. Copies can take substantial space.

Deletion takes the SQLite writer reservation and rechecks the database-specific
filename, UUID, location, regular file status, live identity, sidecars, size,
modification time and digest. Files with sidecars or failed verification
are left alone. An incomplete list warning means private files may remain,
including in Android app-private storage. Retry with enough space and access.
Keep the application directory private. These checks assume trusted local
filesystem access and a filesystem supporting SQLite locking.

Desktop regression tests use independent writers and forced JVM termination
before and after commit in DELETE and WAL modes. They also exercise a busy
commit, injected I/O failures and cancellation. These do not simulate actual
power loss or exhausting the device's storage.

### Windows crash diagnostics

The Desktop dependency on sqlite-jdbc 3.54.1.0 includes the
[Windows WAL fix](https://github.com/sqlite/sqlite/commit/5ee733befea57e6a12943273fe98b4f3d722b8f6).
When another mapping prevents truncation of the old WAL index, SQLite
initializes its header under the exclusive shared-memory lock. Resonance
does not edit sidecars or retry the failed open.

Windows CI runs ten independent rounds of the four journal and commit
boundary cases. Another test holds a read-only mapping of the synthetic
index in an observer JVM through reopen. Every case must pass. Test XML,
HTML and per-case traces are retained for 14 days. The trace records the
engine version, journal, stop point, parent phase and child output. A failure
also records the exception stack and available SQLite codes.
