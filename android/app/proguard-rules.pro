-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.muaraai.sonora.data.native.** { *; }
-keepclassmembers class com.muaraai.sonora.data.native.** { *; }
-keepclassmembers class * {
    native <methods>;
}
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep class com.muaraai.sonora.data.update.GitHubRelease** { *; }
-keep class com.muaraai.sonora.data.update.GitHubAsset** { *; }
-dontwarn kotlinx.serialization.**

