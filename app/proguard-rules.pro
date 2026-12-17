# Keep rules for Kuro Library
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class ai.onnxruntime.** { *; }
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class com.github.junrar.** { *; }

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class * {
    @kotlinx.serialization.* <fields>;
}
-keep,includedescriptorclasses class com.example.data.**$$serializer { *; }
-keepclassmembers class com.example.data.** {
    *** Companion;
}

# Room & AndroidX Services / Workers / WebView JS Bridges
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.CoroutineWorker { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Suppress noisy optional third-party warnings
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.yausername.**
-dontwarn okio.**

# SLF4J 1.7.x (pulled transitively by com.github.junrar:junrar:7.5.5) probes
# org.slf4j.impl.StaticLoggerBinder inside a NoClassDefFoundError try/catch
# and falls back to NOPLoggerFactory when no SLF4J binding is present.
-dontwarn org.slf4j.impl.StaticLoggerBinder

# Google ML Kit (OCR Latin/JA/KO/ZH, Language ID, On-Device Translate)
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# LiteRT-LM Android (on-device open-weights .litertlm translation engine)
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**


