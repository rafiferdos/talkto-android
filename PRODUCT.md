# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

(Native Android, Kotlin, Jetpack Compose, Material 3. Written without an interview: the user's brief answers the init questions and they asked not to be asked more. Facts marked *inferred* come from the desktop PRODUCT.md or the brief's wording and are open to correction.)

## Users

One person on one Android phone (a Vivo X200 running OriginOS; *inferred:* the same developer who uses the Windows app). They think out loud: they want a thought, a list or a message to exist the moment they say it, from the lock screen, a home-screen widget, a quick-settings tile or a keyboard key in any app. They also read their notes back, search them and tidy them in the Keep way. They glance at the phone, often one-handed, often walking or with the screen off.

## Product Purpose

talkto for Android is the phone version of the Windows app: a voice-first, Keep-style note taker whose speech-to-text runs entirely on the phone (KittenML multimodal.cpp over JNI) and also hears *how* something was said: emotion, delivery, emphasis, pauses and sounds like sighs. A voice note keeps its audio and its annotated transcript. A voice keyboard types dictation into any app. Success is measured, not claimed: transcription time and memory on the X200, screen-off recording that does not get killed, a keyboard that types into Chrome, WhatsApp and Messages, a smooth 500-note grid. The numbers go in REPORT.md.

## Positioning

Everything stays on the phone: no account, no cloud, no sync. Models are downloaded from inside the app (the APK ships none). The mechanism a neighbouring notes app cannot copy: tone-aware transcripts shown inline ("How it sounded"), from a model that runs offline.

## Operating Context

- The phone is the whole platform: OriginOS kills background work aggressively, so recording runs in a microphone foreground service, and the app guides the user through battery and background exemptions.
- A microphone foreground service cannot be started from the background (Android 14+), so the quick-settings tile and the widget open the app first.
- Entry points besides the launcher: quick-settings tile, home-screen widget, share target (text and images), the voice keyboard (IME) with a mic key and a key back to the normal keyboard.
- Data lives in one SQLite file plus relative-path images and audio. Its tables and values follow the desktop's schema (notes, note_items, labels, note_labels, note_images, dictations, words) so a future sync needs no schema change.
- Speech models are large (Kitten Tiny about 355 MB, Small about 611 MB, Medium about 1.46 GB) and only Small and Medium sense tone.

## Capabilities and Constraints

- Notes: masonry grid and list view, 12 pastel colours (light and dark), text and checklists (ticked items move to "Completed"), images (gallery, camera, share), pin, archive, trash (emptied after 7 days) with undo, labels, search and filters (lists, images, voice), multi-select with batch actions, duplicate, copy text, Markdown export to a chosen folder (an Obsidian vault), drag to reorder.
- Voice: record button creates a voice note with text and playable audio; "How it sounded" view (tinted words, bold emphasis, pause and sound marks, tone chips, accent); an orb that reacts to the voice and is tinted by tone; dictation history with audio, "Save as note" and a find-and-replace word list.
- Models page: download, switch and remove; sizes shown; the same models as the desktop as far as they run on Android.
- Settings: theme (system, light, dark, AMOLED, dynamic colour, accent presets), language (English or auto), optional AI cleanup through an OpenAI-compatible API (off by default), Markdown export folder.
- Language is English by default; other languages only where a downloaded model supports them.
- Recording limit 10 minutes; clips under 300 ms are ignored.
- Not in this version: reminders, sync, sharing or collaboration, the Accessibility floating bubble.
- Undecided: whether Parakeet, Qwen3 ASR and Whisper Turbo ship (each must first transcribe on the X200); tablet two-pane layout depth.

## Brand Commitments

Name: talkto (lowercase). Match the desktop identity (pastel cards, the glass orb on an ink panel `#14161C`, an aurora-teal accent) while feeling fully Android: Material You dynamic colour with a static fallback, light, dark and an AMOLED option, preset accents, edge-to-edge, predictive back, haptics on record start and stop, smooth at 120 Hz. The user named the design principles of tastemaker, impeccable and emil as the standard, translated to Compose and Material components (no web code).

## Evidence on Hand

- Desktop app: `D:\dev\personal\desktop\talkto` (code, `REPORT.md` with real measurements, `PRODUCT.md`, `DESIGN.md`, 144 unit tests, fixtures `tts-10s.wav`, `tts-60s.wav` and reference texts).
- Engine facts and a first arm64 build: `docs/results/m1-engine-spike.md`. Phone numbers are **not yet measured**: the X200 was not connected; no phone figure may be quoted until it is.
- No real human-voice recording, no user testimonials, no brand assets beyond the desktop app icon. Do not fabricate any.

## Product Principles

1. Voice first: starting a recording is one gesture from anywhere on the phone, and stopping is just as easy.
2. Local first: nothing leaves the phone except what the user switches on (model downloads, optional AI cleanup).
3. Show the truth: real state (listening, transcribing, saved, failed) and real tone, not decoration.
4. Survive the phone: never lose a recording to the system killing the app; say plainly when the system must be asked for permission.
5. Native over imitation: Material and Android conventions first, the desktop identity carried by colour and the orb, not by copying Windows chrome.

## Accessibility & Inclusion

TalkBack labels on every control (including the orb state), font scale up to 1.3 without clipping, reduced motion (animator duration scale 0) collapses springs to fades and freezes the orb, 48 dp touch targets, primary and secondary text at least 4.5:1 on all 12 note colours in light and dark (enforced by a unit test), haptics never the only signal.
