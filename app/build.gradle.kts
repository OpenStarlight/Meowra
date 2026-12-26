import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val releaseSigning = Properties().apply {
    val signingFile = rootProject.file("keystore.properties")
    if (signingFile.isFile) signingFile.reader().use { load(it) }
}

android {
    namespace = "cn.starlight.meowra"
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "cn.starlight.meowra"
        minSdk = 26
        targetSdk = 37
        versionCode = 10012
        versionName = "1.8.0"
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }

    releaseSigning.getProperty("storeFile")?.let { path ->
        val password = releaseSigning.getProperty("storePassword", "")
        val releaseConfig = signingConfigs.create("release") {
            storeFile = rootProject.file(path)
            storeType = "PKCS12"
            storePassword = password
            keyAlias = releaseSigning.getProperty("keyAlias", "meowra")
            keyPassword = releaseSigning.getProperty("keyPassword")?.takeIf { it.isNotEmpty() } ?: password
        }
        buildTypes.named("release") {
            signingConfig = releaseConfig
        }
        if (password.isEmpty()) {
            tasks.matching { it.name == "validateSigningRelease" }.configureEach {
                doFirst {
                    error("Fill in storePassword in keystore.properties before building Release.")
                }
            }
        }
    }

    buildFeatures {
        compose = true
    }

    packaging.resources.merges += "META-INF/xposed/*"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.collection)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.webkit)
    implementation(libs.okhttp)
    implementation(libs.okio)
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.material.color.utilities)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.icons.symbol)
    testImplementation(libs.junit)
}
