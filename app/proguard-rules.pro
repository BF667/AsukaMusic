# AsukaMusic ProGuard / R8 rules
-keepattributes *Annotation*, InnerClasses, Signature
-keep,includedescriptorclasses class com.metrolist.android.**$$serializer { *; }
-keepclassmembers class com.metrolist.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.metrolist.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn org.slf4j.**
