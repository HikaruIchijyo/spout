# DESIGN.md — "Stream" UI system (Android · Kotlin · Jetpack Compose · Material 3)

> Paste this file into the root of any new repo. An agent reading it should be able to build the full UI **without asking questions**.
> Source of truth: the Osler "Stream" style (itself modelled on StreamLah), applied again in Baton. Where this file and your instinct disagree, this file wins.

## 0. Agent instructions (read first)
1. Build the theme layer **first** (section 12 has the code), then shared components (section 7), then screens (section 9). Never hardcode colours, sizes or fonts inside screens.
2. Every screen reads colours from `MaterialTheme.colorScheme` / `LocalStream`. No raw `Color(0x…)` in screen files.
3. One accent colour. It marks **everything interactive or selected** and nothing else.
4. Pills for controls, big rounded glass cards for content, an icon-only floating dock for top-level navigation, a hero at the top of Home.
5. Dock is hidden on every secondary screen. Secondary screens get a back bar and, if needed, an action dock.
6. Before finishing, run the acceptance checklist (section 14).
7. App data is the app's business. This file never contains sample/mock data; empty states are designed instead (section 10).

## 1. Design principles
| # | Principle | Meaning in practice |
|---|---|---|
| 1 | Dark-first, calm | Near-black warm surface, warm off-white text, lots of air. |
| 2 | Glass over glow | Cards are translucent white over a soft three-colour radial glow. Dialogs/menus stay opaque for legibility. |
| 3 | One accent | Default **Pandan lime** `#C7F24A`. Used for primary buttons, selected states, links, progress. |
| 4 | Identity colours stay small | Category/identity colours live only on small tiles, dots, chips. Never on big surfaces or text blocks. |
| 5 | Status has fixed meaning | Green = OK/correct/stable. Coral = needs attention/abnormal/critical. Amber = warning only. Never use amber/yellow decoratively. |
| 6 | Display type for titles | Bricolage Grotesque (bold) for big titles, Figtree for everything else. Tabular numerals for all numbers. |
| 7 | Pills and circles | Buttons, segmented controls, filter chips, dock are full pills/circles (corner = 50%). |
| 8 | Quiet motion | List items stagger in (40 ms/index, 240 ms). Colour/size changes animate. Everything honours Reduce motion. |
| 9 | Haptics on state change | Every state-changing tap ticks. Targets are at least 44 dp. |
| 10 | Offline, private, local | No spinners for local data; skeleton only if >300 ms. |

## 2. Colour tokens
### 2.1 Stream Dark (default, always dark)
| Role | Token | Hex |
|---|---|---|
| background / surface | `background`, `surface` | `#0B0C0F` |
| on background/surface | `onBackground`, `onSurface` | `#F5F1E8` (warm off-white) |
| secondary text | `onSurfaceVariant` | `#A3A597` |
| outline | `outline` | `#6E7068` |
| hairline | `outlineVariant` | `#262930` |
| surfaceVariant | `surfaceVariant` | `#1C1F26` |
| container lowest/low | `surfaceContainerLowest / Low` | `#08090B` / `#14161B` |
| container | `surfaceContainer` | `#1A1D23` (menus, dialogs: **opaque**) |
| container high / highest | `surfaceContainerHigh / Highest` | `#1C1F26` / `#252830` |
| secondary | `secondary` / `onSecondary` | `#B8BBA9` / `#1E2014` |
| error | `error` | `#FF8A73` |
| accent (default Pandan) | `primary` / `onPrimary` | `#C7F24A` / `#0B0C0F` |
| accent container | `primaryContainer` / `onPrimaryContainer` | `#2F3E10` / `#DFF59A` |

### 2.2 Black (AMOLED option)
Stream Dark with `background/surface/containerLowest = #000000`, `containerLow #0B0C0F`, `container #111317`, `containerHigh #15171B`, `containerHighest #1E2126`, `surfaceVariant #1E2126`, `outlineVariant #22252A`.

### 2.3 Light (optional, only if the product needs it; glass is dark-only)
`background/surface #F5F1E8`, `onSurface #14150F`, `surfaceVariant #ECE7DA`, `onSurfaceVariant #6B6D62`, `outline #8D8F82`, `outlineVariant #DDD7C6`, `containerLowest/Low/High #FFFFFF`, `container #F0EBDD`, `containerHighest #E8E2D3`, `error #C0392B`, `onPrimary #FFFFFF`. Dock `#FFFFFF`, dock border `#DDD7C6`.

### 2.4 Glass layer (default on Stream Dark)
Replace three scheme slots with translucent white; keep menus/dialogs opaque.
| Slot | Value |
|---|---|
| `surfaceContainerLowest` | `Transparent` |
| `surfaceContainerLow` (cards, chips, dock) | `White @ 7%` |
| `surfaceContainerHighest` (pills, segmented track, round buttons) | `White @ 12%` |
| `outlineVariant` | `White @ 16%` |
| Card border | vertical gradient `White 30% → White 6%` (top-lit edge), 1 dp |
Flat mode (glass off) = the opaque table in 2.1, 1 dp `outlineVariant` border.

### 2.5 Glow backdrop (root of every top-level screen)
Three radial gradients drawn behind content over `background`:
| Glow | Colour | Alpha (×strength) | Centre (x, y of size) | Radius |
|---|---|---|---|---|
| 1 | accent `primary` | 0.30 | (0.12 w, 0.06 h) | 0.95 w |
| 2 | `#7B5CFF` | 0.26 | (0.98 w, 0.34 h) | 0.95 w |
| 3 | `#00A6C8` | 0.20 | (0.28 w, 1.00 h) | 1.05 w |
`strength` = 1 on dark, 0.6 on light. Hero uses the same glow when glass is off.

### 2.6 Tones (decorative-with-meaning foregrounds, chips/dots/labels)
| Tone | Dark | Light |
|---|---|---|
| teal | `#2DD4BF` | `#0F766E` |
| violet | `#A78BFA` | `#6D4AE0` |
| green (OK / correct / stable) | `#4ADE80` | `#15803D` |
| amber (WARNING only) | `#FBBF24` | `#B45309` |
| rose → **coral** (attention / wrong / critical) | `#FF6A4D` | `#C0392B` |
| blue | `#60A5FA` | `#1D6FB8` |
Chip recipe: foreground = tone, background = tone @ 14–16 %.

### 2.7 Tints (category tiles, covers, posters): background + foreground per slot, 6 slots, pick by stable hash
Dark bg: `#1F3A2E #3A2330 #1E2A4A #3F3318 #2B2447 #123B3F`; fg: `#7BD88F #E08AB0 #8AA8F5 #E3B45C #B79CFF #4CCFD2`.
Light bg: `#DCEBD0 #EBD6DE #D6DEF0 #EFE3C6 #E2DAF2 #D2EAEA`; fg: `#2F7A43 #B0356B #3A5FB8 #9A6A12 #6D4AE0 #16767A`.

### 2.8 Accent palette (user-selectable; default Pandan)
| Name | Light primary / container / onContainer | Dark primary / container / onContainer | Dark onPrimary |
|---|---|---|---|
| Teal | `#0F766E` `#D3F0EB` `#053F3A` | `#2DD4BF` `#14403F` `#A8F0E4` | `#04201D` |
| Blue | `#1D6FB8` `#D6E8F8` `#0B3558` | `#60A5FA` `#17324F` `#D3E6FC` | `#0D1214` |
| Indigo | `#4F46E5` `#E0E1FB` `#1B1A5E` | `#818CF8` `#25264F` `#E0E3FF` | `#0D1214` |
| Violet | `#6D4AE0` `#E6DFFB` `#2B1A6B` | `#A78BFA` `#2E2552` `#E9E2FF` | `#0D1214` |
| Green | `#15803D` `#D5F0DE` `#0A3B1D` | `#4ADE80` `#143A22` `#D3F8E0` | `#0D1214` |
| Amber | `#B45309` `#F8E5CC` `#4A2205` | `#FBBF24` `#4A3510` `#FDEBC0` | `#0D1214` |
| Orange | `#C2410C` `#FAE0D3` `#4F1D07` | `#FB923C` `#4D2713` `#FFE0CC` | `#0D1214` |
| Rose | `#BE185D` `#F9D9E7` `#4F0A29` | `#F472B6` `#4D1733` `#FFD9EA` | `#0D1214` |
| **Pandan (default)** | `#4E7A0B` `#E3F2C0` `#1F3305` | `#C7F24A` `#2F3E10` `#DFF59A` | `#0B0C0F` |
Optional: Material You dynamic colour (opt-in, Android 12+). Semantic tones (green/coral) never follow the wallpaper.

## 3. Typography
Fonts (both SIL OFL, bundle in `res/font/`, lowercase names): `figtree_regular.ttf`, `figtree_semibold.ttf`, `bricolage_bold.ttf`.
Get them by copying from the Osler repo `app/src/main/res/font/`, or instantiate the variable fonts from `github.com/google/fonts/ofl/figtree` and `ofl/bricolagegrotesque` with `fonttools varLib.instancer` (Figtree wght=400 and 600; Bricolage wght=700). Map Medium→regular file, Bold→semibold file, SemiBold/Bold/ExtraBold display→bricolage bold.
| Style | Family | Size / line | Weight | Tracking |
|---|---|---|---|---|
| displaySmall (hero title) | Bricolage | 40 / 44 | Bold | −1.0 |
| headlineMedium (screen title) | Bricolage | 34 / 38 | Bold | −0.8 |
| headlineSmall (back-bar title) | Bricolage | 26 / 31 | Bold | −0.5 |
| titleLarge (section title) | Bricolage | 22 / 28 | Bold | −0.3 |
| titleMedium (card title, button) | Figtree | 16 / 22 | SemiBold | 0 |
| titleSmall | Figtree | 14 / 20 | SemiBold | 0.1 |
| bodyLarge | Figtree | 16 / 24 | Regular | 0 |
| bodyMedium | Figtree | 14 / 20 | Regular | 0 |
| bodySmall | Figtree | 12 / 16 | Regular | 0.1 |
| labelLarge (pills, links) | Figtree | 14 / 20 | Medium | 0 |
| labelMedium | Figtree | 12 / 16 | Medium | 0.2 |
| labelSmall (eyebrow, UPPERCASE) | Figtree | 11 / 14 | SemiBold | 0.9 |
Rules: `fontFeatureSettings = "tnum"` on **every** style (numbers, timers, stats align). Long-form content may use a serif (Merriweather) **only** for reading content; UI never uses serif. Text on accent = `onPrimary`.

## 4. Shape, spacing, elevation, borders
| Token | Value |
|---|---|
| Shapes (Stream) | extraSmall 8 · small 12 · medium 18 · **large 24 (cards)** · extraLarge 32 |
| Buttons, segmented, filter pills, dock, search | full pill (`CircleShape`) |
| Icon chip | 40–44 dp square, radius 14–15, tone @ 14 % |
| Screen horizontal margin | **24 dp** (top-level), 16 dp (bars) |
| Vertical rhythm | 12 dp between cards, 24 dp top, section gap 6 dp + title |
| Card padding | 16 dp (12 dp for stat tiles, 20 dp for result slabs) |
| Min touch target | 44 dp (buttons 52 dp) |
| Elevation | None. Glass/black/light: 0. Opaque dark dock: shadow 10 dp. Depth comes from borders + glow. |
| Dividers | 1 dp `outlineVariant`; use sparingly |

## 5. Iconography
Rounded, 24 dp, 2 dp stroke, round caps. Lucide/Material Rounded style. Tint = `onSurface` (inactive), `onPrimary` (on accent), tone colour inside chips. Every icon has a content description or is decorative (null). Style option (setting): Rounded · Outlined · Filled · Sharp · Lucide. If no icon pack is available, draw dock icons with `Canvas` (see section 12.6).

## 6. Layout system
- **Top-level screen** = `LazyColumn`, `statusBarsPadding()`, margins 24 dp, bottom padding = dock height + gesture inset + 24 dp (`LocalDockInset`), 12 dp spacing, optional eyebrow + `headlineMedium` title + trailing action.
- **Secondary screen** = `BackBar` (round 44 dp back button on glass-highest + `headlineSmall` title + trailing) with **no dock**; primary action goes into an `ActionDock` (divider + 52 dp pill, secondary pill to its left).
- **Home** = glow + hero (section 9.1), then sections with `SectionHeader` (titleLarge + accent link).
- Root: `Box(Modifier.fillMaxSize().background(bg).glowBackdrop(primary, strength))`, system bars transparent, edge-to-edge, light status/nav icons on dark.
- Keyboard: `imePadding()` on forms; action dock stays above IME.
- Landscape/tablet: centre content, max width 640 dp for forms/lists.

## 7. Components (exact specs)
| Component | Spec |
|---|---|
| **Dock** (Stream) | Floating **icon-only circle-pill**, height 64, `navigationBarsPadding()` + 12 dp bottom margin, glass `containerLow`, 1 dp hairline, top-tint gradient `primary @16% → transparent` when glass. Items are 50 dp circles: active = `primary` fill + `onPrimary` icon (animate colour), inactive = plain `onSurface` icon. 5 destinations max (4 recommended). Count badge: coral pill at top-end, `onPrimary` 9 sp bold. |
| **Dock (Classic, optional)** | Rounded 26 dp bar, margins 12, height 70; active slot widens (weight 1.3) into `primaryContainer` pill with label; icon 24 + 11 sp label. |
| **HairlineCard / glass card** | Shape large (24), colour `surfaceContainerLow`, border per 2.4, padding 16, optional click with haptic tick. |
| **PillButton** | Height 52, full pill, horizontal padding 24, `titleMedium`. Filled = `primary`/`onPrimary`; Tonal = `primaryContainer`/`onPrimaryContainer`; Outlined = transparent + 1 dp `outlineVariant`, `onSurface`. Disabled = `surfaceContainerHighest` + `onSurfaceVariant`. |
| **RoundIconButton** | 44 dp circle, `surfaceContainerHighest`, icon `onSurface`. |
| **Segmented** | Track = pill, `surfaceContainerHighest`, padding 4; segments 44 dp high pills; selected = `primary` + `onPrimary`, others transparent + `onSurfaceVariant`; `labelLarge`. |
| **FilterPill** | 44 dp pill, 18 dp h-padding; selected `primary`/`onPrimary`, else `surfaceContainerHighest`/`onSurface`. |
| **Chip / TypeChip** | Full pill, tone @16 % + tone text, `labelSmall`/bold 11 sp; outline variant for neutral. |
| **IconChip / InitialsChip** | 40–44 dp, radius 14–15, tone @14 % (initials: 22 %→10 % gradient). |
| **StatTile** | Glass card, padding 12, value `titleLarge`, label `labelMedium` `onSurfaceVariant`. |
| **SectionHeader** | Row: `titleLarge` + optional accent `labelLarge` action (min height 32). |
| **NavRow** | Glass card, IconChip 44 + title (`titleMedium`) + meta (`bodyMedium`, muted) + 32 dp circle chevron. |
| **SwitchRow** | Min height 52, label `bodyLarge`, Switch checked track `primary`, thumb `onPrimary`. |
| **ProgressHairline / Ring** | Hairline 4 dp pill, track `outlineVariant`, fill `primary`. Ring 84 dp, stroke 7, round cap, content centred. |
| **Checkbox** | 24 dp, radius 8, filled `primary` + `onPrimary` check; off = 2 dp `onSurfaceVariant` border. |
| **Text field** | Outlined, radius 14–18, container glass/low, focus border `primary`, label `onSurfaceVariant`, cursor `primary`. |
| **Dropdown / dialog / bottom sheet** | Opaque `surfaceContainer(High)`, radius 24–28, never glass. |
| **Answer rail / choice row** | Height ≥60, radius 18, 1 dp border; Default container Low/outlineVariant; Selected `primaryContainer`/`primary`; Correct green @12 % + green border + check; Wrong coral @12 % + coral border + close. Letter badge 30 dp radius 10. |
| **ResultSlab** | Glass card padding 20: eyebrow label, value `headlineMedium` + unit, interpretation `labelLarge` coloured by band (Normal green · Warn amber · Critical coral), tiles row below. |
| **Hero** | See 9.1. |
| **Category tile** | 140 × 82–98, radius 24, tint bg + tint fg meta, title `titleMedium`. |
| **Poster card** | 224 wide, 126 high art (radius 24, tint or image), 5 dp accent progress strip bottom-left, title `titleSmall`, meta `bodySmall` muted. |
| **Dot pager** | 9 dp dots; active 30 dp wide `primary`, inactive `onSurface @25 %`. |
| **Badge** | Coral pill, `onPrimary` bold 9–10 sp, min 16 dp. |
| **Brand mark** | Rounded square (radius ≈ 23 % of size) in `primary` with `onPrimary` glyph. Keep the app's own mark simple, 2–3 shapes. |

## 8. Motion and haptics
- **Stagger**: item `i` fades in and rises 12 dp: delay `i × 40 ms` (cap index at 8), `tween(240)`. Reduce motion → show instantly.
- Dock/segmented/pill colour changes: `animateColorAsState` default spring/tween ≤200 ms.
- Screen transitions: fade-through 200 ms (no slides over the dock).
- Haptic tick on: tab change, selection, toggle, success. Success = long-press haptic, everything else = light tick. Toggle in Settings.
- Never animate numbers continuously; no looping decorative animation.

## 9. Screen recipes
### 9.1 Home (hero)
Full-bleed hero ≈ 372 dp tall over the glow. Top row (status-bar padded, 16 dp): left glass pill (44 dp, accent dot 10 dp + app name `titleMedium`), right `RoundIconButton`. Bottom-left (24 dp margins): eyebrow `labelLarge` muted ("greeting · date"), title `displaySmall` (max 2 lines), subtitle `bodyLarge` muted, **one** accent pill CTA (52 dp, icon + label) and an optional dot pager. Below: sections (category tiles row, poster/card rows, stat tiles, nav rows).
Compact variant (data-dense apps): hero shrinks to a header block: eyebrow, `headlineMedium` title with dropdown, one line of subtitle, CTA pills in a row; then day/segment control and the list.
### 9.2 List screen
Eyebrow + `headlineMedium` + trailing action; filter pills row (horizontal scroll); glass cards with stagger; empty state (section 10).
### 9.3 Detail / reader
BackBar, content on background (no card around long text), title `headlineSmall`, reading text 16/24 (sizes 16/18/27 for larger settings), `ActionDock` for the primary action.
### 9.4 Forms/editor
BackBar, grouped glass cards, outlined fields, pill choices; sticky bottom `ActionDock` (opaque background + hairline); inline validation text in coral under the field, success in green.
### 9.5 Settings
Sections with `SectionHeader`; `SwitchRow`s; Segmented for 2–4 choices; FilterPills or swatches for accent; theme: Dark / Black (/ Light); Glass on/off; Reduce motion; Haptics; Icon style; Reader size.
### 9.6 Dashboard/report
Hero stat (display size number) + StatTiles in a row; ProgressHairline per dimension; one insight card with coral/amber/green left tone dot; export as pill buttons.
### 9.7 Search
Pill search field (glass, 52 dp) pinned under the back bar; results as glass cards; highlighted match in `primary`.

## 10. Empty, loading, error states
Centered block (padding 32): app mark 68 dp, title `titleMedium`/18 bold, one muted sentence telling the user **what to do**, optional single pill CTA. Loading: app mark only (no spinner) for <1 s, skeleton glass cards beyond. Errors: coral text + retry pill; never dialogs for recoverable errors.

## 11. Accessibility
Contrast ≥ 4.5:1 for text (accent on `#0B0C0F` ≈ 15:1; `onPrimary` on accent ≈ 15:1). Targets ≥ 44 dp. Every icon button has a content description; the dock items use `Role.Tab`, pills `Role.RadioButton/Checkbox`, switches `Role.Switch`. Do not rely on colour alone (status chips carry text). Respect system font scale up to 200 %; no fixed-height text containers. Reduce motion and haptics settings are honoured.

## 12. Compose reference implementation (copy, then adapt names)
### 12.1 Gradle
`compose-bom 2024.10.01+`, `material3`, `activity-compose 1.9.x`, `core-ktx`, `lifecycle-viewmodel-compose`, Kotlin 2.0+ with `kotlin-plugin-compose`, `compileSdk 35`, `minSdk 24+`. Fonts in `res/font`. Window theme: parent `@android:style/Theme.Material.NoActionBar`, `windowBackground #0B0C0F`, transparent status/nav bars.
### 12.2 Activity
```kotlin
enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
setContent { AppTheme(settings) { App() } }
```
### 12.3 Theme
```kotlin
@Immutable data class Tones(val teal: Color, val violet: Color, val green: Color, val amber: Color, val rose: Color, val blue: Color)
val StreamDarkTones = Tones(Color(0xFF2DD4BF), Color(0xFFA78BFA), Color(0xFF4ADE80), Color(0xFFFBBF24), Color(0xFFFF6A4D), Color(0xFF60A5FA))
@Immutable data class Extras(val tones: Tones, val dock: Color, val dockBorder: Color, val isDark: Boolean, val glass: Boolean)
val LocalExtras = staticCompositionLocalOf<Extras> { error("AppTheme missing") }
val LocalDockInset = compositionLocalOf { 0.dp }
val LocalReducedMotion = staticCompositionLocalOf { false }
val StreamShapes = Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), RoundedCornerShape(18.dp), RoundedCornerShape(24.dp), RoundedCornerShape(32.dp))

private fun streamDark(a: Accent) = darkColorScheme(
  primary = a.darkPrimary, onPrimary = a.darkOnPrimary, primaryContainer = a.darkContainer, onPrimaryContainer = a.onDarkContainer,
  secondary = Color(0xFFB8BBA9), onSecondary = Color(0xFF1E2014),
  background = Color(0xFF0B0C0F), onBackground = Color(0xFFF5F1E8), surface = Color(0xFF0B0C0F), onSurface = Color(0xFFF5F1E8),
  surfaceVariant = Color(0xFF1C1F26), onSurfaceVariant = Color(0xFFA3A597), outline = Color(0xFF6E7068), outlineVariant = Color(0xFF262930),
  surfaceContainerLowest = Color(0xFF08090B), surfaceContainerLow = Color(0xFF14161B), surfaceContainer = Color(0xFF1A1D23),
  surfaceContainerHigh = Color(0xFF1C1F26), surfaceContainerHighest = Color(0xFF252830), error = Color(0xFFFF8A73))

private fun glassify(b: ColorScheme) = b.copy(
  surfaceContainerLowest = Color.Transparent, surfaceContainerLow = Color.White.copy(alpha = .07f),
  surfaceContainerHighest = Color.White.copy(alpha = .12f), outlineVariant = Color.White.copy(alpha = .16f))

fun Modifier.glowBackdrop(primary: Color, strength: Float): Modifier = drawBehind {
  val w = size.width; val h = size.height
  drawRect(Brush.radialGradient(listOf(primary.copy(alpha = .30f * strength), Color.Transparent), Offset(w * .12f, h * .06f), w * .95f))
  drawRect(Brush.radialGradient(listOf(Color(0xFF7B5CFF).copy(alpha = .26f * strength), Color.Transparent), Offset(w * .98f, h * .34f), w * .95f))
  drawRect(Brush.radialGradient(listOf(Color(0xFF00A6C8).copy(alpha = .20f * strength), Color.Transparent), Offset(w * .28f, h), w * 1.05f))
}

@Composable fun AppTheme(accent: Accent, glass: Boolean = true, content: @Composable () -> Unit) {
  val base = streamDark(accent); val scheme = if (glass) glassify(base) else base
  val extras = Extras(StreamDarkTones, if (glass) scheme.surfaceContainerLow else Color(0xFF101216), if (glass) scheme.outlineVariant else Color(0xFF262930), true, glass)
  CompositionLocalProvider(LocalExtras provides extras, LocalContentColor provides scheme.onSurface) {
    MaterialTheme(colorScheme = scheme, typography = StreamTypography, shapes = StreamShapes, content = content) }
}
```
`StreamTypography` = the table in section 3 using `Figtree`/`Display` `FontFamily`s and `fontFeatureSettings = "tnum"`.
### 12.4 Card border, tap, stagger
```kotlin
@Composable fun cardBorder(): BorderStroke = if (LocalExtras.current.glass)
  BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = .06f))))
  else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

@Composable fun Modifier.tap(role: Role = Role.Button, onClick: () -> Unit): Modifier {
  val h = LocalHapticFeedback.current
  return clickable(role = role) { h.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } }

@Composable fun Modifier.stagger(index: Int): Modifier {
  val reduced = LocalReducedMotion.current
  var shown by remember { mutableStateOf(reduced) }
  LaunchedEffect(reduced) { if (!reduced) { delay(minOf(index, 8) * 40L); shown = true } }
  val a by animateFloatAsState(if (shown || reduced) 1f else 0f, tween(if (reduced) 0 else 240), label = "stagger")
  return graphicsLayer { alpha = a; if (!reduced) translationY = (1 - a) * 12.dp.toPx() } }
```
### 12.5 Dock (Stream)
```kotlin
@Composable fun Dock(selected: Dest, badges: Map<Dest, Int>, onSelect: (Dest) -> Unit) {
  val x = LocalExtras.current; val cs = MaterialTheme.colorScheme
  Surface(Modifier.navigationBarsPadding().padding(bottom = 12.dp).height(64.dp), shape = CircleShape, color = x.dock, border = BorderStroke(1.dp, x.dockBorder)) {
    Row(Modifier.background(Brush.verticalGradient(listOf(cs.primary.copy(alpha = .16f), Color.Transparent))).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
      Dest.entries.forEach { d -> val on = d == selected
        val bg by animateColorAsState(if (on) cs.primary else Color.Transparent, label = "dock")
        Box(Modifier.size(50.dp).clip(CircleShape).background(bg).tap(Role.Tab) { onSelect(d) }, Alignment.Center) {
          DockIcon(d, if (on) cs.onPrimary else cs.onSurface)
          badges[d]?.takeIf { it > 0 }?.let { n -> Box(Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape).background(x.tones.rose).padding(horizontal = 5.dp)) { Text("$n", color = cs.onPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold) } } } } } } }
```
Place it in a `Box` overlay at `BottomCenter` of the root; give top-level screens `LocalDockInset = 64.dp + 12.dp + navBarInset`. Hide it entirely on secondary routes.
### 12.6 Pills
```kotlin
@Composable fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, tonal: Boolean = false) {
  val cs = MaterialTheme.colorScheme
  val (bg, fg) = when { tonal -> cs.primaryContainer to cs.onPrimaryContainer; filled -> cs.primary to cs.onPrimary; else -> Color.Transparent to cs.onSurface }
  Surface(onClick, modifier.height(52.dp), shape = CircleShape, color = bg, contentColor = fg, border = if (filled || tonal) null else BorderStroke(1.dp, cs.outlineVariant)) {
    Box(Modifier.padding(horizontal = 24.dp), Alignment.Center) { Text(text, style = MaterialTheme.typography.titleMedium) } } }
```
`Segmented`, `FilterPill`, `HairlineCard`, `IconChip`, `SectionHeader`, `NavRow`, `StatTile`, `ProgressHairline` follow the table in section 7 verbatim. No icon pack? Draw 24 dp dock icons with `Canvas` and a 2 dp round-cap `Stroke` (house outline, list with dots, tray, bars).
### 12.7 Top-level scaffold
```kotlin
@Composable fun TopLevelScreen(title: String, subtitle: String? = null, eyebrow: String? = null, trailing: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) =
  LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(24.dp, 24.dp, 24.dp, LocalDockInset.current + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Column { eyebrow?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      Text(title, style = MaterialTheme.typography.headlineMedium); subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }; trailing() } }
    content() }
```

## 13. Preview (optional but recommended)
Provide a single self-contained HTML mock using the same tokens: `--bg:#0b0c0f; --tx:#f5f1e8; --mu:#a3a597; --pr:#c7f24a; --on:#0b0c0f; --glass:rgba(255,255,255,.07); --glass2:rgba(255,255,255,.12); --edge:rgba(255,255,255,.16); --coral:#ff6a4d; --green:#4ade80; --amber:#fbbf24;` background = the three radial gradients from 2.5; cards `border-radius:24px`, pills `border-radius:999px`, dock 64 px circle-pill with 50 px circle items, fonts Figtree + Bricolage Grotesque (Google Fonts) with `font-variant-numeric: tabular-nums`.

## 14. Acceptance checklist
- [ ] Only one accent colour is used for interactive/selected state; identity colours appear only on small tiles/dots/chips.
- [ ] Amber appears only for warnings; coral only for attention/abnormal/critical; green only for OK.
- [ ] All buttons, segmented controls, filter chips, search and the dock are full pills/circles.
- [ ] Cards are 24 dp, glass (or flat on request) with the top-lit border; menus/dialogs are opaque.
- [ ] Titles use Bricolage, everything else Figtree, all numbers tabular.
- [ ] Top-level screens: glow backdrop, 24 dp margins, bottom inset = dock + gesture; secondary screens: back bar, **no dock**.
- [ ] Home has a hero (or compact hero) with exactly one accent CTA.
- [ ] Lists stagger in; Reduce motion disables all motion; haptic tick on every state change.
- [ ] Touch targets ≥ 44 dp, content descriptions on icon buttons, no colour-only status.
- [ ] Empty states exist for every list and tell the user what to do; no mock data ships in the app.
- [ ] Status bar/nav bar icons are light on dark; window background matches `background` (no flash).
- [ ] No raw hex colours or font families inside screen files.

## 15. Do / Don't
**Do** keep one hero CTA per screen · use tonal pills for secondary actions · keep copy short and imperative · show numbers large with a muted label · let the glow, not shadows, create depth.
**Don't** use gradients on buttons · put identity colours on large surfaces · use yellow as decoration · use serif in UI chrome · show the dock on secondary screens · stack more than 5 dock items · use dialogs for recoverable errors · hardcode sizes in screens.
