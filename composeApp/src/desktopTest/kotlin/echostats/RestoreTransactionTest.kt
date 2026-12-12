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
                assertEquals(CommitStatus.Unchanged, attempt.status)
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

    @Test fun busyDatabaseLeavesConcurrentWriterAlone() = libraries {
        val a = snapshot(live)
        sql(live).use { other ->
            other.createStatement().use { writer ->
                writer.execute("BEGIN IMMEDIATE")
                openDesktopStore(live).use { store ->
                    val attempt = RestoreAttempt()
                    assertFails { store.restore(store.stageBackup { backup.inputStream() }, attempt) }
                    assertEquals(CommitStatus.Reserving, attempt.status)
                    assertNull(attempt.published)
                }
                writer.execute("ROLLBACK")
            }
        }
        assertEquals(a, snapshot(live))
    }

    @Test fun killedProcessReopensCoherently() {
        for (mode in listOf("DELETE", "WAL")) for (stop in listOf("BeforeCommit", "Committed")) {
            interruption(mode, stop)
        }
    }

    @Test fun busyCommitIsReportedAsUncertainUntilRestart() = interruption("DELETE", "CommitBusy")

    private fun interruption(mode: String, stop: String) = libraries {
        journal(live, mode)
        val a = snapshot(live)
        val b = snapshot(backup)
        val classes = generateSequence(RestoreChild::class.java.classLoader) { it.parent }
            .filterIsInstance<URLClassLoader>().flatMap { it.urLs.asSequence() }
            .filter { it.protocol == "file" }.map { File(it.toURI()).absolutePath }.toList()
        val cp = (classes + System.getProperty("java.class.path")).joinToString(File.pathSeparator)
        val args = root.resolve("child.args")
        args.writeText("-cp \"${cp.replace('\\', '/')}\"")
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val process = ProcessBuilder(java, "@$args", RestoreChild::class.java.name,
            live.toString(), backup.toString(), stop).redirectErrorStream(true).start()
        try {
            withTimeout(30000) {
                val reader = process.inputStream.bufferedReader()
                while (true) {
                    if (reader.ready()) {
                        if (reader.readLine() == "READY") break
                    } else {
                        check(process.isAlive) { "Child exited before $stop" }
                        yield()
                    }
                }
            }
        } finally {
            process.destroyForcibly()
            check(process.waitFor(15, TimeUnit.SECONDS))
        }
        openDesktopStore(live).use { store ->
            assertEquals(if (stop == "Committed") b else a, snapshot(live))
            assertEquals(a, snapshot(store.recoveryInventory().copies.single().file))
        }
        assertTrue(root.listDirectoryEntries("restore-work-*").isEmpty())
    }
}

internal object RestoreChild {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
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
                        check(attempt.status == CommitStatus.Uncertain)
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
