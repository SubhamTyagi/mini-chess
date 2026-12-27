# Consumer ProGuard / R8 rules for :positionOCR.
# Preserve only TensorFlow Lite reflection/JNI entry points so R8 can shrink the rest.

-keep class org.tensorflow.lite.annotations.UsedByReflection
-keep @org.tensorflow.lite.annotations.UsedByReflection class *
-keepclassmembers class * {
    @org.tensorflow.lite.annotations.UsedByReflection *;
}
-keepclasseswithmembernames,includedescriptorclasses class org.tensorflow.lite.** {
    native <methods>;
}
-dontwarn org.tensorflow.lite.gpu.**
-dontwarn org.tensorflow.lite.flex.**
