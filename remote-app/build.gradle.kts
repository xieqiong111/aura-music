plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun signingEnv(primary: String, fallback: String): String? =
    providers.environmentVariable(primary).orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(fallback).orNull?.takeIf { it.isNotBlank() }

val signingPath = signingEnv("AURA_KEYSTORE_PATH", "PRISM_KEYSTORE_PATH")
val signingPassword = signingEnv("AURA_KEYSTORE_PASSWORD", "PRISM_KEYSTORE_PASSWORD")
val signingAlias = signingEnv("AURA_KEY_ALIAS", "PRISM_KEY_ALIAS")
val signingKeyPassword = signingEnv("AURA_KEY_PASSWORD", "PRISM_KEY_PASSWORD")
val distributionSigning = listOf(signingPath, signingPassword, signingAlias, signingKeyPassword).all { !it.isNullOrBlank() }

android {
    namespace = "music.aura.remote"
    compileSdk = 37
    defaultConfig {
        applicationId = "music.aura.remote"
        minSdk = 23
        targetSdk = 34
        versionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("0.1.0").get()
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    if (distributionSigning) signingConfigs.create("distribution") {
        storeFile = file(signingPath!!)
        storePassword = signingPassword
        keyAlias = signingAlias
        keyPassword = signingKeyPassword
    }
    buildTypes {
        debug {
            if (distributionSigning) signingConfig = signingConfigs.getByName("distribution")
        }
        release {
            if (distributionSigning) signingConfig = signingConfigs.getByName("distribution")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("minified") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    implementation("androidx.core:core:1.13.1")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
