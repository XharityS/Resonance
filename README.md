# EchoStats

EchoStats is a local music analytics application for Spotify listening history. Import an export, explore listening time and patterns, and compare any two date ranges. The application stores history in SQLite on your device.

## Run

Install a **JDK 21** with `javac`, `jlink`, and `jpackage`. The first Gradle build downloads dependencies. The installed application works offline.

```sh
./gradlew :composeApp:run
./gradlew :composeApp:desktopTest
./gradlew :composeApp:createDistributable
```

On Windows use `gradlew.bat`. The desktop distribution is written to `composeApp/build/compose/binaries/main/app/`. On an appropriately configured host you can also run `:composeApp:packageDeb` or `:composeApp:packageMsi`.

Linux Desktop is the primary desktop target. A Windows JVM target and MSI configuration are included. The Android app supports Android 8.0 and later. See the roadmap for platform verification.

On Linux with a Wayland session, the standard JDK desktop launcher uses XWayland. EchoStats configures AWT to accept window resize events from non-reparenting XWayland window managers such as Sway and defaults to Skiko’s software renderer in these sessions. You can override it with Skiko’s `SKIKO_RENDER_API` environment variable or the `skiko.renderApi` JVM property. The launcher preserves an explicitly supplied `sun.java2d.uiScale` JVM property on Linux.

### Android

Install JDK 21, the Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` to your SDK directory or set `sdk.dir` in your local `local.properties`. Enable the Android target explicitly so desktop builds can run without an Android SDK.

```sh
./gradlew -PenableAndroid=true :composeApp:assembleDebug
adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk
```

Android opens ZIP, JSON and folder imports through the system file picker. It stores the history in app-private storage and shares the analytics screens with Desktop. Use the bottom bar to switch screens. Settings can export JSON through the system file picker, and SQLite backup export is available on Android 11 and later.

Run the Android integration tests with an emulator or device connected to `adb`.

```sh
./gradlew -PenableAndroid=true :composeApp:connectedDebugAndroidTest
```

The tests cover activity recreation, ZIP and JSON ingestion, deduplication, persistence across database reopen, and JSON export. On Android 11 and later they also check the contents of a SQLite backup. The tests use synthetic Spotify exports and isolated databases.

## Import Spotify history

1. Open [Spotify privacy settings](https://www.spotify.com/account/privacy/) and request **Extended streaming history**.
2. Open **Import history** in EchoStats. Select the delivered ZIP, JSON files or a directory with exported files.
3. Review the date range and record counts, then import. Reimporting the same export preserves the original event count.

Standard Streaming History JSON with `endTime`, `trackName`, `artistName` and `msPlayed` is also supported. History export in Settings or History produces normalized JSON for external analysis. SQLite backup in Settings preserves the application database, including preferences.

## Explore your data

- Overview with listening time, event counts, artist, track and album rankings, and weekday/hour activity.
- Searchable catalogs, metadata detail pages and a paged playback history with configurable columns.
- Activity, listening patterns, discovery, reconstructed sessions, and platform breakdowns.
- Inclusive local calendar filters and independent comparison ranges.
- A twelve-card Wrapped report for the selected period.
- System, light and dark themes with three accents and an optional compact layout.

`Ctrl+O` opens import on Linux and Windows. `Alt+Left` returns to the previous screen.

## Privacy and storage

EchoStats uses no Spotify authorization, account, telemetry, or remote metadata provider. The importer discards IP addresses and usernames. Privacy and repository links open in your browser when selected.

The database file is `EchoStats/history.db` under `$XDG_DATA_HOME` (default `~/.local/share`) on Linux and `%LOCALAPPDATA%` on Windows. The Android database is in the app’s private database directory. The desktop launcher accepts the JVM property `echostats.database` for a separate database path.

## Architecture and limitations

The Gradle Kotlin Multiplatform project keeps domain types, calendar logic, analytics, EchoUI and SQLDelight queries in `commonMain`. The JVM shared source set contains Spotify ZIP/JSON ingestion, storage queries, the application controller and screens. Desktop and Android provide their own SQLite drivers, file pickers, dialogs and launchers. Tests use synthetic Spotify exports.

Some Spotify exports lack IDs and metadata. The application uses deterministic fallback identities and reports data as first recorded in the imported history. English is the default interface language. Russian translations cover the main shell and onboarding. Database restore UI, Wrapped PNG export and additional chart types are pending.

- [Architecture](docs/ARCHITECTURE.md)
- [Design system](docs/DESIGN_SYSTEM.md)
- [Analytics](docs/ANALYTICS.md)
- [Import formats](docs/IMPORT_FORMATS.md)
- [Database](docs/DATABASE.md)
- [Roadmap](docs/ROADMAP.md)

Original code is available under the [MIT License](LICENSE).
