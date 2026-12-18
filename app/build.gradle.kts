import java.time.Year

// Android app module. Kotlin is built into AGP 9 (design D1).
plugins {
    alias(libs.plugins.android.application)
}

// Release signing (design D12): the keystore lives outside the repository and
// its passwords in ~/.gradle/gradle.properties. A release build without them
// fails here, unless -Pphotoframe.allowUnsigned is given (scripts/dev/check.sh
// builds an unsigned APK only to inspect its permissions).
val releaseKeystore =
    file(
        providers.gradleProperty("photoframe.keystore").orNull
            ?: "${System.getProperty("user.home")}/.config/photo-frame/release.jks",
    )
val releaseStorePassword: String? = providers.gradleProperty("photoframe.storePassword").orNull
val releaseKeyPassword: String? = providers.gradleProperty("photoframe.keyPassword").orNull
val canSignRelease = releaseKeystore.isFile && releaseStorePassword != null && releaseKeyPassword != null
if (!canSignRelease &&
    !providers.gradleProperty("photoframe.allowUnsigned").isPresent &&
    gradle.startParameter.taskNames.any { it.contains("Release") }
) {
    throw GradleException(
        "Release signing is not set up (design D12). Needs the keystore at $releaseKeystore " +
            "and photoframe.storePassword and photoframe.keyPassword in ~/.gradle/gradle.properties.",
    )
}

android {
    namespace = "local.photoframe"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "local.photoframe"
        minSdk = 27
        // The only target device runs API 27 (design D1).
        targetSdk = 27
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // A clock year before this counts as unset (design D10).
        buildConfigField("int", "BUILD_YEAR", Year.now().value.toString())
        // Task 10.5: -Pphotoframe.crashOnStart builds a frame that crashes at start,
        // to prove a broken update can be fixed with install -r. Never set otherwise.
        buildConfigField(
            "boolean",
            "CRASH_ON_START",
            providers.gradleProperty("photoframe.crashOnStart").isPresent.toString(),
        )
    }

    signingConfigs {
        if (canSignRelease) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = "photoframe"
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the provisioned release build (design D12).
            applicationIdSuffix = ".debug"
        }
        release {
            if (canSignRelease) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // Suppressions, each with its reason, live in lint.xml. No baseline.
        lintConfig = file("lint.xml")
    }

    sourceSets {
        // Every :core test suite also runs on API 27 as an instrumented test
        // (design D2, task 3.4). Fixtures travel as classpath resources.
        getByName("androidTest") {
            kotlin.directories.add("../core/src/test/kotlin")
            resources.directories.add("../core/src/test/resources")
            // Same extra test resources as :core (see core/build.gradle.kts).
            resources.directories.add("../config")
            resources.directories.add("src/main/assets")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit)
}
