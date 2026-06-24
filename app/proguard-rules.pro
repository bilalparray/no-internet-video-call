# Add project specific ProGuard rules here.

# ---- WebRTC ----
# Keep all WebRTC classes; they are heavily JNI-bound and reflection is used internally.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# ---- Hilt / Dagger ----
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-dontwarn dagger.hilt.**

# ---- Kotlin coroutines ----
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# ---- Parcelable ----
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# ---- Signaling JSON models (parsed via org.json, but kept for safety/reflection) ----
-keep class com.offlinevideocall.data.signaling.model.** { *; }
-keep class com.offlinevideocall.domain.model.** { *; }

# ---- Enums used in when() and serialization ----
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
