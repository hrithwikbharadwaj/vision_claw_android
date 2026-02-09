/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the license found in the
 * LICENSE file in the root directory of this source tree.
 */

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

// ---------------------------------------------------------------------------
// Read secrets from local.properties (gitignored) or environment variables.
// ---------------------------------------------------------------------------
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) load(file.inputStream())
}

fun secret(key: String, envVar: String, fallback: String = ""): String =
    localProperties.getProperty(key) ?: System.getenv(envVar) ?: fallback

android {
    namespace = "com.meta.wearable.dat.visionclaw"
    compileSdk = 35

    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "com.meta.wearable.dat.visionclaw"
        minSdk = 31
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // Expose secrets as BuildConfig fields (never committed to source)
        buildConfigField("String", "GEMINI_API_KEY",
            "\"${secret("gemini_api_key", "GEMINI_API_KEY")}\"")
        buildConfigField("String", "OPENCLAW_HOST",
            "\"${secret("openclaw_host", "OPENCLAW_HOST", "http://YOUR_MAC_HOSTNAME.local")}\"")
        buildConfigField("int", "OPENCLAW_PORT",
            secret("openclaw_port", "OPENCLAW_PORT", "18789"))
        buildConfigField("String", "OPENCLAW_HOOK_TOKEN",
            "\"${secret("openclaw_hook_token", "OPENCLAW_HOOK_TOKEN")}\"")
        buildConfigField("String", "OPENCLAW_GATEWAY_TOKEN",
            "\"${secret("openclaw_gateway_token", "OPENCLAW_GATEWAY_TOKEN")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.1" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    // Jetpack Compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Meta Wearables DAT SDK
    implementation(libs.mwdat.core)
    implementation(libs.mwdat.camera)
    implementation(libs.mwdat.mockdevice)

    // Networking (WebSocket for Gemini, HTTP for OpenClaw)
    implementation(libs.okhttp)

    // CameraX (for phone camera mode)
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)

    // Utilities
    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.collections.immutable)

    // Testing
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.test.rules)
}
