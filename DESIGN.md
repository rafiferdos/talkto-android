---
name: talkto
description: A late-night recording-session log for voice notes. Ink ground, hairline rules, and the mood of every take drawn in its tone colour.
colors:
  ink-0: "#090A0E"
  ink-1: "#0C0D12"
  ink-2: "#12141A"
  ink-3: "#171A21"
  ink-4: "#1E222B"
  ink-5: "#262B36"
  ink-6: "#2B303C"
  ink-7: "#5E6579"
  ink-8: "#9BA2B4"
  ink-9: "#E8EBF2"
  paper-0: "#FFFFFF"
  paper-1: "#F3F5F9"
  paper-2: "#F8F9FC"
  paper-3: "#EEF0F5"
  paper-4: "#E7EAF0"
  paper-5: "#DFE3EA"
  paper-6: "#D3D8E2"
  paper-7: "#7C8398"
  paper-8: "#4F566A"
  paper-9: "#14171E"
  accent-seed: "#1FBF9A"
  orb-panel: "#14161C"
  tone-angry: "#D92D2D"
  tone-shouting: "#C62020"
  tone-annoyed: "#F26B1D"
  tone-laughing: "#FFD43B"
  tone-happy: "#34C77B"
  tone-excitement: "#FF9A2E"
  tone-surprised: "#E0509B"
  tone-sad: "#3B6FE0"
  tone-fearful: "#7A5AE6"
  tone-disgusted: "#9BBF2E"
  tone-whispering: "#B9B4FF"
  tone-rushed: "#FFBE3D"
  tone-slow: "#4FC3F7"
typography:
  display:
    fontFamily: "Bricolage Grotesque, sans-serif"
    fontSize: "36sp"
    fontWeight: 800
    lineHeight: "44sp"
  headline:
    fontFamily: "Bricolage Grotesque, sans-serif"
    fontSize: "24sp"
    fontWeight: 800
    lineHeight: "32sp"
  title:
    fontFamily: "Roboto Flex, sans-serif"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "24sp"
  body:
    fontFamily: "Roboto Flex, sans-serif"
    fontSize: "14sp"
    fontWeight: 400
    lineHeight: "20sp"
  label:
    fontFamily: "Roboto Flex, sans-serif"
    fontSize: "12sp"
    fontWeight: 500
    lineHeight: "16sp"
  data:
    fontFamily: "JetBrains Mono, monospace"
    fontSize: "12sp"
    fontWeight: 400
rounded:
  xs: "4dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "24dp"
  full: "50%"
spacing:
  xs: "4dp"
  sm: "8dp"
  md: "16dp"
  row-inset: "20dp"
  group-top: "28dp"
components:
  take-row:
    backgroundColor: "{colors.ink-1}"
    textColor: "{colors.ink-9}"
    padding: "14dp 20dp"
  tone-block:
    textColor: "{colors.paper-9}"
    rounded: "0.55em"
    padding: "0.28em 0.45em"
  search-pill:
    backgroundColor: "{colors.ink-4}"
    textColor: "{colors.ink-8}"
    rounded: "{rounded.full}"
    height: "56dp"
  dock:
    backgroundColor: "{colors.ink-1}"
    rounded: "{rounded.full}"
    padding: "8dp"
---

# Design System: talkto

## Overview

**Creative North Star: "The Session Log"**

A voice note is a take in a late-night recording session. The app reads as an ordered, ruled log of takes with the mood of each take drawn on its edge, not as pastel cards in a staggered grid. It is dark-first: a cool ink ground, hairline rules between rows, no card elevation. Material 3 supplies structure, navigation and components; the world lends only type, palette, density and one signature.

The signature is the tone: a 5dp tape (the tone spine) on the start edge of every voice row, one stretch per tone in spoken order, and the same solid tone block with an emoji hanging off its top-start corner wherever a sentence is shown (live page, bubble overlay, editor). The mood language is learned once and reused everywhere.

Saturated colour is scarce on purpose. Outside the tone colours and the single accent, everything is one tinted neutral ramp.

**Key Characteristics:**
- Dark-first, light as a full paired scheme (cool paper), AMOLED and dynamic colour as options.
- Hairlines (outlineVariant) instead of cards or shadows.
- Heavy wide display face for day heads and screen titles, neutral variable text face for everything else, mono for data.
- Frosted glass only on the top bar and the floating dock.
- Tone colours are the only saturated hues besides the accent.

## Colors

One nine-step cool neutral ramp per theme plus one accent and thirteen tone colours. Values live in `core/designsystem/.../Ink.kt` and `core/model/.../ToneStyle.kt`.

### Primary
- **Aurora Teal** (seed #1FBF9A): the default accent. It seeds a Material tonal scheme (TonalSpot) that supplies only the primary roles (primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary, surfaceTint). Used for active and live state: selected-row bar, pinned and check icons, drawer section titles. Six presets exist (Aurora, Violet #7B61FF, Rose #E0457B, Amber #E0A100, Ocean #1E7CE0, Forest #3F9B4F); dynamic colour from the wallpaper replaces the whole ink scheme only when the user turns it on.

### Neutral
- **Ink ramp, dark** (ink-0 #090A0E to ink-9 #E8EBF2): background and surface are ink-1; containers climb ink-0 (lowest), ink-2, ink-3, ink-4, ink-5 (highest); onSurface ink-9; onSurfaceVariant ink-8; outline ink-7; outlineVariant (the hairline) ink-6.
- **Paper ramp, light** (paper-0 #FFFFFF to paper-9 #14171E): background and surface paper-1; containers paper-0 (lowest), paper-2, paper-3, paper-4, paper-5; onSurface paper-9; onSurfaceVariant paper-8; outline paper-7; hairline paper-6.
- **Orb Panel** (#14161C): the inner disc of the Strands orb, carried over from the desktop identity.
- AMOLED mode: background and surface go to pure black with containers at #0B0B0B, #111111, #191919, #222222 and surfaceBright #2A2A2A.

### Tertiary (tone colours)
Each tone is a solid background, with text chosen at build time as white or ink (#14171E-class ink, `ToneColors.INK`), whichever has the higher contrast; every pair was picked for 4.5:1.
- Angry #D92D2D, Shouting #C62020 (reds); Annoyed #F26B1D, Excitement #FF9A2E (oranges); Laughing #FFD43B, Rushed #FFBE3D (yellow, amber); Happy #34C77B (green); Disgusted #9BBF2E (olive); Sad #3B6FE0 (blue); Slow #4FC3F7 (sky); Fearful #7A5AE6 (violet); Surprised #E0509B (pink); Whispering #B9B4FF (lavender). Calm, no tone and unknown tones are plain.

### Named Rules
**The One Ramp Rule.** Every neutral comes from the nine-step ramp of the current theme. No stray greys, no cream, no pastel.
**The Live Signal Rule.** The accent marks live and active state only. It never decorates.
**The Tone Is Data Rule.** A tone colour appears only where a tone was heard (spine, sentence block, tone chip dot, orb tint). Never as decoration or as a status colour.

## Typography

**Display Font:** Bricolage Grotesque (variable weight 400 to 800, width 100, optical size 36)
**Body Font:** Roboto Flex (variable, opsz 14, weights 300 to 700; falls back to the system font for scripts it does not cover)
**Label/Mono Font:** JetBrains Mono (400 to 600, tabular digits)

**Character:** A wide, heavy display face over a plain variable text face; the mono marks everything that is a measurement, so numbers line up like a track sheet.

### Hierarchy
The Material 3 scale is kept at its default sizes with the families swapped in; sizes are never hand-picked per screen.
- **Display / Headline** (ExtraBold 800 on day heads and titles, headlineSmall 24sp): day heads (`DayHeader`), screen titles in the top bar, the drawer wordmark (headlineMedium 28sp).
- **Title** (titleLarge 22sp ExtraBold in Bricolage for group titles; titleMedium 16sp and titleSmall 14sp in Roboto Flex): `Group` titles on settings-like screens; row titles.
- **Body** (Roboto Flex 16, 14, 12sp): excerpts and descriptions.
- **Label** (Roboto Flex 14, 12, 11sp): buttons, chips.
- **Data** (JetBrains Mono 11 to 15sp): take counts (`%02d`, 13sp), times (12sp), `#label` tags (12 to 15sp), uppercase tone tag on a row (11sp, 0.6sp tracking).
- **Sentence** (Roboto Flex, caller-sized `textSize`, line height 1.18x; SemiBold in a tone block, Medium when plain, italic at 55% alpha while still being spoken): the live page, bubble and editor.

### Named Rules
**The Mono For Measures Rule.** Times, durations, counts and label tags use JetBrains Mono. Prose never does.
**The Display Is For Heads Rule.** Bricolage Grotesque appears only on day heads, screen and group titles, never in body or controls.

## Layout

A single scrolling column on the phone, edge-to-edge with window insets: content scrolls under a glass top bar (padded by the measured bar height) and above a floating dock (padded by the dock height plus 40dp). The home feed is a ruled list grouped by day, with a running head in the top bar naming the span in view. Horizontal inset for rows and day heads is 20dp; take rows are 14dp top and bottom; the spine is 5dp wide with a 16dp gutter to the text; text column gap is 5dp. Day heads sit 22dp below the previous group and 6dp above their rows. Settings-like screens use `Group` blocks: 28dp above, hairline, 18dp to the title, 12dp below. Common steps seen in the build: 4, 6, 8, 10, 12, 14, 16, 20, 28dp. The top bar is 4dp horizontal and 6dp vertical padding around 48dp icon buttons; touch targets are 48dp or larger (dock icons 52dp, orb 64dp).

## Elevation & Depth

Flat and tonal. No shadows. Depth comes from the ink container steps and hairlines (outlineVariant, at 60% alpha for row dividers inset 40dp). The only blur in the system is the Haze glass on exactly two surfaces.

### Named Rules
**The Two Glass Rule.** Frosted glass appears only on the top bar (blur 22dp, surface tint 72%) and the floating dock (blur 22dp, tint 55%, 1dp hairline border), both with noise 0.035. Below Android 12 Haze falls back to a plain scrim.
**The Rule Not The Card Rule.** Group rows with a hairline, never a card or elevation.

## Shapes

Tighter than Material defaults so ruled rows read as a log: extraSmall 4dp, small 8dp, medium 12dp, large 16dp, extraLarge 24dp. Pills and circles (search, dock, orb) are fully round. The tone spine segments are fully round capsules (radius = half width, 3dp gap, minimum 9dp tall). A tone block is a rounded rectangle at 0.55 of its text size. Row thumbnails are 10dp-rounded 64dp squares.

## Components

### Take row (NoteCard)
A ruled log row with no container. Start: 5dp tone spine (selected state swaps it for a primary bar, 2dp corners). Then a mono time and tone tag line, title or first line, a two-line excerpt, and `#label` tags in mono. Optional 64dp thumbnail at the end. Hairline below, inset 40dp.

### Tone block (ToneSentence)
Solid tone background, text in the contrast-picked ink or white, SemiBold, with the tone's emoji offset up and out of the top-start corner (about 0.95 of the text size, content-described with the tone name). Entry is a spring pop from 92% scale with fade; reduced motion turns it into a fade. A calm sentence is plain Medium text.

### Top bar
Glass bar. Home: menu button, 56dp pill search (surfaceContainerHigh at 85%), list-view toggle, filter chips below (Material FilterChip; tone chips carry a 10dp tone dot). Secondary screens (`TalktoScreen`): back arrow, display-face title (headlineSmall ExtraBold, one line), actions, and a hairline underneath.

### Dock
A floating glass pill at the bottom: text-note and list-note icon buttons (52dp, 22dp Lucide icons) flanking the 64dp Strands orb, which is the single primary action (record). 8dp padding, 6dp between items.

### Strands orb and waves
Signature shaders (AGSL ports of the desktop's Strands): a drifting three-colour palette tinted toward the current tone, inside a #14161C disc with a sweep-gradient ring. Shader loops stop under reduced motion; a parked orb is a still picture.

### Icons
Lucide, 14 to 22dp, tinted onSurfaceVariant by default.

### Motion
Under 300ms for UI motion (rise 220ms, fade 150ms, exit 140ms, ease-out cubic-bezier(0.2, 0, 0, 1)); springs for what has weight (damping 0.8, stiffness 500); nothing grows from zero scale (pop starts at 92%); Material Expressive motion scheme, standard when animations are removed.

## Do's and Don'ts

### Do:
- **Do** take every neutral from the theme's ramp through Material color roles (`surface`, `outlineVariant`, `onSurfaceVariant`); never hard-code a grey.
- **Do** separate rows with a hairline in `outlineVariant`.
- **Do** show any sentence with a known tone as a tone block with its emoji, and any voice row with a tone spine.
- **Do** set times, durations, counts and label tags in JetBrains Mono.
- **Do** keep touch targets at 48dp or larger and test both light and dark.
- **Do** honour reduced motion: springs become fades, shader loops stop.

### Don't:
- **Don't** put the accent on anything that is not live or active state.
- **Don't** use tone colours as decoration or status colours.
- **Don't** use cards, shadows or pastel fills for voice notes; the app refuses the Keep-style staggered pastel grid for the home feed.
- **Don't** apply glass anywhere except the top bar and the dock.
- **Don't** use the display face for body or controls, or hand-pick type sizes outside the Material scale.
