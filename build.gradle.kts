plugins {
    base
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// ktlint, pinned, on its own classpath so it never mixes with the build's
// Kotlin version (design D13).
val ktlint: Configuration by configurations.creating {
    isCanBeConsumed = false
    attributes {
        // ktlint-cli publishes a plain and a shadowed variant. The plain one lacks
        // its CLI library at runtime, so use the self-contained shadowed jar.
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.SHADOWED))
    }
}

dependencies {
    ktlint(libs.ktlint.cli)
}

val ktlintSources =
    listOf(
        "**/src/**/*.kt",
        "**/*.gradle.kts",
        "!**/build/**",
    )

val ktlintCheck by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Checks Kotlin code style with ktlint."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    args(listOf("--relative") + ktlintSources)
}

tasks.register<JavaExec>("ktlintFormat") {
    group = "formatting"
    description = "Fixes Kotlin code style with ktlint where it can."
    classpath = ktlint
    mainClass.set("com.pinterest.ktlint.Main")
    // Required by ktlint's format mode on JDK 16 and later.
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args(listOf("--format", "--relative") + ktlintSources)
}

// Kotlin sources must be plain ASCII: write non-ASCII text as \u escapes.
// Invisible characters (byte order marks, line separators, combining accents)
// otherwise slip through review and change what a string or test means.
val asciiSourceCheck by tasks.registering {
    group = "verification"
    description = "Fails if a Kotlin source file contains non-ASCII or control characters."
    val sources =
        fileTree(rootDir) {
            include("**/src/**/*.kt", "**/*.gradle.kts")
            exclude("**/build/**", ".gradle/**")
        }
    inputs.files(sources)
    doLast {
        val problems = mutableListOf<String>()
        sources.forEach { file ->
            file.readLines(Charsets.UTF_8).forEachIndexed { i, line ->
                val bad = line.indexOfFirst { it.code > 0x7E || (it.code < 0x20 && it != '\t') }
                if (bad >= 0) {
                    val code = "U+%04X".format(line[bad].code)
                    problems += "${file.relativeTo(rootDir)}:${i + 1}:${bad + 1}: $code (use a \\u escape)"
                }
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException("Non-ASCII characters in Kotlin sources:\n" + problems.joinToString("\n"))
        }
    }
}

tasks.named("check") {
    dependsOn(ktlintCheck, asciiSourceCheck)
}
