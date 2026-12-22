plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.wlb.balance"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.wlb.balance.hours"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
            ?: System.getenv("VERSION_CODE")?.toIntOrNull()
            ?: 10100
        versionName = (project.findProperty("versionName") as String?)?.takeIf { it.isNotBlank() }
            ?: System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
            ?: "1.1.0"
    }

    val keystorePath = (project.findProperty("keystorePath") as String?)
        ?: System.getenv("KEYSTORE_PATH")
    val hasReleaseSigning = !keystorePath.isNullOrBlank() && file(keystorePath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = (project.findProperty("keystorePassword") as String?)
                    ?: System.getenv("KEYSTORE_PASSWORD")
                keyAlias = (project.findProperty("keyAlias") as String?)
                    ?: System.getenv("KEY_ALIAS")
                keyPassword = (project.findProperty("keyPassword") as String?)
                    ?: System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Uses the release keystore when configured via env/properties;
            // falls back to the debug key so local and unsigned CI APKs install directly.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    lint {
        abortOnError = true
        checkDependencies = true
        // Security-relevant checks always fail the build.
        error += setOf(
            "AllowBackup",
            "BadHostnameVerifier",
            "ExportedContentProvider",
            "ExportedPreferenceActivity",
            "ExportedReceiver",
            "ExportedService",
            "HardcodedDebugMode",
            "InsecureBaseConfiguration",
            "MutableImplicitPendingIntent",
            "PackagedPrivateKey",
            "SetJavaScriptEnabled",
            "TrustAllX509TrustManager",
            "UnprotectedSMSBroadcastReceiver",
            "UnsafeImplicitIntentLaunch",
            "UnsafeIntentLaunch",
            "UnspecifiedImmutableFlag",
            "UseCheckPermission",
            "WorldReadableFiles",
            "WorldWriteableFiles",
        )
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
