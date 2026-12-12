# Resonance performance

## Findings and changes

- **Repeated analytics.** Opening screens with the same selection could scan and aggregate the entire history again. A JVM thread dump during the baseline million-row run caught the summary worker in SQLite's cursor step. Analytics now reads only the columns it uses. A two-entry LRU cache reuses completed summaries with matching filters, timezone, session threshold, date, analytics options and revision. Import and clear invalidate both entries. The trade-off is that up to two sets of aggregate results remain in memory. The cache holds aggregates and recent sessions, with no copy of raw playback history.
- **Discovery during startup.** The Overview only displays artist discoveries. The previous query grouped tracks and albums as well. Overview and Compare request artist discovery; Listening Journey computes its own observed returns and does not request the discovery query. Discovery still shows all three dimensions. Other screens skip the query.
- **History pagination.** A SQL count with the current filters ran on every page. The shared store now retains the latest count and invalidates it after history changes. Changing the search or a filter still triggers a fresh count. Exact page totals and ordering are preserved. Entity details fetch eight plays without a count.
- **Catalog work on the UI thread.** Lazy catalog and History item keys were already based on stable identities. Catalog search and sort processed every rank in composition. The default unfiltered catalog now reuses the already ranked list. Other queries run on a background dispatcher, and replacing a query cancels its job and discards obsolete results. The header has its own lazy content type. Catalogs still load aggregate ranks in memory for full-catalog ordering and search.
- **Rendering and artwork.** Lists use generated marks and bundled Lucide vectors. There is no artwork download, image cache or network prefetch pipeline. Desktop opens its database off the UI thread and Android performs its store queries on a worker; only the selected analytic view loads. Chart series are grouped to at most 120 points and the heatmap draws a fixed 24 × 7 grid. The radial visualization, heatmap interactions and animations were preserved. Chart and resize frame times still need a graphics trace. The Desktop launcher defaults to Skiko software rendering in a Wayland session unless a backend is explicitly set. Record that backend and the UI scale when comparing Linux/Intel measurements with Windows and macOS.

## Benchmarks

The benchmark generates deterministic histories with 10,000, 100,000, 500,000 and 1,000,000 plays. The fixture has repeated favorites, a longer tail, albums, different playback durations and missing metadata. The high end compresses sessions into up to 15 years to exercise long histories. All benchmark runs import JSON into a fresh on-disk SQLite database, then reopen it in the same process. The database and import file were on Linux tmpfs to fit the large runs. This favors filesystem latency compared with phone storage. The million-row run requires about 1.1 GiB of temporary storage.

Linux x86-64 cloud VM, AMD EPYC 9V74, two CPU cores of quota, 8 GiB cgroup memory limit, Temurin JVM 21.0.13.1. Baseline is main at e231a09 with the benchmark harness applied. Cold summary means the first summary on a reopened Store in the same JVM, with no application summary cache. Warm summary, next search page and last page are each the median of three calls. The search measurements include both selecting 80 rows and obtaining the exact match count. Peak RSS is Linux VmHWM for the complete JVM test process, including the import. These are elapsed times for synthetic desktop storage and analytics, without Compose frame timing or process startup.

Each cell shows baseline → optimized. Times are in milliseconds. Peak RSS is in MiB.

| Events | Cold summary | Warm summary | First search | Next search page |
|---:|---:|---:|---:|---:|
| 10,000 | 293.0 → 251.0 | 103.7 → 0.2 | 20.0 → 19.0 | 8.1 → 4.2 |
| 100,000 | 1,299.0 → 824.0 | 715.7 → 0.2 | 102.0 → 67.0 | 63.3 → 3.7 |
| 500,000 | 5,045.0 → 3,306.0 | 3,125.9 → 0.3 | 300.0 → 299.0 | 287.5 → 6.9 |
| 1,000,000 | 9,575.0 → 6,078.0 | 6,239.6 → 0.3 | 572.0 → 572.0 | 570.1 → 2.0 |

| Events | Import | DB reopen | Deepest page | Peak RSS |
|---:|---:|---:|---:|---:|
| 10,000 | 954.0 → 1,104.0 | 1.0 → 1.0 | 5.1 → 5.8 | 176 → 172 |
| 100,000 | 4,634.0 → 4,084.0 | 1.0 → 2.0 | 47.6 → 43.3 | 309 → 209 |
| 500,000 | 21,785.0 → 19,895.0 | 2.0 → 2.0 | 214.4 → 214.4 | 428 → 295 |
| 1,000,000 | 41,441.0 → 41,592.0 | 2.0 → 2.0 | 431.1 → 431.6 | 535 → 381 |

Use the project JDK and run each task with a fresh test execution. Results are printed in the test XML under `composeApp/build/test-results/desktopTest/`.

```sh
for rows in 10000 100000 500000 1000000; do
  ECHOSTATS_BENCHMARK_ROWS=$rows ./gradlew :composeApp:desktopTest \
    --tests echostats.PerformanceTest --rerun
  sed -n '/Performance rows=/p' composeApp/build/test-results/desktopTest/TEST-echostats.PerformanceTest.xml
done
```

To reproduce the baseline, copy the same harness into a separate checkout. The baseline always computes discovery for all three dimensions. The optimized benchmark requests artists, matching Overview.

```sh
git worktree add --detach ../resonance-perf-baseline e231a09
bench=composeApp/src/desktopTest/kotlin/echostats/PerformanceTest.kt
sed 's/, discovery = DiscoveryScope.Artists//g' "$bench" > "../resonance-perf-baseline/$bench"
```

Run the benchmark loop in that checkout too. Use one workload at a time for comparable absolute timings. The reported workloads ran serially. These single-run cold measurements are indicative. Import and deep pagination were controls and still need optimization.

Android builds use Gradle 8.14.3, AGP 8.13.2, Kotlin 2.2.21, Compose Multiplatform 1.9.3 and SQLDelight 2.2.1. Use `-PshrinkAndroid=true` to build an experimental release with R8 and resource shrinking. The standard release remains the default. Keep the two APKs in separate locations for size and workflow checks because both variants write to the same output path.

```sh
./gradlew -PenableAndroid=true :composeApp:assembleRelease
cp composeApp/build/outputs/apk/release/composeApp-release-unsigned.apk /tmp/echostats-standard.apk
./gradlew -PenableAndroid=true -PshrinkAndroid=true :composeApp:assembleRelease
cp composeApp/build/outputs/apk/release/composeApp-release-unsigned.apk /tmp/echostats-shrunk.apk
wc -c /tmp/echostats-standard.apk /tmp/echostats-shrunk.apk
unzip -l /tmp/echostats-standard.apk 'assets/dexopt/*'
```

| Android release package | APK bytes | Bundled baseline profile |
|---|---:|---:|
| Standard | 6,931,073 | 7,454 bytes |
| R8 and resource shrinking | 1,808,074 | 4,081 bytes |

R8 and resource shrinking reduced the unsigned APK by 73.9%. Both ZIPs passed integrity checks and declare the same application ID, version, minimum SDK and target SDK. Both contain the compiled dependency baseline profile and metadata. No extra keep rules or tooling upgrades were required to build the candidate. The packaging runs excluded `lintVitalRelease` because the cloud Gradle cache lacked the Android release lint dependency. Debug and release APKs were built. Runtime workflow checks, profile impact, and frame timing for the shrunk candidate remain unverified. Size savings alone do not measure startup or scrolling.

## Physical Android verification

Use a separate test installation with the same signing key for both release candidates. Run the existing Android workflow tests with `./gradlew -PenableAndroid=true :composeApp:connectedDebugAndroidTest`. On each signed release, manually verify startup after reinstall and update, JSON and ZIP import, duplicate handling, restart with the saved database, filters, search, charts, JSON export and SQLite backup. Use synthetic data for captured traces.

The ADB harness records cold launches, graphics frame statistics and an app memory snapshot without external benchmark dependencies. It uses the device selected by ADB or `ANDROID_SERIAL`.

```sh
scripts/android-performance.sh cold poco-c65-release-startup.txt 5
scripts/android-performance.sh reset
# Perform the fixed fling sequence on the test device.
scripts/android-performance.sh capture poco-c65-release-tracks-first-flings.txt
```

1. On the POCO C65, record the Android version, build variant, compilation mode, dataset size and thermal conditions. Install a release candidate, import the fixture, close the app and leave the device at a stable temperature.
2. Collect at least five cold launches with `adb shell am force-stop app.echostats` followed by `adb shell am start -W -n app.echostats/echostats.MainActivity`. For warm launches, leave the process alive and finish the Activity with Back from Overview before repeating the start command. Check that the PID survives and that the launch reports a warm state. On Android versions that move the root activity to the background on Back, a subsequent hot launch needs its own category. Report the first rendered frame from the launch command separately from the time until the summary can be interacted with. Capture the latter from video or UI automation that waits for the dashboard's populated content.
3. For Tracks, reset `adb shell dumpsys gfxinfo app.echostats reset`, perform the same fling sequence immediately on entry for three seconds and then repeat after ten seconds. Collect `adb shell dumpsys gfxinfo app.echostats framestats`. Repeat for Artists, Albums and History. Save each run separately, and compare within the same device, scroll distance and display settings.
4. Save a system trace during the same sequence. In Android Studio's System Trace or Perfetto, include scheduling, CPU frequency, rendering and ART events. Inspect initial measure/layout, text initialization, GC, main thread activity and RenderThread. On Android 12 and later use FrameTimeline to identify missed deadlines. Sample `adb shell dumpsys meminfo app.echostats` before and after the same scroll.
5. Compare ordinary release with freshly installed and previously used copies. If measuring the effect of ART compilation, record the compilation mode and change it only on a test installation. The reported POCO C65 warm-up is consistent with several startup costs. The desktop timings do not establish which one causes the slow first flings.

Baseline and Startup Profiles generated from Resonance user journeys and automated Macrobenchmark tests are open. The Android Gradle toolchain can package profiles from dependencies. App-specific profiles should be generated in a release-like target on a compatible device and evaluated with the startup and scroll scenarios above before enabling them by default.

## Remaining work and branch integration

Physical-device Android startup, first-fling timing, release workflow smoke tests, and hardware rendering on Linux/Intel, Windows and macOS remain unverified. First filtered History count and deep offset pagination still scan matches. The benchmark reports the latter as a control. Server-side pagination of catalog ranks would need to preserve every supported order and filter, with regression measurements on low-memory devices.

The merged implementation keeps the Journey options and two-pass session reconstruction. A narrow interval query builds session boundaries before the analytical row projection, which retains the playback type used by artist transitions. The performance timings above were recorded on the original performance branch.

Journey draws at most eight period columns with four stored leaders per period.
Page selection reads the existing summary and does not query SQLite. Compare
retains counts and artist keys for up to six displayed share changes. Patterns
sorts at most five highlighted entries per category for display. These limits
bound drawing work, not the cost of computing the original summaries.

A local JDK 21 run of `PhaseTwoTest.periodBenchmark` with
`ECHOSTATS_ENGINE_BENCH=1` processed 1,000,000 generated events in 533 ms
after the smaller cases. The process high-water mark was 176,772 KiB.
This single run checks the period detector only. It excludes import, rendering
and Android and does not establish a speedup.

## 0.4 calendar measurements

The synthetic PerformanceTest above also prints a Calendar line. On this Linux
JDK 21 VM, a single run with 1,000,000 events took 3,682 ms to read and group
the calendar, then 0.46 ms for a median cached lookup. The benchmark used a
1,400 MiB test heap and a tmpfs temporary directory. The store had already
read the summary, so the first calendar query may benefit from OS caches.
The 10,000-event default run took 67 ms and 0.28 ms respectively. The worker
keeps distinct ID sets for one day plus one record per observed date.
An annual grid uses at most 54 weeks. Neither measurement includes Compose
layout or GPU rendering, and neither predicts Android device latency.

For the large run, set the Gradle Test task's java.io.tmpdir to a tmpfs
directory with at least 1.2 GiB free and maxHeapSize to 1400m. Set
ECHOSTATS_BENCHMARK_ROWS to 1000000 and use the desktopTest command above.

The unsigned 0.4 development APK built with R8 and resource shrinking was
1,862,930 bytes. The local packaging run excluded the release lint tasks
because lint-gradle 31.13.2 was unavailable in the offline cache. Run the
full release build with lint and test installation, SAF workflows and
navigation on a device before distribution.

## 0.4.1 development measurements

One Linux JDK 21 run of PerformanceTest at 926e95b used the 1400 MiB
test heap and tmpfs configuration above. The later UI loading fix does
not change these database operations.

| Operation | 1,000,000 synthetic events |
| --- | ---: |
| Import | 44,653 ms |
| Reopen | 3 ms |
| First summary with artist discovery | 7,383 ms |
| Cached summary, median | 0.21 ms |
| Calendar after summary | 3,524 ms |
| Cached calendar, median | 0.63 ms |
| First search including count | 657 ms |
| Next search page, median | 3.15 ms |
| Last unfiltered page, median | 435.59 ms |
| Peak test process RSS | 498,892 kB |

The test checked totals against generated durations and counts. A deep
offset still costs substantially more than browsing the next page. This
run excludes rendering, Journey graph preparation, backup validation and
restore. Restore streams bytes and rows but needs extra local storage and
several full scans. Measure those separately on the target device.

Android packaging on JDK 21 produced unsigned APKs of 7,088,565 bytes
(standard) and 1,883,646 bytes (R8 with resource shrinking). Both passed
ZIP integrity checks and declared app.echostats, version 0.4.0, code 3,
minimum API 26 and target API 36. Packaging excluded release lint tasks
because lint-gradle was unavailable in the offline cache. Debug and
instrumentation APKs compiled. No Android device runs, launch timings,
installation checks or memory profiles were performed for these builds.
Run release lint and the physical device workflow above, including the
Android restore gate and any retained recovery copies. A future Android
restore build needs real picker and provider testing before enablement.
