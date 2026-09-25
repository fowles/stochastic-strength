plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.fowles.stochastic_strength"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "io.github.fowles.stochastic_strength"
        minSdk = 33
        targetSdk = 36
        versionCode = 51
        versionName = "5.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "STRAVA_CLIENT_ID", "\"${providers.gradleProperty("STRAVA_CLIENT_ID").getOrElse("")}\"")
        buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"${providers.gradleProperty("STRAVA_CLIENT_SECRET").getOrElse("")}\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file(providers.gradleProperty("STOCHASTIC_UPLOAD_STORE_FILE").get())
            storePassword =
providers.gradleProperty("STOCHASTIC_UPLOAD_STORE_PASSWORD").get()
            keyAlias = providers.gradleProperty("STOCHASTIC_UPLOAD_KEY_ALIAS").get()
            keyPassword = providers.gradleProperty("STOCHASTIC_UPLOAD_KEY_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
            }
        }
        create("releaseLocal") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    constraints {
        // play-services-base/basement drag in fragment 1.1.0, which Play Console
        // flags as outdated. The app itself is Compose-only and uses no fragments.
        implementation(libs.androidx.fragment)
    }

    implementation(project(":core"))
    implementation(project(":ui"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.play.services.location)
    implementation(libs.tink.android)
    testImplementation(libs.junit)
    implementation(libs.kotlinx.coroutines.core)
    // The UI tests still live here until they move to :ui; they reach :ui's implementation
    // dependencies directly, so those are declared for the test classpaths only.
    testImplementation(libs.vico.compose.m3)
    androidTestImplementation(libs.jb.lifecycle.runtime.compose)
    androidTestImplementation(libs.jb.lifecycle.viewmodel.savedstate)
    androidTestImplementation(libs.filekit.dialogs.compose)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // No test imports espresso, but compose ui-test drives input through it, and the version it
    // pulls in transitively crashes on current API levels (InputManager.getInstance is gone).
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

