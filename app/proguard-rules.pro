# The engine's JNI entry points are bound by name (Java_com_kittenml_multimodal_*), so these classes and their native methods must survive R8.
-keep class com.kittenml.multimodal.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# sherpa-onnx (speech models) and LiteRT-LM (cleanup models): both are reached from native code, which finds classes, fields and methods by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }

# The speaker model reports its progress by calling step() from native code, by name.
-keep interface app.talkto.speech.SpeakerTurns$Step { *; }
-keepclassmembers class * implements app.talkto.speech.SpeakerTurns$Step { boolean step(long); }
