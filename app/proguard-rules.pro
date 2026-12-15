# The engine's JNI entry points are bound by name (Java_com_kittenml_multimodal_*), so these classes and their native methods must survive R8.
-keep class com.kittenml.multimodal.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
