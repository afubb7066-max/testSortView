# Add project-specific ProGuard rules here.
#
# v1.2.0: R8 + resource shrinking are ON for release builds. These rules
# keep the reflective/serialization surfaces alive; everything else is
# free to shrink (that is the point).

# --- kotlinx-serialization (config.json / android_prefs.json models) ---
# Keep the generated serializers of our own @Serializable data classes and
# the companion `serializer()` bridges reflection looks up.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mohammadjafari.sortview.**$$serializer { *; }
-keepclassmembers class com.mohammadjafari.sortview.** {
    *** Companion;
}
-keepclasseswithmembers class com.mohammadjafari.sortview.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- Media3 / ExoPlayer (decoder + extension loader is reflective) ---
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# --- Coil (image decoders, GIF module registration) ---
-keep class coil.** { *; }
-keep interface coil.** { *; }
-dontwarn coil.**

# --- commons-compress + tukaani xz (7z/tar thumbnail readers; the library
#     probes optional codec classes reflectively) ---
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn org.slf4j.**
-dontwarn javax.naming.**
