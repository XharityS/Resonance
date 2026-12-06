# EchoUI

EchoUI is an original Compose Foundation design system informed by ArkUI’s adaptive layouts and surface hierarchy. It uses grouped analytics cards, spacious displays and a distinct visual treatment for selection and primary actions. [Huawei ArkUI](https://developer.huawei.com/consumer/en/arkui/)

- **Color.** Semantic tokens cover background, card surface, secondary controls, selected surfaces, foreground, muted text and dividers. Iris, Jade and Rose accents each have light/dark variants. Charts provide labels and numeric values alongside color.
- **Typography.** Bundled Inter covers Latin and Cyrillic. Music metadata uses OS fallback for additional glyphs. Type ranges from 11 sp for supporting labels through 52 sp for Wrapped. Statistics request tabular figures. [Inter license](Inter-OFL.txt)
- **Surfaces.** Search and selector controls use approximately 12 dp radii, cards 24 dp, and hero surfaces 32 dp. The layout uses regular 8–16 dp spacing between controls and 20 dp card insets.
- **Adaptation.** Windows under 690 dp use a top navigation menu. From 690 to 989 dp they use an icon rail. At 990 dp and above the full sidebar is available. Analytics use two columns when their content area reaches 820 dp.
- **Motion.** Page entrances combine a short fade and vertical translation. Buttons animate hover colors and press scale. Chart entrances and Wrapped transitions also respect the animation preference. Resizing reflows the current screen without replaying the page entrance.
- **Controls.** Echo buttons, text fields, popup selectors, dialogs, tables and chart surfaces share the palette and type styles. Desktop actions use focusable Compose Foundation controls.
- **Icons.** EchoStats bundles vectors derived from Lucide 0.468.0 SVGs for navigation and controls on Desktop and Android. They follow the current theme and scale with the window density. [Lucide](https://lucide.dev/) · [License](../composeApp/src/commonMain/composeResources/files/Lucide-LICENSE.txt)
