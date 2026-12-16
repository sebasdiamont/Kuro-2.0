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


