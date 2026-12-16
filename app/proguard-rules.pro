# SaddleMate Release R8 / ProGuard keep rules
# Keep native bridges (Vosk + JNA) and MapLibre JNI entry points intact.

-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-keep class org.maplibre.** { *; }

# Keep Room entities & generated database helpers
-keep class com.example.saddlemate.data.local.** { *; }

# Strip debug/verbose Log calls from release builds so no user telemetry leaks into logcat
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
