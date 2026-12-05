# =====================================================================
# R8 Aggressive Obfuscation & Anti-Reverse-Engineering Hardening Rules
# =====================================================================

# Flatten internal app package structure into a single obfuscated package
-repackageclasses 'a'
-allowaccessmodification
-overloadaggressively
-optimizationpasses 5

# Hide original Kotlin/Java source file names in stacktraces & decompilers
-renamesourcefileattribute a

# Strip all Android Log.* debug/info/warn/error calls & log strings in Release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# Keep youtubedl-android & native unpacker classes intact under R8
-keep class com.yausername.** { *; }
-keep class io.github.junkfood02.** { *; }

# Critical: Apache Commons Compress & IO are used via reflection to unpack Python zip.so bundles
-keep class org.apache.commons.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class kotlinx.serialization.** { *; }

# Keep Android FileProvider & required reflection metadata (without exposing SourceFile/LocalVariableTable)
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
