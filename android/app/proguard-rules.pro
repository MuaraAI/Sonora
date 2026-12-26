-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.muaraai.sonora.data.native.** { *; }
-keepclassmembers class com.muaraai.sonora.data.native.** { *; }
-keepclassmembers class * {
    native <methods>;
}
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn kotlinx.serialization.**

