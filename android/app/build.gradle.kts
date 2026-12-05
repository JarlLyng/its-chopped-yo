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
        versionCode = 1
        // A build for Play internal testing passes -PproTestUnlock=true, which opens the Pro tools
        // until purchases exist (as TestFlight does on iOS) and puts "-test" after the version name,
        // so the bundle is easy to tell apart in Play Console. Play cannot tell the app which track
        // installed it, so the flag is the only way. Never promote such a bundle to production:
        // build a new one without the flag (AGENTS.md).
        val proTestUnlock = providers.gradleProperty("proTestUnlock").orElse("false").get().trim() == "true"
        versionName = if (proTestUnlock) "0.1-test" else "0.1"
        buildConfigField("boolean", "PRO_TEST_UNLOCK", proTestUnlock.toString())
        // The Sentry DSN, empty unless a tester build passes -PsentryDsn=... (or sets it in
        // ~/.gradle/gradle.properties, never in this repo). Empty means Sentry never starts.
        val sentryDsn = providers.gradleProperty("sentryDsn").orElse("").get().trim()
        buildConfigField("String", "SENTRY_DSN", "\"${sentryDsn.replace("\\", "").replace("\"", "")}\"")
    }

    // Signing for a bundle to Play, with the owner's upload key. The key file and its password are
    // read from Gradle properties in ~/.gradle/gradle.properties on the owner's Mac, never from this
    // repo. Without them (CI, and any other machine) release builds stay unsigned, as before.
    val uploadStoreFile = providers.gradleProperty("choppedUploadStoreFile").orNull?.trim()
    val uploadKeyAlias = providers.gradleProperty("choppedUploadKeyAlias").orNull?.trim()
    val uploadPassword = providers.gradleProperty("choppedUploadPassword").orNull
    val canSign = !uploadStoreFile.isNullOrEmpty() && !uploadKeyAlias.isNullOrEmpty() && !uploadPassword.isNullOrEmpty()
    signingConfigs {
        if (canSign) {
            create("upload") {
                storeFile = file(uploadStoreFile!!)
                storePassword = uploadPassword
                keyAlias = uploadKeyAlias
                // A PKCS12 key store, as keytool makes by default, has one password for both.
                keyPassword = uploadPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (canSign) signingConfig = signingConfigs.getByName("upload")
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
    // Anonymous crash reports (Telemetry.kt). Pinned: check the anonymity again at every upgrade.
    implementation("io.sentry:sentry-android-core:8.64.0")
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
