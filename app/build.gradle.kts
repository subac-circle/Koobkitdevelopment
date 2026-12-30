import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Firebase push is enabled only when google-services.json is present (termux/build.sh copies it).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Secrets/config come from local.properties (never committed). See local.properties.example
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(name: String, default: String): String =
    (localProps.getProperty(name) ?: default).trim()

// RELEASE signing: the keystore + passwords live OUTSIDE the project (the zip never contains them):
// ~/koobkit-keystore.properties  (storeFile, storePassword, keyAlias, keyPassword). Create with: bash termux/make-keystore.sh
val keystoreProps = Properties().apply {
    val f = File(System.getProperty("user.home"), "koobkit-keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile")?.let { File(it).exists() } == true

android {
    namespace = "com.egerony.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.egerony.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 158
        versionName = "1.29.0"

        // WebRTC native libs are large: ship only 64-bit ARM (all modern phones).
        // 64-bit AND 32-bit phones: many low-end phones (e.g. Samsung F13) run a 32-bit system and refuse an arm64-only APK
        // ("this app cannot be installed on this phone"). The APK is bigger, but every Android 8+ phone can install it.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

        buildConfigField(
            "String", "SUPABASE_URL",
            "\"${localProp("SUPABASE_URL", "https://YOUR_PROJECT.supabase.co")}\""
        )
        // Google sign-in: the "Web application" OAuth client ID (Google Cloud Console). Empty = button says "not set up".
        buildConfigField(
            "String", "GOOGLE_WEB_CLIENT_ID",
            "\"${localProp("GOOGLE_WEB_CLIENT_ID", "")}\""
        )
        buildConfigField(
            "String", "SUPABASE_ANON_KEY",
            "\"${localProp("SUPABASE_ANON_KEY", "YOUR_ANON_KEY")}\""
        )
    }

    signingConfigs {
        // GitHub Actions: sign the debug APK with the SAME debug key as Termux (path given by the workflow). Termux: unchanged.
        System.getenv("DEBUG_KEYSTORE_PATH")?.takeIf { File(it).exists() }?.let { path ->
            getByName("debug") {
                storeFile = File(path)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseKey) {
            create("release") {
                storeFile = File(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8: smaller + faster APK. Same signing key as the debug builds (so installs update in place and Google sign-in keeps working).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/io.netty.versions.properties"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)

    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.supabase.functions)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.livekit.android)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
}
