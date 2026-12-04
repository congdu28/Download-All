# Keep youtubedl-android & native unpacker classes intact under R8
-keep class com.yausername.** { *; }
-keep class io.github.junkfood02.** { *; }

# Critical: Apache Commons Compress & IO are used via reflection to unpack Python/FFmpeg zip.so bundles
-keep class org.apache.commons.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class kotlinx.serialization.** { *; }

# Keep Android FileProvider & reflection metadata
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class androidx.core.content.FileProvider { *; }

-dontwarn com.yausername.**
-dontwarn io.github.junkfood02.**
-dontwarn org.apache.commons.**
-dontwarn com.fasterxml.jackson.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn org.tukaani.**
-dontwarn com.github.luben.**
-dontwarn org.brotli.**
