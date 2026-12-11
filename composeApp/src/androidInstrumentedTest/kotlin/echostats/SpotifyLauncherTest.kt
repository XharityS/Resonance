package echostats

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SpotifyLauncherTest {
    private val destination = requireNotNull(SpotifyDestination.parse("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))

    @Test fun targetsSpotifyBeforeDispatchingTheWebFallback() {
        val context = LaunchRecorder(rejectNative = true)
        assertTrue(openSpotify(context, destination))

        assertEquals(2, context.intents.size)
        val (native, web) = context.intents
        assertEquals(Intent.ACTION_VIEW, native.action)
        assertEquals("com.spotify.music", native.`package`)
        assertEquals(destination.nativeUri, native.dataString)
        assertEquals(Intent.ACTION_VIEW, web.action)
        assertNull(web.`package`)
        assertEquals(destination.webUrl, web.dataString)
    }

    @Test fun successfulNativeLaunchSkipsFallback() {
        val context = LaunchRecorder()
        assertTrue(openSpotify(context, destination))
        assertEquals(1, context.intents.size)
    }

    @Test fun reportsFailureWhenNeitherIntentCanBeLaunched() {
        val context = LaunchRecorder(rejectNative = true, rejectWeb = true)
        assertFalse(openSpotify(context, destination))
        assertEquals(2, context.intents.size)
    }

    private class LaunchRecorder(
        private val rejectNative: Boolean = false,
        private val rejectWeb: Boolean = false
    ) : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        val intents = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            intents += intent
            if (intent.`package` != null && rejectNative) throw ActivityNotFoundException()
            if (intent.`package` == null && rejectWeb) throw SecurityException()
        }
    }
}
