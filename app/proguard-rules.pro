# Add project specific ProGuard rules here.
-keepattributes *Annotation*
-keepclassmembers class * {
    @androidx.room.* <methods>;
}
-keep class com.google.firebase.ai.** { *; }
-keep class com.presagetech.smartspectra.** { *; }
-keep class com.focustelehealth.app.ai.model.** { *; }
