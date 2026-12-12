# Architecture

`composeApp` uses Kotlin Multiplatform, Compose Foundation, Compose Resources, SQLDelight, kotlinx.serialization, kotlinx.datetime, and coroutines.

- `commonMain/kotlin/echostats` contains domain types, calendar filters, the streaming analytics accumulator, and the EchoUI components in the ui directory.
- `commonMain/sqldelight` defines the current SQLite schema, migration, and typed queries.
- `jvmMain/kotlin/echostats` contains the stream-based Spotify importer, SQLDelight repository, application state and shared screens.
- `desktopMain` supplies the SQLite JDBC driver, AWT launcher, native dialogs, and file picker integration.
- `androidMain` supplies the Android SQLite driver, Activity/ViewModel, safe drawing insets, and Storage Access Framework integration.
- `desktopTest` verifies parsing, SQLite imports, duplicate handling, cancellation, migrations, date boundaries and analytical results against synthetic input.

`AppController` receives UI actions and publishes immutable application state with StateFlow. Compose computes query keys from the current route, period, filters and data revision. Query state exposes loading, content and error results. A key change cancels the previous view request. The storage worker serializes database operations outside the UI thread.

The SQLite cursor is consumed directly for analytics and export. The accumulator retains per-entity and calendar aggregates and a bounded list of recent sessions. History reads at most 80 rows per page. Pattern windows allocate entity-day aggregates only on the Listening patterns screen.

## Versions

The Gradle project version supplies the Android version name and the version shown in Settings on both platforms. Native installers use three integers. Their third component is the application patch multiplied by 100, plus the beta number from 1 to 98 or 99 for a stable build. This lets a stable build upgrade an earlier beta. The macOS bundle adds one to the major component to meet the packaging requirement. For example, the first 0.3.0 beta has installer version 0.3.1 on Linux and Windows and 1.3.1 on macOS.

The optional common ListeningJourney accumulator reduces each chronological month before advancing. Store retains up to two completed summaries on its serialized worker. Compare builds artist distribution differences off the UI thread. [Engine design](ANALYTICS_ENGINE_V2.md)

## Calendar and detail scope

The shared JVM Store streams ordered analytics rows into CalendarAccumulator
on its serialized worker. One result is keyed by filters, time zone and
revision and cleared on history mutation. The calendar route stores its
selected date. Changing dates replaces that route so Back skips intermediate
selections. Day details query the existing dashboard for one local day.
History and Sessions apply that date globally. Entity comparisons drop the
current dimension restriction while preserving the other filters.
