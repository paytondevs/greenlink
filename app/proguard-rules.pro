# Keep line numbers & source filenames for Play Console Android Vitals deobfuscation
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Kotlin Serialization runtime & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.payton.betterblue.**$$serializer { *; }
-keepclassmembers class dev.payton.betterblue.** {
    *** Companion;
}
-keepclasseswithmembers class dev.payton.betterblue.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep JNI bridge classes called from native C / Swift BetterBlueKitC
-keep class dev.payton.betterblue.bridge.NativeAsyncCallback { *; }
-keep class dev.payton.betterblue.bridge.NativeEventCallback { *; }
-keep class dev.payton.betterblue.bridge.BetterBlueNative { *; }

# Keep serializable DTOs and persisted DataStore models
-keep class dev.payton.betterblue.bridge.** { *; }
-keep class dev.payton.betterblue.data.** { *; }
-keep class dev.payton.betterblue.widget.** { *; }
-keep class dev.payton.betterblue.assistant.** { *; }

# ML Kit Subject Segmentation
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
