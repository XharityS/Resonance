package echostats

import java.io.File
import java.io.IOException
import java.net.URLClassLoader
import java.nio.file.Path
import java.sql.SQLException
import java.util.concurrent.TimeUnit
import kotlin.io.path.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

private fun journal(path: Path, mode: String) {
    sql(path).use { db -> db.createStatement().use { st ->
        st.executeQuery("PRAGMA journal_mode=$mode").use { check(it.next() && it.getString(1).uppercase() == mode) }
    } }
}

private suspend fun Store.derived() = listOf(
    count(Filters(search = "A")), calendar(Filters(), TimeZone.UTC, 0), page(Filters(), false, 0),
    summary(Filters(), TimeZone.UTC, 1800000, LocalDate(2025,1,1)).rankings, preferences(), batches()
)

class RestoreTransactionTest {
    @Test fun reservationProtectsBothJournals() {
        for (mode in listOf("DELETE", "WAL")) libraries {
            journal(live, mode)
            val b = snapshot(backup)
            val bytes = backup.readBytes()
            val expected = openDesktopStore(backup).use { it.derived() }
            sql(live).use { other ->
                other.createStatement().use { writer ->
                    writer.execute("PRAGMA busy_timeout=0")
                    openDesktopStore(live).use { store ->
                        val candidate = store.stageBackup { backup.inputStream() }
                        writer.execute("INSERT INTO preference VALUES('before','committed')")
                        val a = snapshot(live)
                        assertNotEquals(expected, store.derived())
                        val observed = mutableListOf<RestoreStep>()
                        store.restoreHook = { step ->
                            if (step in listOf(RestoreStep.Reserved, RestoreStep.Published, RestoreStep.BeforeCommit)) {
                                val busy = assertFailsWith<SQLException> {
                                    writer.execute("UPDATE preference SET value='lost'")
                                }
                                assertEquals(5, busy.errorCode)
                                observed.add(step)
                            }
                        }
                        val recovery = store.restore(candidate)
                        assertEquals(listOf(RestoreStep.Reserved, RestoreStep.Published, RestoreStep.BeforeCommit), observed)
                        assertEquals(a, snapshot(recovery))
                        assertEquals(b, snapshot(live))
                        assertEquals(expected, store.derived())
                        assertEquals(0L, store.import(desktopImport(listOf(inputB))).added)
                        assertContentEquals(bytes, backup.readBytes())
                    }
                }
            }
        }
    }

    @Test fun stoppedBeforeCommitAndStorageFailuresLeaveAIntact() {
        for (stop in listOf(RestoreStep.Read, RestoreStep.Digest, RestoreStep.Sync,
            RestoreStep.Published, RestoreStep.Copy, RestoreStep.BeforeCommit)) libraries {
            val a = snapshot(live)
            val attempt = RestoreAttempt()
            openDesktopStore(live).use { store ->
                val derived = store.derived()
                store.restoreHook = {
                    if (it == stop && (stop != RestoreStep.Copy || attempt.published != null)) {
                        if (it == RestoreStep.Sync || it == RestoreStep.Published) throw IOException("injected storage failure")
                        throw CancellationException("injected stop")
                    }
                }
                assertFails { store.restore(store.stageBackup { backup.inputStream() }, attempt) }
                val expected = if (stop == RestoreStep.Read || stop == RestoreStep.Digest)
                    CommitStatus.Unchanged else CommitStatus.RolledBack
                assertEquals(expected, attempt.status)
                assertEquals(derived, store.derived())
            }
            assertEquals(a, snapshot(live))
            openDesktopStore(live).use { store ->
                val retained = store.recoveryInventory().copies
                assertEquals(if (attempt.published == null) 0 else 1, retained.size)
                retained.forEach { assertEquals(a, snapshot(it.file)) }
            }
            assertTrue(root.listDirectoryEntries("restore-work-*").isEmpty())
        }
    }

    @Test fun cancellationAfterCommitAndCleanupFailureRetainBAndInvalidateCaches() {
        for (stop in listOf(RestoreStep.Committed, RestoreStep.Cleanup)) libraries {
            val a = snapshot(live)
            val b = snapshot(backup)
            val attempt = RestoreAttempt()
            val expected = openDesktopStore(backup).use { it.derived() }
            openDesktopStore(live).use { store ->
                assertNotEquals(expected, store.derived())
                store.restoreHook = {
                    if (it == stop) {
                        if (stop == RestoreStep.Cleanup) throw IOException("injected cleanup error")
                        throw CancellationException("injected stop")
                    }
                }
                assertFails { store.restore(store.stageBackup { backup.inputStream() }, attempt) }
                assertEquals(CommitStatus.Committed, attempt.status)
                assertEquals(expected, store.derived())
            }
            assertEquals(a, snapshot(attempt.published!!))
            assertEquals(b, snapshot(live))
        }
    }

    @Test fun confirmedRollbackAllowsContinuedUse() = libraries {
        val original = snapshot(live)
        openDesktopStore(live).use { store ->
            val attempt = RestoreAttempt()
            val candidate = store.stageBackup { backup.inputStream() }
            assertFailsWith<IOException> {
                store.restore(candidate, attempt) { throw IOException("pre-commit failure") }
            }
            assertEquals(CommitStatus.RolledBack, attempt.status)
            assertEquals(original, snapshot(live))
            assertEquals(original, snapshot(store.recoveryInventory().copies.single().file))
            store.savePreferences(mapOf("continued" to "yes"))
            assertEquals("yes", store.preferences()["continued"])
        }
    }

    @Test fun failedDriverRollbackBlocksStoreUntilReopen() = libraries {
        val original = snapshot(live)
        val attempt = RestoreAttempt()
        openDesktopStore(live).use { store ->
            store.derived()
            val candidate = store.stageBackup { backup.inputStream() }
            val error = assertFailsWith<SQLException> {
                store.restore(candidate, attempt) {
                    // Simulate SQLite automatically ending a transaction on I/O failure.
                    // SQLDelight's subsequent ROLLBACK now fails on the actual JDBC connection.
                    store.driver.execute(null, "ROLLBACK", 0)
                    throw IOException("transaction already ended")
                }
            }
            assertContains(error.message.orEmpty(), "no transaction is active")
            assertEquals(CommitStatus.RollbackUnconfirmed, attempt.status)
            assertFailsWith<IllegalStateException> { store.derived() }
            assertFailsWith<IllegalStateException> { store.preferences() }
            assertFailsWith<IllegalStateException> { store.recoveryInventory() }
            assertFailsWith<IllegalStateException> { store.savePreferences(mapOf("bad" to "write")) }
            assertFailsWith<IllegalStateException> { store.clear() }
            assertFailsWith<IllegalStateException> { store.import(desktopImport(listOf(inputB))) }
            assertFailsWith<IllegalStateException> { store.backup(root.resolve("unsafe.db")) }
            assertFailsWith<IllegalStateException> { store.stageBackup { backup.inputStream() } }
        }
        openDesktopStore(live).use { reopened ->
            assertEquals(original, snapshot(live))
            assertEquals(original, snapshot(reopened.recoveryInventory().copies.single().file))
            assertEquals(2L, reopened.allCount())
        }
    }

    @Test fun busyDatabaseLeavesConcurrentWriterAlone() = libraries {
        val a = snapshot(live)
        sql(live).use { other ->
            other.createStatement().use { writer ->
                writer.execute("BEGIN IMMEDIATE")
                openDesktopStore(live).use { store ->
                    val attempt = RestoreAttempt()
                    assertFails { store.restore(store.stageBackup { backup.inputStream() }, attempt) }
                    assertEquals(CommitStatus.ReservationFailed, attempt.status)
                    assertNull(attempt.published)
                }
                writer.execute("ROLLBACK")
            }
        }
        assertEquals(a, snapshot(live))
    }

    @Test fun killedProcessReopensCoherently() {
        val rounds = System.getenv("RESONANCE_CRASH_ROUNDS")?.toInt() ?: 1
        require(rounds in 1..100)
        val failures = mutableListOf<Throwable>()
        for (round in 1..rounds) for (mode in listOf("DELETE", "WAL")) {
            for (stop in listOf("BeforeCommit", "Committed")) {
                try {
                    interruption(mode, stop, round)
                } catch (failure: Throwable) {
                    // Finish the fixed matrix. Never replace a failure with a later pass.
                    failures.add(failure)
                }
            }
        }
        if (failures.isNotEmpty()) throw AssertionError("${failures.size} of ${4 * rounds} crash cases failed").apply {
            failures.forEach(::addSuppressed)
        }
    }

    // A separate JVM retains a read-only mapping but owns no SQLite locks.
    // This makes the Windows WAL recovery condition independent of teardown timing.
    @Test fun reopenWithMappedWalIndex() = interruption("WAL", "BeforeCommit", 1, holdMapping = true)

    @Test fun busyCommitIsReportedAsUncertainUntilRestart() = interruption("DELETE", "CommitBusy", 1)

    private fun interruption(mode: String, stop: String, round: Int, holdMapping: Boolean = false) {
        val trace = CrashTrace(mode, if (holdMapping) "Mapped-$stop" else stop, round)
        try {
            libraries { runChild(mode, stop, trace, holdMapping) }
            trace.log("PASS")
        } catch (failure: Throwable) {
            trace.log("FAIL ${diagnostic(failure)}")
            throw AssertionError(trace.context, failure)
        }
    }

    private suspend fun Libraries.runChild(mode: String, stop: String, trace: CrashTrace, holdMapping: Boolean) {
        trace.phase = "journal"
        journal(live, mode)
        trace.phase = "snapshot A"
        val a = snapshot(live)
        trace.phase = "snapshot B"
        val b = snapshot(backup)
        trace.phase = "child launch"
        val classes = generateSequence(RestoreChild::class.java.classLoader) { it.parent }
            .filterIsInstance<URLClassLoader>().flatMap { it.urLs.asSequence() }
            .filter { it.protocol == "file" }.map { File(it.toURI()).absolutePath }.toList()
        val cp = (classes + System.getProperty("java.class.path")).joinToString(File.pathSeparator)
        val args = root.resolve("child.args")
        args.writeText("-cp \"${cp.replace('\\', '/')}\"")
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val command = listOf(java, "@$args", RestoreChild::class.java.name)
        var observer: Process? = null
        try {
            val writer = ProcessBuilder(command + listOf(live.toString(), backup.toString(), stop))
                .redirectErrorStream(true).start()
            try {
                trace.awaitReady(writer, "writer")
                if (holdMapping) {
                    val index = live.resolveSibling(live.name + "-shm")
                    check(index.fileSize() > 0)
                    val reader = ProcessBuilder(command + listOf("map", index.toString()))
                        .redirectErrorStream(true).start()
                    observer = reader
                    trace.awaitReady(reader, "observer")
                }
            } finally {
                writer.destroyForcibly()
                check(writer.waitFor(15, TimeUnit.SECONDS))
            }
            trace.phase = "reopen live"
            openDesktopStore(live).use { store ->
                trace.phase = "verify live"
                assertEquals(if (stop == "Committed") b else a, snapshot(live))
                trace.phase = "discover recovery"
                val recovery = store.recoveryInventory().copies.single()
                trace.phase = "verify recovery"
                assertEquals(a, snapshot(recovery.file))
            }
            if (holdMapping) check(observer?.isAlive == true)
        } finally {
            observer?.let {
                it.destroyForcibly()
                check(it.waitFor(15, TimeUnit.SECONDS))
            }
        }
        trace.phase = "workspace cleanup"
        assertTrue(root.listDirectoryEntries("restore-work-*").isEmpty())
    }
}

private fun diagnostic(failure: Throwable): String = buildString {
    generateSequence(failure) { it.cause }.filterIsInstance<SQLException>().forEach {
        appendLine("SQLite code=${it.errorCode} SQLState=${it.sqlState} message=${it.message}")
    }
    append(failure.stackTraceToString())
}

private class CrashTrace(mode: String, stop: String, round: Int) {
    private val id = "journal=$mode stop=$stop round=$round"
    private val file = Path("build/restore-diagnostics").createDirectories().resolve("$mode-$stop-$round.log")
    var phase = "seed"
    val context get() = "$id phase=$phase"

    suspend fun awaitReady(process: Process, role: String) {
        phase = "$role barrier"
        withTimeout(30000) {
            val reader = process.inputStream.bufferedReader()
            while (true) {
                if (reader.ready()) {
                    val line = reader.readLine() ?: error("$role output closed before READY")
                    log("$role: $line")
                    if (line == "READY") break
                } else {
                    check(process.isAlive) { "$role exited before READY" }
                    yield()
                }
            }
        }
    }

    init { file.writeText("$id\n") }
    fun log(line: String) = file.appendText("$context $line\n")
}

internal object RestoreChild {
    @JvmStatic fun main(args: Array<String>) {
        try {
            runBlocking { execute(args) }
        } catch (failure: Throwable) {
            System.err.println(diagnostic(failure))
            throw failure
        }
    }

    private suspend fun execute(args: Array<String>) {
        if (args[0] == "map") {
            java.nio.channels.FileChannel.open(Path(args[1])).use { channel ->
                val mapping = channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, channel.size())
                println("WAL index mapped read-only, bytes=${mapping.capacity()}")
                println("READY")
                System.out.flush()
                System.`in`.read()
                java.lang.ref.Reference.reachabilityFence(mapping)
            }
            return
        }
        sql(Path(args[0])).use { db ->
            db.createStatement().use { st ->
                st.executeQuery("SELECT sqlite_version()").use { rows ->
                    check(rows.next())
                    println("SQLite ${rows.getString(1)}")
                }
            }
        }
        println("child opening synthetic database for ${args[2]}")
        openDesktopStore(Path(args[0])).use { store ->
            if (args[2] == "CommitBusy") {
                // In rollback mode a SHARED reader permits a RESERVED writer
                // but prevents its upgrade to EXCLUSIVE at END TRANSACTION.
                sql(Path(args[0])).use { reader ->
                    reader.createStatement().use { st ->
                        st.execute("BEGIN")
                        st.executeQuery("SELECT count(*) FROM preference").use { check(it.next()) }
                        val attempt = RestoreAttempt()
                        val error = runCatching { store.restore(store.stageBackup { Path(args[1]).inputStream() }, attempt) }
                            .exceptionOrNull()
                        check(error is SQLException && error.errorCode == 5)
                        check(attempt.status == CommitStatus.CommitUnconfirmed)
                        check(runCatching { store.clear() }.isFailure)
                        check(runCatching { store.allCount() }.isFailure)
                        println("READY")
                        System.out.flush()
                        System.`in`.read()
                    }
                }
                return@use
            }
            store.restoreHook = { step ->
                println("child phase=$step")
                if (step.name == args[2]) {
                    println("READY")
                    System.out.flush()
                    System.`in`.read()
                    error("Parent must terminate this process")
                }
            }
            store.restore(store.stageBackup { Path(args[1]).inputStream() })
        }
        Unit
    }
}
