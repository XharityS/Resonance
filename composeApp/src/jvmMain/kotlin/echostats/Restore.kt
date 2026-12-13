package echostats

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import echostats.db.EchoDatabase
import java.io.DataInputStream
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.*
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

internal class RestoreCandidate(val workspace: RestoreWorkspace, val version: Int, val events: Long,
    val batches: Long, val digest: List<Byte>) {
    val file get() = workspace.input
}

internal enum class RestoreStep { Read, Digest, Reserved, Sync, Published, Copy, BeforeCommit, Committed, Cleanup, Refresh }
internal enum class CommitStatus(val needsRestart: Boolean = false) {
    Unchanged, ReservationFailed, RolledBack, RollbackUnconfirmed(true), CommitUnconfirmed(true), Committed
}

// Owned by the caller so prompt cancellation on dispatcher return cannot erase the outcome.
internal class RestoreAttempt {
    @Volatile var status = CommitStatus.Unchanged
    @Volatile var published: Path? = null
}

internal data class RecoveryInventory(val copies: List<Recovery>, val incomplete: Boolean)
internal data class Recovery(val file: Path, val modified: Long, val bytes: Long, val digest: List<Byte>)

private fun SqlDriver.scalar(sql: String) = executeQuery(null, sql, { cursor ->
    QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
}, 0).value

private val columns = mapOf(
    "import_batch" to "id imported_at files records added invalid malformed_files first_at last_at elapsed_ms",
    "preference" to "key value",
    "listening_event" to "fingerprint occurrence played_at duration_ms title artist album track_id artist_id album_id uri kind device country start_reason end_reason shuffle skipped offline incognito source batch_id"
).mapValues { it.value.split(' ') }

private val integerColumns = mapOf(
    "import_batch" to columns.getValue("import_batch").indices.toSet(),
    "listening_event" to setOf(1, 2, 3, 16, 17, 18, 19, 21),
    "preference" to emptySet<Int>()
)
private val nullableColumns = mapOf(
    "import_batch" to setOf(7, 8),
    "listening_event" to ((4..10) + (12..19)).toSet(),
    "preference" to emptySet<Int>()
)

// SQLite affinity alone does not guarantee that cursor getters are lossless.
private fun SqlDriver.verifyValues() {
    for ((table, names) in columns) {
        val invalid = names.mapIndexed { i, name ->
            val type = if (i in integerColumns.getValue(table)) "integer" else "text"
            val allowed = if (i in nullableColumns.getValue(table)) "'$type','null'" else "'$type'"
            "typeof($name) NOT IN ($allowed)"
        }.joinToString(" OR ")
        check(scalar("SELECT 1 FROM $table WHERE $invalid LIMIT 1") == null)
    }
    val times = "BETWEEN ${importTimeRange.first} AND ${importTimeRange.last}"
    check(scalar("""
        SELECT 1 FROM listening_event WHERE kind NOT IN ('Music','Podcast','Audiobook')
        OR trim(fingerprint)='' OR trim(source)='' OR occurrence < 1 OR batch_id < 1
        OR played_at NOT $times OR duration_ms NOT BETWEEN 0 AND $maxPlaybackMs
        OR shuffle NOT IN (0,1) OR skipped NOT IN (0,1) OR offline NOT IN (0,1)
        OR incognito NOT IN (0,1) LIMIT 1
    """) == null)
    check(scalar("""
        SELECT 1 FROM import_batch WHERE id < 1 OR imported_at NOT $times
        OR first_at NOT $times OR last_at NOT $times OR first_at > last_at
        OR files NOT BETWEEN 0 AND ${Int.MAX_VALUE} OR malformed_files NOT BETWEEN 0 AND ${Int.MAX_VALUE}
        OR records < 0 OR added < 0 OR invalid < 0 OR elapsed_ms < 0 LIMIT 1
    """) == null)
    check(scalar("SELECT 1 FROM preference WHERE trim(key)='' LIMIT 1") == null)
}

private fun SqlDriver.verifyAgainst(reference: SqlDriver) {
    check(scalar("PRAGMA user_version") == EchoDatabase.Schema.version.toString())
    check(scalar("SELECT name FROM sqlite_master WHERE type IN ('trigger','view') LIMIT 1") == null)
    for (table in columns.keys) {
        val query = "SELECT sql FROM sqlite_master WHERE type='table' AND name='$table'"
        fun definition(db: SqlDriver) = requireNotNull(db.scalar(query)).filterNot(Char::isWhitespace)
        check(definition(this) == definition(reference))
    }
    check(scalar("PRAGMA integrity_check") == "ok")
    check(scalar("PRAGMA foreign_key_check") == null)
    verifyValues()
}

// Never install a supplied file or execute its DDL. Keep the live connection,
// SQLite journal and inode together. Only known column values cross databases.
private fun copyRows(source: SqlDriver, target: SqlDriver, checkActive: () -> Unit) {
    for (table in columns.keys.reversed()) target.execute(null, "DELETE FROM $table", 0)
    for ((table, names) in columns) {
        val fields = names.joinToString()
        val insert = "INSERT INTO $table ($fields) VALUES (${names.joinToString { "?" }})"
        val integers = integerColumns.getValue(table)
        source.executeQuery(null, "SELECT $fields FROM $table", { cursor ->
            var n = 0L
            while (cursor.next().value) {
                if (n++ % 128 == 0L) checkActive()
                target.execute(91041 + columns.keys.indexOf(table), insert, names.size) {
                    for (i in names.indices) {
                        if (i in integers) bindLong(i, cursor.getLong(i))
                        else bindString(i, cursor.getString(i))
                    }
                }
            }
            check(target.scalar("SELECT count(*) FROM $table")?.toLong() == n)
            QueryResult.Unit
        }, 0)
    }
    target.verifyAgainst(source)
    // A row count alone misses driver coercion (for example malformed UTF-8).
    // Compare stored bytes in primary-key order without retaining a table in RAM.
    for ((table, names) in columns) {
        val fields = names.joinToString { "CAST($it AS BLOB)" }
        val order = when (table) {
            "import_batch" -> "id"
            "preference" -> "key"
            else -> "fingerprint, occurrence"
        }
        val query = "SELECT $fields FROM $table ORDER BY $order"
        source.executeQuery(null, query, { a ->
            target.executeQuery(null, query, { b ->
                var row = 0L
                while (a.next().value) {
                    if (row++ % 128 == 0L) checkActive()
                    check(b.next().value)
                    for (i in names.indices) check(a.getBytes(i).contentEquals(b.getBytes(i)))
                }
                check(!b.next().value)
                QueryResult.Unit
            }, 0)
        }, 0)
    }
    checkActive()
}

internal class RestoreFiles(private val active: Path, private val open: (Path) -> Store) {
    private val folder = active.parent
    private val namespace = UUID.nameUUIDFromBytes(active.fileName.toString().toByteArray())
    private val prefix = "before-restore-$namespace-"
    private val staging = "restore-work-$namespace-"

    fun reserved(file: Path): Boolean {
        val parent = file.parent.toRealPath()
        val base = folder.toRealPath()
        return (parent == base && file.fileName.toString().startsWith(prefix, ignoreCase = true)) ||
            (parent.parent == base && parent.fileName.toString().startsWith(staging, ignoreCase = true))
    }

    private fun standalone(file: Path): Boolean = Files.isRegularFile(file, NOFOLLOW_LINKS) &&
        listOf("-wal", "-shm", "-journal").all { Files.notExists(file.resolveSibling(file.fileName.toString() + it), NOFOLLOW_LINKS) }

    private fun digest(file: Path, checkActive: () -> Unit): List<Byte> {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file, NOFOLLOW_LINKS).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                checkActive()
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().toList()
    }

    private fun owned(file: Path): Boolean {
        val name = file.fileName.toString()
        val id = runCatching { UUID.fromString(name.removePrefix(prefix).removeSuffix(".db")) }.getOrNull()
        return id != null && id.version() == 4 && name == "$prefix$id.db" && file.parent == folder &&
            standalone(file) && !Files.isSameFile(file, active)
    }

    // Validate a private copy. Opening a published file with a migrating driver
    // could mutate the original or create a missing database.
    fun inventory(live: SqlDriver, checkActive: () -> Unit): RecoveryInventory {
        RestoreWorkspace.reap(folder, staging)
        val copies = mutableListOf<Recovery>()
        var incomplete = false
        Files.newDirectoryStream(folder, "$prefix*.db").use { files ->
            for (file in files) {
                checkActive()
                try {
                    require(owned(file))
                    val candidate = stage(live, { Files.newInputStream(file, NOFOLLOW_LINKS) }) { checkActive() }
                    candidate.workspace.use {
                        val hash = digest(file, checkActive)
                        check(hash == candidate.digest)
                        copies.add(Recovery(file, Files.getLastModifiedTime(file).toMillis(), Files.size(file), hash))
                    }
                } catch (_: Exception) {
                    checkActive()
                    incomplete = true
                }
            }
        }
        return RecoveryInventory(copies.sortedByDescending { it.modified }, incomplete)
    }

    fun delete(live: SqlDriver, item: Recovery, checkActive: () -> Unit) {
        EchoDatabase(live).historyQueries.transaction(noEnclosing = true) {
            live.execute(null, "UPDATE preference SET value=value WHERE 0", 0)
            require(owned(item.file) && Files.size(item.file) == item.bytes &&
                Files.getLastModifiedTime(item.file).toMillis() == item.modified &&
                digest(item.file, checkActive) == item.digest && owned(item.file))
            checkActive()
            Files.delete(item.file)
        }
    }

    fun stage(live: SqlDriver, source: () -> InputStream, selected: Recovery? = null, checkpoint: (RestoreStep) -> Unit): RestoreCandidate {
        val work = RestoreWorkspace.create(folder, staging)
        val file = work.input
        try {
            if (selected != null) require(owned(selected.file))
            Files.newOutputStream(file, CREATE_NEW).use { output ->
                source().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        checkpoint(RestoreStep.Read)
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                    }
                }
            }
            if (selected != null) require(digest(file) { checkpoint(RestoreStep.Digest) } == selected.digest)
            val version = DataInputStream(Files.newInputStream(file)).use {
                val header = ByteArray(60)
                it.readFully(header)
                require(String(header, 0, 16, Charsets.US_ASCII) == "SQLite format 3\u0000")
                it.readInt()
            }
            require(version.toLong() in 1..EchoDatabase.Schema.version)
            val counts = open(file).use {
                it.driver.verifyAgainst(live)
                it.driver.scalar("SELECT count(*) FROM listening_event")!!.toLong() to
                    it.driver.scalar("SELECT count(*) FROM import_batch")!!.toLong()
            }
            return RestoreCandidate(work, version, counts.first, counts.second, digest(file) { checkpoint(RestoreStep.Digest) })
        } catch (e: Exception) {
            runCatching { work.close() }
            throw e
        }
    }

    private fun publish(pending: Path, live: SqlDriver, attempt: RestoreAttempt, checkpoint: (RestoreStep) -> Unit) {
        val recovery = folder.resolve("$prefix${UUID.randomUUID()}.db")
        check(standalone(pending) && Files.notExists(recovery, NOFOLLOW_LINKS))
        checkpoint(RestoreStep.Sync)
        FileChannel.open(pending, WRITE).use { it.force(true) }
        Files.move(pending, recovery, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        // The Windows JDK provider cannot open directories as FileChannels.
        if (java.io.File.separatorChar != '\\') {
            for (dir in listOf(folder, pending.parent)) FileChannel.open(dir, READ).use { it.force(true) }
        }
        open(recovery).use { it.driver.verifyAgainst(live) }
        check(standalone(recovery))
        attempt.published = recovery
        checkpoint(RestoreStep.Published)
    }

    fun activate(live: SqlDriver, candidate: RestoreCandidate, attempt: RestoreAttempt,
        checkpoint: (RestoreStep) -> Unit) {
        val work = candidate.workspace
        require(work.directory.parent == folder.toRealPath() && work.directory.fileName.toString().startsWith(staging))
        require(standalone(candidate.file) && digest(candidate.file) { checkpoint(RestoreStep.Digest) } == candidate.digest)
        open(candidate.file).use { staged ->
            // Pin the validated source snapshot through the entire replacement.
            EchoDatabase(staged.driver).historyQueries.transaction(noEnclosing = true) {
                staged.driver.verifyAgainst(live)
                require(digest(candidate.file) { checkpoint(RestoreStep.Digest) } == candidate.digest && standalone(candidate.file))
                // Fail closed even if opening or ending the transaction throws.
                // SQLDelight runs these hooks only after the driver acknowledges END/ROLLBACK.
                attempt.status = CommitStatus.RollbackUnconfirmed
                EchoDatabase(live).historyQueries.transaction(noEnclosing = true) {
                    var reserved = false
                    afterRollback {
                        attempt.status = if (reserved) CommitStatus.RolledBack else CommitStatus.ReservationFailed
                    }
                    afterCommit { attempt.status = CommitStatus.Committed }
                    // Upgrade deferred BEGIN to a SQLite writer before reading any live row.
                    // All operations are synchronous on this transaction's driver thread.
                    live.execute(null, "UPDATE preference SET value=value WHERE 0", 0)
                    reserved = true
                    checkpoint(RestoreStep.Reserved)
                    open(work.pending).use { snapshot ->
                        live.verifyAgainst(snapshot.driver)
                        EchoDatabase(snapshot.driver).historyQueries.transaction(noEnclosing = true) {
                            copyRows(live, snapshot.driver) { checkpoint(RestoreStep.Copy) }
                        }
                    }
                    publish(work.pending, live, attempt, checkpoint)
                    copyRows(staged.driver, live) { checkpoint(RestoreStep.Copy) }
                    checkpoint(RestoreStep.BeforeCommit)
                    attempt.status = CommitStatus.CommitUnconfirmed
                }
                check(attempt.status == CommitStatus.Committed)
                checkpoint(RestoreStep.Committed)
            }
        }
    }
}

internal sealed interface RestoreState {
    data object Deleting : RestoreState
    data object Checking : RestoreState
    data object Rejected : RestoreState
    data class Review(val candidate: RestoreCandidate) : RestoreState
    data object Writing : RestoreState
    data object Busy : RestoreState
    data object RollbackUnconfirmed : RestoreState
    data object Uncertain : RestoreState
    data object DeleteFailed : RestoreState
    data object Failed : RestoreState
    data object RefreshFailed : RestoreState
    data object Done : RestoreState
}
