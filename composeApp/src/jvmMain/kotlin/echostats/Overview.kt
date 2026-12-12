package echostats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echostats.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Overview(data: Dashboard, controller: AppController) {
    val s = data.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val panoramic = maxWidth >= 1510.dp
        val spread = maxWidth >= 1060.dp
        val motion = Motion.current
        val arrival = remember(s, motion) { Animatable(if (motion) 0f else 1f) }
        LaunchedEffect(arrival) { if (motion) arrival.animateTo(1f, tween(280)) }
        val paired = maxWidth >= 660.dp
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            val rhythm: @Composable (Modifier) -> Unit = { modifier ->
                Card(modifier) {
                    SectionTitle(stringResource(Res.string.overview_rhythm), Res.drawable.lucide_activity)
                    Heatmap(s.heat)
                    s.timeline.maxByOrNull { it.ms }?.let {
                        Txt(stringResource(Res.string.overview_busiest), 13, muted = true)
                        Txt("${it.label} · ${duration(it.ms)}", 17, weight = FontWeight.Medium)
                    }
                }
            }
            val timeline: @Composable (Modifier) -> Unit = { modifier ->
                Card(modifier) {
                    SectionTitle(stringResource(Res.string.overview_series), Res.drawable.lucide_audio_waveform)
                    SeriesChart(s.timeline, counts = false, line = true, valueLabel = ::duration)
                }
            }
            if (panoramic) {
                Row(horizontalArrangement = Arrangement.spacedBy(EchoSpace.gutter)) {
                    ListeningStage(data, Modifier.weight(1.48f), arrival.value)
                    timeline(Modifier.weight(1.2f))
                    rhythm(Modifier.weight(1f))
                }
            } else if (spread) {
                Bento(true, 1.45f, first = { ListeningStage(data, it, arrival.value) }, second = rhythm)
                timeline(Modifier.fillMaxWidth())
            } else {
                ListeningStage(data, Modifier.fillMaxWidth(), arrival.value)
                Bento(paired, 1.1f, first = timeline, second = rhythm)
            }
            if (spread) Row(horizontalArrangement = Arrangement.spacedBy(EchoSpace.gutter)) {
                listOf(Dimension.Artist, Dimension.Track, Dimension.Album).forEach { kind ->
                    TopRanks("Top ${kind.name.lowercase()}s", s, kind, controller, Modifier.weight(1f), limit = if (panoramic) 8 else 4)
                }
            } else {
                Bento(paired, first = { TopRanks(stringResource(Res.string.top_artists_label), s, Dimension.Artist, controller, it) },
                    second = { TopRanks(stringResource(Res.string.top_tracks_label), s, Dimension.Track, controller, it) })
                TopRanks(stringResource(Res.string.top_albums_label), s, Dimension.Album, controller, Modifier.fillMaxWidth())
            }
            Bento(paired, first = { modifier ->
                Card(modifier) {
                    SectionTitle(stringResource(Res.string.habits_title), Res.drawable.lucide_clock_3)
                    Fact("Average per active day", duration(s.ms / s.timeline.size.coerceAtLeast(1)))
                    Fact("Average session span", s.averageSession?.let(::duration) ?: "—")
                    Fact(stringResource(Res.string.skip_label), percent(s.skipRate))
                    Fact("Longest streak", "${s.streak} days")
                    EchoButton("Listening patterns", trailingIcon = Res.drawable.lucide_chevron_right) { controller.navigate(Screen.Patterns) }
                }
            }, second = { modifier ->
                Card(modifier) {
                    SectionTitle(stringResource(Res.string.recorded_label), Res.drawable.lucide_compass)
                    val first = remember(s) { s.discoveries.filter { it.dimension == Dimension.Artist }.sortedByDescending { it.first } }
                    Stat("Artists first heard in this selection", number(first.size.toLong()))
                    first.take(3).forEach { Txt(it.name, lines = 1) }
                    EchoButton("Discovery", trailingIcon = Res.drawable.lucide_chevron_right) { controller.navigate(Screen.Discovery) }
                }
            })
        }
    }
}

@Composable
internal fun ListeningStage(data: Dashboard, modifier: Modifier, arrival: Float, daily: Boolean = false) {
    val s = data.current
    val prior = data.previous?.takeIf { it.count > 0 }
    val colors = Echo.current
    Column(modifier.clip(EchoShape.hero).background(colors.stage).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            val showDial = width >= 255.dp
            val headline: @Composable (Modifier) -> Unit = { space ->
                Column(space, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Txt(stringResource(Res.string.total_time), 17, weight = FontWeight.Medium, color = colors.onStage)
                    val units = when {
                        s.ms >= 3_600_000 -> 3_600_000 to "hours"
                        s.ms >= 60_000 -> 60_000 to "minutes"
                        s.ms >= 1000 -> 1000 to "seconds"
                        else -> 1 to "milliseconds"
                    }
                    val amount = s.ms / units.first
                    val value = number(if (arrival >= 1f) amount else (amount * arrival.toDouble()).toLong())
                    Txt(value, if (width > 550.dp && value.length < 8) 78 else if (value.length < 9) 58 else 36,
                        weight = FontWeight.Medium, numeric = true, color = colors.signal)
                    val ru = java.util.Locale.getDefault().language == "ru"
                    val unitLabel = if (ru) when (units.first) {
                        3_600_000 -> "ч"
                        60_000 -> "мин"
                        1000 -> "с"
                        else -> "мс"
                    } else if (amount == 1L) units.second.removeSuffix("s") else units.second
                    val minutes = s.ms / 60_000 % 60
                    Txt(if (units.first == 3_600_000 && minutes > 0) "$unitLabel · " + stringResource(Res.string.short_minutes, minutes.toString()) else unitLabel,
                        17, color = colors.onStage)
                    delta(s.ms, prior?.ms)?.let { Txt(it, 13, color = colors.signal) }
                }
            }
            if (showDial) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                headline(Modifier.weight(1f))
                HourDial(s.hours, Modifier.width(when {
                    width >= 590.dp -> 136.dp
                    width >= 440.dp -> 112.dp
                    else -> 92.dp
                }))
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                headline(Modifier)
                val peak = s.hours.maxByOrNull { it.ms }
                if (peak != null && peak.ms > 0) Txt(stringResource(Res.string.peak_hour) + " · ${peak.label}", 14, color = colors.signal)
            }
        }
        Rule(colors.onStage.copy(alpha = .23f))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val entries = listOf(stringResource(Res.string.chart_playback_events) to number(s.count), stringResource(Res.string.qualified) to number(s.qualified),
                (if (daily) stringResource(Res.string.sessions) to number(s.sessionCount) else stringResource(Res.string.streak_today) to "${s.currentStreak} d"), stringResource(Res.string.artists) to number(s.ranks(Dimension.Artist).size.toLong()),
                stringResource(Res.string.tracks) to number(s.ranks(Dimension.Track).size.toLong()), stringResource(Res.string.albums) to number(s.ranks(Dimension.Album).size.toLong()))
            val columns = if (maxWidth >= 735.dp) 6 else if (maxWidth >= 280.dp) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                entries.chunked(columns).forEach { group ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { (label, value) ->
                            Column(Modifier.weight(1f)) {
                                Txt(value, 21, numeric = true, weight = FontWeight.SemiBold, color = colors.onStage)
                                Txt(label, 12, color = colors.onStage)
                            }
                        }
                    }
                }
                delta(s.count, prior?.count)?.let { Txt("Playback events · $it", 12, color = colors.signal) }
            }
        }
    }
}
