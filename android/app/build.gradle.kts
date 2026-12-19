// It's chopped, yo! on Android: the app, with the self-test of the audio core in debug builds.
// The application ID is final: the Play app was made with it on 2026-12-05 (the owner).
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.iamjarl.itschoppedyo"
    // 37.1: Compose 1.13 needs a minor API level of 37 (Android's minor SDK releases).
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.iamjarl.itschoppedyo"
        minSdk = 29
        targetSdk = 36
        // One more for every bundle sent to Play: 1 was 0.1-test on internal testing (2026-12-05).
        versionCode = 4
        // The same first version as on iOS. Pro is bought through Google Play in every release
        // build (Store.kt), so one bundle serves internal testing and, later, production.
        versionName = "1.0"
        // The Sentry DSN, empty unless a tester build passes -PsentryDsn=... (or sets it in
        // ~/.gradle/gradle.properties, never in this repo). Empty means Sentry never starts.
        val sentryDsn = providers.gradleProperty("sentryDsn").orElse("").get().trim()
        buildConfigField("String", "SENTRY_DSN", "\"${sentryDsn.replace("\\", "").replace("\"", "")}\"")
        // The ID of this build's R8 mapping, so Sentry can turn an obfuscated stack trace back into
        // names once the mapping is uploaded under it. Empty unless bundle-release.sh passes
        // -PsentryProguardUuid=...; it is the same for every install of a build, so it names no one.
        val proguardUuid = providers.gradleProperty("sentryProguardUuid").orElse("").get().trim()
            .filter { it.isLetterOrDigit() || it == '-' }
        buildConfigField("String", "SENTRY_PROGUARD_UUID", "\"$proguardUuid\"")
    }

    // Signing for a bundle to Play, with the owner's upload key, as in WODrounds. The key store
    // lives in ~/.android/keystores/ on the owner's Mac and its password in the macOS keychain;
    // android/scripts/bundle-release.sh passes both in through the environment. Without them (CI,
    // and any other machine) release builds stay unsigned, as before.
    val uploadStore = System.getenv("CHOPPED_UPLOAD_STORE")?.trim()
    val uploadPassword = System.getenv("CHOPPED_UPLOAD_PASSWORD")
    val canSign = !uploadStore.isNullOrEmpty() && !uploadPassword.isNullOrEmpty()
    signingConfigs {
        if (canSign) {
            create("upload") {
                storeFile = file(uploadStore!!)
                storePassword = uploadPassword
                keyAlias = "upload"
                // A PKCS12 key store, as keytool makes by default, has one password for both.
                keyPassword = uploadPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (canSign) signingConfig = signingConfigs.getByName("upload")
            // R8 shrinks, optimizes and obfuscates the release build: Play asks for it (DEX code
            // optimization, 2026-12-19). The rules that keep the JNI bridge come from :core
            // (consumer-rules.pro); the SDKs bring their own. The mapping for each bundle is kept by
            // bundle-release.sh, since Play and Sentry need it to read a stack trace.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // The self-test runs the same case runner as the core's tests.
        getByName("main").kotlin.directories.add("../core/src/sharedTest/kotlin")
        // testdata/ (inputs, cases, expected hashes) goes into debug builds as assets/testdata/.
        getByName("debug").assets.directories.add("build/generated/testdata-assets")
        // The built-in format presets, the same file the iOS app reads (presets/presets.json).
        getByName("main").assets.directories.add("build/generated/presets-assets")
    }
}

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2026.11.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.16.0")
    // The Pro purchase (Store.kt): one one-time product, bought and restored through Google Play.
    implementation("com.android.billingclient:billing-ktx:9.2.1")
    // Anonymous crash reports (Telemetry.kt). Pinned: check the anonymity again at every upgrade.
    implementation("io.sentry:sentry-android-core:8.64.0")

    testImplementation("junit:junit:4.13.2")
}

val copyTestdataAssets = tasks.register<Sync>("copyTestdataAssets") {
    description = "Copies testdata/ (without outputs) into the debug app's assets for the self-test."
    from(rootProject.file("../testdata")) {
        include("cases.json", "expected.json", "input/**")
    }
    into(layout.buildDirectory.dir("generated/testdata-assets/testdata"))
}

val copyPresetsAsset = tasks.register<Sync>("copyPresetsAsset") {
    description = "Copies presets/presets.json into the app's assets."
    from(rootProject.file("../presets")) { include("presets.json") }
    into(layout.buildDirectory.dir("generated/presets-assets"))
}

// Every task that reads the assets: merging them, and lint (the release build runs lintVital, which
// reads the asset folders too and fails without the dependency).
tasks.matching {
    (it.name.startsWith("merge") && it.name.endsWith("Assets")) || it.name.contains("lint", ignoreCase = true)
}.configureEach {
    dependsOn(copyTestdataAssets, copyPresetsAsset)
}
