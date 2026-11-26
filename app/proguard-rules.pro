# Focus TeleHealth AI Release R8 / ProGuard Rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Room Database & Entities
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-keep class com.focustelehealth.app.data.local.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.focustelehealth.app.ai.model.**$$serializer { *; }
-keepclassmembers class com.focustelehealth.app.ai.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.focustelehealth.app.ai.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Presage SmartSpectra SDK & Protobuf Lite
-keep class com.presagetech.smartspectra.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.presagetech.smartspectra.**

# Firebase AI Logic, App Check, Firestore & Auth
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-dontwarn com.google.firebase.ai.**
-dontwarn com.google.firebase.ktx.Firebase
