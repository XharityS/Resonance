package echostats

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.IOException
import java.util.UUID
import kotlin.io.path.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private suspend fun AppController.awaitState(predicate: (AppState) -> Boolean) =
    withTimeout(10000) { state.first(predicate) }

class RestoreControllerTest {
    @Test fun reviewDismissalAndProviderErrorsPreserveCurrentData() = libraries {
        val original = snapshot(live)
        openDesktopStore(live).use { store ->
            coroutineScope {
                val controller = AppController(store, this)
                controller.awaitState { it.library is Load.Data }
                controller.inspectBackup { throw IOException("injected read failure") }
                controller.awaitState { it.restore == RestoreState.Rejected }
                controller.dismissRestore()
                controller.inspectBackup { backup.inputStream() }
                controller.awaitState { it.restore is RestoreState.Review }
                controller.dismissRestore()
            }
            assertTrue(store.recoveryInventory().copies.isEmpty())
        }
        assertEquals(original, snapshot(live))
        assertTrue(root.listDirectoryEntries("restore-work-*").isEmpty())
    }

    @Test fun disabledStoreBlocksBothControllerAndDirectActivation() = libraries {
        val original = snapshot(live)
        val candidate = openDesktopStore(live).use { it.stageBackup { backup.inputStream() } }
        Store(JdbcSqliteDriver("jdbc:sqlite:$live"), live, ::openDesktopStore, restoreEnabled = false).use { store ->
            coroutineScope {
                val controller = AppController(store, this)
                controller.awaitState { it.library is Load.Data }
                controller.inspectBackup { fail("unexpected document read") }
                controller.confirmRestore()
                assertNull(controller.state.value.restore)
                assertFailsWith<IllegalStateException> { store.stageBackup { fail("unexpected read") } }
                assertFailsWith<IllegalStateException> { store.restore(candidate) }
                store.discardBackup(candidate)
            }
        }
        assertEquals(original, snapshot(live))
    }

    @Test fun failureMessagesReflectActualCommitAndRevision() {
        for (stop in listOf(null, RestoreStep.BeforeCommit, RestoreStep.Committed, RestoreStep.Cleanup, RestoreStep.Refresh)) libraries {
            val a = snapshot(live)
            val b = snapshot(backup)
            val committed = stop != RestoreStep.BeforeCommit
            openDesktopStore(live).use { store ->
                coroutineScope {
                    val controller = AppController(store, this)
                    controller.awaitState { it.library is Load.Data }
                    controller.inspectBackup { backup.inputStream() }
                    controller.awaitState { it.restore is RestoreState.Review }
                    controller.preferences(Preferences(accent = Accent.Rose))
                    controller.clear()
                    store.restoreHook = { step -> if (step == stop) throw CancellationException("fault") }
                    controller.confirmRestore()
                    val state = controller.awaitState { it.recoveries.isNotEmpty() && it.restore != RestoreState.Writing }
                    assertEquals(when (stop) {
                        null -> RestoreState.Done
                        RestoreStep.BeforeCommit -> RestoreState.Failed
                        else -> RestoreState.RefreshFailed
                    }, state.restore)
                    assertEquals(if (committed) 1 else 0, state.revision)
                    if (stop == RestoreStep.Refresh) assertIs<Load.Failed>(state.library)
                    else assertEquals(if (committed) ThemeMode.Light else ThemeMode.Dark, state.preferences.theme)
                    assertEquals(a, snapshot(state.recoveries.single().file))
                }
            }
            assertEquals(if (committed) b else a, snapshot(live))
        }
    }

    @Test fun unconfirmedRollbackNeverReportsAnUnchangedLibrary() = libraries {
        openDesktopStore(live).use { store ->
            coroutineScope {
                val controller = AppController(store, this)
                controller.awaitState { it.library is Load.Data }
                controller.inspectBackup { backup.inputStream() }
                controller.awaitState { it.restore is RestoreState.Review }
                store.restoreHook = {
                    if (it == RestoreStep.BeforeCommit) {
                        store.driver.execute(null, "ROLLBACK", 0)
                        throw IOException("rollback acknowledgement lost")
                    }
                }
                controller.confirmRestore()
                val state = controller.awaitState { it.restore == RestoreState.RollbackUnconfirmed }
                assertIs<Load.Failed>(state.library)
                assertEquals(1, state.revision)
                controller.dismissRestore()
                assertFailsWith<IllegalStateException> { store.allCount() }
            }
        }
    }

    @Test fun cancelledCallerAtDispatcherReturnStillKnowsCommit() = libraries {
        val b = snapshot(backup)
        val attempt = RestoreAttempt()
        openDesktopStore(live).use { store ->
            coroutineScope {
                val candidate = store.stageBackup { backup.inputStream() }
                val job = launch(start = CoroutineStart.LAZY) { store.restore(candidate, attempt) }
                store.restoreHook = { if (it == RestoreStep.Cleanup) job.cancel() }
                job.join()
                assertTrue(job.isCancelled)
                assertEquals(CommitStatus.Committed, attempt.status)
            }
        }
        assertEquals(b, snapshot(live))
    }

    @Test fun recoveryDeletionIsScopedAndStaleSelectionsAreRefused() = libraries {
        val a = snapshot(live)
        val external = backup.readBytes()
        openDesktopStore(live).use { store ->
            val reviewed = store.stageBackup { backup.inputStream() }
            openDesktopStore(live).use { it.recoveryInventory() }
            assertTrue(reviewed.file.exists())
            store.restore(reviewed)
            val second = store.stageBackup { backup.inputStream() }
            assertFails { store.restore(second) { error("fail after publication") } }
            store.clear()
            assertEquals(0L, store.allCount())
        }
        val cleared = snapshot(live)
        openDesktopStore(live).use { store ->
            val files = store.recoveryInventory().copies
            assertEquals(2, files.size)
            val selected = files.single { snapshot(it.file) == a }
            val retained = files.single { it != selected }
            val unrelated = root.resolve("unrelated.db")
            selected.file.copyTo(unrelated)
            assertFails { store.deleteRecovery(selected.copy(file = unrelated)) }
            assertFails { store.deleteRecovery(selected.copy(file = live)) }
            assertFails { store.export(selected.file, Filters()) }
            assertFails { store.deleteRecovery(selected.copy(file = backup)) }
            assertFails { store.deleteRecovery(selected.copy(digest = emptyList())) }
            val sidecar = selected.file.resolveSibling(selected.file.name + "-wal")
            sidecar.writeText("test")
            assertFails { store.deleteRecovery(selected) }
            assertTrue(sidecar.exists())
            sidecar.deleteExisting()
            val fake = root.resolve(selected.file.name.dropLast(39) + UUID.randomUUID() + ".db")
            fake.writeText("partial")
            assertTrue(store.recoveryInventory().incomplete)
            assertEquals(2, store.recoveryInventory().copies.size)
            coroutineScope {
                val controller = AppController(store, this)
                controller.awaitState { it.recoveries.size == 2 }
                controller.deleteRecovery(selected)
                controller.awaitState { it.restore == null && it.recoveries.size == 1 }
            }
            assertFalse(selected.file.exists())
            assertEquals(listOf(retained), store.recoveryInventory().copies)
            assertTrue(fake.exists())
            assertEquals(a, snapshot(unrelated))
        }
        assertEquals(cleared, snapshot(live))
        assertContentEquals(external, backup.readBytes())
    }
}
