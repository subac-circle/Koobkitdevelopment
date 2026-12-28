# KoobKit R8 rules. If a release build crashes but the debug build does not, the bug is probably a missing rule here.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization (all @Serializable models are read/written by generated serializers)
-keep,includedescriptorclasses class com.egerony.app.**$$serializer { *; }
-keepclassmembers class com.egerony.app.** { *** Companion; }
-keepclasseswithmembers class com.egerony.app.** { kotlinx.serialization.KSerializer serializer(...); }
-keep @kotlinx.serialization.Serializable class * { *; }
-dontwarn kotlinx.serialization.**

# Supabase / Ktor
-keep class io.github.jan.supabase.** { *; }
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn reactor.blockhound.**

# LiveKit + WebRTC (JNI and reflection by name)
-keep class io.livekit.** { *; }
-keep class livekit.org.webrtc.** { *; }
-keep class org.webrtc.** { *; }
-keep class livekit.** { *; }
-dontwarn io.livekit.**
-dontwarn livekit.org.webrtc.**
-dontwarn org.webrtc.**

# Firebase push, Google sign-in (Credential Manager)
-keep class com.google.firebase.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class androidx.credentials.** { *; }
-dontwarn com.google.android.gms.**

# Coil / OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# BuildConfig fields (SUPABASE_URL, keys)
-keep class com.egerony.app.BuildConfig { *; }
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
