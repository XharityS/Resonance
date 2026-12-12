# EchoUI extraction plan

Resonance still owns these internal components. This milestone publishes no library.
Start with [the common UI sources](../composeApp/src/commonMain/kotlin/echostats/ui).
Their directory is separate but they share the application package.

| Area | Current dependencies | Candidate contract |
| --- | --- | --- |
| Theme, Typography, Layout, Motion | Compose runtime, Foundation, Inter resources, application settings for mode and accent | Immutable semantic colors, type scale, shapes, spacing, motion preference and layout slots |
| Controls and Surfaces | Tokens, text, Lucide assets, popup and focus behavior | Controlled selection, label and icon slots, enabled state, selection callbacks, panel and dark hero content |
| AccentPreview | Palette, type and radio semantics | Selected preset and callback. Persist outside the component |
| Charts and RadialChart | Canvas, gestures, application Point values, time units and resource labels | Numeric samples, scales, value formatters, accessible labels and selection callbacks |
| Overview, CalendarScreen, Evolution and Navigation | JVM screens, routes, controller, period and date models | Extract only the dial layout, date grid, bands, diverging marks and rail slots once they have a second consumer |

The common controls have no need for database access, Spotify models or routes.
Keep SQLDelight, import, aggregation, listening thresholds, artist identity,
calendar semantics and screen state in Resonance. In particular, convert
Point into labeled values in the app before moving any chart code. A chart
must not infer whether a value represents time or plays. Preserve keyboard
alternatives to pointer input and fixed heatmap cell dimensions.

## Migration order

1. Introduce a local multiplatform module with commonMain for tokens, layouts
   and controls, commonTest for palette and geometry checks, and platform
   source sets only for actual platform behavior. A small sample app can
   exercise long labels, fonts and accessibility independently.
2. Remove imports of echostats.resources from candidates. Supply localized
   descriptions through parameters and let the module own generic assets.
   Preserve the [Inter OFL](Inter-OFL.txt), [Lucide ISC and Feather MIT notices](../composeApp/src/commonMain/composeResources/files/Lucide-LICENSE.txt)
   and the project's MIT notice when distributing assets and source.
3. Switch one Settings control and one dashboard surface through internal
   adapters. Compare both themes, all accent choices, system font scaling,
   desktop hover and touch targets before migrating the remaining screens.
4. Move charts only after comparing date gaps, zero values, label placement
   and rendering cost on Desktop and Android. Stabilize public names after
   checking resource packaging, Compose compatibility and binary API changes.
   A separate repository or publication requires a future decision.

Avoid persisting library enum ordinals or renaming existing preference keys.
Keep application adapters until earlier presets and databases have been tested.
