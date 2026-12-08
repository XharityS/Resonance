# Analytics Engine 2.0 · experimental branch

## What the export can support

Extended history provides playback ends, reported time and sometimes service identifiers, reasons, platform and boolean flags. Standard history can supply only an end time, names and milliseconds. Names can change or collide under fallback identity. A missing artist contributes to the event denominator shown for coverage, but has no share in the artist distribution. Zero-time plays contribute to the count distribution only. A partial archive describes observed behavior during its coverage. Timestamps alone cannot establish attention, continuous listening, song completion, genre, mood or lifetime discovery.

## Audit of the reference engine

| Existing measure | Interpretation and main sensitivity |
| --- | --- |
| Listening time and qualified streams | Additive reported milliseconds and a count at the explicit 30-second cutoff. Parallel devices can add overlapping time. Short tracks are disadvantaged by the cutoff. |
| Repeat intensity and runs | Distinct tracks relative to identified plays depends on selection length. Runs depend on playback-end order and missing identity. |
| Artist and track entropy | Normalized Shannon entropy describes evenness relative to the observed catalog. Two equally frequent artists and twenty equally frequent artists both score one. |
| Loyalty, phases and obsessions | Active days increase with opportunity. A threshold of 35% in 14 days misses a coordinated shift among several artists. A 7-day peak near a filter boundary sees only part of its window. Retain the named legacy metrics for continuity. |
| Sessions, streaks and peak hours | Session spans depend on the chosen inactivity gap and the accuracy of inferred playback starts. Streaks count local calendar days. Peaks assign all time to the local end hour. All three are sensitive to missing coverage. |
| Discovery and comparisons | First recorded listens depend on imported coverage. Absolute differences across unequal periods conflate volume and composition. Per-day time adjusts for period length but does not characterize a redistribution between artists. |

## Monthly artist distributions

Listening journey consumes the existing ordered, filtered stream in the selected time zone. Each displayed month reports its active days and the number of identified plays out of matching events. At a selection edge, only matching observations enter the month. When the history skips months the timeline skips those months too.

* **Effective artist count.** For artist weights w and proportions p = w / sum(w), compute exp(−Σ p ln p), once using event counts and once using milliseconds. The unit is equally represented artists. A positive distribution gives a value from one to the number of positive categories. A zero denominator yields insufficient data. A listener who briefly samples many artists can have a much higher effective count by plays than by time. Rare artists can be missed in a small sample. These are descriptive estimates over observed plays.
* **Artist mix turnover.** For shares p and q, total variation is 1 − Σ min(pᵢ,qᵢ). Zero means identical shares and one means disjoint sets. Equal increases in volume leave the value unchanged. The largest positive and negative differences pᵢ − qᵢ identify contributors in percentage points. Ties use encounter order. Journey compares adjacent calendar months. Compare uses the two chosen ranges, shows both sample sizes and retains absolute time differences. Missing either identified sample yields an undefined distance.
* **Repeated evidence of a change.** A month with at least eight identified active days gets two distributions, alternating identified active days in chronological order. Each half has at least four days. For adjacent supported months the UI flags a change only when every cross-month distance exceeds both within-month distances, allowing a numerical tolerance of 1e-10. An isolated new artist on a single day cannot pass this check against an otherwise identical mix. A complete shift between two ensembles can pass without an individual artist dominating. Eight days is a support guard, not a calibrated significance threshold. Periodic sampling, one prolific day in each half, dependent sessions, sparse catalogs and partial coverage can distort the comparison. The flag identifies a candidate boundary at calendar-month resolution. It does not estimate an exact transition date or a probability.
* **Returning share.** Among identified plays, count those whose artist appeared in an earlier observed month of this selection. Replays within the first selected month do not qualify. Filters and archive truncation change the available baseline.

Calendar months provide recognizable boundaries and bounded working storage. Total variation has a direct share interpretation and decomposes by artist. Jensen–Shannon divergence is also symmetric but lacks that simple percentage-point explanation. An event-level significance test would treat related plays as independent. A latent-state model with fitted boundaries needs calibration on independent histories before its labels could be interpreted reliably. Both the numeric distance and its underlying counts stay visible when the support guard precludes a change flag.

## Tracking drift across three monthly transitions

Journey also compares the first and last artist distributions in a rolling span of four consecutive calendar months. Each month needs at least eight distinct days with identified plays. A missing or under-supported month resets this span. The calculation uses the existing monthly play shares and stores at most three preceding count maps.

Let D be the total variation distance above. Net change is D(first,last), ranging from 0 to 100%. Total movement is the sum of the three adjacent distances, ranging from 0 to 300%. By the triangle inequality, net change cannot exceed total movement apart from floating-point rounding. A larger sum records reversals in one or more artist shares, which can reflect ordinary sampling noise. Similar numbers alone do not distinguish a single jump from a gradual shift: read them alongside the three monthly distances. The support rule limits sparse comparisons but does not establish significance.

In a controlled two-artist example, moving 12.5 percentage points in the same direction each month gives 37.5% net change and 37.5% total movement. A complete switch followed by a return gives 0% net change and 200% total movement. Tests also cover sparse months, gaps, and rolling the baseline forward.

## Recurring artist transitions

Listening patterns takes adjacent playback-end-ordered events in the filtered cursor. Both must be music with artist identities, in the same reconstructed session. Equal end times and pairs whose inferred playback intervals overlap are skipped. Unknown identity and non-music events break the chain. Filtering can remove intervening plays, so these edges describe the selection. Shuffle, queues and imprecise timestamps limit any inference about deliberate choice.

Keep the most recent 4,096 eligible directed edges. Show both that sample size N and the lifetime eligible count within the selection. For A → B, compare nAB / nA-out with nB-in / N. Self-transitions stay in both denominators. Display distinct-artist pairs observed in at least two sessions with positive excess above the independent-endpoints expectation. Rank by nAB − nA-out × nB-in / N, with stable identity tie-breaks. Using excess counts favors repeated evidence over a large ratio from a rare pair. The two-session rule is a display safeguard. This descriptive comparison is neither a significance test nor an acoustic similarity estimate.

The chronological pass needs constant work per event and a bounded edge deque. Final counting needs O(K) memory and at most O(K log K) sorting work for K retained edges. The cap trades historical reach for predictable cost on mobile. Overview, Compare and Listening journey do not allocate the deque.

## Daily concentration

Activity searches all 24 local end-hour starts for the shortest contiguous circular band whose mass reaches at least half the total. The upper endpoint is exclusive. Switching the chart between event counts and reported milliseconds changes the weights. Zero total gives no band. Ties report the number of shortest windows instead of singling one out. Uniform activity yields 24 equally short 12-hour windows. One observation gives a one-hour band and says little about a lasting habit. This summarizes the selected observations, including repeated local hours across daylight-saving changes. Playback duration is attributed to the end hour just as in the original chart. At most 576 additions are needed and the result is remembered across recompositions.

## Execution

Journey updates sparse counts, times and half-month histograms in expected constant time per event. Closing a month compares its artists with the previous month in linear time in their combined cardinality. Additional working storage is O(U + M), for U identified artists seen across the selection and M monthly outputs, including the current and previous sparse distributions. The base engine still has its own entity, day and session aggregates. Journey keeps no event list. The legacy entity-day interest windows and the monthly model are independently optional. Overview requests neither. Compare's artist maps and change ranking are built on a background dispatcher.

Before aggregating a filtered selection, scan its end times and durations in playback-end order. Each interval replaces the trailing session ends it overlaps or reaches within the inactivity threshold. Each end is inserted and removed at most once. This pass costs O(N) time and retains one timestamp per provisional session. The event pass uses those final boundaries for session summaries and artist transitions. Parallel device durations still contribute separately to total playback time.

The SQLite worker serializes summary reads and writes. The two-entry FIFO summary cache keys on filters, zone, session threshold, date, revision and requested analyses. Successful import and clear discard cached snapshots. Recalculation changes the revision. Cancellation is checked during cursor traversal and before publishing a completed cache entry.

## Verification and limits

Tests cover identical proportions under rescaling, equal categories, changed ensembles, a return, an isolated spike, one artist, missing metadata, zero time, short samples, empty history and a gap in calendar coverage. Integration tests compare core metrics with the monthly model enabled and disabled and exercise cache invalidation. Existing regression tests cover DST bounds, repeat runs, nullable flags, persisted imports and session thresholds.

Further work includes longer recurring motifs and rhythm by start/end interval. Identifying longer eras across several month boundaries and evaluating detection sensitivity with noisy or gradual shifts require additional validation.

### Streaming benchmark

One Linux x86-64 cloud worker, JDK 21, the same deterministic synthetic generator on each revision. Each event advances by two minutes and contributes one minute of reported listening. There are 480 tracks and 40 artists. The measurements cover event construction, ingestion and finalization in memory. SQL, imports and UI rendering are outside this timed section. The reference is e231a09 with the benchmark harness added locally. Both runs enabled the existing interest windows. The experimental run also enabled Journey, deliberately measuring the incremental cost on the same work. In the app these modes are requested on separate screens.

| Events | Reference ms | With Journey ms | Reference worker peak KiB | With Journey worker peak KiB |
| ---: | ---: | ---: | ---: | ---: |
| 10,000 | 108 | 159 | 92,212 | 84,488 |
| 100,000 | 307 | 467 | 141,508 | 137,828 |
| 500,000 | 512 | 836 | 242,816 | 262,368 |
| 1,000,000 | 773 | 1,032 | 360,296 | 349,768 |

Memory is Linux VmHWM for the **entire test JVM** after each successive size. It includes earlier cases, runtime and garbage collector activity. These single-run observations support a capacity check. They cannot isolate the model's memory allocation or establish mobile latency. Run the checked-in harness with `ECHOSTATS_ENGINE_BENCH=1 ./gradlew :composeApp:desktopTest --rerun --tests echostats.EngineBenchmarkTest`.

With the four-month calculation enabled, a follow-up run of the same streaming harness recorded the following results.

| Events | Time (ms) | Worker peak (KiB) |
| ---: | ---: | ---: |
| 10000 | 115 | 89052 |
| 100000 | 351 | 133192 |
| 500000 | 575 | 222252 |
| 1000000 | 1306 | 368048 |
