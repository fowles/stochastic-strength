import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // Applied explicitly so the default hierarchy's iosMain/iosTest source sets exist to add to
    // (e.g. generateIosBuildConfig's kotlin.sourceSets.getByName("iosMain") below).
    applyDefaultHierarchyTemplate()

    android {
        namespace = "io.github.fowles.stochastic_strength.ui"
        compileSdk = 37
        minSdk = 33
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        withHostTest {}
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "StochasticStrengthKit"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            implementation(libs.jb.compose.runtime)
            implementation(libs.jb.compose.foundation)
            implementation(libs.jb.compose.ui)
            implementation(libs.jb.compose.ui.tooling.preview)
            implementation(libs.jb.compose.material3)
            implementation(libs.jb.navigationevent.compose)
            implementation(libs.jb.lifecycle.viewmodel.compose)
            implementation(libs.jb.lifecycle.runtime.compose)
            implementation(libs.jb.lifecycle.viewmodel.savedstate)
            implementation(libs.jb.navigation.compose)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.vico.compose.m3)
            implementation(libs.reorderable)
            implementation(libs.filekit.dialogs.compose)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // Compose UI tests written once against the common runComposeUiTest API, shared by
        // directory rather than a dependsOn'd source set: androidDeviceTest's tree and the
        // default-hierarchy test tree can't both depend on one Kotlin source set without KGP
        // printing an "Invalid Source Set Dependency Across Trees" warning at configuration time.
        // Adding src/uiTest/kotlin to each consumer's own srcDir sidesteps that entirely. They run
        // on the emulator through androidDeviceTest and on the iOS Simulator through
        // iosSimulatorArm64Test.
        getByName("androidDeviceTest") {
            kotlin.srcDir("src/uiTest/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.jb.compose.ui.test)
                implementation(libs.androidx.test.runner)
                implementation(libs.androidx.junit)
                implementation(libs.junit)
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.androidx.room.testing)
                // Nothing imports espresso, but compose ui-test drives input through it, and the
                // transitive version crashes on current API levels (InputManager.getInstance is gone).
                implementation(libs.androidx.espresso.core)
                implementation(libs.androidx.compose.ui.test.manifest)
            }
        }
        getByName("iosSimulatorArm64Test") {
            kotlin.srcDir("src/uiTest/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.jb.compose.ui.test)
            }
        }
    }
}

// iOS has no BuildConfig: generate the few build-time values the iOS host needs (the Android side
// reads the same gradle properties into BuildConfig).
val generateIosBuildConfig by tasks.registering {
    val versionName = providers.gradleProperty("appVersionName")
    val versionCode = providers.gradleProperty("appVersionCode")
    val clientId = providers.gradleProperty("STRAVA_CLIENT_ID").orElse("")
    val clientSecret = providers.gradleProperty("STRAVA_CLIENT_SECRET").orElse("")
    val outDir = layout.buildDirectory.dir("generated/iosBuildConfig/kotlin")
    inputs.property("versionName", versionName)
    inputs.property("versionCode", versionCode)
    inputs.property("clientId", clientId)
    inputs.property("clientSecret", clientSecret)
    outputs.dir(outDir)
    doLast {
        // Escape so a property value containing a backslash, quote or `$` can't break out of its
        // Kotlin string literal (or start a template) in the generated source.
        fun String.asKotlinStringLiteral() =
            replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
        val file = outDir.get().file("io/github/fowles/stochastic_strength/ios/IosBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |package io.github.fowles.stochastic_strength.ios
            |
            |/** Generated by :ui:generateIosBuildConfig from gradle properties. Do not edit. */
            |object IosBuildConfig {
            |    const val VERSION_NAME: String = "${versionName.get().asKotlinStringLiteral()}"
            |    const val VERSION_CODE: String = "${versionCode.get().asKotlinStringLiteral()}"
            |    const val STRAVA_CLIENT_ID: String = "${clientId.get().asKotlinStringLiteral()}"
            |    const val STRAVA_CLIENT_SECRET: String = "${clientSecret.get().asKotlinStringLiteral()}"
            |}
            |""".trimMargin(),
        )
    }
}
kotlin.sourceSets.getByName("iosMain").kotlin.srcDir(generateIosBuildConfig)

composeCompiler {
    // Treats Kotlin's collection interfaces (and :core's model packages) as stable — see
    // compose-stability.conf. Skippability is a compile-time property, checked by reading the
    // reports below rather than by a runtime recomposition test.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
    reportsDestination = layout.buildDirectory.dir("compose_reports")
    metricsDestination = layout.buildDirectory.dir("compose_metrics")
}
