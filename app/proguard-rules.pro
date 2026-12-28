# Keep Kotlinx Serialization metadata and generated serializers for release builds.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.system.plantbuddy.**$$serializer { *; }
-keepclassmembers class com.system.plantbuddy.** {
    *** Companion;
}
-keepclasseswithmembers class com.system.plantbuddy.** {
    kotlinx.serialization.KSerializer serializer(...);
}
