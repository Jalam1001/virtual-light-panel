plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// One version for the whole project: core/Cargo.toml, web/version.json and
// this file must agree (checked by tests/wasm/core.test.mjs).
val vlpVersion = "0.5.1"
val vlpVersionCode = 501

val repoRoot: File = rootDir.parentFile
val jniLibsDir = file("src/main/jniLibs")
val sharedAssets = layout.buildDirectory.dir("generated/sharedAssets")
val kbTestAssets = layout.buildDirectory.dir("generated/kbTestAssets")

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
        // A fixed test key kept in the repository (same approach as the
        // project's LaTeX calculator), so each new APK installs over the
        // previous one instead of needing an uninstall. It is a public key
        // pair: it shows the APK was built from this project's build files,
        // not who built it. Never replace it, or updates stop installing.
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the repository's test key so the APK can be sideloaded as is.
            signingConfig = signingConfigs.getByName("debug")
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
        getByName("androidTest").assets.srcDir(File(repoRoot, "tests/fixtures/synthetic"))
        getByName("androidTest").assets.srcDir(kbTestAssets)
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// Shared scientific data and device files, the same ones the web app ships.
val copySharedData by tasks.registering(Copy::class) {
    from(File(repoRoot, "data")) {
        include("schemas/**", "knowledge/**", "templates/**")
        into("sci")
    }
    from(File(repoRoot, "calibration/devices")) { into("devices") }
    // Synthetic test fixtures, loaded only when the user asks (labelled SYNTHETIC).
    from(File(repoRoot, "tests/fixtures/synthetic")) { include("measurements.synthetic.json"); into("fixtures") }
    from(File(repoRoot, "tests/fixtures/knowledge")) { include("knowledge.synthetic.json", "devices.synthetic.json"); into("fixtures") }
    into(sharedAssets)
}

// Knowledge fixtures for the instrumented tests, under kb/ (the synthetic
// fixture folder also has an expected.json).
val copyKbTestAssets by tasks.registering(Copy::class) {
    from(File(repoRoot, "tests/fixtures/knowledge")) { into("kb") }
    into(kbTestAssets)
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

// The host (desktop) build of the core, with the JNI entry points, so the
// JVM unit tests run the Kotlin model against the real core.
val buildHostCore by tasks.registering(Exec::class) {
    onlyIf { !project.hasProperty("skipRust") }
    workingDir = File(repoRoot, "core")
    commandLine("cargo", "build", "--release", "--features", "jni-host")
}

tasks.withType<Test>().configureEach {
    dependsOn(buildHostCore)
    systemProperty("java.library.path", File(repoRoot, "core/target/release").absolutePath)
    systemProperty("vlp.fixtures", File(repoRoot, "tests/fixtures/synthetic").absolutePath)
    systemProperty("vlp.kbfixtures", File(repoRoot, "tests/fixtures/knowledge").absolutePath)
    systemProperty("vlp.spec", File(repoRoot, "data/schemas/knowledge").absolutePath)
}

tasks.named("preBuild") {
    dependsOn(copySharedData)
    dependsOn(copyKbTestAssets)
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
