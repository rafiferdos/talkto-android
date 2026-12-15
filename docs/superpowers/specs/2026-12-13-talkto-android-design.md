# talkto for Android: design spec

The spec is the user's brief (voice-first Keep-style notes with local speech-to-text and tone sensing, the phone version of the Windows app). The approved design is `docs/plans/2026-12-13-talkto-android.md`; this file only records what is fixed so nobody has to re-derive it.

## Fixed by the user
- Kotlin, Jetpack Compose, Material 3 (Expressive where stable), MVVM, Coroutines/Flow, Hilt, Room, DataStore, Navigation Compose, Coil.
- Speech: KittenML multimodal.cpp built for arm64-v8a with the NDK, called through JNI. Models are downloaded in the app, never bundled.
- Everything stays on the phone: no account, cloud or sync. Optional AI cleanup (OpenAI-compatible API) is off by default.
- Out of scope: reminders, sync, sharing/collaboration, the Accessibility floating bubble.
- Never use or suggest WSL or Ubuntu.

## Chosen in the plan
- applicationId `app.talkto` (debug `app.talkto.debug`), minSdk 29, target/compile 36, arm64-v8a only.
- Data model = desktop schema 2 plus `uid`, `sort_order`, `rev` on notes, relative file paths, an interchange JSON for a later sync.
- Voice notes record in a microphone foreground service; the tile and widget open the activity first (Android's while-in-use rule).

## Proof
Every milestone has an exit test with measured numbers (plan section 9). Speech timings and RAM come from the Vivo X200; the emulator uses a fake engine. `REPORT.md` lists what was not tested.
