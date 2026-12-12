# Analytics Engine 2.0 · experimental branch

## What the export can support

Extended history provides playback ends, reported time and sometimes service identifiers, reasons, platform and boolean flags. Standard history can supply only an end time, names and milliseconds. Names can change or collide under fallback identity. A missing artist contributes to the event denominator shown for coverage, but has no share in the artist distribution. Zero-time plays contribute to the count distribution only. A partial archive describes observed behavior during its coverage. Timestamps alone cannot establish attention, continuous listening, song completion, genre, mood or lifetime discovery.

## Audit of the reference engine

| Existing measure | Interpretation and main sensitivity |
| --- | --- |
| Listening time and qualified streams | Additive reported milliseconds and a count at the explicit 30-second cutoff. Parallel devices can add overlapping time. Short tracks are disadvantaged by the cutoff. |
| Repeat intensity and runs | Distinct tracks relative to identified plays depends on selection length. Runs depend on playback-end order and missing identity. |
| Artist and track entropy | Normalized Shannon entropy describes evenness relative to the observed catalog. Two equally frequent artists and twenty equally frequent artists both score one. |
| Loyalty, phases and obsessions | Active days increase with opportunity. A threshold of 35% in 14 days misses a coordinated shift among several artists. A 7-day peak near a filter boundary sees only part of its window. Phase II replaces these window scores with sustained elevation. |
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

Journey updates sparse counts, times and half-month histograms in expected constant time per event. Closing a month compares its artists with the previous month in linear time in their combined cardinality. Additional working storage is O(U + M), for U identified artists seen across the selection and M monthly outputs, including the current and previous sparse distributions. The base engine still has its own entity, day and session aggregates. Journey keeps no event list. The entity-day interest scan and Journey models are independently optional. Overview requests neither. Compare's artist maps and change ranking are built on a background dispatcher.

Before aggregating a filtered selection, scan its end times and durations in playback-end order. Each interval replaces the trailing session ends it overlaps or reaches within the inactivity threshold. Each end is inserted and removed at most once. This pass costs O(N) time and retains one timestamp per provisional session. The event pass uses those final boundaries for session summaries and artist transitions. Parallel device durations still contribute separately to total playback time.

The SQLite worker serializes summary reads and writes. The two-entry least-recently-used summary cache keys on filters, zone, session threshold, date, revision and requested analyses. Successful import and clear discard cached snapshots. Recalculation changes the revision. Cancellation is checked during cursor traversal and before publishing a completed cache entry.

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

## Phase II — reading a listening period

Open **Listening Journey → Listening periods** with All time selected. Choose a date on the horizontal strip or use Previous and Next. The strip orders periods chronologically with equal-width controls. Read the actual dates and calendar-day span for elapsed time. Select an artist to open its library details. **Monthly overview** retains the original month-by-month measures.

The period detector is an offline descriptive heuristic. It consumes identified artist plays in end-time order and groups four local active dates per evidence block. Missing artist IDs do not advance the block. The alternating dates give two samples per block. For consecutive complete blocks, split at the newer block’s first date when **all four** cross-block total variation distances exceed **both** within-block distances by more than 1e-10. TV = 1 − Σ min(pᵢ,qᵢ), using normalized artist play counts. This reuses the monthly detector’s explainable distance while allowing the boundary to fall within a calendar month. Four days is the smallest even block with more than one day per replicate. It is an evidence requirement, not an empirically calibrated optimum. Incomplete final blocks extend a supported period. Stretches with fewer than four identified active days yield no period. A gap exceeding 30 calendar days resets comparisons.

Regularized global segmentation needs a penalty and retrospective optimization. Adjacent-block TV needs neither a learned penalty nor a dense artist matrix. Jensen–Shannon divergence would also compare sparse distributions, but TV directly measures redistributed play share. Calendar gaps and short returns can make a boundary imprecise. Changing the first selected day changes the alignment. Smooth drift can produce several boundaries, or none if adjacent blocks differ less than their internal noise. A stable period means this detector did not separate its blocks. A single highly repetitive day can distort a block, particularly if another outlier falls in its opposite replicate.

Bars show up to four leading artists with the remaining share explicitly grouped. Percentage-point changes use the previous whole period. Boundary strength uses the two neighboring evidence blocks. Track names come from identified track IDs. New and returning labels describe the selection only. Richness is the number of observed artist IDs (Hill q=0). Shannon effective diversity (q=1) is exp(−Σp ln p). Inverse Simpson (q=2) is 1/Σp² and emphasizes common artists. Calculate q=1 and q=2 separately with play shares and duration shares. Zero-time plays contribute to counts and richness. Time-weighted effective diversity is undefined if all identified durations are zero. The compact bar view keeps drill-down readable on phones where a multiyear stacked chart with many artists would obscure small shares.

## Sustained and recurring interests

Open **Listening patterns → Artist phases** or **Track obsessions**. For entity i, let bᵢ = its reported milliseconds divided by all reported milliseconds in the selection. Seek runs of consecutive active dates where its daily time share exceeds bᵢ by more than 1e-10. A missing entity on an active date, zero-time date, below-baseline date or gap longer than 30 calendar days breaks the run. Require two elevated dates and at least two other positive-duration dates. This rejects isolated spikes and constant moderate or heavy attention. A burst can be explored in History but does not qualify as sustained.

For each entity, show the run maximizing tᵢ − bᵢT, where T is total reported time across those dates and tᵢ is the entity's time. Rank candidates by this excess duration. It favors absolute listening volume. Event count, active dates, baseline and run share remain visible. For recurring interests show the end and restart dates of the most recent pair of qualifying runs, which can differ from the highest-volume run. A break can mean reduced share or incomplete coverage. Two runs do not establish periodicity. Changing the selection changes the retrospective baseline. Parallel playback contributes additively to this measure.

## Session coverage and cost

Within each final session, insert estimated intervals [end − duration, end] in end-time order. Pop and merge every trailing disjoint interval reached by the new start, subtracting its old length from coverage before adding the merged length. Each interval enters and leaves the stack at most once. Elapsed span = latest end − earliest start. Idle = span − union coverage. Reported play time still sums overlaps, including simultaneous devices. Zero-duration events add no coverage. Midnight and time zones affect local date labels but not epoch interval arithmetic.

Coverage costs O(N) time and O(K) working space for K disjoint intervals in the open session. Period detection streams events in expected O(N) plus sorting observed artist keys at each period close. Storage includes distinct artist and track labels, sparse maps for the current period and neighboring samples, the preceding period's artist counts and compact period outputs. Interest detection scans per-entity active-day tallies in linear time plus candidate ordering. Its existing tallies can grow with distinct entity-days. Store cursor cancellation and cancellation checks during the interest scan stop obsolete work. Journey and interest modules use their existing optional flags and cache keys. Monthly results, period details and recurrence use local data. No schema migration is required.

The period and interest thresholds are custom heuristics. For the mathematical diversity interpretation see Hill, *Diversity and Evenness: A Unifying Notation and Its Consequences*, Ecology (1973), https://doi.org/10.2307/1934352. Current directed artist relationships retain the validated bounded transition list. Dense artist graphs, retention cohorts, and automatic labels for abrupt versus gradual change need additional validation.

The merged summary cache retains separate Journey and Patterns flags. Session reconstruction uses a narrow interval pass before reading the projected playback rows; History and track details still use the stored Spotify identifiers.

### Phase II validation and reproduction

On the Linux x86-64 cloud worker (AMD EPYC 9V74, two CPU cores of quota, JDK 21), the full desktop suite passed 28 tests and the Android debug APK assembled. The new fixtures cover steady listening, equal versus concentrated distributions, an A→B→A return, a one-day spike, gradual drift, missing IDs, zero durations, sparse coverage and gaps. Session tests cover a long interval connecting several earlier intervals and filtering away a bridging device. The fixtures demonstrate particular outcomes rather than a population-wide false-positive rate.

| Events | Period detector alone, ms | Isolated test JVM peak RSS, KiB | Full in-memory engine, ms |
|---:|---:|---:|---:|
| 10,000 | 59 | 85,248 | 80 |
| 100,000 | 125 | 105,444 | 303 |
| 500,000 | 220 | 154,436 | 751 |
| 1,000,000 | 421 | 188,572 | 1,475 |

The isolated test cycles through 4,096 artist/track templates, advancing the local day every 64 events. The full-engine test uses 40 artists and 480 tracks with both optional modules enabled, including the session boundary pass. Times are single elapsed measurements with increasing input sizes in one worker JVM per benchmark. VmHWM includes JVM overhead and earlier sizes. Device rendering, disk import and SQL latency were outside these timings. Physical POCO C65 performance and visual interaction remain unverified.

```sh
ECHOSTATS_ENGINE_BENCH=1 ./gradlew -PenableAndroid=true :composeApp:desktopTest :composeApp:assembleDebug
ECHOSTATS_ENGINE_BENCH=1 ./gradlew :composeApp:desktopTest --tests 'echostats.PhaseTwoTest.periodBenchmark' --rerun
```

In Compare, select two ranges and inspect observed days, time per active day, shared artists and the largest signed differences in play share. In Sessions, open a session and compare played, covered and idle time. For a history with sparse artist data, switch Journey to Monthly overview to inspect coverage without requiring a supported period.

### Reading the visualizations

Journey encodes inclusive calendar span by width. Each column partitions identified
plays. Three artists are chosen from the page by total top-four appearances weighted
by play count, prioritizing period winners. Only their top-four contributions are
colored. Other plays includes contributions below that cutoff. A dash in the
legend means no displayed contribution. Within a period these are aggregate shares,
not daily measurements. Lower bars scale plays per active day to the page maximum.
Dot radius increases with total variation between neighboring four-active-day blocks.
The comparison of whole periods in artist details uses different denominators.

Compare displays up to three increases and three decreases in artist play share
(A minus B), with counts in B → A order. If either identified total is zero,
the share distance is undefined and no signed bars are drawn. Absolute changes
in playback duration have their own ranking. Patterns orders the five highlighted
windows per category by start date. Their bars denote calendar span within that
category, including any intervening inactive days.

## Entity context

Time shares divide reported duration by all selected duration in the same
bucket. Event shares use counts. The chart groups consecutive recorded dates
in the selection into up to 120 buckets before dividing. A date observed
elsewhere but missing for the entity contributes zero. Zero-duration buckets
are omitted in time-share mode. The track run is the longest adjacent sequence
in the parent selection, before restricting to the track. Only existing
highlighted phases and supported transitions are shown.
