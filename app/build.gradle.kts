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
    ndkVersion = libs.versions.ndk.get()
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "cn.starlight.meowra"
        minSdk = 26
        targetSdk = 37
        versionCode = 10016
        versionName = "2.0.0-dev"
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
        prefab = true
    }

    externalNativeBuild {
        cmake {
            path = rootProject.file("native/CMakeLists.txt")
            version = libs.versions.cmake.get()
        }
    }

    sourceSets.named("main") {
        keepRules.directories += "xposed"
    }

    packaging.resources.merges += "META-INF/xposed/*"
    // 由安装器把 RootAccess 解压到应用不可写的原生库目录
    packaging.jniLibs.useLegacyPackaging = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

val prepareXposedResources by tasks.registering(Sync::class) {
    from("xposed") {
        include("java_init.list", "module.prop", "scope.list")
        into("META-INF/xposed")
    }
}

val jpegSource = configurations.create("jpegSource") {
    isCanBeConsumed = false
    isTransitive = false
}
val jpegDirectory = layout.buildDirectory.dir("native-dependencies")
val prepareJpegSource = tasks.register<Sync>("prepareJpegSource") {
    from(jpegSource)
    into(jpegDirectory)
}

androidComponents.onVariants { variant ->
    variant.sources.resources?.addGeneratedSourceDirectory(prepareXposedResources) { it.destinationDirectory }
    variant.lifecycleTasks.registerPreBuild(prepareJpegSource)
    val archive = jpegDirectory.get().file("libjpeg-turbo-${libs.versions.libjpegTurbo.get()}.tar.gz")
    variant.externalNativeBuild?.arguments?.add("-DMEOWRA_JPEG_ARCHIVE=${archive.asFile.invariantSeparatorsPath}")
}

dependencies {
    jpegSource("org.libjpeg-turbo:libjpeg-turbo:${libs.versions.libjpegTurbo.get()}@tar.gz")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.collection)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.webkit)
    implementation(libs.jackson.core)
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
