package echostats

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberSpotifyLauncher(): suspend (SpotifyDestination) -> Boolean {
    val context = LocalContext.current
    return remember(context) { { destination -> openSpotify(context, destination) } }
}

internal fun openSpotify(context: Context, destination: SpotifyDestination): Boolean {
    fun start(url: String, packageName: String? = null): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(packageName)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    return destination.open({ start(it, "com.spotify.music") }, { start(it) })
}

@Composable
internal actual fun SpotifyTooltip(label: String, content: @Composable () -> Unit) = content()
