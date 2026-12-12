package echostats

import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.*
import java.util.UUID

// The lease covers the review dialog as well as both copying phases. A JVM must
// not open and close a second descriptor for its own POSIX lock file.
internal class RestoreWorkspace private constructor(val directory: Path, private val channel: FileChannel) : AutoCloseable {
    val input = directory.resolve("input.db")
    val pending = directory.resolve("snapshot.db")
    private val lease = directory.resolve("lease")

    override fun close() = synchronized(active) {
        if (channel.isOpen) {
            try {
                for (file in listOf(input, pending)) {
                    for (suffix in listOf("-wal", "-shm", "-journal", ""))
                        Files.deleteIfExists(directory.resolve(file.fileName.toString() + suffix))
                }
            } finally {
                channel.close()
                active.remove(directory)
            }
            Files.deleteIfExists(lease)
            Files.deleteIfExists(directory)
        }
    }

    companion object {
        private val active = mutableSetOf<Path>()

        fun create(folder: Path, prefix: String): RestoreWorkspace = synchronized(active) {
            val dir = Files.createDirectory(folder.toRealPath().resolve(prefix + UUID.randomUUID()))
            val channel = FileChannel.open(dir.resolve("lease"), CREATE_NEW, WRITE)
            try {
                channel.lock()
                active.add(dir)
                RestoreWorkspace(dir, channel)
            } catch (e: Exception) {
                channel.close()
                throw e
            }
        }

        fun reap(folder: Path, prefix: String) {
            Files.newDirectoryStream(folder.toRealPath(), "$prefix*").use { entries ->
                for (dir in entries) synchronized(active) {
                    if (dir in active || !Files.isDirectory(dir, NOFOLLOW_LINKS)) return@synchronized
                    // No data file is created until the lease has been acquired.
                    if (listOf("input.db", "snapshot.db").none { Files.isRegularFile(dir.resolve(it), NOFOLLOW_LINKS) })
                        return@synchronized
                    runCatching {
                        val id = UUID.fromString(dir.fileName.toString().removePrefix(prefix))
                        require(dir.fileName.toString() == prefix + id)
                        FileChannel.open(dir.resolve("lease"), WRITE, NOFOLLOW_LINKS).use { channel ->
                            if (channel.tryLock() != null) RestoreWorkspace(dir, channel).close()
                        }
                    }
                }
            }
        }
    }
}
