# Keep class and method names: crash reports shown in the app stay readable.
-dontobfuscate

# Saved state, caches and guide models (kotlinx.serialization + our binary cache).
-keep class app.falak.player.data.** { *; }

# FFmpeg audio decoder: loaded by reflection from Media3 and called back from native code.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }

# Optional TLS providers OkHttp looks for at runtime.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Line numbers in crash reports.
-keepattributes SourceFile,LineNumberTable

# LibVLC: the native library creates and calls these Java classes by name.
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.**

# sherpa-onnx (auto captions): its native code reads these classes' fields by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# libtorrent4j (torrent links, GitHub version): its native code calls back into these classes by name.
# The Play version is built without the library.
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**

# Chromecast: the cast library finds its options class by the name in the manifest.
-keep class app.falak.player.cast.CastSetup { *; }
-dontobfuscate
