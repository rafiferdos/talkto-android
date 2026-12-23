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
  trace-signal: "#5CFFC8"
  signal-inverse: "inverseSurface on inverseOnSurface (n9 on n1)"
  tone-underlay-alpha: "0.40"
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
  search-line:
    textColor: "{colors.ink-8}"
    height: "56dp"
  note-strip:
    height: "56dp"
  horizon:
    backgroundColor: "{colors.ink-3}"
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
- One job for each font: the display face for heads, the text face for everything one reads or taps, mono for clocks, handwriting for the names on the notepad.
- Home is one recording: the strip of all notes at the top, and the orb coming up behind the horizon at the bottom.
- Frosted glass only on the top bar and, while a Tasks recording runs, the whole page behind it ("recording focus").
- Tone colours are the only saturated hues besides the accent.

## Colors

One nine-step cool neutral ramp per theme plus one accent and thirteen tone colours. Values live in `core/designsystem/.../Ink.kt` and `core/model/.../ToneStyle.kt`.

### Primary
- **Aurora Teal** (seed #1FBF9A): the default accent. It seeds a Material tonal scheme (TonalSpot) that supplies only the primary roles (primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary, surfaceTint). Used for active and live state: selected-row bar, pinned and check icons, drawer section titles. Six presets exist (Aurora, Violet #7B61FF, Rose #E0457B, Amber #E0A100, Ocean #1E7CE0, Forest #3F9B4F); dynamic colour from the wallpaper replaces the whole ink scheme only when the user turns it on.

### Neutral
- **Ink ramp, dark** (ink-0 #090A0E to ink-9 #E8EBF2): background and surface are ink-1; containers climb ink-0 (lowest), ink-2, ink-3, ink-4, ink-5 (highest); onSurface ink-9; onSurfaceVariant ink-8; outline ink-7; outlineVariant (the hairline) ink-6.
- **Paper ramp, light** (paper-0 #FFFFFF to paper-9 #14171E): background and surface paper-1; containers paper-0 (lowest), paper-2, paper-3, paper-4, paper-5; onSurface paper-9; onSurfaceVariant paper-8; outline paper-7; hairline paper-6.
- **Card over other apps** (#14161C at 78 % with the system blur, 97 % without it): the floating orb's card, the same in light and dark mode because it lies on somebody else's screen.
- AMOLED mode: background and surface go to pure black with containers at #0B0B0B, #111111, #191919, #222222 and surfaceBright #2A2A2A.

### Tertiary (tone colours)
Each tone is a solid background, with text chosen at build time as white or ink (#14171E-class ink, `ToneColors.INK`), whichever has the higher contrast; every pair was picked for 4.5:1.
- Angry #D92D2D, Shouting #C62020 (reds); Annoyed #F26B1D, Excitement #FF9A2E (oranges); Laughing #FFD43B, Rushed #FFBE3D (yellow, amber); Happy #34C77B (green); Disgusted #9BBF2E (olive); Sad #3B6FE0 (blue); Slow #4FC3F7 (sky); Fearful #7A5AE6 (violet); Surprised #E0509B (pink); Whispering #B9B4FF (lavender). Calm, no tone and unknown tones are plain.

### Project and label colours (0.8)
Nine named colours (grey, red, orange, yellow, green, teal, blue, purple, pink; `projectColor` in `TaskViewPages.kt`), chosen by the user. They are data, like the content palette: shown only as the 10dp dot beside a project or label name and in the colour picker, never as text, fill or status.

### Kinds of meeting lines (1.0)
Decision (green), Action (blue), Open question (violet), Key point (amber) and Marked by you (pink); values in `MeetingColours` (`MeetingParts.kt`). They appear only as a line's tint, its dot, a tick on the tape and the filter chips of a meeting.

### Named Rules
**The One Ramp Rule.** Every neutral comes from the nine-step ramp of the current theme (six themes since 0.7, see Themes). No stray greys, no cream, no pastel. User content colours (text colour and highlight in the editor) are data, not UI, and come from the content palette.
**The Live Signal Rule.** The accent marks live and active state only. It never decorates. One sanctioned exception: a theme preview tile shows that theme's default accent as an 8dp dot, because the accent is what the tile is previewing. A diff never uses the accent (insertion: `surfaceContainerHighest` fill and 2dp `onSurface` underline; deletion: strikethrough in `onSurfaceVariant`).
**The Tone Is Data Rule.** A tone colour appears only where a tone was heard (spine, sentence block, tone underlay in the editor, tone chip dot, the mini spine on a model that senses tone, orb tint). Never as decoration or as a status colour. Overdue tasks are not red: they use `signal-inverse`, a solid `inverseSurface` chip with `inverseOnSurface` text.

## Typography

**Display Font:** Bricolage Grotesque (variable weight 400 to 800, width 100, optical size 36)
**Body Font:** Roboto Flex (variable, opsz 14, weights 300 to 700; falls back to the system font for scripts it does not cover)
**Clock Font:** JetBrains Mono (400 to 600)

**Handwriting:** Caveat, with Atma for Bangla (`paper.written`)

**Character:** A wide, heavy display face over a plain variable text face. Since 1.1.1 each font has one job, so a font says what you are looking at.

| Font | Only for |
|---|---|
| Bricolage Grotesque | page titles, day names (also in the Notetaker), group titles, the big line on an empty page |
| Roboto Flex | everything else one reads or taps: notes, buttons, chips, labels, sizes, counts, dates, times of day and lengths in lists, speaker names, search |
| JetBrains Mono | a clock that runs and a place in a recording: the timer, the player, the times in a transcript |
| Caveat, Atma | a meeting's name, and the headings on a meeting's page and the recording page |

### Hierarchy
The Material 3 scale is kept at its default sizes with the families swapped in; sizes are never hand-picked per screen.
- **Display / Headline** (ExtraBold 800 on day heads and titles, headlineSmall 24sp): day heads (`DayHeader`), screen titles in the top bar, the drawer wordmark (headlineMedium 28sp).
- **Title** (titleLarge 22sp ExtraBold in Bricolage for group titles; titleMedium 16sp and titleSmall 14sp in Roboto Flex): `Group` titles on settings-like screens; row titles.
- **Body** (Roboto Flex 16, 14, 12sp): excerpts and descriptions.
- **Label** (Roboto Flex 14, 12, 11sp): buttons, chips.
- **Small facts** (bodySmall, labelSmall in Roboto Flex): counts, times of day, sizes, `#label` tags, the tone of a row. Small headings are labelLarge in normal letters, never tracked capitals.
- **Clock** (`clockStyle`, JetBrains Mono, 11 to 36sp).
- **Sentence** (Roboto Flex, caller-sized `textSize`, line height 1.18x; SemiBold in a tone block, Medium when plain, italic at 55% alpha while still being spoken): the live page, bubble and editor.

### Named Rules
**The Clock Rule (1.1.1).** Mono is only for `clockStyle`; the font itself is internal to `core:designsystem`, so a screen cannot pick it. Roboto Flex has equally wide digits, so columns of numbers line up without it. A time and a length in one row share one font.
**The Display Is For Heads Rule.** Bricolage Grotesque appears only on day heads, screen and group titles, never in body or controls.

## Layout

A single scrolling column on the phone, edge-to-edge with window insets: content scrolls under a glass top bar (padded by the measured bar height) and behind the horizon (padded by its height plus 24dp). The home feed is a ruled list grouped by day, with a running head in the top bar naming the span in view. Horizontal inset for rows and day heads is 20dp; take rows are 14dp top and bottom; the spine is 5dp wide with a 16dp gutter to the text; text column gap is 5dp. Day heads sit 22dp below the previous group and 6dp above their rows. Settings-like screens use `Group` blocks: 28dp above, hairline, 18dp to the title, 12dp below. Common steps seen in the build: 4, 6, 8, 10, 12, 14, 16, 20, 28dp. The top bar is 4dp horizontal and 6dp vertical padding around 48dp icon buttons; touch targets are 48dp or larger (the things on the horizon 64dp wide, the orb 80dp).

## Elevation & Depth

Flat and tonal. No shadows. Depth comes from the ink container steps and hairlines (outlineVariant, at 60% alpha for row dividers inset 40dp). The only blur in the system is the Haze glass.

### Named Rules
**The Glass Rule.** Frosted glass appears only on the top bar and in one moment, the Tasks recording. Below Android 12 Haze falls back to a plain scrim. The format bar is a flat `surfaceContainerHigh` pill with a 1dp `outlineVariant` hairline, not glass.
**The Rule Not The Card Rule.** Group rows with a hairline, never a card or elevation.

## Shapes

Tighter than Material defaults so ruled rows read as a log: extraSmall 4dp, small 8dp, medium 12dp, large 16dp, extraLarge 24dp. Circles (orb) are fully round. The tone spine segments are fully round capsules (radius = half width, 3dp gap, minimum 9dp tall). A tone block is a rounded rectangle at 0.55 of its text size. Row thumbnails are 10dp-rounded 64dp squares.

## Components

### Take row (NoteCard)
A ruled log row with no container. Start: 5dp tone spine (selected state swaps it for a primary bar, 2dp corners). Then a small line with the time and the tone, title or first line, a two-line excerpt, and `#label` tags. Optional 64dp thumbnail at the end. Hairline below, inset 40dp.

### Tone block (ToneSentence)
Two forms. **Solid** (below) on the live page, bubble, IME, history and `ToneParagraph`. **Underlay** in the editor lens only: the tone colour at `tone-underlay-alpha` (0.40, computed so every tone keeps 4.5:1 with `onSurface` text in all themes and modes: the maximum alpha is 0.46 dark and 0.73 light), `0.55em` radius, the user's own text colours kept, and the emoji marker at the span start at about 0.8 of the text size. Tone is drawn over the text layout and never written into `body_html`.

Solid tone background, text in the contrast-picked ink or white, SemiBold, with the tone's emoji offset up and out of the top-start corner (about 0.95 of the text size, content-described with the tone name). Entry is a spring pop from 92% scale with fade; reduced motion turns it into a fade. A calm sentence is plain Medium text.

### Top bar
Glass bar. Secondary screens (`TalktoScreen`): back arrow, display-face title (headlineSmall ExtraBold, one line), actions.

### Search and strip on Home (1.1.1, `HomeSearchBar`, `NoteStrip.kt`, `NoteTape`)
- **No box.** You write at 20sp straight on the ground, between the menu and the filters.
- **The strip** (56dp) is all notes as one recording: a round-ended stroke for each, in the order of the list, on a hairline that runs on to the right as empty tape does. Height is the logarithm of the note's length; the colour is the row's own (tone, or note colour), else neutral. Pinned notes and days stand apart. 7dp from stroke to stroke while there is room, then closer; under 3dp neighbours share one.
- **What you see is lit**, with an accent line under it. Dragging flies through the list, the day's name moves along in the display face where the search was, one haptic tick a day. When all notes fit on the screen everything is lit and nothing can be dragged.
- **Searching** sinks what does not match to dots; dragging then stops only at matches.
- **Filters** (chips, and the compact view) lie over the list, so it does not move. They stay while something is searched or filtered, and then the list begins below them.

### Horizon (1.1.1, `Horizon.kt`)
The bottom of Home: the edge of a planet, 40dp lower at the sides than in the middle whatever the width, with the orb (80dp) coming up behind it. The orb's three colours run along the edge and fade to a hairline. Dark: a lit night side with a soft double edge. Light: a white hill, the edge alone. The ground is solid and what scrolls behind the things fades out first.
On the edge stand drawn things, never stock icons, leaning with the curve, each with its name (labelMedium): the Notetaker's pad with rings, rules and the red margin; the task slip, a pen-drawn box holding the number for today (late ones included) or a tick when there is none; and, apart at the far right, a blank sheet with a folded corner and a plus. A touched thing lifts 5dp. Scrolling down lets the horizon set, scrolling up brings it back. No blur and no running animation.

### Orbs and waves
Five looks of our own (AGSL, `OrbShaders.kt`): Pearl (the default), Eclipse, Halo, Droplet, Ember; and seven from Mirage. All take the same three-colour palette, drift toward the current tone and swell with the voice. The waves behind the live page are drawn at a third of the screen's resolution, 60 times a second, with their dark shade in the same picture. Loops stop under reduced motion; a parked orb is a still picture.

### Rows, empty screens, opening
A list row has a coloured margin only when it has a colour or a tone; a voice note shows its length and a small waveform of the real recording. An empty screen says what to do and, on Tasks, gives three sentences to try. A note opens out of the row that was tapped and the live page out of the orb (scale from 80 %, spring 0.9 / 420); every other screen glides a tenth of its width.

### Icons
Lucide, 14 to 22dp, tinted onSurfaceVariant by default.

### Motion
Under 300ms for UI motion (rise 220ms, fade 150ms, exit 140ms, ease-out cubic-bezier(0.2, 0, 0, 1)); springs for what has weight (damping 0.8, stiffness 500); nothing grows from zero scale (pop starts at 92%); Material Expressive motion scheme, standard when animations are removed.

### Format bar, task row, model row, settings row (0.7)
Specified in `docs/design/0.7.md`. The format bar is a floating flat pill above the keyboard with grouped Lucide buttons (active = accent icon on a 16% accent container). A task row is a ruled row: 24dp neutral check circle, title, a meta line (due chip, `Bell`, `Repeat`, sub-task count, `p1` to `p3`, labels, deadline); done is neutral, never accent. A model row is a ruled row with three neutral meters (accuracy, speed, size, values in the text face; an unmeasured value shows "not measured", never a guess). A settings category is a ruled row with a 22dp Lucide icon, title, summary and chevron.

### Notetaker (1.0)
- **Coloured line:** the words of an important line sit on a tint of their kind (`MeetingColours.marker`: 26 % over the ground in dark, 30 % in light) with the kind's name and a 10dp dot above it, so colour is never the only sign. Text stays `onSurface`.
- **Speaker mark:** a 26dp neutral rounded square with the first letter of the name. Speakers have no colour: colour here means "what kind of line".
- **Tape:** one lane per speaker (neutral bars) under coloured ticks for the important lines, above the player. It is the page's map: drag or tap to go there.
- **Statement row:** body text, the time it was said in mono at the right; the whole row plays that moment.
- **Orb pill and card:** the pill slides out beside the floating orb ("Meeting detected", the running time, "The call ended"); a tap opens one blurred card (`blurCard`) with one accent button.

### Notepad (1.1, `Paper.kt`)
The Notetaker is a ruled pad. White sheet on a light desk, ink sheet on a darker desk; sheet, desk, rules and rings come from the theme's ramp, and the margin line is the one fixed red (`#E5484D` at 42 to 45 %). Wire rings and holes at the top (`Binding`), 58dp margin with times in mono 11sp, words from 68dp.
- **One line height.** `Paper.line` is 29sp and grows with the font size. Everything on the sheet is a whole number of lines high: text through `Modifier.ruled(paper)` (its baseline stands on the rule), anything else through `wholeLines` or `lines(paper, n)`. The rules are drawn once behind the list (`Modifier.notepad`), so one element of another height puts every line below it off the rules.
- **Two hands.** `paper.written(size)` is handwriting (Caveat, Atma for Bangla) for a meeting's name and the headings on its page, nothing else. `paper.printed(style)` puts any other style on the rules.
- **Search (1.1.1, `PaperSearch`):** two lines of the sheet with a pen-drawn magnifier in the margin; the rule under the words darkens while you write. What was found gets a neutral line of the pen (`penUnder`), never the highlighter, whose colours say what kind of line it is. A meeting found by something its row does not show, shows that sentence.
- **Pen marks.** Headings are underlined in the colour of their kind (`swash`), important lines are under a highlighter (`highlight`), actions have a hand-drawn box (`PenBox`).

### Voice ink (1.1, `scribble` in `ToneSentences.kt`)
While the words are not there yet, each sound of the voice is written as a stroke of handwriting on the card and the live page; when the words arrive they wipe over it from left to right in 320 ms (at once with reduced motion). It is drawn from the microphone level, never from made-up words.

## Themes (0.7)

`ThemeSettings.theme` picks one of six ramps (each a hue rotation of the Session ramp in OKLCH, same lightness and chroma step for step) plus a default accent (the six accent presets still override it). Dark ramps n0 to n9 (n1 is background and surface, n9 is onSurface):

| Theme | Hue | Default accent | n0 | n1 | n2 | n3 | n4 | n5 | n6 | n7 | n8 | n9 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Session | 270 | Aurora #1FBF9A | #090A0E | #0C0D12 | #12141A | #171A21 | #1E222B | #262B36 | #2B303C | #5E6579 | #9BA2B4 | #E8EBF2 |
| Harbour | 235 | Ocean #1E7CE0 | #070B0D | #090E11 | #0F1519 | #141B20 | #1A242A | #212D34 | #25323A | #546976 | #92A5B1 | #E5ECF1 |
| Moss | 150 | Forest #3F9B4F | #080B08 | #0A0F0B | #101611 | #151C17 | #1C251E | #242E25 | #28342A | #596B5C | #97A799 | #E7EDE8 |
| Plum | 305 | Violet #7B61FF | #0B090D | #0E0C11 | #151319 | #1C1820 | #242029 | #2D2834 | #332D3A | #6A6175 | #A69EB0 | #ECE9F1 |
| Ember | 55 | Amber #E0A100 | #0D0907 | #110C09 | #19130F | #201814 | #29201A | #342821 | #392D25 | #756154 | #B09E92 | #F1E9E5 |
| Rosewood | 10 | Rose #E0457B | #0E0909 | #120B0C | #191213 | #201718 | #2A1F20 | #352729 | #3B2C2D | #775E61 | #B39C9E | #F2E8E9 |

Light ramps (n0 to n9, n1 is background and surface, n9 is onSurface):

| Theme | n0 | n1 | n2 | n3 | n4 | n5 | n6 | n7 | n8 | n9 |
|---|---|---|---|---|---|---|---|---|---|---|
| Session | #FFFFFF | #F3F5F9 | #F8F9FC | #EEF0F5 | #E7EAF0 | #DFE3EA | #D3D8E2 | #7C8398 | #4F566A | #14171E |
| Harbour | #FFFFFF | #F1F6F8 | #F3FAFF | #ECF1F4 | #E5EBEF | #DDE4E9 | #CFDAE0 | #718795 | #445A67 | #11181D |
| Moss | #FFFFFF | #F2F6F3 | #F4FCF5 | #EDF1EE | #E6ECE7 | #DEE5DF | #D1DBD3 | #768A79 | #495C4D | #121914 |
| Plum | #FFFFFF | #F6F4F8 | #FBF8FF | #F1EFF4 | #EBE9EF | #E4E1E9 | #DAD6E0 | #887F94 | #5B5266 | #19151D |
| Ember | #FFFFFF | #F8F4F1 | #FFF8F3 | #F4EFEC | #EFE9E5 | #E9E1DC | #E0D6CF | #947F71 | #665245 | #1D1511 |
| Rosewood | #FFFFFF | #F9F3F4 | #FFF7F8 | #F5EEEF | #F0E8E9 | #EAE0E1 | #E1D4D6 | #967C7F | #684F52 | #1D1415 |

Measured: n9 on n1 is 16.2 to 16.5, n8 on n1 is 7.5 to 7.6 (dark) and 6.6 to 6.8 (light), n7 on n1 is at least 3.30, in every theme. Reproduce with `python scripts/theme-contrast-0.7.py`. These are design values; `Ink.kt` and `Theme.kt` change in P11.

### Content palette (editor text colour and highlight)
Red #C74B47, Orange #B65D02, Amber #956F05, Lime #618006, Green #00873C, Teal #088379, Sky #037FA1, Blue #2675D1, Indigo #6969D4, Violet #915DC5, Pink #B74F99, Rose #C54A6F. Each holds at least 4.18:1 on both the Session dark and light grounds, because a colour stored in `body_html` has to read in either theme. Highlights use the same hues at `tone-underlay-alpha` with square 2dp corners so they never read as a tone block.

### Trace icon
Launcher mark: dot `#F3F5F9` with two `trace-signal` (#5CFFC8) strokes (second at 45% opacity) on `orb-panel`, scaled 0.90 about its enclosing centre (56.25, 52.25) so it sits inside the 66dp safe circle. Spec in `docs/design/0.7.md` section 11.

## Do's and Don'ts

### Do:
- **Do** take every neutral from the theme's ramp through Material color roles (`surface`, `outlineVariant`, `onSurfaceVariant`); never hard-code a grey.
- **Do** separate rows with a hairline in `outlineVariant`.
- **Do** show any sentence with a known tone as a tone block with its emoji, and any voice row with a tone spine.
- **Do** use `clockStyle` for a running clock or a place in a recording, and the text face for every other number.
- **Do** keep touch targets at 48dp or larger and test both light and dark.
- **Do** honour reduced motion: springs become fades, shader loops stop.

### Don't:
- **Don't** put the accent on anything that is not live or active state.
- **Don't** use tone colours as decoration or status colours.
- **Don't** use cards, shadows or pastel fills for voice notes; the app refuses the Keep-style staggered pastel grid for the home feed.
- **Don't** apply glass anywhere except the top bar and the Tasks page's recording focus (blur 28dp under a 55% ink scrim while the orb is large and listening; the format bar is flat).
- **Don't** colour a task, a diff or a model meter: overdue, insertions and measures are neutral.
- **Don't** use the display face for body or controls, or hand-pick type sizes outside the Material scale.
