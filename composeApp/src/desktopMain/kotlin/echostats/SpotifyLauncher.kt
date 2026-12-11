package echostats

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.awt.Desktop
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberSpotifyLauncher(): suspend (SpotifyDestination) -> Boolean = { destination ->
    withContext(Dispatchers.IO) { openSpotifyOnDesktop(destination) }
}

internal fun openSpotifyOnDesktop(destination: SpotifyDestination): Boolean {
    val os = System.getProperty("os.name").lowercase()
    return destination.open(
        native = { uri ->
            when {
                os.startsWith("mac") -> command("/usr/bin/open", "-b", "com.spotify.client", uri)
                os.startsWith("linux") -> hasLinuxSpotifyHandler() && command("xdg-open", uri)
                os.startsWith("windows") -> browse(uri)
                else -> false
            }
        },
        web = { url ->
            when {
                os.startsWith("mac") -> command("/usr/bin/open", url) || browse(url)
                os.startsWith("linux") -> command("xdg-open", url) || browse(url)
                else -> browse(url)
            }
        }
    )
}

private fun browse(uri: String): Boolean = try {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
        false
    } else {
        Desktop.getDesktop().browse(URI.create(uri))
        true
    }
} catch (_: IOException) {
    false
} catch (_: UnsupportedOperationException) {
    false
} catch (_: SecurityException) {
    false
}

private fun command(vararg args: String): Boolean = try {
    val process = ProcessBuilder(*args).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    // A handler may keep its launcher process alive while the application is open.
    !process.waitFor(3, TimeUnit.SECONDS) || process.exitValue() == 0
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}

private fun hasLinuxSpotifyHandler(): Boolean = try {
    val process = ProcessBuilder("xdg-mime", "query", "default", "x-scheme-handler/spotify")
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    if (process.waitFor(2, TimeUnit.SECONDS)) {
        process.inputStream.bufferedReader().use { process.exitValue() == 0 && !it.readLine().isNullOrBlank() }
    } else {
        process.destroy()
        process.inputStream.close()
        false
    }
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal actual fun SpotifyTooltip(label: String, content: @Composable () -> Unit) {
    TooltipArea(tooltip = {
        Txt(label, 12, Modifier.background(Echo.current.secondary, EchoShape.pill).padding(8.dp))
    }, content = content)
}
