import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One version for the whole project: core/Cargo.toml, web/version.json and
// this file must agree (checked by tests/wasm/core.test.mjs).
val vlpVersion = "0.2.0"
val vlpVersionCode = 200

val repoRoot: File = rootDir.parentFile
val jniLibsDir = file("src/main/jniLibs")
val sharedAssets = layout.buildDirectory.dir("generated/sharedAssets")

// Release signing: the project's release key in android/signing/ (kept for
// every later version so updates install over earlier ones). Environment
// variables VLP_KEYSTORE, VLP_STORE_PASSWORD, VLP_KEY_ALIAS, VLP_KEY_PASSWORD
// override it.
val signingProps = Properties().apply {
    val f = rootProject.file("signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseKeystore: String? = (System.getenv("VLP_KEYSTORE")
    ?: signingProps.getProperty("storeFile")?.let { rootProject.file("signing/$it").path })
    ?.takeIf { File(it).exists() }

android {
    namespace = "io.github.jalam1001.vlp"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.jalam1001.vlp"
        minSdk = 33
        targetSdk = 35
        versionCode = vlpVersionCode
        versionName = vlpVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = File(releaseKeystore)
                storePassword = System.getenv("VLP_STORE_PASSWORD") ?: signingProps.getProperty("storePassword")
                keyAlias = System.getenv("VLP_KEY_ALIAS") ?: signingProps.getProperty("keyAlias", "vlp")
                keyPassword = System.getenv("VLP_KEY_PASSWORD") ?: signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = when {
                releaseKeystore != null -> signingConfigs.getByName("release")
                // CI test builds only, when the release key is absent: lets
                // the emulator install a release build. Never published.
                project.hasProperty("ciDebugSign") -> signingConfigs.getByName("debug")
                else -> null
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main").assets.srcDir(sharedAssets)
        getByName("androidTest").assets.srcDir(File(repoRoot, "tests/golden"))
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Shared scientific data and device files, the same ones the web app ships.
val copySharedData by tasks.registering(Copy::class) {
    from(File(repoRoot, "data")) {
        include("schemas/**", "knowledge/**", "protocols/**")
        into("sci")
    }
    from(File(repoRoot, "calibration/devices")) { into("devices") }
    into(sharedAssets)
}

// Builds the Rust core for Android with cargo-ndk. Skip with
// -PskipRust when src/main/jniLibs already holds the libraries.
val buildRustCore by tasks.registering(Exec::class) {
    onlyIf { !project.hasProperty("skipRust") }
    workingDir = File(repoRoot, "core")
    commandLine(
        "cargo", "ndk", "-t", "arm64-v8a", "-t", "x86_64",
        "-o", jniLibsDir.absolutePath, "build", "--release",
    )
}

tasks.named("preBuild") {
    dependsOn(copySharedData)
    dependsOn(buildRustCore)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
