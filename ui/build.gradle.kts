import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // Applied explicitly so the extra dependsOn edge below (androidDeviceTest → uiTest) is allowed
    // alongside the default hierarchy.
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
    iosArm64()
    iosSimulatorArm64()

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
        // Compose UI tests written once against the common runComposeUiTest API. Today they run on
        // the emulator through androidDeviceTest; sub-project 3 points iosSimulatorArm64Test here too.
        val uiTest = create("uiTest") {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.jb.compose.ui.test)
            }
        }
        getByName("androidDeviceTest") {
            dependsOn(uiTest)
            dependencies {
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
    }
}

composeCompiler {
    // Treats Kotlin's collection interfaces (and :core's model packages) as stable — see
    // compose-stability.conf. Skippability is a compile-time property, checked by reading the
    // reports below rather than by a runtime recomposition test.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
    reportsDestination = layout.buildDirectory.dir("compose_reports")
    metricsDestination = layout.buildDirectory.dir("compose_metrics")
}
