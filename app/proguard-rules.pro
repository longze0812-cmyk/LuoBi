# LuoBi R8 / ProGuard rules

# Preserve enum values()/valueOf(String) used for SharedPreferences & rememberSaveable persistence
-keepclassmembers enum com.luobi.app.timer.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.luobi.app.ui.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.luobi.app.OverlayScreen {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep Room database generated implementation & entities safely
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep BiometricPrompt callbacks
-keepclassmembers class * extends androidx.biometric.BiometricPrompt$AuthenticationCallback {
    public *;
}

# Strip debug/verbose logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
