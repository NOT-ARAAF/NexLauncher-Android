# Kotlin serialization: generated serializers are looked up reflectively by name.
-keepattributes *Annotation*, InnerClasses, Signature, RuntimeVisibleAnnotations
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class **$$serializer { *; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# Model and service types are referenced by name from JSON and from the JNI bridge.
-keep class com.nexlauncher.data.** { *; }
-keep class com.nexlauncher.core.** { *; }
-keep class com.nexlauncher.NexApp { *; }
-keep class com.nexlauncher.MainActivity { *; }

# JNI entry points: names must match Java_com_nexlauncher_data_NativeBridge_*.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.nexlauncher.data.NativeBridge { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Apache Commons Compress and XZ work on plain streams; only silence optional integrations.
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**

# Coil
-dontwarn coil.**

# Compose keeps its own rules; this avoids stripping runtime metadata used by navigation.
-keep class androidx.navigation.** { *; }
