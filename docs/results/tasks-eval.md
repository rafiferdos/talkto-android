# Task extraction eval

40 utterances (25 English, 15 Bangla), clock fixed at Wednesday 2026-12-16 10:00 Asia/Dhaka. Server: `http://localhost:11434`. Plain reader = no model (rules only); a model row = the app's prompt, checks and fallback with that model.

| Reader | Utterances | Task count | Reminders | Titles | Times | Repeats | Model answer used | Reminders nobody asked for |
|---|---|---|---|---|---|---|---|---|
| plain reader | 40 | 92.5% | 100.0% | 97.7% | 100.0% | 100.0% | n/a | 0 |
| qwen3:0.6b | 40 | 90.0% | 97.5% | 77.3% | 86.4% | 100.0% | 27/40 | 0 |
| qwen3:1.7b | 40 | 90.0% | 95.0% | 86.4% | 86.4% | 100.0% | 29/40 | 0 |
| gemma3:1b | 40 | 90.0% | 90.0% | 68.2% | 81.8% | 100.0% | 31/40 | 0 |
| llama3.2:1b | 40 | 92.5% | 95.0% | 86.4% | 93.2% | 100.0% | 18/40 | 0 |

## qwen3:0.6b

```
[e04] title: wanted "Call the dentist", got "Call the dentist tomorrow morning"
[e08] time of "Email the invoice to Karim": wanted null, got 2026-12-24
[e14] time of "Meet Rahim": wanted 2026-12-16T12:00, got null
[e17] title: wanted "Write the blog post", got "Write the blog post tomorrow"
[e17] time of "Write the blog post": wanted 2026-12-17T17:00, got 2026-12-17
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] count: wanted 1, got 2: [Book a table for two, At 7 pm]
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] time of "Pick up the parcel": wanted null, got 2026-12-16T21:00
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b02] title: wanted "দুধ কিনতে", got "আজ রাতে দুধ কিনতে হবে"
[b03] title: wanted "বন্ধুর সাথে দেখা করতে", got "আমাকে পরশু বিকেল ৪টায় বন্ধুর সাথে দেখা করতে হবে"
[b04] title: wanted "ব্যায়াম করতে", got "ব্যায়াম"
[b05] title: wanted "অফিসের রিপোর্ট জমা দিতে", got "ঝামার জমা দিতে হবে"
[b08] title: wanted "দুধ আর ডিম কিনতে", got "আগামীকাল দুধ আর ডিম কিনতে হবে"
[b09] title: wanted "ওষুধ খেতে", got "রাত ১১টায় ওষুধ খেতে হবে"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
[b14] title: wanted "Ammu ke phone korte", got "Phone"
```

## qwen3:1.7b

```
[e08] title: wanted "Email the invoice to Karim", got "Email the invoice"
[e17] time of "Write the blog post": wanted 2026-12-17T17:00, got 2026-12-17
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] time of "Pick up the parcel": wanted null, got 2026-12-16T21:00
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b06] title: wanted "Bank e jete", got "Kal shokal"
[b06] time of "Bank e jete": wanted 2026-12-17T09:00, got 2026-12-16T21:00
[b08] count: wanted 1, got 2: [দুধ, ডিম কিনতে]
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
[b13] title: wanted "Doctor er kache jabo", got "Porshu bikel 4 tay doctor er kache jabo"
[b13] time of "Doctor er kache jabo": wanted 2026-12-18T16:00, got null
[b14] reminders: wanted 1, got 0
[b14] title: wanted "Ammu ke phone korte", got "Dio ammu ke phone korte hobe"
```

## gemma3:1b

```
[e01] count: wanted 2, got 1: [Buy milk]
[e01] reminders: wanted 1, got 0
[e01] title: wanted "Call mom", got "null"
[e01] time of "Call mom": wanted 2026-12-16T18:00, got null
[e03] title: wanted "Take my medicine", got "Take medicine"
[e04] title: wanted "Call the dentist", got "Call dentist"
[e08] title: wanted "Email the invoice to Karim", got "Email Karim"
[e08] time of "Book the flight": wanted 2026-12-24, got null
[e09] title: wanted "Water the plants", got "Water plants"
[e09] time of "Water the plants": wanted 2026-12-17T08:00, got 2026-12-16
[e10] reminders: wanted 1, got 0
[e15] title: wanted "Renew the passport", got "Renew passport"
[e17] title: wanted "Write the blog post", got "Write blog post"
[e17] time of "Write the blog post": wanted 2026-12-17T17:00, got 2026-12-17
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] title: wanted "Book a table for two", got "Book a table"
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got 2026-12-17
[e22] title: wanted "Finish the slides", got "Finish slides"
[e22] time of "Finish the slides": wanted 2026-12-16T21:00, got null
[e23] time of "Take out the trash": wanted 2026-12-17T07:00, got 2026-12-16
[e25] count: wanted 2, got 1: [Pick up the parcel]
[e25] reminders: wanted 1, got 0
[e25] title: wanted "Call Dad", got "null"
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b04] title: wanted "ব্যায়াম করতে", got "ব্যায়াম"
[b05] title: wanted "অফিসের রিপোর্ট জমা দিতে", got "জমা দিতে হবে"
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ কিনতে"
[b09] reminders: wanted 1, got 0
[b09] title: wanted "ওষুধ খেতে", got "দুষা খেতে হবে"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
```

## llama3.2:1b

```
[e20] count: wanted 0, got 1: [The weather is nice]
[e21] time of "Book a table for two": wanted 2026-12-17T19:00, got null
[e25] reminders: wanted 1, got 0
[e25] time of "Call Dad": wanted 2026-12-16T21:00, got null
[b03] title: wanted "বন্ধুর সাথে দেখা করতে", got "পরশু বিকেল ৪টায় বন্ধুর সাথে দেখা"
[b07] reminders: wanted 1, got 0
[b07] title: wanted "মাকে ফোন করতে", got "ফোন করতে মাকে মনে করিয়ে দিও"
[b08] count: wanted 1, got 2: [দুধ, ডিম কিনতে]
[b08] title: wanted "দুধ আর ডিম কিনতে", got "দুধ"
[b10] title: wanted "বিদ্যুৎ বিল দিতে", got "বিদ্যুৎ বিল"
[b11] count: wanted 0, got 1: [কাল আমি বাজারে গেলাম]
[b13] title: wanted "Doctor er kache jabo", got "Porshu bikel 4 tay doctor er kache jabo"
[b13] time of "Doctor er kache jabo": wanted 2026-12-18T16:00, got null
[b15] title: wanted "এই মাসের ভাড়া দিতে", got "ভাড়া দিতে"
```
