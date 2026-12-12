import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firebase config is not committed (public repo). CI writes app/google-services.json from
// the GOOGLE_SERVICES_JSON secret; locally run scripts/firebase-config.sh. Without the file
// the app still builds and Analytics.kt simply does nothing (no analytics, no crash reports).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
} else {
    logger.warn("app/google-services.json missing: building without Firebase Analytics config")
}

android {
    namespace = "co.quantyr.clipit"
    compileSdk = 36

    defaultConfig {
        applicationId = "co.quantyr.clipit"
        minSdk = 26
        targetSdk = 36
        // CI passes -PversionName=1.2.3 -PversionCode=N from the release tag
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0"
    }

    // Play upload key. android-clipit/key.properties (storeFile, storePassword, keyAlias,
    // keyPassword) and the keystore it names are gitignored: locally they sit next to this
    // project, and CI writes both from the ANDROID_UPLOAD_* secrets. Without the file, release
    // builds come out unsigned and debug builds are unaffected.
    val keyProps = rootProject.file("key.properties")
    val uploadSigning = if (keyProps.exists()) {
        val props = Properties().apply { keyProps.inputStream().use { load(it) } }
        signingConfigs.create("upload") {
            storeFile = rootProject.file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    } else {
        null
    }

    buildTypes {
        release {
            if (uploadSigning != null) signingConfig = uploadSigning
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    }
}

dependencies {
    implementation("org.java-websocket:Java-WebSocket:1.5.7")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-crashlytics")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    // Firebase pulls in fragment 1.1.0, and registerForActivityResult needs 1.3.0+
    // (release lint fails with InvalidFragmentVersionForActivityResult otherwise).
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // real org.json for JVM unit tests
}
