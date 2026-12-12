package echostats

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import echostats.db.EchoDatabase
import java.io.DataInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

internal data class RestoreCandidate(val file: Path, val version: Int, val events: Long, val batches: Long, val digest: List<Byte>)

private fun SqlDriver.scalar(sql: String) = executeQuery(null, sql, { cursor ->
    QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
}, 0).value

private val columns = mapOf(
    "import_batch" to "id imported_at files records added invalid malformed_files first_at last_at elapsed_ms",
    "preference" to "key value",
    "listening_event" to "fingerprint occurrence played_at duration_ms title artist album track_id artist_id album_id uri kind device country start_reason end_reason shuffle skipped offline incognito source batch_id"
).mapValues { it.value.split(' ') }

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
    check(scalar("SELECT 1 FROM listening_event WHERE kind NOT IN ('Music','Podcast','Audiobook') OR duration_ms < 0 LIMIT 1") == null)
}

// Never install a supplied file or execute its DDL. Keep the live connection,
// SQLite journal and inode together. Only known column values cross databases.
private fun copyRows(source: SqlDriver, target: SqlDriver, checkActive: () -> Unit, beforeCommit: () -> Unit = {}) {
    EchoDatabase(target).historyQueries.transaction {
        for (table in columns.keys.reversed()) target.execute(null, "DELETE FROM $table", 0)
        for ((table, names) in columns) {
            val fields = names.joinToString()
            val insert = "INSERT INTO $table ($fields) VALUES (${names.joinToString { "?" }})"
            val integers = when (table) {
                "import_batch" -> names.indices.toSet()
                "listening_event" -> setOf(1, 2, 3, 16, 17, 18, 19, 21)
                else -> emptySet()
            }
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
        checkActive()
        beforeCommit()
    }
}

internal class RestoreFiles(active: Path, private val open: (Path) -> Store) {
    private val folder = active.parent
    private val prefix = "before-restore-" + UUID.nameUUIDFromBytes(active.fileName.toString().toByteArray()) + "-"

    fun previous(): Path? = Files.newDirectoryStream(folder, "$prefix*.db").use { files ->
        files.filter { Files.isRegularFile(it) }.maxByOrNull { Files.getLastModifiedTime(it) }
    }

    private fun fresh(prefix: String) = folder.resolve("$prefix-${UUID.randomUUID()}.db")

    fun remove(file: Path) {
        require(file.parent == folder && file.fileName.toString().startsWith("restore-stage-"))
        for (suffix in listOf("-wal", "-shm", "-journal", ""))
            runCatching { Files.deleteIfExists(file.resolveSibling(file.fileName.toString() + suffix)) }
    }

    private fun digest(file: Path): List<Byte> {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().toList()
    }

    fun stage(live: SqlDriver, source: () -> InputStream): RestoreCandidate {
        val file = fresh("restore-stage")
        try {
            source().use { input -> Files.newOutputStream(file, java.nio.file.StandardOpenOption.CREATE_NEW).use { input.copyTo(it) } }
            // Reject zero and unknown versions before a platform helper can initialize the file.
            val version = DataInputStream(Files.newInputStream(file)).use {
                val header = ByteArray(60)
                it.readFully(header)
                require(String(header, 0, 16, Charsets.US_ASCII) == "SQLite format 3\u0000")
                it.readInt()
            }
            require(version.toLong() in 1..EchoDatabase.Schema.version)
            val preview = open(file).use {
                it.driver.verifyAgainst(live)
                RestoreCandidate(file, version, it.driver.scalar("SELECT count(*) FROM listening_event")!!.toLong(),
                    it.driver.scalar("SELECT count(*) FROM import_batch")!!.toLong(), emptyList())
            }
            return preview.copy(digest = digest(file))
        } catch (e: Exception) {
            remove(file)
            throw e
        }
    }

    fun activate(live: SqlDriver, candidate: RestoreCandidate, checkActive: () -> Unit, beforeCommit: () -> Unit): Path {
        require(candidate.file.parent == folder && candidate.file.fileName.toString().startsWith("restore-stage-"))
        require(Files.isRegularFile(candidate.file) && digest(candidate.file) == candidate.digest)
        require(listOf("-wal", "-journal").none {
            val sidecar = candidate.file.resolveSibling(candidate.file.fileName.toString() + it)
            Files.exists(sidecar) && Files.size(sidecar) > 0
        })
        val recovery = folder.resolve("$prefix${UUID.randomUUID()}.db")
        open(candidate.file).use { staged ->
            staged.driver.verifyAgainst(live)
            check(staged.driver.scalar("SELECT count(*) FROM listening_event")?.toLong() == candidate.events)
            val pending = fresh("restore-stage")
            try {
                open(pending).use { copyRows(live, it.driver, checkActive) }
                check(!Files.exists(pending.resolveSibling(pending.fileName.toString() + "-wal")))
                Files.move(pending, recovery, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                open(recovery).use { it.driver.verifyAgainst(live) }
            } finally {
                remove(pending)
            }
            copyRows(staged.driver, live, checkActive, beforeCommit)
        }
        remove(candidate.file)
        return recovery
    }
}

internal sealed interface RestoreState {
    data object Checking : RestoreState
    data object Rejected : RestoreState
    data class Review(val candidate: RestoreCandidate) : RestoreState
    data object Writing : RestoreState
    data object Failed : RestoreState
    data object RefreshFailed : RestoreState
    data object Done : RestoreState
}
