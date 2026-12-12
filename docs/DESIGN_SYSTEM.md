# EchoUI 2.0

EchoUI is the shared Compose Foundation interface for Resonance. Overview uses a single listening-time display, an hourly dial and six supporting figures in one surface. The chart and library rankings occupy separate reading areas. Catalogs emphasize names and relative listening time. History uses a table or a chronological list. Wrapped gives each slide the full content area.

![Overview in the dark theme, with a listening-time display, hourly dial, weekly heatmap, timeline and rankings](images/overview-dark.png)

## Building a screen

The reusable components live in [the common UI directory](../composeApp/src/commonMain/kotlin/echostats/ui). Route definitions, navigation, loading messages, formatting and analytics screens live in [the shared JVM source set](../composeApp/src/jvmMain/kotlin/echostats).

| File | Responsibility |
| --- | --- |
| Theme.kt | Window, panel, controls, selected and overlay surfaces, foregrounds, focus and error colors. A dark listening-time surface has its own foreground and chart colors in both themes. |
| Typography.kt | Bundled Inter, platform fallback for music metadata, tabular figures and tighter leading for display sizes. |
| Layout.kt | Panel insets and gutters, panel and hero shapes, position-aware segment corners, and weighted layouts that stack when space is limited. |
| Controls.kt | Buttons, text input, menus, radio segments and switches. Related choices use wide outside corners and shorter inside corners. Icon-only controls have accessible names. |
| Surfaces.kt | Panels, unboxed statistics, label/value pairs, dividers, navigable list rows and Lucide icons. |
| Motion.kt | Route entrance and the animation preference shared by controls, navigation, numeric displays and Wrapped. |
| Charts.kt and RadialChart.kt | Line and bar plots, fixed-cell heatmaps, relative bars and the interactive hourly dial. |

Use the window color between functional sections. Use one primary surface for related content, the secondary color for neutral controls and an overlay surface for dialogs. Keep accent fills for primary actions and selected choices. The dark hero uses the active accent's lighter signal color for its number and dial. Light, dark and system modes each support Iris, Jade and Rose.

Use a 32–40 sp screen title, a 21 sp section title and 12–16 sp labels and metadata. The duration display scales up to 78 sp. Give its unit and remaining minutes a separate line. A second metric usually belongs in the same surface as the first. Limit line lengths for settings and reading-heavy content. The bundled typeface and icon set have open licenses. [Inter license](Inter-OFL.txt) · [Lucide license](../composeApp/src/commonMain/composeResources/files/Lucide-LICENSE.txt)

## Adapting to the window

| Available width | Navigation |
| --- | --- |
| Below 620 dp | Bottom tabs for Overview, History and Settings. Navigate groups the remaining routes by purpose. |
| From 620 dp | Scrollable icon rail. |
| From 1040 dp on desktop or 1180 dp on Android | Labeled sidebar with collapsible groups and a saved user preference for the rail. |

Measure the usable content width after navigation and insets. Below 660 dp, Overview stacks sections in reading order. At 660 dp the timeline and heatmap share a row. At 1060 dp the heatmap sits beside the listening-time display and three rankings share a row. At 1510 dp the display, timeline and heatmap appear together, and each ranking can expose up to eight entries. Android uses the same compositions inside the system safe drawing insets.

## Reading and interacting with charts

- The hourly dial starts at midnight at the top and advances clockwise. Spoke length is proportional to listening time relative to the busiest hour. The readout below the dial shows the peak hour and its minutes. Hover or touch another spoke to inspect it. Keeping the readout outside the plot leaves room for large type, including in compact windows.
- The weekday/hour heatmap uses 12 × 12 dp cells and 3 dp gutters. The hour labels and cells scroll together when the viewport is too narrow. The weekday labels stay in place. Hovering or touching a cell reveals its day, hour and duration.
- The timeline draws real bucket values as soon as the screen appears. Axes label the bounds and the scale. Pointer or touch inspection reveals individual buckets, including the range when several buckets were aggregated.
- Rank bars compare listening time with the leading entity. The loyalty ranking uses distinct active days. Text labels carry the underlying values in both themes.

Buttons expose hover, press, focus and disabled states. Segments indicate selection with color and joined geometry. Switches, segment corners and sidebar width use short spring transitions. The animation setting also controls page entry, the hero counter and Wrapped transitions. Chart geometry follows window resizing immediately.

## Design references

The shell adapts its navigation and reading order to the available space. This draws on Huawei's guidance for multi-device layouts and on the functional grouping in its audio panel. The hourly dial applies the at-a-glance approach of Huawei Health to listening history. Its geometry is drawn locally from the selected data. [HarmonyOS NEXT Design](https://developer.huawei.com/consumer/en/design/) · [Huawei responsive layouts](https://developer.huawei.com/consumer/en/doc/best-practices/bpta-multi-device-responsive-layout/) · [Audio Control Panel](https://consumer.huawei.com/uk/support/content/en-gb15962046/) · [Huawei Health](https://consumer.huawei.com/uk/mobileservices/health/) · [ArkUI spring curves](https://developer.huawei.com/consumer/en/doc/HarmonyOS-Guides/arkts-spring-curve/)

## Exploring periods and ranges

Use EchoUI RangeBar for an inclusive date span or a signed difference. Give the
date endpoints in text and use the same domain for every row in the group.
For signed values the midpoint is zero and both halves use the same maximum
absolute magnitude. Keep signed values and units visible alongside the chart.

Journey draws a page of at most eight periods. Tap a band or use the four
navigation controls. The underline, dates and numerical legend follow selection.
Artist colors use ID hashes with deterministic collision resolution within the page. A different collision set can change a color. Uncolored gaps between periods carry no
estimate. No line connects samples across a gap.

## Calendar layout

The annual view uses Monday-first week columns at 810 dp of available card
width. Below that threshold, seven columns show the selected month with
numbered dates. Both views use the same annual maximum for the active metric.
A border marks selection. Hover and date navigation expose the exact value.
The weekly rhythm heatmap retains its independent fixed-size cells.
