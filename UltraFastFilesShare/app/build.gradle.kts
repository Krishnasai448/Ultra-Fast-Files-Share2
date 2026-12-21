import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.ultrafast.filesshare"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ultrafast.filesshare"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            // Production signing is read from keystore.properties (git-ignored, never
            // committed). Copy keystore.properties.template to keystore.properties and
            // fill in YOUR keystore details; the release build then signs automatically.
            // Without that file the release APK is left unsigned
            // (app-release-unsigned.apk) -- it is never silently signed with the
            // debug key. See README.md -> "Signing the release build".
            val keystorePropertiesFile = rootProject.file("keystore.properties")
            if (keystorePropertiesFile.exists()) {
                // Simple key=value parsing (avoids java.util.Properties, whose
                // "java" prefix collides with the Java extension in Kotlin DSL).
                val propertyLines = keystorePropertiesFile.readLines()
                fun property(name: String): String =
                    propertyLines.firstOrNull { it.startsWith("$name=") }
                        ?.substringAfter("=")
                        ?.trim()
                        ?: error("Missing '$name' in keystore.properties")
                storeFile = rootProject.file(property("storeFile"))
                storePassword = property("storePassword")
                keyAlias = property("keyAlias")
                keyPassword = property("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Apply the release signing config only when keystore.properties is
            // present; otherwise produce an unsigned APK to sign later with
            // apksigner (see README.md). The debug key is never used for release.
            if (rootProject.file("keystore.properties").exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.nearby)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.documentfile)
    testImplementation(libs.junit)
}
