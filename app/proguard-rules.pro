# Add project specific ProGuard rules here.
# Preserves Firestore models, Firebase Auth, Credential Manager / Google Sign-In,
# Kotlinx Serialization / Gson, Jetpack Compose, and stack-trace line numbers.

# Keep line numbers & annotations for crash diagnostics and reflection
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Respect @Keep annotations (androidx.annotation.Keep)
-keep @androidx.annotation.Keep class * {
    *;
}
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve Markhor ERP Firestore data models, enums, and nested breakdowns
-keep class com.example.data.model.** {
    *;
}
-keepclassmembers class com.example.data.model.** {
    *;
}
-keepclassmembers enum com.example.data.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class com.example.data.local.** {
    *;
}
-keepclassmembers class com.example.data.local.** {
    *;
}

# Preserve Manifest-registered BroadcastReceiver
-keep class com.example.notifications.WeeklyStockReminderReceiver {
    *;
}

# Firebase Firestore & Auth reflection / POJO mapping
-keep class * extends com.google.firebase.firestore.FirebaseFirestore { *; }
-keepclassmembers class * {
    @com.google.firebase.firestore.DocumentId *;
    @com.google.firebase.firestore.Exclude *;
    @com.google.firebase.firestore.PropertyName *;
    @com.google.firebase.firestore.ServerTimestamp *;
}
-keep @com.google.firebase.firestore.IgnoreExtraProperties class * {
    *;
}
-keepclassmembers @com.google.firebase.firestore.IgnoreExtraProperties class * {
    *;
}
-keep class com.google.firebase.firestore.** { *; }
-keep class com.google.firebase.auth.** { *; }

# Google Sign-In / Credential Manager / Play Services Auth
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class com.google.android.gms.common.api.ApiException { *; }
-keep class com.google.android.gms.common.api.Status { *; }
-keep class com.google.android.gms.auth.** { *; }

# Kotlinx Serialization support
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.**$$serializer { *; }
-keepclassmembers class com.example.** {
    *** Companion;
}
-dontwarn kotlinx.serialization.**

# Gson support (for reflection serialization if present)
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-dontwarn com.google.gson.**

# Jetpack Compose & ViewModels
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class androidx.compose.runtime.** { *; }

# Standard gRPC / OkHttp / Play Services / JDK R8 exclusions
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn java.lang.invoke.StringConcatFactory

# ML Kit On-Device Text Recognition
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.internal.mlkit_vision_text_common.**
