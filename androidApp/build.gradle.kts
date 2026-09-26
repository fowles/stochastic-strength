plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing comes from ~/.gradle/gradle.properties. Without it the project still configures
// (an iOS build's Gradle phase, a debug build), and only packaging a release fails, by name.
val uploadSigning = listOf(
    "STOCHASTIC_UPLOAD_STORE_FILE",
    "STOCHASTIC_UPLOAD_STORE_PASSWORD",
    "STOCHASTIC_UPLOAD_KEY_ALIAS",
    "STOCHASTIC_UPLOAD_KEY_PASSWORD",
).associateWith { providers.gradleProperty(it).orNull?.takeIf(String::isNotBlank) }
val missingUploadSigning = uploadSigning.filterValues { it == null }.keys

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
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "STRAVA_CLIENT_ID", "\"${providers.gradleProperty("STRAVA_CLIENT_ID").getOrElse("")}\"")
        buildConfigField("String", "STRAVA_CLIENT_SECRET", "\"${providers.gradleProperty("STRAVA_CLIENT_SECRET").getOrElse("")}\"")
    }

    signingConfigs {
        if (missingUploadSigning.isEmpty()) {
            create("release") {
                storeFile = file(uploadSigning.getValue("STOCHASTIC_UPLOAD_STORE_FILE")!!)
                storePassword = uploadSigning.getValue("STOCHASTIC_UPLOAD_STORE_PASSWORD")
                keyAlias = uploadSigning.getValue("STOCHASTIC_UPLOAD_KEY_ALIAS")
                keyPassword = uploadSigning.getValue("STOCHASTIC_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (missingUploadSigning.isEmpty()) signingConfig = signingConfigs.getByName("release")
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

if (missingUploadSigning.isNotEmpty()) {
    val message = "Release signing needs ${missingUploadSigning.joinToString()} (set them in ~/.gradle/gradle.properties)."
    tasks.matching { it.name.startsWith("package") && it.name.contains("Release") }.configureEach {
        doFirst { throw GradleException(message) }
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
    implementation(libs.kotlinx.coroutines.core)
    // The UI tests live in :ui; only the Tink-backed token store's device test is left here.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

