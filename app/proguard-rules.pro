# DeloCraft ProGuard / R8 configuration
# Preserves serialization, Room, PDFBox encryption/fonts, ML Kit, and stack traces
# while allowing R8 to strip unused Compose Material extended icons and dead library code.

# Preserve line numbers and annotations needed by Kotlin, Navigation Compose,
# kotlinx.serialization, Room, and readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# ---- kotlinx.serialization (Navigation Compose type-safe routes & JSON models) ----
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    <init>(int, ...);
    *** write$Self*(...);
}

-keep,includedescriptorclasses class com.example.ui.navigation.DeloRoute** { *; }
-keep,includedescriptorclasses class com.example.domain.model.**$$serializer { *; }
-keepclassmembers class com.example.domain.model.** {
    static ** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# ---- Navigation Compose & Room ----
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }

# ---- PDFBox Android & BouncyCastle/SpongyCastle (AES-256 PDF security & fonts) ----
-keep class com.tom_roush.pdfbox.android.PDFBoxResourceLoader { *; }
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.font.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.crypto.** { *; }
-keep class org.spongycastle.jce.provider.** { *; }
-keep class org.spongycastle.jcajce.provider.** { *; }
-keep class org.spongycastle.crypto.** { *; }

# Optional desktop JVM / logging classes referenced by PDFBox & BouncyCastle
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn javax.naming.**
-dontwarn org.apache.commons.logging.**
-dontwarn org.w3c.dom.**
-dontwarn org.bouncycastle.**
-dontwarn org.spongycastle.**
-dontwarn com.tom_roush.pdfbox.**

# ---- ML Kit / Play Services / Annotations ----
# ML Kit AARs ship their own consumer-rules.pro; silence optional compile-only annotations.
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**
