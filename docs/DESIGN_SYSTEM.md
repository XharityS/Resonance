# EchoUI

EchoUI is an original Compose Foundation design system informed by ArkUI’s adaptive layouts and surface hierarchy. It uses grouped analytics cards, spacious displays and a distinct visual treatment for selection and primary actions. [Huawei ArkUI](https://developer.huawei.com/consumer/en/arkui/)

- **Color.** Semantic tokens cover background, card surface, secondary controls, selected surfaces, foreground, muted text and dividers. Iris, Jade and Rose accents each have light/dark variants. Charts provide labels and numeric values alongside color.
- **Typography.** Bundled Inter covers Latin and Cyrillic. Music metadata uses OS fallback for additional glyphs. Type ranges from 11 sp for supporting labels through 52 sp for Wrapped. Statistics request tabular figures. [Inter license](Inter-OFL.txt)
- **Surfaces.** Search and selector controls use approximately 12 dp radii, cards 24 dp, and hero surfaces 32 dp. The layout uses regular 8–16 dp spacing between controls and 20 dp card insets.
- **Adaptation.** Windows under 750 dp use a top navigation menu and single-column cards. The desktop sidebar can collapse to icon labels. Above 1050 dp, analytics cards use a two-column layout.
- **Motion.** Wrapped slide transitions respect the animation preference. Chart tooltips show a timestamp or category and the selected value on pointer interaction.
- **Controls.** Echo buttons, text fields, popup selectors, dialogs, tables and chart surfaces share the palette and type styles. Desktop actions use focusable Compose Foundation controls.
