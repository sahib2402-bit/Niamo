# N Manager — Production R8 / ProGuard Rules
# Preserves required Android components, reflection bindings, Compose, Room,
# ML Kit OCR, Smali/Dexlib2, apksig, and Archive engines when minification is enabled.

# Keep Kotlin Metadata, Annotations, Signatures, and Stack Trace Line Numbers
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, Exceptions
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Kotlin Serialization
-keep class kotlinx.serialization.** { *; }
-keep,includedescriptorclasses class com.niamo.nmanager.**$$serializer { *; }

# Keep Android Components & Custom Application
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Application
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# Keep Room Entities & Database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Keep ML Kit On-Device Text Recognition Models & JNI
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.vision.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Keep Shizuku API & Provider
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# Keep Smali / Baksmali / Dexlib2 & apksig
-keep class com.android.tools.smali.** { *; }
-keep class com.android.apksig.** { *; }
-dontwarn com.android.tools.smali.**
-dontwarn com.android.apksig.**
-dontwarn org.bouncycastle.**

# Keep Media3
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Network / Archive optional native or reflection bindings
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.jcraft.jsch.**
-dontwarn com.hierynomus.smbj.**
-dontwarn com.github.junrar.**
-dontwarn com.github.luben.zstd.**
-dontwarn net.lingala.zip4j.**
-dontwarn org.apache.commons.net.**
-dontwarn org.apache.commons.compress.**
-dontwarn javax.naming.**
-dontwarn javax.management.**

# Keep WebView JavaScript interfaces (if added)
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
