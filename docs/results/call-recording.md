# Can talkto record a call on the same phone? (1.0 phase 0, 2026-12-22, Redmi K50i, Android 16 custom ROM)

`tools/fakecall` behaves like a call app: `MODE_IN_COMMUNICATION`, the `VOICE_COMMUNICATION` microphone, and a voice on the loudspeaker. `MicProbeActivity` (debug) records at the same time. Numbers are the loudest sample in a second (0 to 32767) while the other voice plays.

| talkto records with | Call app's microphone | Level | Meaning |
|---|---|---:|---|
| no accessibility service | on | 0, `isClientSilenced` true | Android silences talkto |
| accessibility service, foreground service, `VOICE_RECOGNITION` | off | 7,500 to 12,500 | the other voice is loud and clear |
| the same, 16 kHz mono | on | 0 to 209 | not silenced, but the other voice is gone |
| back or bottom microphone, 16 kHz mono and 48 kHz stereo | on | 0 to 18 | the same |
| AAudio low latency ("fast input"), default, back and bottom | on | 0 to 45, once 295 | the same |

- Android gives talkto the microphone during a call when its accessibility service is on, as AOSP's `AudioPolicyService` says.
- This phone's audio hardware then removes the loudspeaker's voice for **every** app that is recording, so only the user's side can be heard.
- The start and the end of a call are noticed at once (`OnModeChangedListener`), with no permission.
- **Not known:** other phones (the X200), and real call apps that do not use `VOICE_COMMUNICATION`.
