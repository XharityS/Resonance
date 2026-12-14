# Roadmap

The first release covers the local desktop workflow from Spotify import through persistent analytics and playback detail.

- [x] Android target, Storage Access Framework integration and bottom navigation.
- [x] Android integration tests for activity recreation, import, persistence and export.
- [ ] Verify Android on physical devices, including system file picker flows, and expand coverage to the minimum (26) and target (36) API levels.
- [x] Verify XWayland window resizing on Labwc with Pixman and Weston with Mesa llvmpipe.
- [x] Verify Windows MSI installation, launcher startup with SQLite, and uninstall on a native runner.
- [x] Build and mount the experimental macOS DMG on Apple silicon.
- [x] EchoUI 2.0 shared shell, responsive Overview, chart scales, ranked catalogs and grouped settings.
- [ ] Verify the redesigned shell on Niri with hardware rendering and complete keyboard and screen-reader testing for charts.
- [ ] Expand Wayland checks to additional compositor configurations and hardware GPU drivers.
- [ ] Complete Compose Resources localization of analytical screens, dialogs and settings. Add plural resources and test older Android locales.
- [ ] Richer history sorting and contextual actions.
- [ ] Seasonal visualizations, additional chart types and keyboard chart navigation, and a complete EchoUI component library.
- [ ] Full discovery return/retention breakdowns, richer session navigation, and expanded comparisons.
- [ ] Listening journey report export, and complete animation and accessibility audits.
- [ ] Optional metadata retrieval with a transparent network policy, request limits, and caching.
- [ ] Replace the in-memory fingerprint occurrence map with SQLite staging for especially large imports, cache heavy summaries, and evaluate keyset pagination for arbitrary filters. Measure additional datasets and aspect ratios before claiming performance guarantees.

The application currently provides a subset of the full Resonance specification. Core workflows should remain usable offline as the remaining functionality is added.

- [x] Experimental monthly artist distributions, change evidence and normalized period comparisons.
- [x] Compare net and cumulative artist-share movement across four supported months, with synthetic drift and reversal tests.
- [ ] Calibrate change sensitivity on noisy histories and measure on budget Android hardware. Investigate longer-term era segmentation.

- [x] Bounded within-session artist transition analysis with destination popularity and cross-session support.
- [x] Circular end-hour concentration by event count or reported duration.
- [x] Reconstruct sessions across overlapping playback intervals in the filtered history.

## 0.4.0 — completed milestone and remaining verification

- [x] Add selectable period bands, artist shares, signed comparisons and dated interest windows.
- [ ] Verify keyboard and screen reader behavior, finish Russian copy and check long labels on physical Android hardware.
- [ ] Check Windows and macOS rendering and profile scrolling with multi-year imports before wider distribution.

### 0.4.0 delivered features

- [x] Local listening calendar, daily dashboard and date navigation.
- [x] Entity shares, contextual track runs and Journey page jumps.
- [x] Filtered CSV and library coverage checks.

### 0.4.1 — delivered features and follow-up checks

- [x] Staged SQLite restore, transactional rollback tests and local recovery.
- [x] Seven accent previews and language selection on Desktop and Android 13+.
- [x] Desktop writer exclusion, process interruption tests and confirmed deletion of individual recovery copies.
- [x] Confirm rollback through driver callbacks, isolate uncertain transactions, and verify Windows WAL recovery with the updated Desktop SQLite dependency.
- [ ] Keep Android restore disabled until real SAF, API 26 and current API tests cover permissions, migration, interruption, recovery and restart. Check real storage exhaustion and power loss separately.
- [x] [Inventory EchoUI dependencies and propose migration stages](ECHOUI_EXTRACTION.md).
- [ ] Complete Russian localization and accessibility checks. Verify Android
  document providers and performance on low-memory devices.
- [x] Stable Journey slots per selection, year/date jumps, wide layout and catalog stream sorting.
- [ ] Expand ranking controls inside entity details and verify very long histories with assistive technology.
- [ ] Evaluate a self-contained offline report after core workflows are verified.

The pre-1.0 product scope is Spotify listening history only.
