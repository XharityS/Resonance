# Changelog

All notable changes to Resonance are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and version numbers follow [Semantic Versioning](https://semver.org/) during initial development.

Dates below reflect repository history, not published release dates. Versions before 0.2.0 were recorded in the Desktop package configuration.

## [Unreleased]

## [0.4.1] - 2026-12-14

### Added
- Review and restore a SQLite backup on Desktop. Inspect and individually delete verified local recovery copies in Settings. Android restore remains disabled pending device verification.
- Preview seven accent palettes in Appearance. Ocean, Amber, Slate and Teal join the existing presets.
- Choose an interface language on Desktop and Android 13+. More settings and chart labels have Russian translations.
- Sort catalogs by qualified streams and jump to a Journey period by start year and date.

### Changed
- Keep Journey artist colors consistent across pages of the selection and show the breakdown next to the chart on wide screens.
- Scale catalog bars by the selected numeric ranking measure.

### Fixed
- Use the Desktop SQLite driver with the Windows fix for reopening a WAL database while its old shared index is still mapped.
- Require driver confirmation of restore rollback. Block database access until restart if rollback cannot be confirmed.
- Reserve the live SQLite writer through recovery publication and replacement. Distinguish failures before, during and after commit and require restart after an uncertain result.
- Clarify that clearing history retains local recovery copies and exported backups.
- Reject incompatible SQLite storage classes, playback flags, identities and out-of-range values before restore.
- Clear stale analysis results immediately when changing selections to prevent mismatched Journey pages during navigation.

## [0.4.0] - 2026-12-12

### Added
- Explore listening periods on a date-scaled artist chart and open leading tracks or artists.
- Explore filtered listening by local date with a yearly heatmap, compact month view and daily details.
- Compare artist, track and album activity with selected listening and jump from Journey or recent playback to Calendar.
- Stream filtered CSV from History and inspect library metadata coverage and import warnings in Settings.
- Compare signed artist share changes with playback counts and inspect chronological interest windows and estimated session coverage.
- Open tracks, podcast episodes, and audiobook chapters from track details, rankings, and playback history in Spotify, with a web fallback.
- Compare shows observed active days, time per active day and the largest artist play-share changes.
- Listening Journey opens on selectable active-day periods with artist shares, observed returns and diversity.
- Session details separate simultaneous playback coverage, idle gaps and summed playback time.
- Activity identifies the shortest local-hour window covering half of the selected playback time or events, including overnight windows and ties.
- Listening patterns shows recurring artist-to-artist transitions, their session counts and a destination-frequency baseline.
- Listening journey shows the net change in artist shares over three monthly transitions alongside the total movement, including reversals.
- Add an optional R8 and resource-shrunk Android release build for performance testing.

### Changed
- Renamed the application to Resonance, retaining access to existing databases and Android installations. Native desktop package names changed; an existing desktop installation may require manual replacement.
- Artist phases and track obsessions show sustained above-baseline runs, their underlying plays and the most recent recurrence.
- Replaced Wrapped slides with Listening journey, a monthly view of effective artist counts, returning plays and changes in artist mix. Compare now reports artist share turnover alongside time differences.
- Reuse recent analytical summaries and the current History result count. Read only the playback fields and discovery dimensions required by each summary.
- Run catalog search and sorting off the UI thread, and fetch only the visible recent plays for entity details.

### Fixed
- A long playback can now join multiple earlier sessions. Session counts, spans and recurring artist transitions use the reconstructed boundaries.

## [0.3.0-beta.1] - 2026-12-06

### Added
- Repository instructions for maintaining this changelog and application versions.
- Experimental macOS DMG packaging and native package checks for Windows and macOS.

### Changed
- Redesigned Overview around listening time, an interactive 24-hour dial, weekly rhythm and ranked lists. Wider windows display additional sections and ranking entries together.
- Introduced EchoUI 2.0 on Desktop and Android with adaptive bottom navigation, rail and sidebar layouts, contextual control shapes, grouped statistics, revised light and dark surfaces and optional motion.
- Updated catalogs, playback history, comparisons, Wrapped, settings and analytical screens. Charts now label their scales and keep heatmap cells at a fixed size.
- Finished the compact and wide layouts for the catalog, history, discovery, session, device and comparison views. Wrapped opens with a monthly listening chart.
- Settings now displays the version from the build. Android uses version code 2 for the first beta.

### Fixed
- Moved hourly dial labels and inspection values below the spokes so they remain legible on narrow screens.

## [0.2.0] - 2026-12-06

### Added
- Android application target (Android 8.0+, API 26; target API 36).
- Android system document picker for ZIP, JSON, multiple files and directory imports.
- Android bottom navigation, app-private SQLite storage and JSON export; SQLite backup export on Android 11 and later.
- Android integration tests for activity recreation, import, deduplication, persistence, filtered JSON export and backup contents.
- Android build, installation and test instructions.

### Changed
- Moved shared screens, application state, import and storage logic into a JVM source set shared by Desktop and Android.
- Separated platform-specific launchers, SQLite drivers, file selection and dialogs.
- Converted bundled Lucide icons into compatible XML vector resources.
- Centralized Desktop and Android version names in the Gradle project version. Android builds remain opt-in.

### Known limitations
- Physical Android devices, system picker flows and minimum/target API coverage still require verification.
- Backup restore UI is not implemented.

## [0.1.2] - 2026-12-05

### Fixed
- Configure AWT to accept window resizing in non-reparenting XWayland window managers.
- Preserve square heatmap cells during window resizing.

## [0.1.1] - 2026-12-05

### Changed
- Refreshed EchoUI with bundled Lucide icons.

### Fixed
- Improved Desktop window resizing and responsive layout behavior.

## [0.1.0] - 2026-12-05

### Added
- Initial local Desktop application built with Kotlin and Compose Multiplatform.
- Spotify Extended and Standard Streaming History import, including ZIP and JSON files, with persistent SQLite storage and duplicate detection.
- Overview, artist/track/album catalogs, history, activity, listening patterns, discovery, sessions, devices, comparisons and Wrapped.
- EchoUI design system, light/dark/system themes, configurable accents and adaptive Desktop navigation.
- Data export and database backup.
- Initial parser, storage, analytics and synthetic performance tests.
- Project architecture, design system, analytics, import format and database documentation.

[Unreleased]: https://github.com/XharityS/Resonance/compare/dd825b3ae7e50210ba43dc3ae7e660e6d8d6d3b3604c29a2434a9a4acf5aa3d0...main
[0.4.1]: https://github.com/XharityS/Resonance/compare/ca3bb111...dd825b3ae7e50210ba43dc3ae7e660e6d8d6d3b3604c29a2434a9a4acf5aa3d0
[0.4.0]: https://github.com/XharityS/Resonance/compare/c7ad0292...d633d1472d97a8d43deaf8d261d6a6336126b07ed805ebfe5f4e317a1de974e8
[0.3.0-beta.1]: https://github.com/XharityS/Resonance/compare/25218cab...c7ad0292
[0.2.0]: https://github.com/XharityS/Resonance/compare/d283a65d...25218cab
[0.1.2]: https://github.com/XharityS/Resonance/compare/83757d16...d283a65d
[0.1.1]: https://github.com/XharityS/Resonance/compare/f8a8d3f9...83757d16
[0.1.0]: https://github.com/XharityS/Resonance/commit/f8a8d3f9bcb57c0ff315c4d6e78903140fe87ab25bc191794a03264ae045f7df
