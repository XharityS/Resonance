package echostats

import androidx.compose.runtime.*
import echostats.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal expect fun rememberSpotifyLauncher(): suspend (SpotifyDestination) -> Boolean

@Composable
internal expect fun SpotifyTooltip(label: String, content: @Composable () -> Unit)

@Composable
internal fun StoredSpotifyButton(trackId: String, dataKey: Any, controller: AppController, iconOnly: Boolean = false) {
    if (remember(trackId) { SpotifyDestination.parse(trackId) } == null) return
    key(controller, trackId, dataKey) {
        val result = loadData(trackId) { controller.spotifyDestination(trackId) }
        (result as? Load.Data)?.value?.let { SpotifyButton(it, iconOnly) }
    }
}

@Composable
internal fun SpotifyButton(destination: SpotifyDestination, iconOnly: Boolean = false) {
    val label = stringResource(Res.string.open_in_spotify)
    val launchSpotify = rememberSpotifyLauncher()
    val scope = rememberCoroutineScope()
    var launching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val button: @Composable () -> Unit = {
        EchoButton(label, icon = Res.drawable.lucide_external_link, iconOnly = iconOnly, enabled = !launching) {
            launching = true
            scope.launch {
                try {
                    failed = !launchSpotify(destination)
                } finally {
                    launching = false
                }
            }
        }
    }
    if (iconOnly) SpotifyTooltip(label, button) else button()
    if (failed) EchoDialog(label, { failed = false }, height = 220) {
        Txt(stringResource(Res.string.spotify_launch_failed))
    }
}
