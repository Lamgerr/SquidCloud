plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "live.squidcloud.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "live.squidcloud.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "12.0.0-alpha.3"
    }

    signingConfigs {
        // Debug signing with the project keystore when CI provides one
        // (SQUIDCLOUD_KEYSTORE_PATH): stable cert identity across CI test
        // builds, which Android passkeys + App Links verification need.
        // Absent env -> falls back to the default auto-generated debug key.
        create("debugEnv") {
            val storeFilePath = (providers.environmentVariable("SQUIDCLOUD_KEYSTORE_PATH").orNull
                ?: providers.gradleProperty("squid.keystore.path").orNull)?.takeIf { it.isNotBlank() }
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = providers.environmentVariable("SQUIDCLOUD_STORE_PASSWORD").orNull
                    ?: providers.gradleProperty("squid.keystore.storePassword").orNull
                keyAlias = providers.environmentVariable("SQUIDCLOUD_KEY_ALIAS").orNull ?: "squidcloud"
                keyPassword = providers.environmentVariable("SQUIDCLOUD_KEY_PASSWORD").orNull
                    ?: providers.gradleProperty("squid.keystore.keyPassword").orNull
            }
        }
        create("release") {
            // Same keystore story as the old Capacitor shell: pass paths and
            // passwords via environment / gradle properties, never commit.
            val storeFilePath = (providers.environmentVariable("SQUIDCLOUD_KEYSTORE_PATH").orNull
                ?: providers.gradleProperty("squid.keystore.path").orNull)?.takeIf { it.isNotBlank() }
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = providers.environmentVariable("SQUIDCLOUD_STORE_PASSWORD").orNull
                    ?: providers.gradleProperty("squid.keystore.storePassword").orNull
                keyAlias = providers.environmentVariable("SQUIDCLOUD_KEY_ALIAS").orNull ?: "squidcloud"
                keyPassword = providers.environmentVariable("SQUIDCLOUD_KEY_PASSWORD").orNull
                    ?: providers.gradleProperty("squid.keystore.keyPassword").orNull
            }
        }
    }

    buildTypes {
        getByName("debug") {
            val debugKeystorePath = (providers.environmentVariable("SQUIDCLOUD_KEYSTORE_PATH").orNull
                ?: providers.gradleProperty("squid.keystore.path").orNull)?.takeIf { it.isNotBlank() }
            if (debugKeystorePath != null) {
                signingConfig = signingConfigs.getByName("debugEnv")
            }
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "SQUID_SUPABASE_URL", "\"${providers.gradleProperty("squid.supabase.url").getOrElse("https://aouqcwbdoyrccjcrhzzi.supabase.co")}\"")
        buildConfigField("String", "SQUID_SUPABASE_ANON_KEY", "\"${providers.gradleProperty("squid.supabase.anonKey").getOrElse("")}\"")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
}
