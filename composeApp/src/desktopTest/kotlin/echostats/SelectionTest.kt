package echostats

import androidx.compose.runtime.*
import java.util.Locale
import kotlin.test.*
import kotlinx.coroutines.*

class SelectionTest {
    @Test fun changingSelectionDoesNotExposeThePreviousResultEvenForOneFrame() = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext)
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val selection = mutableStateOf(0)
        val frames = mutableListOf<Pair<Int, Load<Int>>>()
        try {
            composition.setContent {
                val id = selection.value
                val result = loadData(id) { id }
                SideEffect { frames.add(id to result) }
            }
            for (id in 0..1) {
                selection.value = id
                withTimeout(5000) {
                    while (frames.lastOrNull() != id to Load.Data(id)) {
                        yield()
                        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                        clock.sendFrame(System.nanoTime())
                    }
                }
            }
            assertEquals(Load.Loading, frames.first { it.first == 1 }.second)
        } finally {
            composition.dispose()
            recomposer.cancel()
            runner.cancelAndJoin()
        }
    }

    @Test fun localDateUsesSelectedLocaleAndConfiguredZone() {
        val original = Locale.getDefault()
        try {
            val prefs = Preferences(zone = "UTC")
            Locale.setDefault(Locale.US)
            val english = stamp(0, prefs)
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            val russian = stamp(0, prefs)
            assertNotEquals(english, russian)
            assertContains(russian, "1970")
            assertContains(stamp(0, prefs.copy(zone = "America/New_York")), "1969")
        } finally {
            Locale.setDefault(original)
        }
    }
}
