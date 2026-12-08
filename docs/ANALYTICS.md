# Analytics

All calculations use the current filters unless otherwise specified. Dates are local calendar dates in the configured time zone. Playback timestamps represent event end times. Chart downsampling sums time and counts across adjacent buckets.

| Metric | Definition |
| --- | --- |
| Listening time | Sum of reported `playedMs` across matching events. Overlapping streams contribute their individual durations. |
| Playback events | Number of retained rows, including zero-duration events when the minimum-duration filter allows them. |
| Qualified streams | Matching rows with at least 30,000 milliseconds. The separate minimum-duration filter first restricts the selection. |
| Unique artists, tracks, albums | Distinct identified entities in the matching events. Rows with unknown IDs contribute to playback totals. |
| Average per active day | Listening time divided by days with matching events. Compare also shows minutes per calendar day in each requested range. |
| Skip, shuffle, offline | Flagged events divided by events with a known value for that flag. Unknown rates display an em dash. |
| Repeat intensity | (Identified track events − unique tracks) divided by identified track events. |
| Consecutive run | Maximum adjacent equal identified track IDs in playback-end order within the selection. |
| Diversity | Shannon entropy `−Σ(p × ln(p)) / ln(k)` of artist or track event shares. One entity scores zero. No identified entities yields an undefined value. |
| Artist loyalty | Number of distinct local days with a recorded play for the artist. It ranks activity frequency and depends on the selected time span. |
| Artist phases | Best trailing 14-day window per artist, ending on a date with activity, with at least five events over two active days and 35% of time. Ranking score is time share × ln(1 + events). |
| Track obsessions | Best trailing 7-day window per track with at least three events. Score is ln(events) × listening time share × fraction of that track’s selected events in the window ÷ square root of the span of its active dates in the window. |
| Discovery | An identified artist, track or album whose earliest matching event equals its earliest timestamp in the full imported history. It reflects the available history. |
| Session | Estimate start as event end minus recorded playback duration. In playback-end order, open a new session when estimated start is more than the inactivity threshold after the preceding end. Overlapping rows in a session expand its span when needed. A late-finishing event that bridges already closed sessions can still split them. |
| Session duration | End minus estimated earliest start. The displayed playback time is the sum of event durations. Recent session details use playback timestamps within the selected session interval. |
| Streak | Consecutive distinct local dates with any matching event. The current streak ends today or yesterday. |
| Prior period | Immediately preceding span of the same number of local calendar days. Percentage changes use `(current − prior) / prior` when the prior value is positive. |
| Compare artist change | Listening time in period A minus listening time in period B, including artists present in only one selection. |

Spotify exports typically lack full track durations. EchoStats displays reported playback time and end reasons, which describe individual events.

Listening journey and Compare add artist-share turnover, effective artist counts and monthly return evidence. Definitions and coverage limits are in [Analytics Engine 2.0](ANALYTICS_ENGINE_V2.md).

Listening patterns also compares observed artist-to-artist transition rates with each destination’s overall frequency, using a bounded sample of eligible within-session transitions. [Definitions and limitations](ANALYTICS_ENGINE_V2.md#recurring-artist-transitions)

Activity also reports the shortest circular band containing at least half of events or reported listening time by local end hour. [Daily concentration](ANALYTICS_ENGINE_V2.md#daily-concentration)
