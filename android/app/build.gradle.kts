plugins {
    id("com.android.application") version "9.2.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

group = "com.guslarz.veylthread"

val releaseVersion = providers.gradleProperty("veylthreadVersion").orNull
val releaseCode = providers.gradleProperty("veylthreadVersionCode").orNull
val keystorePath = providers.environmentVariable("VEYLTHREAD_KEYSTORE").orNull

android {
    namespace = "com.guslarz.veylthread.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    defaultConfig {
        applicationId = "com.guslarz.veylthread"
        minSdk = 29
        targetSdk = 37
        versionName = releaseVersion ?: "dev"
        versionCode = releaseCode?.toInt() ?: 1
    }
    signingConfigs {
        if (keystorePath != null) {
            create("veylthreadRelease") {
                storeFile = file(keystorePath)
                storePassword = providers.environmentVariable("VEYLTHREAD_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("VEYLTHREAD_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("VEYLTHREAD_KEY_PASSWORD").get()
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("veylthreadRelease")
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
}
kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("cafe.cryptography:curve25519-elisabeth:0.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}
