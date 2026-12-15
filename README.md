# talkto for Android

Voice-first notes with fully local speech-to-text that also hears how you said it. No account, no cloud, no sync. See `REPORT.md` for what works and what is untested, `docs/plans/` for the plan.

**Install:** download the APK from the latest GitHub release and open it on an ARM64 Android 10+ phone (allow "install unknown apps" for your browser). Open **Models**, download Kitten Small (about 583 MB), then use the mic button. Speech needs a phone with ARMv8.2 dot-product and FP16 (most phones from 2019 on).

## 0.3: speak and watch
Starting a voice note opens a full-screen page: waves behind you, your words appearing as you speak in very big type, coloured by the tone the model hears (red for anger, yellow for laughing...). A floating Strands bubble (Settings, "Floating bubble") starts a note from any app; a home-screen widget, a launcher shortcut and the Quick Settings tile do the same. Tone colours need the Small or Medium model.

