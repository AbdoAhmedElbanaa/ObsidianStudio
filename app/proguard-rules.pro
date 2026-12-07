# Obsidian Studio ProGuard / R8 rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.abdoelbanaa.obsidianstudio.core.model.** { *; }
-keep class com.abdoelbanaa.obsidianstudio.core.data.** { *; }
-keep class com.abdoelbanaa.obsidianstudio.core.ai.** { *; }
-keep class com.abdoelbanaa.obsidianstudio.ui.components.ActionToastState { *; }
-keep class com.abdoelbanaa.obsidianstudio.ui.components.ActionToastPhase { *; }
-keep class com.topjohnwu.superuser.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep,includedescriptorclasses class com.abdoelbanaa.obsidianstudio.**$$serializer { *; }
-keepclassmembers class com.abdoelbanaa.obsidianstudio.** {
    *** Companion;
}
-keepclasseswithmembers class com.abdoelbanaa.obsidianstudio.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn com.topjohnwu.superuser.**
