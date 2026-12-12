package echostats

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import echostats.db.EchoDatabase
import java.nio.file.Files
import java.nio.file.Path

internal fun openDesktopStore(path: Path?): Store {
    val driver = JdbcSqliteDriver(
        path?.let { "jdbc:sqlite:" + it.toAbsolutePath() } ?: JdbcSqliteDriver.IN_MEMORY
    )
    try {
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        val version = driver.executeQuery(null, "PRAGMA user_version", { cursor ->
            cursor.next()
            QueryResult.Value(cursor.getLong(0) ?: 0L)
        }, 0).value
        check(version <= EchoDatabase.Schema.version) { "This database was created by a newer version of Resonance." }
        if (version < EchoDatabase.Schema.version) {
            EchoDatabase(driver).historyQueries.transaction {
                if (version == 0L) EchoDatabase.Schema.create(driver)
                else EchoDatabase.Schema.migrate(driver, version, EchoDatabase.Schema.version)
                driver.execute(null, "PRAGMA user_version = " + EchoDatabase.Schema.version, 0)
            }
        }
        return Store(driver, path, ::openDesktopStore, restoreEnabled = path != null)
    } catch (error: Throwable) {
        driver.close()
        throw error
    }
}

internal fun desktopImport(paths: List<Path>): ImportSelection = ImportSelection { checkActive, consume ->
    val seen = hashSetOf<Path>()
    fun file(path: Path) {
        if (Files.isRegularFile(path) && seen.add(path.toRealPath())) {
            consume { Files.newInputStream(path) }
        }
    }
    for (path in paths) {
        if (Files.isDirectory(path)) {
            Files.walk(path).use { children ->
                children.forEach {
                    checkActive()
                    if (isImportFile(it.fileName.toString())) file(it)
                }
            }
        } else {
            file(path)
        }
    }
}
