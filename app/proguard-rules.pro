# Add project specific ProGuard rules here.
# Currently isMinifyEnabled = false in app/build.gradle.kts.
# These baseline rules keep N Manager safe if R8 minification is enabled in the future.

# Keep Kotlin Serialization & Metadata
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepattributes SourceFile, LineNumberTable
-keep class kotlinx.serialization.** { *; }

# Keep Room Entities & Database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Keep Shizuku API & Provider
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# Keep Smali / Baksmali / Dexlib2 & apksig
-dontwarn com.android.tools.smali.**
-dontwarn com.android.apksig.**
-dontwarn org.bouncycastle.**

# Keep Network / Archive optional native or reflection bindings
-dontwarn com.jcraft.jsch.**
-dontwarn com.hierynomus.smbj.**
-dontwarn com.github.junrar.**
-dontwarn com.github.luben.zstd.**
-dontwarn net.lingala.zip4j.**
-dontwarn org.apache.commons.net.**
-dontwarn org.apache.commons.compress.**
-dontwarn javax.naming.**
-dontwarn javax.management.**
