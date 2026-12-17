# Task extraction eval

40 utterances (25 English, 15 Bangla), clock fixed at Wednesday 2026-12-16 10:00 Asia/Dhaka. Server: `http://127.0.0.1:8080/v1`. Plain reader = no model (rules only); a model row = the app's prompt, checks and fallback with that model.

| Reader | Utterances | Task count | Reminders | Titles | Times | Repeats | Model answer used | Reminders nobody asked for |
|---|---|---|---|---|---|---|---|---|
| plain reader | 40 | 92.5% | 100.0% | 97.7% | 100.0% | 100.0% | n/a | 0 |
| granite-4.0-h-tiny-Q4_K_M | 40 | 92.5% | 92.5% | 86.4% | 93.2% | 100.0% | 28/40 | 0 |
| LFM2-8B-A1B-Q4_K_M | 40 | 85.0% | 87.5% | 68.2% | 93.2% | 100.0% | 21/40 | 0 |
| OLMoE-1B-7B-0125-Instruct-Q4_K_M | 40 | 90.0% | 97.5% | 77.3% | 97.7% | 100.0% | 23/40 | 0 |
| Qwen3-1.7B-Q8_0 | 40 | 90.0% | 97.5% | 93.2% | 90.9% | 100.0% | 22/40 | 0 |

## granite-4.0-h-tiny-Q4_K_M

```
[e01] reminders: wanted 1, got 0
[e03] title: wanted "Take my medicine", got "Take medicine"
[e10] reminders: wanted 1, got 0
[e10] title: wanted "Wake up", got "Set alarm for 6 am"
[e11] title: wanted "Call my sister", got "Call sister"
[e15] title: wanted "Renew the passport", got "Renew passport"
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] title: wanted "Book a table for two", got "Book a table for two at 7 pm tomorrow"
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] time of "Pick up the parcel": wanted null, got 2026-12-16T21:00
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
```


## LFM2-8B-A1B-Q4_K_M

```
[e01] count: wanted 2, got 1: [Buy milk tomorrow]
[e01] reminders: wanted 1, got 0
[e01] title: wanted "Buy milk", got "Buy milk tomorrow"
[e01] title: wanted "Call mom", got "null"
[e01] time of "Call mom": wanted 2026-12-16T18:00, got null
[e03] title: wanted "Take my medicine", got "Take medicine"
[e07] title: wanted "Pick up the kids", got "Pick up the kids at 3 pm today"
[e08] title: wanted "Book the flight", got "Book flight for December 24"
[e13] count: wanted 2, got 1: [Buy eggs and bread]
[e13] title: wanted "Buy eggs", got "Buy eggs and bread"
[e13] title: wanted "Buy bread", got "null"
[e20] count: wanted 0, got 1: [Enjoy the nice weather]
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] time of "Pick up the parcel": wanted null, got 2026-12-16T21:00
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b01] reminders: wanted 1, got 0
[b01] title: wanted "ডাক্তারের কাছে যেতে", got "ডাক্তারের কাছে যেতে হবে"
[b02] title: wanted "দুধ কিনতে", got "আজ রাতে দুধ কিনতে হবে"
[b08] count: wanted 1, got 2: [দুধ, ডিম কিনতে]
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ"
[b09] reminders: wanted 1, got 0
[b09] title: wanted "ওষুধ খেতে", got "রাত ১১টায় ওষুধ খেতে হবে"
[b10] title: wanted "বিদ্যুৎ বিল দিতে", got "বিদ্যুত বিল দিতে"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
[b14] reminders: wanted 1, got 0
[b14] title: wanted "Ammu ke phone korte", got "Aj raat 9 tay mone koriye dio ammu ke phone korte hobe"
```


## OLMoE-1B-7B-0125-Instruct-Q4_K_M

```
[e08] title: wanted "Book the flight", got "Book the flight for Dec 24"
[e10] reminders: wanted 1, got 0
[e10] title: wanted "Wake up", got "Set an alarm for 6 am"
[e13] count: wanted 2, got 1: [Buy eggs and bread]
[e13] title: wanted "Buy eggs", got "Buy eggs and bread"
[e13] title: wanted "Buy bread", got "null"
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[b03] title: wanted "বন্ধুর সাথে দেখা করতে", got "পরশু বিকেল ৪টায় বন্ধুর সাথে দেখা"
[b04] title: wanted "ব্যায়াম করতে", got "প্রতিদিন সকাল ৭টায় ব্যায়াম করতে হবে"
[b05] title: wanted "অফিসের রিপোর্ট জমা দিতে", got "সোমবার অফিসের রিপোর্ট জমা দিতে হবে"
[b08] count: wanted 1, got 2: [দুধ, ডিম কিনতে]
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ"
[b09] title: wanted "ওষুধ খেতে", got "রাত ১১টায় ওষুধ খেতে"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
[b12] title: wanted "ঘর পরিষ্কার করতে", got "ঘর পরিষ্কার"
```


## Qwen3-1.7B-Q8_0

```
[e08] title: wanted "Book the flight", got "Book the flight for Dec 24"
[e17] time of "Write the blog post": wanted 2026-12-17T17:00, got 2026-12-17
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] time of "Pick up the parcel": wanted null, got 2026-12-16T21:00
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b08] count: wanted 1, got 2: [দুধ, ডিম কিনতে]
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
```

