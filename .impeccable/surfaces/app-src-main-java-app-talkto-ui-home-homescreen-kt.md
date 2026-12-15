---
version: 1
slug: "app-src-main-java-app-talkto-ui-home-homescreen-kt"
primary_target: "app/src/main/java/app/talkto/ui/home/HomeScreen.kt"
related_targets: []
---

# Surface brief: talkto for Android (whole app)

Scope: every screen (home, editor, live, history, words, labels, models, settings, onboarding). Mode: Operate.
Audience: one person who thinks out loud, reads notes back, one-handed, often in a dim room. Job: capture by voice, find and tidy later.
Constraints: Material 3 components and navigation stay standard; the world lends type, palette, density and one signature move only.

## Direction contract
THESIS: A voice note is a *take* in a late-night session log. The app refuses the Google Keep arrangement (pastel cards in a staggered grid) and the generic Material list; it reads as an ordered, ruled log of takes with the mood of each take drawn on its edge.
OWN-WORLD: Dark-first ink ground, a tinted nine-step neutral ramp (no stray greys, no cream, no pastel), hairline rules instead of card elevation, tabular numerals for take numbers and durations, a wide heavy display face for day heads (Roboto Flex wdth/wght axes) over Roboto Flex text. One signal colour, LED teal, only for live and active state; the only other saturated colours are the tone colours (red anger, yellow laughing ...). Frosted glass (Haze) only on the top bar and the floating dock.
STORY: The user sees at a glance what they said, when, and how it sounded; one tap on the orb records; the live overlay and the editor show the same tone sentences with emoji, so the mood language is learned once.
FIRST VIEWPORT: A top bar with a running head that names the span in view ("Today, 15 Dec" to the last visible day), a pill search with filter chips, then a ruled feed grouped by day. Each row: a 4 dp tone tape on the left edge (one segment per sentence, coloured by tone, plain neutral for calm and for text notes, note colour for coloured notes), tabular take number and time, title or first line, two-line excerpt, duration and labels as quiet text. Bottom: a floating glass dock with text, list and image actions and the Strands orb as the single primary action.
FORM: Candidate 7 of my grounded list: the recording-session take log (track sheet, tape-op colour marking); form position 7 of 7. seed:6d911eb6492981f7. Signature move: the tone tape on every voice row, and the same tone blocks with emoji everywhere a sentence appears. Challenger raises: lexicon (running head names the first and last day in view), exposure record (tonal neutrals only from one nine-step ramp), star atlas (tape segment width follows sentence length, intensity from emphasis).
FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
