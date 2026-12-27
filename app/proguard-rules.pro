# R8 / ProGuard rules for Chess Analysis Mini (release builds)
# Applied alongside proguard-android-optimize.txt.

# --- Stockfish JNI bridge ---
# stockfish-multiplatform-lite ships no consumer ProGuard rules.
# Preserve JNI native method names and the AndroidX Startup initializer.
-keep class fr.axl_lvy.stockfish_multiplatform.JniStockfishEngine {
    native <methods>;
}
-keep class fr.axl_lvy.stockfish_multiplatform.StockfishMultiplatformInitializer {
    public <init>();
}

# --- TensorFlow Lite ---
# Targeted rules instead of keeping all of org.tensorflow.lite.** so R8 can shrink unused code.
-keep class org.tensorflow.lite.annotations.UsedByReflection
-keep @org.tensorflow.lite.annotations.UsedByReflection class *
-keepclassmembers class * {
    @org.tensorflow.lite.annotations.UsedByReflection *;
}
-keepclasseswithmembernames,includedescriptorclasses class org.tensorflow.lite.** {
    native <methods>;
}

# Optional TensorFlow Lite delegate classes not bundled in this APK
-dontwarn org.tensorflow.lite.gpu.**
-dontwarn org.tensorflow.lite.flex.**

# --- Release logging cleanup ---
# Strip verbose/debug/info logs from release bytecode while keeping warnings and errors.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
