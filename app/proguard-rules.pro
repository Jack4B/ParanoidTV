# ParanoidTV ProGuard / R8 rules — privacy-first release builds

# Strip verbose and debug logging in release builds so keys/configs never leak to logcat.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# Keep libbox JNI/gomobile bindings intact when linking native libbox.aar
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-dontwarn io.nekohasekai.libbox.**
-dontwarn go.**

# Keep Kotlinx Serialization models persisted in EncryptedSharedPreferences
-keep,includedescriptorclasses class com.paranoidtv.app.model.** { *; }

# Compile-only annotations referenced by Google Tink (androidx.security:security-crypto)
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
