package echostats

import echostats.db.Import_batch
import java.io.OutputStream
import java.nio.file.Path
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal enum class Screen {
    Overview, Artists, Tracks, Albums, Calendar, Activity, Patterns, Discovery, Sessions,
    Devices, Compare, History, Wrapped, Settings
}

internal data class Route(val screen: Screen = Screen.Overview, val entity: Entity? = null, val day: LocalDate? = null)
internal data class Entity(val dimension: Dimension, val key: String, val name: String)
internal data class Preferences(
    val theme: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Iris,
    val animate: Boolean = true,
    val compact: Boolean = false,
    val collapsed: Boolean = false,
    val zone: String = "System",
    val gapMinutes: Long = 30,
    val minimumMs: Long = 0,
    val defaultPeriod: Period = Period.AllTime
) {
    val timeZone get() = if (zone == "System") TimeZone.currentSystemDefault() else TimeZone.of(zone)

    fun values() = mapOf(
        "theme" to theme.name, "accent" to accent.name, "animate" to animate.toString(),
        "compact" to compact.toString(), "collapsed" to collapsed.toString(), "zone" to zone,
        "gap" to gapMinutes.toString(), "minimum" to minimumMs.toString(), "period" to defaultPeriod.name
    )

    companion object {
        fun read(values: Map<String, String>): Preferences {
            val zone = values["zone"] ?: "System"
            return Preferences(
                ThemeMode.entries.find { it.name == values["theme"] } ?: ThemeMode.System,
                Accent.entries.find { it.name == values["accent"] } ?: Accent.Iris,
                values["animate"]?.toBooleanStrictOrNull() ?: true,
                values["compact"]?.toBooleanStrictOrNull() ?: false,
                values["collapsed"]?.toBooleanStrictOrNull() ?: false,
                zone.takeIf { it == "System" || runCatching { TimeZone.of(it) }.isSuccess } ?: "System",
                values["gap"]?.toLongOrNull()?.coerceIn(1, 1440) ?: 30,
                values["minimum"]?.toLongOrNull()?.coerceIn(0, 3_600_000) ?: 0,
                Period.entries.find { it.name == values["period"] && it != Period.Custom } ?: Period.AllTime
            )
        }
    }
}

internal sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Data<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

internal sealed interface ImportStage {
    data object Closed : ImportStage
    data object Select : ImportStage
    data class Reading(val writing: Boolean, val operationId: Int, val records: Long = 0, val target: Long = 0) : ImportStage
    data class Preview(val files: ImportSelection, val scan: ImportScan) : ImportStage
    data class Done(val result: ImportResult) : ImportStage
    data class Failed(val message: String) : ImportStage
}

internal data class HistoryPage(val events: List<ListeningEvent>, val total: Long)
internal data class Dashboard(val current: Summary, val previous: Summary?, val comparison: ArtistComparison? = null)
internal data class LibraryState(val batches: List<Import_batch>, val countries: List<String>, val count: Long)

internal data class AppState(
    val routes: List<Route> = listOf(Route()),
    val preferences: Preferences = Preferences(),
    val period: Period = Period.AllTime,
    val customRange: DateRange = DateRange(null, null),
    val filters: Filters = Filters(),
    val compareA: DateRange? = null,
    val compareB: DateRange? = null,
    val library: Load<LibraryState> = Load.Loading,
    val importing: ImportStage = ImportStage.Closed,
    val revision: Int = 0,
    val restore: RestoreState? = null,
    val recovery: Path? = null,
    val message: String? = null
) {
    val route get() = routes.last()
    val today: LocalDate get() = Clock.System.now().toLocalDateTime(preferences.timeZone).date
    val dateRange get() = if (period == Period.Custom) customRange else period.range(today)
    fun query(range: DateRange = dateRange, entity: Entity? = route.entity): Filters {
        val base = range.filter(filters, preferences.timeZone)
        return entity?.let { base.withEntity(it.dimension, it.key) } ?: base
    }
}

internal class AppController(private val store: Store, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(AppState())
    val state = mutable.asStateFlow()
    private var importJob: Job? = null
    private var dataJob: Job? = null
    private var importOperationId = 0
    fun inspectBackup(input: () -> java.io.InputStream) {
        if (dataJob?.isActive == true || importJob?.isActive == true || state.value.restore != null) return
        mutable.update { it.copy(restore = RestoreState.Checking) }
        dataJob = scope.launch {
            try {
                val candidate = store.stageBackup(input)
                mutable.update { it.copy(restore = RestoreState.Review(candidate)) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutable.update { it.copy(restore = RestoreState.Rejected) }
            }
        }
    }

    fun dismissRestore() {
        val current = state.value.restore
        if (current == RestoreState.Checking || current == RestoreState.Writing) return
        if (current is RestoreState.Review) scope.launch { store.discardBackup(current.candidate) }
        mutable.update { it.copy(restore = null) }
    }

    fun confirmRestore() {
        val candidate = (state.value.restore as? RestoreState.Review)?.candidate ?: return
        mutable.update { it.copy(restore = RestoreState.Writing) }
        dataJob = scope.launch {
            try {
                val recovery = store.restore(candidate)
                mutable.update { AppState(revision = it.revision + 1, restore = RestoreState.Writing, recovery = recovery) }
                try {
                    val prefs = Preferences.read(store.preferences())
                    mutable.update { it.copy(preferences = prefs, period = prefs.defaultPeriod, filters = Filters(minimumMs = prefs.minimumMs)) }
                    reload()
                    mutable.update { it.copy(restore = RestoreState.Done) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    mutable.update { it.copy(restore = RestoreState.RefreshFailed) }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                store.discardBackup(candidate)
                mutable.update { it.copy(restore = RestoreState.Failed) }
            }
        }
    }


    init {
        scope.launch {
            try {
                val p = Preferences.read(store.preferences())
                val previous = store.previousBackup()
                mutable.update { it.copy(recovery = previous, preferences = p, period = p.defaultPeriod, filters = Filters(minimumMs = p.minimumMs)) }
                reload()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutable.update { it.copy(library = Load.Failed("Could not read the local database.")) }
            }
        }
    }

    private suspend fun reload(changed: Boolean = false) {
        val library = LibraryState(store.batches(), store.countries(), store.allCount())
        mutable.update { it.copy(library = Load.Data(library), revision = it.revision + if (changed) 1 else 0) }
    }

    suspend fun calendar(state: AppState) = store.calendar(state.query(), state.preferences.timeZone, state.revision)

    fun calendarDay(day: LocalDate) = mutable.update {
        val route = Route(Screen.Calendar, day = day)
        val stack = if (it.route.screen == Screen.Calendar) it.routes.dropLast(1) else it.routes
        it.copy(routes = stack + route)
    }

    fun navigate(screen: Screen) {
        val next = Route(screen)
        mutable.update { if (next != it.route) it.copy(routes = listOf(Route(), next).distinct()) else it }
    }

    fun back() = mutable.update { if (it.routes.size > 1) it.copy(routes = it.routes.dropLast(1)) else it }

    fun details(entity: Entity) = mutable.update {
        val screen = when (entity.dimension) {
            Dimension.Artist -> Screen.Artists
            Dimension.Track -> Screen.Tracks
            Dimension.Album -> Screen.Albums
            Dimension.Device -> Screen.Devices
        }
        it.copy(routes = it.routes + Route(screen, entity))
    }

    fun period(period: Period) = mutable.update { it.copy(period = period) }
    fun custom(range: DateRange) = mutable.update { it.copy(period = Period.Custom, customRange = range) }
    fun filters(filters: Filters) = mutable.update { it.copy(filters = filters) }
    fun compare(first: Boolean, range: DateRange) = mutable.update {
        if (first) it.copy(compareA = range) else it.copy(compareB = range)
    }

    fun preferences(preferences: Preferences) {
        if (state.value.restore != null) return
        mutable.update {
            it.copy(preferences = preferences, filters = if (it.preferences.minimumMs != preferences.minimumMs)
                it.filters.copy(minimumMs = preferences.minimumMs) else it.filters)
        }
        scope.launch {
            try {
                store.savePreferences(preferences.values())
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message("Could not save your settings.")
            }
        }
    }

    fun message(text: String?) = mutable.update { it.copy(message = text) }
    fun showImport() = mutable.update { if (it.restore == null) it.copy(importing = ImportStage.Select) else it }

    fun closeImport() {
        importOperationId++
        importJob?.cancel()
        mutable.update { it.copy(importing = ImportStage.Closed) }
    }

    fun preview(files: ImportSelection) {
        startImportOperation(false, 0) { progress ->
            ImportStage.Preview(files, store.preview(files, progress))
        }
    }

    fun commitImport(preview: ImportStage.Preview) {
        startImportOperation(true, preview.scan.records) { progress ->
            val result = try {
                store.import(preview.files, progress)
            } finally {
                // Commit can finish just before cancellation reaches the caller.
                withContext(NonCancellable) { reload(true) }
            }
            ImportStage.Done(result)
        }
    }

    private fun startImportOperation(writing: Boolean, target: Long, operation: suspend ((Long) -> Unit) -> ImportStage) {
        if (state.value.restore != null) return
        importJob?.cancel()
        val operationId = ++importOperationId
        val initial = ImportStage.Reading(writing, operationId, target = target)
        mutable.update { it.copy(importing = initial) }
        importJob = scope.launch {
            try {
                val stage = operation { records ->
                    mutable.update {
                        if ((it.importing as? ImportStage.Reading)?.operationId == operationId) {
                            it.copy(importing = initial.copy(records = records))
                        } else it
                    }
                }
                mutable.update { if (importOperationId == operationId) it.copy(importing = stage) else it }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val detail = if (e is IllegalStateException) e.message else null
                mutable.update {
                    if (importOperationId == operationId) {
                        it.copy(importing = ImportStage.Failed(detail ?: "Could not read or save the selected export."))
                    } else it
                }
            }
        }
    }

    suspend fun dashboard(
        filters: Filters, previous: Filters?, prefs: Preferences, today: LocalDate, revision: Int,
        interest: Boolean = false, discovery: DiscoveryScope = DiscoveryScope.None,
        previousDiscovery: DiscoveryScope = DiscoveryScope.None, journey: Boolean = false, compare: Boolean = false
    ): Dashboard {
        val zone = prefs.timeZone
        val gap = prefs.gapMinutes * 60_000
        val current = store.summary(filters, zone, gap, today, interest = interest, journey = journey,
            discovery = discovery, revision = revision)
        val prior = previous?.let { store.summary(it, zone, gap, today, discovery = previousDiscovery, revision = revision) }
        val comparison = if (compare && prior != null) withContext(kotlinx.coroutines.Dispatchers.Default) {
            compareArtists(current.ranks(Dimension.Artist), prior.ranks(Dimension.Artist))
        } else null
        return Dashboard(current, prior, comparison)
    }

    suspend fun recentPlayback(filters: Filters) = store.page(filters, ascending = false, offset = 0, size = 8)

    suspend fun coverage() = store.coverage()
    suspend fun spotifyDestination(trackId: String) = store.spotifyDestination(trackId)

    suspend fun history(filters: Filters, oldFirst: Boolean, page: Int): HistoryPage =
        HistoryPage(store.page(filters, oldFirst, page * 80L), store.count(filters))

    fun export(file: Path, filters: Filters, csv: Boolean) = dataOperation("History exported.") { store.export(file, filters, csv) }
    fun backup(file: Path) = dataOperation("Database backup saved.") { store.backup(file) }
    fun export(filters: Filters, csv: Boolean, destination: () -> OutputStream) = dataOperation("History exported.") {
        store.export(filters, csv, destination)
    }
    fun backup(cache: Path, destination: () -> OutputStream) = dataOperation("Database backup saved.") {
        store.backup(cache, destination)
    }
    fun clear() = dataOperation("Listening history cleared.") { store.clear(); reload(true) }
    fun recalculate() = mutable.update { it.copy(revision = it.revision + 1) }

    private fun dataOperation(success: String, action: suspend () -> Unit) {
        if (state.value.restore != null) return
        if (dataJob?.isActive == true) return
        message("Working…")
        dataJob = scope.launch {
            try {
                action()
                message(success)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                message("The operation could not be completed. Check the destination and file permissions.")
            }
        }
    }
}
