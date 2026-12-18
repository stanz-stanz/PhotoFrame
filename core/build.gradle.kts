import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain JVM module: all decision logic, no Android classes (design D2).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        // Restrict :core to JDK 8 APIs, which Android 8.1 (API 27) provides
        // almost completely. The on-device test run covers the remainder.
        jvmTarget.set(JvmTarget.JVM_1_8)
        freeCompilerArgs.add("-Xjdk-release=1.8")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
}

// Data files that tests must validate, loaded as classpath resources at the
// root: config/frame.example.json, config/frame.schema.json and the shipped
// app/src/main/assets/effects.json (tasks 5.2, 9.1).
sourceSets {
    test {
        resources.srcDir("../config")
        resources.srcDir("../app/src/main/assets")
    }
}

dependencies {
    testImplementation(libs.junit)
}
