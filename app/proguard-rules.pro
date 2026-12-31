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

# R8 full-mode compatibility: upstream pre-full-mode consumer rules omit member blocks,
# causing R8 to strip default constructors needed by reflective startup providers.
# 1. firebase-components:16.1.0 (used by MlKitInitProvider on app launch)
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    public java.util.List getComponents();
}

# 2. room-runtime:2.6.1 (used by WorkManager's WorkDatabase_Impl on app launch)
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# 3. glance-appwidget:1.1.1 & versionedparcelable:1.1.1 reflective constructors
-keep public class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>(...);
}
-keep class * implements androidx.versionedparcelable.VersionedParcelable {
    <init>(...);
}
-keep public class androidx.versionedparcelable.ParcelImpl {
    <init>(...);
}
