# Shared KMP Core (iPhone sub-project 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extract domain, data and the workout state machine into a Kotlin Multiplatform `:core` module
that also compiles for iOS, with the Android app behaving identically — plus DB v22 persist + resume
and an "End workout…" (Save / Discard) dialog.

**Architecture:** `:app` is renamed `:androidApp`; a new KMP library `:core` (android, jvm, iosArm64,
iosSimulatorArm64) receives `domain/`, `data/` and the workout controller files unchanged in package.
JVM-only APIs are swapped for multiplatform ones *in place first* (each against golden output), then the
files move. Room goes multiplatform (connection-based migrations, `useWriterConnection` transactions)
while Android keeps its current SQLite path.

**Tech Stack:** Kotlin 2.4.20, AGP 9.4.1 (`com.android.kotlin.multiplatform.library`), Gradle 9.7.1,
Room 2.8.5 (KMP) + `androidx.room` Gradle plugin, androidx.sqlite `sqlite-bundled` 2.6.2 (JVM/iOS only),
kotlinx-datetime 0.8.0, kotlinx-serialization-json 1.11.0 (tree API only), Ktor client 3.6.0,
androidx.annotation 1.11.0, jj (Jujutsu).

**Spec:** `docs/superpowers/specs/2026-09-24-ios-kmp-core-design.md` — read §7 "Amendments" first;
it supersedes earlier sections where they conflict.

## Global Constraints

- Before **any** gradle call: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
- Version control is **jj**: finish each task with `jj commit -m "<msg>"` (message ends with a blank
  line then `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`). Never `jj describe`, never
  `jj new -m`, never push, never move a bookmark, never `git commit`.
- Package names never change: everything stays `io.github.fowles.stochastic_strength.*`.
- `:core` must never depend on Compose (no `androidx.compose.*` import, no compose plugin).
- `applicationId` stays `io.github.fowles.stochastic_strength`; the database file stays
  `stochastic_strength.db`; the Tink pref files/keys stay byte-for-byte the same names.
- The app has real users: every DB version bump gets a `Migration` + a migration test; no destructive
  fallback of any kind; a failed open must crash.
- Behavior gates, every task: all unit tests green; all instrumented tests green (an emulator is
  normally running — just run `connected…Test`); `BeliefScoreTest` passes **unmodified** (the held-out
  score is pinned; re-baselining is a human decision — if it moves, STOP and report).
- `app/src/test/resources/backtest/` is **gitignored real user data** (`history.json`). It is not in
  version control; moving it is a filesystem `mv`, and `.gitignore` must follow it.
- `jj commit` snapshots the whole working copy — don't leave stray files in the repo.
- Kotlin style: match the surrounding code; comments explain *why*, as the codebase does.

## Commands (after Task 2)

```bash
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:testDebugUnitTest                # app-side JVM unit tests (UI helpers)
./gradlew :androidApp:connectedDebugAndroidTest        # Compose/Tink instrumented tests
./gradlew :core:jvmTest                                # domain tests, backtest, JVM migration tests
./gradlew :core:iosSimulatorArm64Test                  # commonTest on the iOS simulator
./gradlew :core:connectedAndroidDeviceTest             # Room-backed instrumented tests (from Task 11)
./gradlew :core:compileKotlinIosSimulatorArm64         # the "really shared" gate (from Task 11)
```

If a task name differs in practice, run `./gradlew :core:tasks --all | grep -i test` and use the real
name; then fix this block and the CLAUDE.md commands in Task 16.

## File structure (end state)

```
settings.gradle.kts                 include(":androidApp", ":core")
gradle/libs.versions.toml           + kmp/room plugins, datetime, json, ktor, sqlite-bundled, annotation
androidApp/                         (renamed from app/) Activity, service, receivers, ViewModels + screens,
                                    DebugSeeder, StochasticStrengthApp (thin, wraps AppContainer),
  src/main/.../platform/            TinkTokenVault, AndroidLogger, AndroidStravaNotifier
  src/main/.../ui/workout/EndWorkoutDialog.kt   (new)
  compose-stability.conf            + :core types used as composable parameters
core/
  build.gradle.kts                  KMP: android (device tests), jvm, iosArm64, iosSimulatorArm64
  schemas/                          (moved from app/schemas) Room schema JSON 9..22
  src/commonMain/kotlin/io/github/fowles/stochastic_strength/
    AppContainer.kt                 the singletons StochasticStrengthApp owned
    util/Decimal.kt, util/Time.kt   String.format / currentTimeMillis replacements
    platform/Logger.kt
    data/…                          (moved) entities, DAOs, AppDatabase, migrations, seed
    data/DatabaseTransaction.kt     AppDatabase.transaction {}
    data/model/SessionPlan.kt, data/dao/SessionPlanDao.kt       (new, v22)
    domain/…                        (moved) incl. strava/{TokenVault,StravaNotifier,StravaCredentials}.kt
    domain/model/SessionPlanSnapshot.kt                         (new)
    ui/WorkoutSummaryData.kt        (moved; pure DB → summary)
    ui/workout/{WorkoutSessionController,WorkoutState,WorkoutCommand,
                WorkoutNotificationState,WorkoutSessionBus}.kt  (moved)
  src/androidMain/kotlin/…/data/AndroidDatabase.kt              Room.databaseBuilder(context, …)
  src/commonTest/kotlin/…/util/DecimalTest.kt                   runs on JVM and iOS simulator
  src/jvmTest/kotlin/…              pure tests + backtest (moved from app/src/test) + JVM migration tests
  src/jvmTest/resources/backtest/   (gitignored; moved by mv)
  src/androidDeviceTest/kotlin/…    Room-backed instrumented tests (moved from app/src/androidTest)
```

---

### Task 1: Capture golden baselines (before anything changes)

Golden files are produced by the **current** code so later tasks can prove output didn't drift.

**Files:**
- Create: `app/src/test/java/io/github/fowles/stochastic_strength/domain/GoldenFixtures.kt`
- Create: `app/src/test/java/io/github/fowles/stochastic_strength/domain/GoldenCaptureTest.kt`
- Create: `app/src/test/resources/golden/backup.json`, `app/src/test/resources/golden/strava.json` (generated)
- Create: `docs/superpowers/plans/2026-09-24-ios-kmp-core-baseline-composables.txt` (copied report)

**Interfaces:**
- Produces: `GoldenFixtures.backup(): WorkoutBackup`, `GoldenFixtures.stravaSession(): WorkoutSession`,
  `GoldenFixtures.stravaSets(): List<WorkoutSet>`, `GoldenFixtures.stravaNames(): Map<Long, String>`;
  golden files at `src/test/resources/golden/{backup,strava}.json` (moved to `core/src/jvmTest/resources/golden/` in Task 11).

- [ ] **Step 1: Write the fixtures.** They must exercise every field, nulls, enums, negative-free
  fractional floats, and a Strava set with and without `durationSeconds`, with and without weight.

```kotlin
package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.model.BaselineChangeReason
import io.github.fowles.stochastic_strength.data.model.BaselineOverride
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.ExerciseHurtState
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.data.model.LocationExcludedExercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SavedWorkout
import io.github.fowles.stochastic_strength.data.model.SavedWorkoutExercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.Sex
import io.github.fowles.stochastic_strength.data.model.StrengthLevel
import io.github.fowles.stochastic_strength.data.model.UserProfile
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.domain.backup.WorkoutBackup

/** Fixed inputs whose serialized output the pre-KMP build recorded as golden files. */
object GoldenFixtures {
    fun backup() = WorkoutBackup(
        formatVersion = WorkoutBackup.FORMAT_VERSION,
        dbVersion = 21,
        exportedAt = 1_758_000_000_123L,
        exercises = listOf(
            Exercise(id = 1, name = "Barbell Squat", primaryMuscle = MuscleGroup.QUADS,
                secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = Equipment.BARBELL, isDisliked = false, isUnilateral = false,
                isTimed = false, isAsymmetric = false),
            Exercise(id = 2, name = "Plank \"hold\" \\ é", primaryMuscle = MuscleGroup.CORE,
                equipment = Equipment.BODYWEIGHT, isDisliked = true, isUnilateral = false,
                isTimed = true, isAsymmetric = true),
        ),
        knownLocations = listOf(KnownLocation(id = 3, name = "Home gym", latitude = 40.712776, longitude = -74.005974)),
        locationExcludedExercises = listOf(LocationExcludedExercise(locationId = 3, exerciseId = 2)),
        workoutSessions = listOf(
            WorkoutSession(id = 10, locationId = 3, startTime = 1_757_000_000_000L, endTime = 1_757_003_600_000L, stravaActivityId = 987654321012L),
            WorkoutSession(id = 11, locationId = null, startTime = 1_757_100_000_000L, endTime = null, stravaActivityId = null),
        ),
        workoutSets = listOf(
            WorkoutSet(id = 100, sessionId = 10, exerciseId = 1, setNumber = 1, targetWeight = 102.5f,
                targetReps = 5, actualReps = 5, feedback = SetFeedback.RIR_2_4,
                completedAt = 1_757_000_600_000L, durationSeconds = null, circuitId = 1),
            WorkoutSet(id = 101, sessionId = 10, exerciseId = 2, setNumber = 1, targetWeight = 0f,
                targetReps = 60, actualReps = null, feedback = null,
                completedAt = null, durationSeconds = 45, circuitId = null),
            WorkoutSet(id = 102, sessionId = 10, exerciseId = 1, setNumber = 2, targetWeight = 0.1f,
                targetReps = 5, actualReps = null, feedback = SetFeedback.HURT,
                completedAt = 1_757_000_900_000L, durationSeconds = null, circuitId = 1),
        ),
        userProfile = listOf(UserProfile(id = 1, sex = Sex.FEMALE, strengthLevel = StrengthLevel.MEDIUM,
            weightUnit = WeightUnit.LBS, preferredExerciseCount = 4, preferredRepMin = 6, preferredRepMax = null)),
        baselineOverrides = listOf(
            BaselineOverride(id = 5, sessionId = null, muscleGroup = MuscleGroup.CHEST,
                baselineWeight = 61.25f, asOf = 1_756_000_000_000L, reason = BaselineChangeReason.values().first()),
        ),
        exerciseHurtState = listOf(ExerciseHurtState(exerciseId = 1, isHurt = true, asOf = 1_757_000_900_000L)),
        savedWorkouts = listOf(SavedWorkout(id = 7, name = "", createdAt = 1_755_000_000_000L)),
        savedWorkoutExercises = listOf(
            SavedWorkoutExercise(id = 8, workoutId = 7, exerciseId = 1, position = 0, reps = 5, sets = 5, circuitId = 2, weight = 100f),
            SavedWorkoutExercise(id = 9, workoutId = 7, exerciseId = 2, position = 1, reps = null, sets = 3, circuitId = null, weight = null),
        ),
    )

    fun stravaSession() = WorkoutSession(id = 10, locationId = 3, startTime = 1_757_000_000_456L, endTime = 1_757_003_600_999L)
    fun stravaSets() = backup().workoutSets.filter { it.sessionId == 10L }
    fun stravaNames() = mapOf(1L to "Barbell Squat", 2L to "Plank")
}
```

If a constructor parameter name differs from the model (e.g. `WorkoutBackup.FORMAT_VERSION`,
`UserProfile` fields), read the model file and match it — the point is *every field populated at least
once with a non-default and once with null where nullable*. Do not change any model.

- [ ] **Step 2: Write the capture test** — it writes the golden files when they're missing and
  otherwise asserts nothing (it is deleted in Task 5 once the comparison tests exist).

```kotlin
package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.domain.backup.BackupJsonBuilder
import io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilder
import java.io.File
import java.util.TimeZone
import org.junit.Test

/** One-shot recorder of the pre-KMP serializers' output. Deleted in Task 5. */
class GoldenCaptureTest {
    @Test
    fun capture() {
        // Strava's utc_offset depends on the zone; pin one with DST so the offset is non-trivial.
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        val dir = File("src/test/resources/golden").apply { mkdirs() }
        File(dir, "backup.json").writeText(BackupJsonBuilder.build(GoldenFixtures.backup()))
        File(dir, "strava.json").writeText(
            StravaJsonBuilder().build(GoldenFixtures.stravaSession(), GoldenFixtures.stravaSets(), GoldenFixtures.stravaNames())
        )
    }
}
```

- [ ] **Step 3: Run it and inspect the files**

Run: `./gradlew :app:testDebugUnitTest --tests "*GoldenCaptureTest"`
Expected: PASS; `app/src/test/resources/golden/backup.json` contains `"format"`, all ten `tables`
keys; `strava.json` contains `"utc_offset":-14400` (EDT in September) and three `sets`.

- [ ] **Step 4: Capture the Compose skippability baseline**

Run: `./gradlew :app:compileDebugKotlin --rerun-tasks && cp app/build/compose_reports/app-composables.txt docs/superpowers/plans/2026-09-24-ios-kmp-core-baseline-composables.txt`
Expected: file exists and contains `restartable skippable` lines.

- [ ] **Step 5: Record the current test counts** (for the final report) by running
  `./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest` and noting the totals from
  `app/build/reports/tests/*/index.html` in the commit message body.

- [ ] **Step 6: Commit**

```bash
jj commit -m "test: record golden backup/Strava JSON and compose report before KMP

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Rename `:app` → `:androidApp`, create empty KMP `:core`

**Files:**
- Move: `app/` → `androidApp/` (filesystem `mv`)
- Modify: `settings.gradle.kts`, `build.gradle.kts` (root), `gradle/libs.versions.toml`, `.gitignore`
- Modify: `androidApp/build.gradle.kts` (depend on `:core`)
- Create: `core/build.gradle.kts`
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/util/Time.kt`
- Create: `core/src/commonTest/kotlin/io/github/fowles/stochastic_strength/util/TimeTest.kt`

**Interfaces:**
- Produces: `fun nowMs(): Long` in package `io.github.fowles.stochastic_strength.util` (`:core`).
- Produces: module `:core` with source sets `commonMain`, `androidMain`, `jvmMain`, `iosMain`,
  `commonTest`, `jvmTest`, `androidDeviceTest`.

- [ ] **Step 1: Move the module directory and fix references**

```bash
mv app androidApp
grep -rn --exclude-dir=build --exclude-dir=.gradle --exclude-dir=.jj --exclude-dir=.git -E '(^|[^a-zA-Z_])app/' . \
  --include='*.kts' --include='*.md' --include='*.properties' --include='*.toml' --include='.gitignore' --include='*.sh' | grep -v 'docs/superpowers/'
```

Update every hit that means the module directory. Known: `.gitignore` (`/app/src/test/resources/backtest/`
→ `/androidApp/src/test/resources/backtest/`), `CLAUDE.md` (leave for Task 16), memory files (not in repo — skip).
Historical docs under `docs/superpowers/` are not updated.

- [ ] **Step 2: `settings.gradle.kts`** — replace `include(":app")` with:

```kotlin
include(":androidApp", ":core")
```

- [ ] **Step 3: Version catalog** — add to `gradle/libs.versions.toml`:

```toml
[versions]
kotlinxDatetime = "0.8.0"
ktor = "3.6.0"
sqlite = "2.6.2"
androidxAnnotation = "1.11.0"
androidxTestRunner = "1.7.0"

[libraries]
kotlinx-datetime = { group = "org.jetbrains.kotlinx", name = "kotlinx-datetime", version.ref = "kotlinxDatetime" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "kotlinxSerialization" }
ktor-client-core = { group = "io.ktor", name = "ktor-client-core", version.ref = "ktor" }
ktor-client-okhttp = { group = "io.ktor", name = "ktor-client-okhttp", version.ref = "ktor" }
ktor-client-darwin = { group = "io.ktor", name = "ktor-client-darwin", version.ref = "ktor" }
androidx-sqlite-bundled = { group = "androidx.sqlite", name = "sqlite-bundled", version.ref = "sqlite" }
androidx-annotation = { group = "androidx.annotation", name = "annotation", version.ref = "androidxAnnotation" }
androidx-test-runner = { group = "androidx.test", name = "runner", version.ref = "androidxTestRunner" }

[plugins]
kotlin-multiplatform = { id = "org.jetbrains.kotlin.multiplatform", version.ref = "kotlin" }
android-kotlin-multiplatform-library = { id = "com.android.kotlin.multiplatform.library", version.ref = "agp" }
room = { id = "androidx.room", version.ref = "room" }
```

(Merge into the existing sections; don't duplicate section headers. If `androidx.test:runner:1.7.0`
doesn't resolve, use the newest stable from `https://dl.google.com/android/maven2/androidx/test/runner/maven-metadata.xml`.)

- [ ] **Step 4: Root `build.gradle.kts`** — add the three new plugins `apply false`:

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.room) apply false
}
```

- [ ] **Step 5: Create `core/build.gradle.kts`** (Room is wired in Task 11 when the entities arrive)

```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "io.github.fowles.stochastic_strength.core"
        compileSdk = 37
        minSdk = 33
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.junit)
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
```

If `compilerOptions` is not accepted inside `android {}` for this AGP, delete that line (AGP's default
for the KMP android target is fine) — the app's `compileOptions` stays Java 11.

- [ ] **Step 6: Depend on `:core` from the app** — in `androidApp/build.gradle.kts` `dependencies {}` add
  `implementation(project(":core"))`.

- [ ] **Step 7: Write the failing common test** `core/src/commonTest/kotlin/io/github/fowles/stochastic_strength/util/TimeTest.kt`

```kotlin
package io.github.fowles.stochastic_strength.util

import kotlin.test.Test
import kotlin.test.assertTrue

class TimeTest {
    @Test
    fun nowMs_isAfter2025() {
        // 2025-01-01T00:00:00Z. Catches a seconds-vs-millis slip, which is the only way to get this wrong.
        assertTrue(nowMs() > 1_735_689_600_000L)
    }
}
```

Run: `./gradlew :core:jvmTest`
Expected: FAIL — `Unresolved reference: nowMs`.

- [ ] **Step 8: Implement** `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/util/Time.kt`

```kotlin
package io.github.fowles.stochastic_strength.util

import kotlin.time.Clock

/** Wall-clock epoch milliseconds — the common-code stand-in for `System.currentTimeMillis()`. */
fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
```

- [ ] **Step 9: Verify everything builds and passes on all targets**

Run: `./gradlew :core:jvmTest :core:iosSimulatorArm64Test :androidApp:assembleDebug :androidApp:testDebugUnitTest`
Expected: all PASS / BUILD SUCCESSFUL. Then `./gradlew :androidApp:connectedDebugAndroidTest` — PASS
(nothing moved yet, so the counts match Task 1's).

- [ ] **Step 10: Commit**

```bash
jj commit -m "build: rename :app to :androidApp and add an empty KMP :core module

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 3: `Decimal.format` and `nowMs()` replace `String.format` / `System.currentTimeMillis()`

The algorithm below was validated against `String.format(Locale.US, "%.Nf", x)` on 1.2 million
values (random doubles, widened floats, grid weights, edge cases) with zero mismatches: Java rounds the
**shortest** decimal representation of the double HALF_UP (`1.005` → `1.01`, `0.15` → `0.2`).

**Files:**
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/util/Decimal.kt`
- Create: `core/src/commonTest/kotlin/io/github/fowles/stochastic_strength/util/DecimalTest.kt`
- Create: `core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/util/DecimalMatchesJavaTest.kt`
- Modify (androidApp `src/main/java/io/github/fowles/stochastic_strength/`):
  `domain/WeightFormatter.kt:17,19,114`, `domain/belief/PrescriptionTrace.kt:63,74,82,99,120`,
  `domain/strava/StravaExporter.kt:218` (and `:129` for time),
  every `System.currentTimeMillis()` in `domain/`, `data/`, and `ui/workout/WorkoutSessionController.kt`

**Interfaces:**
- Produces: `object Decimal { fun format(value: Double, places: Int): String; fun format(value: Float, places: Int): String }`
  in `io.github.fowles.stochastic_strength.util`. Output always uses `.` as the separator.

- [ ] **Step 1: Write the failing common test** (values generated by Java's `String.format`)

```kotlin
package io.github.fowles.stochastic_strength.util

import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected strings are Java's `String.format(Locale.US, "%.Nf", x)` output, recorded verbatim. */
class DecimalTest {
    private data class Case(val value: Double, val places: Int, val expected: String)
    private data class FloatCase(val value: Float, val places: Int, val expected: String)

    private val cases = listOf(
        Case(0.0, 0, "0"), Case(0.0, 1, "0.0"), Case(-0.0, 1, "-0.0"),
        Case(0.15, 1, "0.2"), Case(0.25, 1, "0.3"), Case(1.005, 2, "1.01"), Case(0.125, 2, "0.13"),
        Case(0.5, 0, "1"), Case(1.5, 0, "2"), Case(2.5, 0, "3"), Case(0.5, 2, "0.50"),
        Case(-0.04, 0, "-0"), Case(-0.04, 1, "-0.0"), Case(-0.05, 1, "-0.1"),
        Case(1.0E-5, 1, "0.0"), Case(9.95, 1, "10.0"), Case(9.96, 0, "10"), Case(99.95, 1, "100.0"),
        Case(102.5, 0, "103"), Case(102.5, 2, "102.50"), Case(1234567.891, 1, "1234567.9"),
        Case(1.2345678E7, 2, "12345678.00"), Case(0.96, 1, "1.0"), Case(0.05, 1, "0.1"),
        Case(220.462, 1, "220.5"), Case(-3.14159, 2, "-3.14"),
        Case(1.0E21, 1, "1000000000000000000000.0"), Case(0.1, 2, "0.10"),
    )
    private val floatCases = listOf(
        FloatCase(0.15f, 1, "0.2"), FloatCase(2.25f, 1, "2.3"), FloatCase(61.25f, 1, "61.3"),
        FloatCase(0.1f, 2, "0.10"), FloatCase(99.95f, 1, "99.9"), FloatCase(99.95f, 0, "100"),
    )

    @Test
    fun matchesJavaFormat() {
        for (c in cases) assertEquals(c.expected, Decimal.format(c.value, c.places), "$c")
        for (c in floatCases) assertEquals(c.expected, Decimal.format(c.value, c.places), "$c")
    }
}
```

Run: `./gradlew :core:jvmTest --tests "*DecimalTest"` — Expected: FAIL (`Unresolved reference: Decimal`).

- [ ] **Step 2: Write the JVM property test** — `String.format` is the arbiter; never loosen this test.

```kotlin
package io.github.fowles.stochastic_strength.util

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalMatchesJavaTest {
    @Test
    fun agreesWithStringFormatOnRandomValues() {
        val r = Random(42)
        repeat(200_000) { i ->
            val x = when (i % 4) {
                0 -> r.nextDouble() * 500
                1 -> (r.nextDouble() * 300).toFloat().toDouble() // a widened Float, as WeightFormatter passes
                2 -> kotlin.math.round(r.nextDouble() * 4000) / 40.0 // on the 2.5 kg grid
                else -> (r.nextDouble() - 0.5) * 10.0.pow(r.nextInt(12) - 6)
            }
            for (p in 0..3) assertEquals("x=$x p=$p", String.format(Locale.US, "%.${p}f", x), Decimal.format(x, p))
        }
    }

    private fun Double.pow(n: Int) = Math.pow(this, n.toDouble())
}
```

- [ ] **Step 3: Implement** `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/util/Decimal.kt`

```kotlin
package io.github.fowles.stochastic_strength.util

import kotlin.math.abs

/**
 * Fixed-point formatting identical to the JVM's `String.format(Locale.US, "%.Nf", x)`, for common
 * code (Kotlin/Native has no `String.format`). Java rounds the *shortest* decimal representation of
 * the double HALF_UP — `1.005` → `1.01` even though the binary value is just below it — so this works
 * on `toString()`'s digits rather than on arithmetic. A Float is widened first, exactly as Java's
 * formatter widens it. The separator is always '.': the app is English-only.
 */
object Decimal {
    fun format(value: Float, places: Int): String = format(value.toDouble(), places)

    fun format(value: Double, places: Int): String {
        require(places >= 0) { "places must be >= 0, was $places" }
        if (value.isNaN() || value.isInfinite()) return value.toString()
        val negative = value < 0.0 || (value == 0.0 && 1.0 / value < 0.0)
        var (digits, pointPos) = shortestDigits(abs(value))

        val keep = pointPos + places
        if (keep < digits.size) {
            val roundUp = keep >= 0 && digits[keep] >= 5
            digits = if (keep > 0) digits.subList(0, keep).toMutableList() else mutableListOf()
            if (roundUp) {
                var i = digits.lastIndex
                while (i >= 0 && digits[i] == 9) { digits[i] = 0; i-- }
                if (i >= 0) digits[i]++ else { digits.add(0, 1); pointPos++ }
            }
        }

        val sb = StringBuilder()
        if (negative) sb.append('-')
        if (pointPos <= 0) sb.append('0') else for (i in 0 until pointPos) sb.append(digits.getOrElse(i) { 0 })
        if (places > 0) {
            sb.append('.')
            for (k in 0 until places) {
                val i = pointPos + k
                sb.append(if (i < 0) 0 else digits.getOrElse(i) { 0 })
            }
        }
        return sb.toString()
    }

    /**
     * The significant digits of [x] (≥ 0) as `toString()` prints them, and where the decimal point
     * falls: `pointPos` digits precede it (≤ 0 means leading zeros after "0.").
     */
    private fun shortestDigits(x: Double): Pair<MutableList<Int>, Int> {
        val s = x.toString()
        val e = s.indexOfFirst { it == 'E' || it == 'e' }
        val mantissa = if (e >= 0) s.substring(0, e) else s
        val exponent = if (e >= 0) s.substring(e + 1).toInt() else 0
        val dot = mantissa.indexOf('.')
        val intPart = if (dot >= 0) mantissa.substring(0, dot) else mantissa
        val fracPart = if (dot >= 0) mantissa.substring(dot + 1) else ""
        val digits = (intPart + fracPart).map { it - '0' }.toMutableList()
        var pointPos = intPart.length + exponent
        while (digits.size > 1 && digits[0] == 0) { digits.removeAt(0); pointPos-- }
        if (digits.all { it == 0 }) return mutableListOf(0) to 1
        return digits to pointPos
    }
}
```

- [ ] **Step 4: Run on JVM and on the iOS simulator**

Run: `./gradlew :core:jvmTest --tests "*Decimal*" :core:iosSimulatorArm64Test`
Expected: PASS on both. If only iOS fails, print `x.toString()` for the failing case in the test
message: Kotlin/Native's `Double.toString` must yield shortest-round-trip digits; if it does not,
fix `shortestDigits` for Native (never the expectations).

- [ ] **Step 5: Replace the call sites** (androidApp, soon-to-move code only; UI files keep `String.format` until sub-project 2)

| File:line | Old | New |
|---|---|---|
| `domain/WeightFormatter.kt:17` | `"%.1f kg".format(kg)` | `"${Decimal.format(kg, 1)} kg"` |
| `domain/WeightFormatter.kt:19` | `"%.0f lbs".format(unit.fromKg(kg))` | `"${Decimal.format(unit.fromKg(kg), 0)} lbs"` |
| `domain/WeightFormatter.kt:114` | `"%.1f".format(plate)` | `Decimal.format(plate, 1)` |
| `domain/belief/PrescriptionTrace.kt` (5×) | `"%.0f".format(v)` / `"%.2f".format(v)` | `Decimal.format(v, 0)` / `Decimal.format(v, 2)` |
| `domain/strava/StravaExporter.kt:218` | `"Duration: $mins:%02d".format(secs)` | `"Duration: $mins:${secs.toString().padStart(2, '0')}"` |

Add `import io.github.fowles.stochastic_strength.util.Decimal` where used. Then replace every
`System.currentTimeMillis()` under `domain/`, `data/` and in `ui/workout/WorkoutSessionController.kt`
with `nowMs()` (`import io.github.fowles.stochastic_strength.util.nowMs`). Verify none remain:

Run: `grep -rn 'System.currentTimeMillis\|\.format(' androidApp/src/main/java/io/github/fowles/stochastic_strength/{domain,data} androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionController.kt | grep -v 'WeightFormatter.format\|dateFormat.format\|DateTimeFormatter'`
Expected: no output. (`StravaTokenStore` is rewritten in Task 7 — replace its call too.)

- [ ] **Step 6: Run the affected suites**

Run: `./gradlew :androidApp:testDebugUnitTest :core:jvmTest`
Expected: PASS — in particular `WeightFormatterTest`, `WeightFormatterDiffersOnGridTest`,
`PrescriptionTraceTest`, `StravaDescriptionTest`, `BeliefScoreTest`.

- [ ] **Step 7: Commit**

```bash
jj commit -m "refactor: common Decimal.format and nowMs replace String.format and currentTimeMillis

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: kotlinx-datetime replaces `java.time` / `SimpleDateFormat` in shared code

**Files:**
- Modify: `androidApp/build.gradle.kts` (add `implementation(libs.kotlinx.datetime)` — moves to `:core` in Task 11)
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/history/HistoryRows.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/belief/PrescriptionTrace.kt:12-14,32,64`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaJsonBuilder.kt:7-10,22-24,38-40`
- Modify (UI boundary only): `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/history/HistoryScreen.kt`,
  `ui/history/HistoryViewModel.kt`, and any other file the compiler flags
- Test: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/history/HistoryRowsTest.kt`,
  `domain/belief/PrescriptionTraceTest.kt`, `domain/strava/StravaJsonBuilderTest.kt` (existing)

**Interfaces:**
- Produces: `HistoryRow.MonthHeader(val month: kotlinx.datetime.YearMonth)`,
  `HistoryRow.Entry(val itemIndex: Int, val date: kotlinx.datetime.LocalDate)`,
  `HistoryRows.localDate(epochMs: Long, zone: kotlinx.datetime.TimeZone): LocalDate`,
  `HistoryRows.workoutDays(startTimesMs: List<Long>, zone: TimeZone): Set<LocalDate>`,
  `HistoryRows.buildRows(dates: List<LocalDate>)`, `HistoryRows.firstRowIndexForDate(rows, date: LocalDate)`.

- [ ] **Step 1: Convert `HistoryRows.kt`**

```kotlin
package io.github.fowles.stochastic_strength.domain.history

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth

sealed interface HistoryRow {
    data class MonthHeader(val month: YearMonth) : HistoryRow
    data class Entry(val itemIndex: Int, val date: LocalDate) : HistoryRow
}

object HistoryRows {

    fun localDate(epochMs: Long, zone: TimeZone): LocalDate =
        Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date

    fun workoutDays(startTimesMs: List<Long>, zone: TimeZone): Set<LocalDate> =
        startTimesMs.map { localDate(it, zone) }.toSet()

    fun buildRows(dates: List<LocalDate>): List<HistoryRow> {
        val rows = mutableListOf<HistoryRow>()
        var currentMonth: YearMonth? = null
        dates.forEachIndexed { index, date ->
            val month = date.yearMonth
            if (month != currentMonth) {
                rows += HistoryRow.MonthHeader(month)
                currentMonth = month
            }
            rows += HistoryRow.Entry(index, date)
        }
        return rows
    }

    fun firstRowIndexForDate(rows: List<HistoryRow>, date: LocalDate): Int? {
        val idx = rows.indexOfFirst { it is HistoryRow.Entry && it.date == date }
        return if (idx >= 0) idx else null
    }
}
```

(If `LocalDate.yearMonth` is not the 0.8.0 spelling, use `YearMonth(date.year, date.month)`.)

- [ ] **Step 2: Update `HistoryRowsTest`** — replace `java.time.LocalDate.of(y, m, d)` with
  `kotlinx.datetime.LocalDate(y, m, d)`, `YearMonth.of(y, m)` with `kotlinx.datetime.YearMonth(y, m)`,
  and `ZoneId.of("…")` with `TimeZone.of("…")`. Keep every assertion's meaning unchanged.

Run: `./gradlew :androidApp:testDebugUnitTest --tests "*HistoryRowsTest"` — Expected: FAIL to compile until
Step 3 fixes the UI callers, then PASS.

- [ ] **Step 3: Convert the UI boundary** (`HistoryScreen.kt`, `HistoryViewModel.kt`, `MonthCalendar`
  if it consumes these types): pass `TimeZone.currentSystemDefault()` where `ZoneId.systemDefault()`
  was passed to `HistoryRows`; where UI code needs `java.time` (e.g. `YearMonth.format`, `TextStyle`,
  the paged calendar), convert at the boundary with the JVM helpers `toJavaLocalDate()` /
  `toKotlinLocalDate()` from `kotlinx.datetime` (and `java.time.YearMonth.of(m.year, m.month.number)`
  for a `YearMonth`). The UI stays `java.time` internally until sub-project 2.

- [ ] **Step 4: `PrescriptionTrace.kt`** — replace the `SimpleDateFormat("MMM d", Locale.US)` date
  with a kotlinx format (same output: `Sep 7`):

```kotlin
private val dateFormat = LocalDate.Format {
    monthName(MonthNames.ENGLISH_ABBREVIATED); char(' '); day(Padding.NONE)
}
private fun formatDay(epochMs: Long): String =
    dateFormat.format(Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault()).date)
```

and line 64 becomes `"last updated ${formatDay(foldedAt)}"`. Imports: `kotlin.time.Instant`,
`kotlinx.datetime.{LocalDate, TimeZone, toLocalDateTime}`, `kotlinx.datetime.format.{MonthNames, Padding, char}`.
(If `day(...)` is spelled `dayOfMonth(...)` in 0.8.0, use that.) Remove the `java.text`/`java.util` imports.

- [ ] **Step 5: `StravaJsonBuilder.kt`** — replace the `java.time` block (JSON stays org.json until Task 5):

```kotlin
val tz = TimeZone.currentSystemDefault()
val startInstant = Instant.fromEpochSeconds(startMs.floorDiv(1000L))   // truncate to whole seconds
val startTimeStr = startInstant.toString()                             // ISO-8601, "Z"
val utcOffsetSec = tz.offsetAt(startInstant).totalSeconds
```

and each set's start time: `Instant.fromEpochSeconds(it.floorDiv(1000L)).toString()`.
`kotlin.time.Instant.toString()` prints ISO-8601 in UTC with `Z` and omits a zero fraction, matching
`DateTimeFormatter.ISO_INSTANT` for whole seconds. Imports: `kotlin.time.Instant`,
`kotlinx.datetime.{TimeZone, offsetAt}`.

- [ ] **Step 6: Run the affected tests and the golden comparison**

Add to `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/strava/StravaJsonBuilderTest.kt`:

```kotlin
@Test
fun matchesPreKmpGoldenOutput() {
    val previous = java.util.TimeZone.getDefault()
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
    try {
        val built = StravaJsonBuilder().build(
            GoldenFixtures.stravaSession(), GoldenFixtures.stravaSets(), GoldenFixtures.stravaNames(),
        )
        val golden = java.io.File("src/test/resources/golden/strava.json").readText()
        org.junit.Assert.assertEquals(org.json.JSONObject(golden).toString(), org.json.JSONObject(built).toString())
    } finally {
        java.util.TimeZone.setDefault(previous)
    }
}
```

(`TimeZone.currentSystemDefault()` on the JVM reads `java.util.TimeZone.getDefault()`, so the pin
applies. Comparing re-serialized org.json objects is order-stable here because both sides are parsed
by the same library into the same `HashMap` order.)

Run: `./gradlew :androidApp:testDebugUnitTest --tests "*HistoryRowsTest" --tests "*PrescriptionTraceTest" --tests "*StravaJsonBuilderTest"`
Expected: PASS. Then the full `:androidApp:testDebugUnitTest` — PASS.

- [ ] **Step 7: Commit**

```bash
jj commit -m "refactor: kotlinx-datetime replaces java.time in history, trace and Strava JSON

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 5: kotlinx-serialization-json (tree API) replaces org.json in backup and Strava JSON

The file format is unchanged: same keys, same values, same defaults on import. org.json's key order was
hash order, so the gate is semantic equality, never byte equality.

**Files:**
- Modify: `androidApp/build.gradle.kts` (add `implementation(libs.kotlinx.serialization.json)`)
- Rewrite: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/backup/BackupJson.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaJsonBuilder.kt`
- Create: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/JsonAssert.kt`
- Create: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/backup/BackupGoldenTest.kt`
- Modify: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/strava/StravaJsonBuilderTest.kt` (golden test → semantic)
- Delete: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/GoldenCaptureTest.kt`

**Interfaces:**
- Consumes: `GoldenFixtures` (Task 1), golden files.
- Produces: unchanged public API — `BackupJsonBuilder.build(backup: WorkoutBackup): String`,
  `BackupJsonParser.parse(json: String): WorkoutBackup` (throws `BackupFormatException`),
  `StravaJsonBuilder().build(session, sets, nameById): String`;
  test helper `assertJsonEquivalent(expected: String, actual: String)`.

- [ ] **Step 1: Write the semantic JSON assertion** (`JsonAssert.kt`, test source set)

```kotlin
package io.github.fowles.stochastic_strength.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals

/**
 * Same JSON tree: key order ignored, numbers compared by value (org.json wrote `40.0` as `40`),
 * strings and booleans compared exactly.
 */
fun assertJsonEquivalent(expected: String, actual: String) {
    fun check(path: String, e: JsonElement, a: JsonElement) {
        when (e) {
            is JsonObject -> {
                val ao = a as? JsonObject ?: error("$path: expected object, was $a")
                assertEquals("$path keys", e.keys, ao.keys)
                for (k in e.keys) check("$path.$k", e.getValue(k), ao.getValue(k))
            }
            is JsonArray -> {
                val aa = a as? JsonArray ?: error("$path: expected array, was $a")
                assertEquals("$path size", e.size, aa.size)
                e.indices.forEach { check("$path[$it]", e[it], aa[it]) }
            }
            JsonNull -> assertEquals(path, JsonNull, a)
            is JsonPrimitive -> {
                val ap = a as? JsonPrimitive ?: error("$path: expected primitive, was $a")
                assertEquals("$path isString", e.isString, ap.isString)
                val en = e.content.toDoubleOrNull()
                if (!e.isString && en != null) assertEquals(path, en, ap.content.toDouble(), 0.0)
                else assertEquals(path, e.content, ap.content)
            }
        }
    }
    check("$", Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))
}
```

- [ ] **Step 2: Write the failing golden tests**

`BackupGoldenTest.kt`:

```kotlin
package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.domain.GoldenFixtures
import io.github.fowles.stochastic_strength.domain.assertJsonEquivalent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupGoldenTest {
    private val golden = File("src/test/resources/golden/backup.json").readText()

    @Test
    fun export_isEquivalentToPreKmpOutput() =
        assertJsonEquivalent(golden, BackupJsonBuilder.build(GoldenFixtures.backup()))

    @Test
    fun preKmpExport_importsToTheSameBackup() =
        assertEquals(GoldenFixtures.backup(), BackupJsonParser.parse(golden))
}
```

In `StravaJsonBuilderTest.matchesPreKmpGoldenOutput` (added in Task 4) replace the org.json
comparison with `assertJsonEquivalent(golden, built)`.

Run: `./gradlew :androidApp:testDebugUnitTest --tests "*BackupGoldenTest" --tests "*StravaJsonBuilderTest"`
Expected: PASS already (the code is still org.json) — this is a characterization test; it must stay
green through Step 4. Delete `GoldenCaptureTest.kt` now.

- [ ] **Step 3: Rewrite `BackupJson.kt`.** The `JSONObject`-shaped shims keep the mapping code line-for-line
  recognizable; only the helper section, `build`'s assembly and `parse`'s error handling change.

```kotlin
package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.data.model.BaselineChangeReason
import io.github.fowles.stochastic_strength.data.model.BaselineOverride
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.ExerciseHurtState
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.data.model.LocationExcludedExercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SavedWorkout
import io.github.fowles.stochastic_strength.data.model.SavedWorkoutExercise
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.Sex
import io.github.fowles.stochastic_strength.data.model.StrengthLevel
import io.github.fowles.stochastic_strength.data.model.UserProfile
import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.long

// --- shared helpers ---

/** A required value was missing or the wrong JSON type; surfaces as a [BackupFormatException]. */
private class MalformedBackup(message: String) : Exception(message)

@OptIn(ExperimentalSerializationApi::class)
private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

private fun toJson(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is JsonElement -> v
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    else -> error("Unsupported backup value ${v::class}")
}

private fun obj(vararg pairs: Pair<String, Any?>): JsonObject =
    JsonObject(pairs.associate { (k, v) -> k to toJson(v) })

private fun <T> List<T>.toJsonArray(transform: (T) -> JsonElement) = JsonArray(map(transform))

private fun JsonObject.isNull(key: String): Boolean = this[key] == null || this[key] is JsonNull
private fun JsonObject.req(key: String): JsonPrimitive =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull } ?: throw MalformedBackup("missing \"$key\"")
private fun JsonObject.getLong(key: String): Long = req(key).long
private fun JsonObject.getInt(key: String): Int = req(key).int
private fun JsonObject.getDouble(key: String): Double = req(key).double
private fun JsonObject.getBoolean(key: String): Boolean = req(key).boolean
private fun JsonObject.getString(key: String): String = req(key).content
private fun JsonObject.getJSONObject(key: String): JsonObject =
    this[key] as? JsonObject ?: throw MalformedBackup("\"$key\" is not an object")
private fun JsonObject.getJSONArray(key: String): JsonArray =
    this[key] as? JsonArray ?: throw MalformedBackup("\"$key\" is not an array")
private fun JsonObject.optJSONArray(key: String): JsonArray? = this[key] as? JsonArray
private fun JsonObject.optInt(key: String, default: Int): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: default
private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean =
    (this[key] as? JsonPrimitive)?.booleanOrNull ?: default
private fun JsonObject.optString(key: String): String =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content ?: ""

private fun JsonObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
private fun JsonObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
private fun JsonObject.floatOrNull(key: String): Float? = if (isNull(key)) null else getDouble(key).toFloat()
private fun JsonObject.floatVal(key: String): Float = getDouble(key).toFloat()

// Shadows Iterable.map for JsonArray so the parse code keeps reading `getJSONArray(k).map { exercise(it) }`.
// The bodies below go through `elements()` (statically a List) so they reach the stdlib map, not this one.
private fun JsonArray.elements(): List<JsonElement> = this
private fun <T> JsonArray.map(transform: (JsonObject) -> T): List<T> =
    elements().map { transform(it as? JsonObject ?: throw MalformedBackup("array element is not an object")) }

private fun List<MuscleGroup>.toJsonArray(): JsonArray = JsonArray(map { JsonPrimitive(it.name) })

private fun JsonArray.toMuscleGroups(): List<MuscleGroup> =
    elements().map { MuscleGroup.valueOf((it as? JsonPrimitive)?.content ?: throw MalformedBackup("bad muscle group")) }

object BackupJsonBuilder {
    fun build(backup: WorkoutBackup): String {
        val tables = obj(
            "exercises" to backup.exercises.toJsonArray(::exerciseObj),
            "knownLocations" to backup.knownLocations.toJsonArray(::locationObj),
            "locationExcludedExercises" to backup.locationExcludedExercises.toJsonArray(::exclusionObj),
            "workoutSessions" to backup.workoutSessions.toJsonArray(::sessionObj),
            "workoutSets" to backup.workoutSets.toJsonArray(::setObj),
            "userProfile" to backup.userProfile.toJsonArray(::profileObj),
            "baselineOverrides" to backup.baselineOverrides.toJsonArray(::baselineObj),
            "exerciseHurtState" to backup.exerciseHurtState.toJsonArray(::hurtObj),
            "savedWorkouts" to backup.savedWorkouts.toJsonArray(::savedWorkoutObj),
            "savedWorkoutExercises" to backup.savedWorkoutExercises.toJsonArray(::savedWorkoutExerciseObj),
        )
        return prettyJson.encodeToString(
            JsonObject.serializer(),
            obj(
                "format" to WorkoutBackup.FORMAT,
                "formatVersion" to backup.formatVersion,
                "dbVersion" to backup.dbVersion,
                "exportedAt" to backup.exportedAt,
                "tables" to tables,
            ),
        )
    }

    // exerciseObj … savedWorkoutExerciseObj: copy the existing private functions unchanged
    // (they already return obj(...), which now builds a JsonObject).
}

object BackupJsonParser {
    fun parse(json: String): WorkoutBackup {
        val root = try {
            Json.parseToJsonElement(json) as? JsonObject
                ?: throw BackupFormatException("Not a valid backup file: not a JSON object")
        } catch (e: SerializationException) {
            throw BackupFormatException("Not a valid backup file: ${e.message}")
        }
        val format = root.optString("format")
        if (format != WorkoutBackup.FORMAT) {
            throw BackupFormatException("Unrecognized file (format=\"$format\").")
        }
        val dbVersion = root.optInt("dbVersion", -1)
        if (dbVersion !in WorkoutBackup.MIN_DB_VERSION..WorkoutBackup.DB_VERSION) {
            throw BackupFormatException(
                "This export is from DB v$dbVersion but the app is on v${WorkoutBackup.DB_VERSION}. " +
                    "Update the app, or re-export."
            )
        }
        return try {
            val tables = root.getJSONObject("tables")
            WorkoutBackup(
                // … the existing field list, unchanged …
            )
        } catch (e: MalformedBackup) {
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        } catch (e: IllegalArgumentException) {
            // An enum name this build doesn't know (valueOf), or a number that isn't one.
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        } catch (e: IllegalStateException) {
            // kotlinx's JsonPrimitive.boolean on a non-boolean.
            throw BackupFormatException("Malformed backup contents: ${e.message}")
        }
    }

    // exercise … savedWorkoutExercise: copy the existing private functions, changing only the
    // parameter type `o: JSONObject` → `o: JsonObject`.
}
```

The two "copy unchanged" comments are literal instructions: keep those function bodies byte-for-byte
from the current file (lines 68–117 and 163–225); the shims above give them the same method names.
Delete the `org.json` imports.

- [ ] **Step 4: Convert `StravaJsonBuilder.build`'s JSON assembly** (the name table is untouched)

```kotlin
val setsArray = JsonArray(sets.map { set ->
    buildJsonObject {
        put("exercise_type", exerciseNameToJsonType(nameById[set.exerciseId] ?: ""))
        if (set.durationSeconds != null) put("duration", set.durationSeconds)
        else put("repetitions", set.actualReps ?: set.targetReps)
        if (set.targetWeight > 0f) put("weight", set.targetWeight.toDouble())
        set.completedAt?.let { put("start_time", Instant.fromEpochSeconds(it.floorDiv(1000L)).toString()) }
    }
})

return buildJsonObject {
    put("version", "1.0")
    put("start_time", startTimeStr)
    put("utc_offset", utcOffsetSec)
    put("elapsed_time", elapsedSec)
    put("creator", buildJsonObject { put("name", "Stochastic Strength") })
    put("sets", setsArray)
}.toString()
```

Imports: `kotlinx.serialization.json.{JsonArray, buildJsonObject, put}`; remove `org.json.*`.

- [ ] **Step 5: Run**

Run: `./gradlew :androidApp:testDebugUnitTest`
Expected: PASS, including `BackupGoldenTest`, `BackupJsonTest` (unit), `StravaJsonBuilderTest`.
Then the instrumented backup tests: `./gradlew :androidApp:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.domain.backup.BackupJsonTest,io.github.fowles.stochastic_strength.domain.backup.BackupManagerTest,io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilderInstrumentedTest`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
jj commit -m "refactor: kotlinx-serialization-json tree API replaces org.json for backup and Strava JSON

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 6: Ktor replaces OkHttp in `StravaApiClient`; `Logger` replaces `android.util.Log`

`StravaApiClient` becomes a class (it needs an `HttpClient` and a `Logger`); its pure helpers move to
its companion so existing call shapes like `StravaApiClient.uploadExternalId(id)` keep compiling.

**Files:**
- Modify: `gradle/libs.versions.toml` (add `ktor-client-mock = { group = "io.ktor", name = "ktor-client-mock", version.ref = "ktor" }`)
- Modify: `androidApp/build.gradle.kts` (add `implementation(libs.ktor.client.core)`,
  `implementation(libs.ktor.client.okhttp)`, `testImplementation(libs.ktor.client.mock)`; remove `implementation(libs.okhttp)` if nothing else imports `okhttp3` — check with grep)
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/platform/Logger.kt`
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/platform/AndroidLogger.kt`
- Rewrite: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaApiClient.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaExporter.kt` (take the client; `StravaApiClient.x(...)` → `apiClient.x(...)` for the suspend calls)
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/StochasticStrengthApp.kt` (construct it)
- Modify: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/strava/StravaUploadBodyTest.kt`
- Create: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/strava/StravaApiClientTest.kt`

**Interfaces:**
- Produces: `fun interface Logger { fun info(tag: String, message: String) }` (package `…platform`, `:core`);
  `object AndroidLogger : Logger`.
- Produces: `class StravaApiClient(http: HttpClient, logger: Logger)` with
  `suspend fun exchangeCode(clientId: String, clientSecret: String, code: String): TokenResponse`,
  `suspend fun refreshToken(clientId: String, clientSecret: String, refreshToken: String): TokenResponse`,
  `suspend fun uploadJson(accessToken: String, jsonBody: String, name: String, description: String, externalId: String): String`,
  `suspend fun pollUpload(accessToken: String, uploadId: String): Long?`; companion:
  `fun buildAuthUrl(clientId: String): String`, `fun uploadExternalId(sessionId: Long): String`,
  `internal fun buildUploadParts(jsonBody: String, name: String, description: String, externalId: String): List<PartData>`,
  `fun defaultHttpClient(): HttpClient`.
- `class StravaAuthException(message: String) : kotlinx.io.IOException(message)` (on the JVM
  `kotlinx.io.IOException` *is* `java.io.IOException`, so existing `catch (e: IOException)` sites still match).

- [ ] **Step 1: `Logger.kt`**

```kotlin
package io.github.fowles.stochastic_strength.platform

/**
 * Diagnostics sink — logcat on Android, os_log on iOS. Every user is a developer with adb, so this is
 * the telemetry channel; there is no remote one.
 */
fun interface Logger {
    fun info(tag: String, message: String)
}
```

and `AndroidLogger.kt`:

```kotlin
package io.github.fowles.stochastic_strength.platform

import android.util.Log

object AndroidLogger : Logger {
    override fun info(tag: String, message: String) {
        Log.i(tag, message)
    }
}
```

- [ ] **Step 2: Write the failing tests.** Replace `StravaUploadBodyTest.uploadBodyIncludesExternalIdPart` with:

```kotlin
@Test
fun uploadBodyIncludesExternalIdPart() {
    val parts = StravaApiClient.buildUploadParts(
        jsonBody = """{"version":"1.0"}""",
        name = "Test Workout",
        description = "desc",
        externalId = "stochastic-strength-session-11",
    )
    val external = parts.filterIsInstance<PartData.FormItem>().single { it.name == "external_id" }
    assertEquals("stochastic-strength-session-11", external.value)
    val file = parts.single { it.name == "file" }
    assertTrue("the JSON travels as a file part", file is PartData.BinaryItem)
    assertEquals(
        listOf("data_type", "sport_type", "name", "description", "external_id", "file"),
        parts.map { it.name },
    )
}
```

(imports: `io.ktor.http.content.PartData`; drop `okio.Buffer`). Create `StravaApiClientTest.kt`:

```kotlin
package io.github.fowles.stochastic_strength.domain.strava

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StravaApiClientTest {
    private fun client(status: HttpStatusCode, body: String) = StravaApiClient(
        HttpClient(MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }),
        logger = { _, _ -> },
    )

    @Test
    fun authUrl_carriesTheSameParametersAsBefore() {
        val url = Url(StravaApiClient.buildAuthUrl("12345"))
        assertEquals("https://www.strava.com/oauth/authorize", "${url.protocol.name}://${url.host}${url.encodedPath}")
        assertEquals("12345", url.parameters["client_id"])
        assertEquals("https://io.github.fowles.stochastic_strength/strava/callback", url.parameters["redirect_uri"])
        assertEquals("code", url.parameters["response_type"])
        assertEquals("activity:write", url.parameters["scope"])
        assertEquals("auto", url.parameters["approval_prompt"])
    }

    @Test
    fun upload_prefersIdStr_elseId() = runBlocking {
        assertEquals("777", client(HttpStatusCode.Created, """{"id_str":"777","id":1}""").uploadJson("t", "{}", "n", "d", "e"))
        assertEquals("42", client(HttpStatusCode.Created, """{"id_str":null,"id":42}""").uploadJson("t", "{}", "n", "d", "e"))
    }

    @Test(expected = StravaAuthException::class)
    fun upload_401_isAnAuthFailure() = runBlocking<Unit> {
        client(HttpStatusCode.Unauthorized, """{"message":"Authorization Error"}""").uploadJson("t", "{}", "n", "d", "e")
    }

    @Test
    fun poll_pendingIsNull_duplicateReturnsActivity() = runBlocking {
        assertNull(client(HttpStatusCode.OK, """{"error":null,"activity_id":null}""").pollUpload("t", "1"))
        assertEquals(99L, client(HttpStatusCode.OK, """{"error":"duplicate of activity 99","activity_id":99}""").pollUpload("t", "1"))
    }

    @Test(expected = StravaAuthException::class)
    fun tokenExchange_400_isAnAuthFailure() = runBlocking<Unit> {
        client(HttpStatusCode.BadRequest, """{"message":"Bad Request"}""").exchangeCode("id", "secret", "code")
    }

    @Test
    fun tokenExchange_parsesTokens() = runBlocking {
        val t = client(HttpStatusCode.OK, """{"access_token":"a","refresh_token":"r","expires_at":1700000000}""")
            .exchangeCode("id", "secret", "code")
        assertEquals(TokenResponse("a", "r", 1_700_000_000L), t)
    }
}
```

Run: `./gradlew :androidApp:testDebugUnitTest --tests "*StravaApiClientTest" --tests "*StravaUploadBodyTest"`
Expected: FAIL to compile (no such constructor / `buildUploadParts`).

- [ ] **Step 3: Rewrite `StravaApiClient.kt`**

```kotlin
package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.platform.Logger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.content.PartData
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull

class StravaAuthException(message: String) : IOException(message)

data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

class StravaApiClient(
    private val http: HttpClient,
    private val logger: Logger,
) {
    suspend fun exchangeCode(clientId: String, clientSecret: String, code: String): TokenResponse =
        postForToken(parameters {
            append("client_id", clientId)
            append("client_secret", clientSecret)
            append("code", code)
            append("grant_type", "authorization_code")
        })

    suspend fun refreshToken(clientId: String, clientSecret: String, refreshToken: String): TokenResponse =
        postForToken(parameters {
            append("client_id", clientId)
            append("client_secret", clientSecret)
            append("refresh_token", refreshToken)
            append("grant_type", "refresh_token")
        })

    suspend fun uploadJson(
        accessToken: String,
        jsonBody: String,
        name: String,
        description: String,
        externalId: String,
    ): String {
        logger.info(TAG, "JSON upload (external_id=$externalId) body: ${jsonBody.take(1000)}")
        val response = http.submitFormWithBinaryData(UPLOAD_URL, buildUploadParts(jsonBody, name, description, externalId)) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        logger.info(TAG, "Upload response $code: $bodyStr")
        if (code == 401) throw StravaAuthException("Upload unauthorized: $bodyStr")
        if (!response.status.isSuccess()) throw IOException("Upload failed $code: $bodyStr")

        val json = Json.parseToJsonElement(bodyStr).jsonObject
        return json["id_str"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null }
            ?: json.getValue("id").jsonPrimitive.long.toString()
    }

    suspend fun pollUpload(accessToken: String, uploadId: String): Long? {
        val response = http.get("$UPLOAD_URL/$uploadId") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        logger.info(TAG, "Poll response $code: $bodyStr")
        if (code == 401) throw StravaAuthException("Poll unauthorized: $bodyStr")
        if (!response.status.isSuccess()) throw IOException("Poll failed $code: $bodyStr")

        val json = Json.parseToJsonElement(bodyStr).jsonObject
        val error = json["error"]?.jsonPrimitive?.contentOrNull
        if (!error.isNullOrEmpty()) {
            val isDuplicate = error.contains("duplicate", ignoreCase = true)
            val activityId = json.longOrNull("activity_id")
            if (isDuplicate && activityId != null) return activityId
            throw IOException(if (isDuplicate) "Already uploaded to Strava" else "Strava upload error: $error")
        }
        return json.longOrNull("activity_id")
    }

    private suspend fun postForToken(form: Parameters): TokenResponse {
        val response = http.submitForm(TOKEN_URL, form)
        val bodyStr = response.bodyAsText()
        val code = response.status.value
        if (!response.status.isSuccess()) {
            val msg = "Token exchange failed $code: $bodyStr"
            if (code == 400 || code == 401) throw StravaAuthException(msg)
            throw IOException(msg)
        }
        val json = Json.parseToJsonElement(bodyStr).jsonObject
        return TokenResponse(
            accessToken = json.getValue("access_token").jsonPrimitive.content,
            refreshToken = json.getValue("refresh_token").jsonPrimitive.content,
            expiresAt = json.getValue("expires_at").jsonPrimitive.long,
        )
    }

    private fun JsonObject.longOrNull(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull

    companion object {
        private const val TAG = "StravaApiClient"
        private const val REDIRECT_URI = "https://io.github.fowles.stochastic_strength/strava/callback"
        private const val AUTH_BASE = "https://www.strava.com/oauth/authorize"
        private const val TOKEN_URL = "https://www.strava.com/oauth/token"
        private const val UPLOAD_URL = "https://www.strava.com/api/v3/uploads"

        /** OkHttp's old 30 s connect/read/write limits; no overall cap, as before. */
        fun defaultHttpClient(): HttpClient = HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 30_000
                socketTimeoutMillis = 30_000
            }
        }

        fun buildAuthUrl(clientId: String): String = URLBuilder(AUTH_BASE).apply {
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", REDIRECT_URI)
            parameters.append("response_type", "code")
            parameters.append("scope", "activity:write")
            parameters.append("approval_prompt", "auto")
        }.buildString()

        /**
         * A stable per-session key handed to Strava as the upload's `external_id`. Distinct
         * sessions get distinct ids so Strava does not collapse two different workouts onto one
         * activity (its manual/JSON-upload dedup is not keyed on start time); re-uploading the
         * SAME session reuses the key, which is exactly the case where a duplicate is correct.
         */
        fun uploadExternalId(sessionId: Long): String = "stochastic-strength-session-$sessionId"

        internal fun buildUploadParts(
            jsonBody: String,
            name: String,
            description: String,
            externalId: String,
        ): List<PartData> = formData {
            append("data_type", "json")
            append("sport_type", "WeightTraining")
            append("name", name)
            append("description", description)
            append("external_id", externalId)
            append("file", jsonBody.encodeToByteArray(), Headers.build {
                append(HttpHeaders.ContentType, "application/octet-stream")
                append(HttpHeaders.ContentDisposition, "filename=\"strava_export.json\"")
            })
        }
    }
}
```

- [ ] **Step 4: Wire it.** `StravaExporter` gains a constructor parameter `private val apiClient: StravaApiClient`
  and calls `apiClient.exchangeCode / refreshToken / uploadJson / pollUpload`; the static
  `StravaApiClient.buildAuthUrl` / `uploadExternalId` stay companion calls. Any `java.io.IOException`
  it throws or catches becomes `kotlinx.io.IOException`; delete the unused `java.io.File` import. In
  `StochasticStrengthApp`, pass `apiClient = StravaApiClient(StravaApiClient.defaultHttpClient(), AndroidLogger)`.

- [ ] **Step 5: Run**

Run: `./gradlew :androidApp:testDebugUnitTest`
Expected: PASS (all Strava tests included). `grep -rn 'okhttp3\|android.util.Log' androidApp/src/main/java/io/github/fowles/stochastic_strength/domain` → no output.

- [ ] **Step 6: Commit**

```bash
jj commit -m "refactor: Ktor client and a Logger interface replace OkHttp and android.util.Log in Strava

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Split Android-only pieces out of the Strava domain (`TokenVault`, `StravaNotifier`, `StravaCredentials`)

After this task nothing under `domain/strava/` imports `android.*`, `androidx.*`, `BuildConfig` or `R`.

**Files:**
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/strava/TokenVault.kt`
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/strava/StravaNotifier.kt`
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/strava/StravaCredentials.kt`
- Rewrite: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaTokenStore.kt` (common logic only)
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/platform/TinkTokenVault.kt` (today's crypto, verbatim)
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/platform/AndroidStravaNotifier.kt` (today's toasts + notification)
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava/StravaExporter.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/StochasticStrengthApp.kt`
- Modify: `androidApp/src/androidTest/java/io/github/fowles/stochastic_strength/domain/strava/StravaTokenStoreTest.kt`
- Create: `androidApp/src/test/java/io/github/fowles/stochastic_strength/domain/strava/StravaTokenStoreLogicTest.kt`

**Interfaces:**
- Produces (`:core`, package `…domain.strava`):
  `data class StoredTokens(val accessToken: String?, val refreshToken: String?, val expiresAt: Long)`;
  `interface TokenVault { fun save(accessToken: String, refreshToken: String, expiresAt: Long); fun load(): StoredTokens; fun clear() }`;
  `interface StravaNotifier { fun uploadResult(success: Boolean, error: String?); fun exportCancelled(); fun exportError(details: String?) }`;
  `data class StravaCredentials(val clientId: String, val clientSecret: String)`.
- Produces: `class StravaTokenStore(vault: TokenVault)` — same public methods as today
  (`saveTokens`, `getAccessToken`, `getRefreshToken`, `getValidAccessToken`, `isAuthenticated`, `clearTokens`).
- Produces: `StravaExporter(db, tokenStore, jsonBuilder, workoutRepository, apiClient, credentials: StravaCredentials, notifier: StravaNotifier)`;
  its public `notifyUploadResult / notifyExportCancelled / notifyExportError / recordAuthError / consumeAuthError / getAuthUrl` keep their signatures.

- [ ] **Step 1: The common interfaces**

```kotlin
// TokenVault.kt
package io.github.fowles.stochastic_strength.domain.strava

/** Strava's OAuth tokens as stored; a field that can't be decrypted reads as null (= logged out). */
data class StoredTokens(val accessToken: String?, val refreshToken: String?, val expiresAt: Long)

/** Where the tokens live between launches, encrypted at rest: Tink on Android, the Keychain on iOS. */
interface TokenVault {
    fun save(accessToken: String, refreshToken: String, expiresAt: Long)
    fun load(): StoredTokens
    fun clear()
}
```

```kotlin
// StravaNotifier.kt
package io.github.fowles.stochastic_strength.domain.strava

/** How export outcomes reach the user: toasts and a notification on Android. */
interface StravaNotifier {
    fun uploadResult(success: Boolean, error: String?)
    fun exportCancelled()
    fun exportError(details: String?)
}
```

```kotlin
// StravaCredentials.kt
package io.github.fowles.stochastic_strength.domain.strava

/** The app's Strava API client id/secret — build-time values each platform supplies. */
data class StravaCredentials(val clientId: String, val clientSecret: String)
```

- [ ] **Step 2: Write the failing logic test** (`StravaTokenStoreLogicTest.kt`, JVM unit test)

```kotlin
package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.util.nowMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StravaTokenStoreLogicTest {
    private class MemoryVault : TokenVault {
        var tokens = StoredTokens(null, null, 0L)
        override fun save(accessToken: String, refreshToken: String, expiresAt: Long) {
            tokens = StoredTokens(accessToken, refreshToken, expiresAt)
        }
        override fun load() = tokens
        override fun clear() { tokens = StoredTokens(null, null, 0L) }
    }

    @Test
    fun validToken_requiresMoreThanAMinuteLeft() {
        val store = StravaTokenStore(MemoryVault())
        val nowSec = nowMs() / 1000
        store.saveTokens("a", "r", nowSec + 3600)
        assertEquals("a", store.getValidAccessToken())
        store.saveTokens("a", "r", nowSec + 30)
        assertNull(store.getValidAccessToken())
        assertTrue(store.isAuthenticated())
    }

    @Test
    fun undecryptableRefreshToken_meansLoggedOut() {
        val vault = MemoryVault().apply { tokens = StoredTokens("a", null, Long.MAX_VALUE) }
        assertFalse(StravaTokenStore(vault).isAuthenticated())
    }
}
```

Run: `./gradlew :androidApp:testDebugUnitTest --tests "*StravaTokenStoreLogicTest"` — Expected: FAIL (constructor).

- [ ] **Step 3: Common `StravaTokenStore`**

```kotlin
package io.github.fowles.stochastic_strength.domain.strava

import io.github.fowles.stochastic_strength.util.nowMs

/** Token rules on top of a platform [TokenVault]: an access token is only "valid" with >60 s left. */
class StravaTokenStore(private val vault: TokenVault) {
    fun saveTokens(accessToken: String, refreshToken: String, expiresAt: Long) =
        vault.save(accessToken, refreshToken, expiresAt)

    fun getAccessToken(): String? = vault.load().accessToken
    fun getRefreshToken(): String? = vault.load().refreshToken

    fun getValidAccessToken(): String? {
        val stored = vault.load()
        val token = stored.accessToken?.takeIf { it.isNotEmpty() } ?: return null
        return if (stored.expiresAt > nowMs() / 1000 + 60) token else null
    }

    fun isAuthenticated(): Boolean = !getRefreshToken().isNullOrEmpty()

    fun clearTokens() = vault.clear()
}
```

- [ ] **Step 4: `TinkTokenVault`** — today's `StravaTokenStore` body moved verbatim (same pref file
  `strava_tokens`, keyset `strava_tink_keyset` in `strava_tink_prefs`, master key
  `android-keystore://strava_token_master_key`, keys `access_token` / `refresh_token` / `expires_at`,
  `Base64.NO_WRAP`, empty associated data), reshaped to the interface:

```kotlin
package io.github.fowles.stochastic_strength.platform

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import io.github.fowles.stochastic_strength.domain.strava.StoredTokens
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import java.security.GeneralSecurityException

/**
 * Tink holds an AES256-GCM keyset in private SharedPreferences, itself wrapped by a master key in the
 * AndroidKeyStore; each token is AEAD-encrypted and stored as base64 in plain SharedPreferences.
 * The file and key names are the ones every installed copy already has on disk — never rename them.
 */
class TinkTokenVault(context: Context) : TokenVault {
    private val prefs = context.getSharedPreferences("strava_tokens", Context.MODE_PRIVATE)

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREF_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun save(accessToken: String, refreshToken: String, expiresAt: Long) = prefs.edit {
        putString(KEY_ACCESS, encrypt(accessToken))
        putString(KEY_REFRESH, encrypt(refreshToken))
        putLong(KEY_EXPIRES_AT, expiresAt) // not secret; stored plain
    }

    override fun load() = StoredTokens(
        accessToken = prefs.getString(KEY_ACCESS, null)?.let(::decryptOrNull),
        refreshToken = prefs.getString(KEY_REFRESH, null)?.let(::decryptOrNull),
        expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L),
    )

    override fun clear() = prefs.edit { clear() }

    private fun encrypt(plaintext: String): String =
        Base64.encodeToString(aead.encrypt(plaintext.toByteArray(Charsets.UTF_8), ASSOCIATED_DATA), Base64.NO_WRAP)

    // Tink verifies the GCM tag on decrypt; any failure (tamper, or a missing keyset after a device
    // restore) throws. Tokens are revocable, so treat that as logged-out rather than crashing.
    private fun decryptOrNull(stored: String): String? = try {
        String(aead.decrypt(Base64.decode(stored, Base64.NO_WRAP), ASSOCIATED_DATA), Charsets.UTF_8)
    } catch (e: GeneralSecurityException) {
        null
    } catch (e: IllegalArgumentException) {
        null // malformed base64
    }

    private companion object {
        const val KEYSET_NAME = "strava_tink_keyset"
        const val KEYSET_PREF_FILE = "strava_tink_prefs"
        const val MASTER_KEY_URI = "android-keystore://strava_token_master_key"
        val ASSOCIATED_DATA = ByteArray(0)
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
    }
}
```

- [ ] **Step 5: `AndroidStravaNotifier`** — move `StravaExporter`'s notification-channel creation
  (`init` block), `notifyUploadResult`, `notifyExportCancelled`, `notifyExportError` bodies verbatim
  into `class AndroidStravaNotifier(private val context: Context) : StravaNotifier` (as `uploadResult`,
  `exportCancelled`, `exportError`), with `CHANNEL_ID = "strava_export"` and `NOTIFICATION_ID = 1002`
  in its companion. It is the only place `R.drawable.ic_launcher_foreground` is referenced.

- [ ] **Step 6: `StravaExporter`** — constructor becomes
  `(db, tokenStore, jsonBuilder, workoutRepository, apiClient, credentials: StravaCredentials, notifier: StravaNotifier)`;
  drop `context` and every `android.*`/`androidx.*`/`BuildConfig`/`R` import. `BuildConfig.STRAVA_CLIENT_ID`
  → `credentials.clientId`, `BuildConfig.STRAVA_CLIENT_SECRET` → `credentials.clientSecret`. Keep the
  public notify methods as one-line delegations so `StravaExportController` is untouched:

```kotlin
fun notifyUploadResult(success: Boolean, error: String? = null) = notifier.uploadResult(success, error)
fun notifyExportCancelled() = notifier.exportCancelled()
fun notifyExportError(details: String?) = notifier.exportError(details)
```

`@Volatile` → `@kotlin.concurrent.Volatile` (import `kotlin.concurrent.Volatile`).

- [ ] **Step 7: Wire in `StochasticStrengthApp`**

```kotlin
StravaExporter(
    db = database,
    tokenStore = StravaTokenStore(TinkTokenVault(this)),
    jsonBuilder = StravaJsonBuilder(),
    workoutRepository = workoutRepository,
    apiClient = StravaApiClient(StravaApiClient.defaultHttpClient(), AndroidLogger),
    credentials = StravaCredentials(BuildConfig.STRAVA_CLIENT_ID, BuildConfig.STRAVA_CLIENT_SECRET),
    notifier = AndroidStravaNotifier(this),
)
```

and in `StravaTokenStoreTest` (instrumented) replace every `StravaTokenStore(context)` with
`StravaTokenStore(TinkTokenVault(context))` — the assertions (ciphertext at rest, persistence across
instances, expiry) are unchanged, which is the proof existing installs still decrypt.

- [ ] **Step 8: Run**

Run: `./gradlew :androidApp:testDebugUnitTest && ./gradlew :androidApp:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.domain.strava.StravaTokenStoreTest`
Expected: PASS. Then:
`grep -rln '^import android\|^import androidx\|BuildConfig\|R\.drawable' androidApp/src/main/java/io/github/fowles/stochastic_strength/domain/strava` → no output.

- [ ] **Step 9: Commit**

```bash
jj commit -m "refactor: Strava token storage, notifications and credentials behind platform interfaces

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 8: `@Immutable` leaves the model classes; `compose-stability.conf` carries the promise

`:core` cannot import Compose, so the five `@Immutable` annotations go, and the stability config names
those classes instead. Skippability is a compile-time property: the check is the compiler report.

**Files:**
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/data/model/Exercise.kt`,
  `domain/RowSuggester.kt`, `domain/model/SavedWorkoutDetail.kt`, `domain/model/PlannedExercise.kt`,
  `domain/model/WarmupSet.kt` (remove `@Immutable` + its import)
- Modify: `androidApp/compose-stability.conf`

- [ ] **Step 1: Remove the annotations** — delete each `@Immutable` line and each
  `import androidx.compose.runtime.Immutable` in the five files. Then:
  `grep -rn 'androidx.compose' androidApp/src/main/java/io/github/fowles/stochastic_strength/{domain,data}` → no output.

- [ ] **Step 2: Name them in `androidApp/compose-stability.conf`** — append:

```
// Model classes that live in :core, which is not compiled by the Compose compiler (and must not
// depend on Compose), so they can't carry @Immutable. Each is a data holder replaced with `copy`,
// never mutated in place — the same promise as the collection lines above.
io.github.fowles.stochastic_strength.data.model.Exercise
io.github.fowles.stochastic_strength.domain.model.WarmupSet
io.github.fowles.stochastic_strength.domain.model.PlannedExercise
io.github.fowles.stochastic_strength.domain.model.SavedWorkoutEntry
io.github.fowles.stochastic_strength.domain.RowSuggester
```

(`SavedWorkoutEntry` is the `@Immutable` class in `SavedWorkoutDetail.kt` — confirm the class names
from the files you edited; list exactly the classes that carried the annotation.)

- [ ] **Step 3: Diff the compiler report against the Task 1 baseline**

Run: `./gradlew :androidApp:compileDebugKotlin --rerun-tasks && diff docs/superpowers/plans/2026-09-24-ios-kmp-core-baseline-composables.txt androidApp/build/compose_reports/app-composables.txt`
Expected: no difference, or only differences that are not regressions. A regression is a
`skippable` that disappeared or a parameter line that lost its `stable` prefix — fix it before going on
(the report file may be named `androidApp-composables.txt` after the rename; use whichever exists).

- [ ] **Step 4: Run** `./gradlew :androidApp:testDebugUnitTest` — PASS.

- [ ] **Step 5: Commit**

```bash
jj commit -m "refactor: model stability promised in compose-stability.conf instead of @Immutable

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Room port in place — connection migrations, one migration list, a `transaction {}` helper

Still inside `:androidApp`. Verified in the Room 2.8.5 sources: with no driver (Android's mode, kept
unchanged), `RoomOpenHelper` calls `migration.migrate(SupportSQLiteConnection(db))`, so a migration that
overrides only `migrate(connection)` runs on the real users' path; the base class's `migrate(db)` now
throws `NotImplementedError`, so tests that called `migrate(db)` directly must pass a connection.

**Files:**
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/data/AppDatabase.kt`
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/data/DatabaseTransaction.kt`
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/data/AndroidDatabase.kt`
- Modify: `domain/WorkoutRepository.kt` (6 call sites), `domain/backup/BackupManager.kt` (1), `StochasticStrengthApp.kt`
- Modify: `androidApp/src/androidTest/.../data/MigrationTest.kt`, `Migration12To13Test.kt`, `Migration15To16Test.kt`

**Interfaces:**
- Produces: `AppDatabase.ALL_MIGRATIONS: Array<Migration>` (public; `MIGRATION_x_y` stay `internal`);
  `const val AppDatabase.NAME = "stochastic_strength.db"`;
  `suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T` (package `…data`);
  `fun buildAppDatabase(context: Context): AppDatabase` (package `…data`). `AppDatabase.getInstance` is deleted.

- [ ] **Step 1: Convert the 19 migrations mechanically**

```bash
cd androidApp/src/main/java/io/github/fowles/stochastic_strength/data
sed -i '' 's/override fun migrate(db: SupportSQLiteDatabase)/override fun migrate(connection: SQLiteConnection)/; s/\bdb\.execSQL(/connection.execSQL(/g' AppDatabase.kt
cd -
```

Then fix imports by hand: remove `androidx.sqlite.db.SupportSQLiteDatabase`, add
`androidx.sqlite.SQLiteConnection` and `androidx.sqlite.execSQL`. Verify:
`grep -c 'migrate(connection: SQLiteConnection)' …/AppDatabase.kt` → `19`;
`grep -n 'db\.' …/AppDatabase.kt` → nothing inside migrations (the SQL strings are otherwise byte-identical;
`jj diff` must show only the signature/receiver/import lines changing).

- [ ] **Step 2: One list of migrations, a name constant, no singleton** — replace the companion's
  `INSTANCE` / `getInstance` / `buildDatabase` with:

```kotlin
const val NAME = "stochastic_strength.db"

/** Every migration, in order. The one list both the app's builder and the migration tests use. */
val ALL_MIGRATIONS: Array<Migration> = arrayOf(
    MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
    MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
    MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
    MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21,
)
```

`ALL_MIGRATIONS` must be declared **after** the `MIGRATION_*` vals in the companion (initialization
order). Remove the `android.content.Context` import.

`AndroidDatabase.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data

import android.content.Context
import androidx.room.Room

/**
 * The app's database. No driver: Room's SupportSQLite path over the framework SQLite, exactly as every
 * install has always opened this file. There is deliberately no destructive fallback — a failed
 * migration must crash, never reset real users' history.
 */
fun buildAppDatabase(context: Context): AppDatabase =
    Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, AppDatabase.NAME)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .build()
```

In `StochasticStrengthApp`, replace `AppDatabase.getInstance(this)` with a lazy
`val database: AppDatabase by lazy { buildAppDatabase(this) }` (Task 10 moves it into `AppContainer`).

- [ ] **Step 3: The transaction helper** — `DatabaseTransaction.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.withTransaction

/**
 * Runs [block] in one write transaction. The shared name for what Android spells `withTransaction`
 * (Android-only in Room): on iOS/JVM it becomes `useWriterConnection { immediateTransaction { } }`
 * (Task 11), while Android keeps `withTransaction` so its transaction semantics don't move at all.
 */
suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T = withTransaction(block)
```

Replace every `db.withTransaction {` with `db.transaction {` and every `return@withTransaction` with
`return@transaction` in `WorkoutRepository.kt` and `BackupManager.kt`; remove their
`androidx.room.withTransaction` imports and add `import io.github.fowles.stochastic_strength.data.transaction`
(`WorkoutRepository` is in `…domain`, so the extension needs the import).
`grep -rn 'withTransaction' androidApp/src/main` → only `DatabaseTransaction.kt`.

- [ ] **Step 4: Migration tests** — in `MigrationTest.kt`, `Migration12To13Test.kt`,
  `Migration15To16Test.kt` replace each direct `AppDatabase.MIGRATION_x_y.migrate(db)` with
  `AppDatabase.MIGRATION_x_y.migrate(SupportSQLiteConnection(db))`
  (`import androidx.sqlite.driver.SupportSQLiteConnection`; if lint flags it as restricted API, add
  `@Suppress("RestrictedApi")` on the test class — it is the exact adapter Room itself uses). Replace
  each hand-written `.addMigrations(AppDatabase.MIGRATION_a_b, …, AppDatabase.MIGRATION_20_21)` chain
  that runs *to the latest version* with `.addMigrations(*AppDatabase.ALL_MIGRATIONS)` (Room picks the
  needed path), so the next version bump can't leave a test list behind.

- [ ] **Step 5: Run the database suites on the device**

Run: `./gradlew :androidApp:connectedDebugAndroidTest`
Expected: PASS — every migration test (the user path: framework SQLite, no driver) and every
repository/controller test (the `transaction` helper). Then `./gradlew :androidApp:testDebugUnitTest` — PASS.

- [ ] **Step 6: Commit**

```bash
jj commit -m "refactor: connection-based Room migrations, one migration list, a transaction helper

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: `AppContainer` owns the singletons

**Files:**
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/AppContainer.kt` (moves to `:core` in Task 11)
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/StochasticStrengthApp.kt`

**Interfaces:**
- Produces: `class AppContainer(database: AppDatabase, tokenVault: TokenVault, stravaCredentials: StravaCredentials, stravaNotifier: StravaNotifier, logger: Logger)`
  with `val database`, `val applicationScope: CoroutineScope`, `val workoutSessionBus`, `val derivedStateStore`,
  `val workoutRepository`, `val backupManager`, `val stravaExporter`,
  `suspend fun seedExerciseLibrary()`, `fun launchDerivedStateBackfill(): Job`.
- `StochasticStrengthApp` keeps every property name it has today (`database`, `applicationScope`,
  `workoutSessionBus`, `stravaExporter`, `derivedStateStore`, `workoutRepository`, `backupManager`) as
  delegations, so no ViewModel, service or receiver changes.

- [ ] **Step 1: Write `AppContainer.kt`**

```kotlin
package io.github.fowles.stochastic_strength

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.seed.ExerciseLibrary
import io.github.fowles.stochastic_strength.domain.DerivedStateBackfill
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.domain.backup.BackupManager
import io.github.fowles.stochastic_strength.domain.derived.DerivedStateStore
import io.github.fowles.stochastic_strength.domain.strava.StravaApiClient
import io.github.fowles.stochastic_strength.domain.strava.StravaCredentials
import io.github.fowles.stochastic_strength.domain.strava.StravaExporter
import io.github.fowles.stochastic_strength.domain.strava.StravaJsonBuilder
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier
import io.github.fowles.stochastic_strength.domain.strava.StravaTokenStore
import io.github.fowles.stochastic_strength.domain.strava.TokenVault
import io.github.fowles.stochastic_strength.platform.Logger
import io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The process-wide objects, one per process on every platform. The platform supplies the database
 * and the few things only it can do (token encryption, notifications, logging); everything else is
 * built here so Android and iOS wire the app identically. No DI framework, as before.
 */
class AppContainer(
    val database: AppDatabase,
    private val tokenVault: TokenVault,
    private val stravaCredentials: StravaCredentials,
    private val stravaNotifier: StravaNotifier,
    private val logger: Logger,
) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val workoutSessionBus = WorkoutSessionBus()
    val derivedStateStore = DerivedStateStore()

    val workoutRepository: WorkoutRepository by lazy {
        WorkoutRepository(database, derivedState = derivedStateStore)
    }
    val backupManager: BackupManager by lazy { BackupManager(database, workoutRepository) }
    val stravaExporter: StravaExporter by lazy {
        StravaExporter(
            db = database,
            tokenStore = StravaTokenStore(tokenVault),
            jsonBuilder = StravaJsonBuilder(),
            workoutRepository = workoutRepository,
            apiClient = StravaApiClient(StravaApiClient.defaultHttpClient(), logger),
            credentials = stravaCredentials,
            notifier = stravaNotifier,
        )
    }

    /** Inserts library exercises this install doesn't have yet (matched by name). */
    suspend fun seedExerciseLibrary() {
        val existingNames = database.exerciseDao().getNames().toHashSet()
        val missing = ExerciseLibrary.exercises.filter { it.name !in existingNames }
        if (missing.isNotEmpty()) database.exerciseDao().insertAll(missing)
    }

    fun launchDerivedStateBackfill(): Job = applicationScope.launch(Dispatchers.IO) {
        DerivedStateBackfill(database, workoutRepository).run()
    }
}
```

`Dispatchers.IO` is a plain member on Android; when this file moves to common code in Task 11 it
will need `import kotlinx.coroutines.IO` (Task 11 Step 4).

- [ ] **Step 2: Thin `StochasticStrengthApp`**

```kotlin
class StochasticStrengthApp : Application() {
    val container: AppContainer by lazy {
        AppContainer(
            database = buildAppDatabase(this),
            tokenVault = TinkTokenVault(this),
            stravaCredentials = StravaCredentials(BuildConfig.STRAVA_CLIENT_ID, BuildConfig.STRAVA_CLIENT_SECRET),
            stravaNotifier = AndroidStravaNotifier(this),
            logger = AndroidLogger,
        )
    }
    val applicationScope get() = container.applicationScope
    val database get() = container.database
    val workoutSessionBus get() = container.workoutSessionBus
    val stravaExporter get() = container.stravaExporter
    val derivedStateStore get() = container.derivedStateStore
    val workoutRepository get() = container.workoutRepository
    val backupManager get() = container.backupManager

    override fun onCreate() {
        super.onCreate()
        runBlocking(Dispatchers.IO) {
            container.seedExerciseLibrary()
            DebugSeeder.seedIfEmpty(database, workoutRepository)
            // Synchronous, and ahead of the backfill's replay: an open session belongs to a live
            // controller, and no UI (so no session) can exist yet at this point in onCreate.
            workoutRepository.closeOrphanedSessions()
        }
        container.launchDerivedStateBackfill()
    }
}
```

Give the delegating getters explicit types if the compiler asks (e.g. `val database: AppDatabase get() = …`).

- [ ] **Step 3: Run** `./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest` — PASS.

- [ ] **Step 4: Commit**

```bash
jj commit -m "refactor: AppContainer owns the process singletons; StochasticStrengthApp wraps it

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 11: Move domain, data and the controller into `:core`; prove it compiles for iOS

Pure relocation plus the KMP-only Room bits (`@ConstructedBy`, per-platform `transaction`). No
behavior change: every existing test moves with its subject and passes unmodified except for paths.

**Files:**
- Modify: `core/build.gradle.kts`, `androidApp/build.gradle.kts`, `.gitignore`, `androidApp/compose-stability.conf`
- Move (from `androidApp/src/main/java/io/github/fowles/stochastic_strength/` to
  `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/`): `domain/`, `data/`
  (except `data/AndroidDatabase.kt` → `core/src/androidMain/kotlin/…/data/`), `AppContainer.kt`,
  `ui/WorkoutSummaryData.kt`, `ui/workout/{WorkoutSessionController,WorkoutState,WorkoutCommand,WorkoutNotificationState,WorkoutSessionBus}.kt`
- Move: `androidApp/schemas/` → `core/schemas/`
- Create: `core/src/androidMain/kotlin/…/data/DatabaseTransaction.android.kt`,
  `core/src/jvmMain/kotlin/…/data/DatabaseTransaction.jvm.kt`, `core/src/iosMain/kotlin/…/data/DatabaseTransaction.ios.kt`
- Move tests (see Step 6); rewrite `Migration19To20Test`, `Migration20To21Test` for the JVM helper
- Create: `core/src/jvmTest/kotlin/…/data/MigrationChainTest.kt`, `core/src/jvmTest/kotlin/…/data/JvmDatabase.kt`

**Interfaces:**
- Produces: `expect suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T` (commonMain) with
  Android actual = `withTransaction(block)`, JVM/iOS actual = `useWriterConnection { it.immediateTransaction { block() } }`.
- Produces (jvmTest): `fun inMemoryAppDatabase(): AppDatabase` (bundled driver).
- Everything else keeps its package and signature.

- [ ] **Step 1: `core/build.gradle.kts`** — becomes:

```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

kotlin {
    android {
        namespace = "io.github.fowles.stochastic_strength.core"
        compileSdk = 37
        minSdk = 33
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(libs.androidx.room.runtime)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.androidx.annotation)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.sqlite.bundled)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.androidx.sqlite.bundled)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest.dependencies {
            implementation(libs.junit)
            implementation(libs.json)                     // the backtest's own fixtures use org.json
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.androidx.room.testing)
            implementation(libs.androidx.sqlite.bundled)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.junit)
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.androidx.room.testing)
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    listOf("kspAndroid", "kspJvm", "kspIosArm64", "kspIosSimulatorArm64").forEach {
        add(it, libs.androidx.room.compiler)
    }
}

// The JVM migration tests read the exported schemas from here.
tasks.withType<Test>().configureEach {
    systemProperty("room.schemaDir", "$projectDir/schemas")
}
```

- [ ] **Step 2: Move the sources and schemas**

```bash
A=androidApp/src/main/java/io/github/fowles/stochastic_strength
C=core/src/commonMain/kotlin/io/github/fowles/stochastic_strength
mkdir -p $C/ui/workout core/src/androidMain/kotlin/io/github/fowles/stochastic_strength/data
mv $A/domain $A/data $A/AppContainer.kt $C/
mv $C/data/AndroidDatabase.kt core/src/androidMain/kotlin/io/github/fowles/stochastic_strength/data/
mv $A/ui/WorkoutSummaryData.kt $C/ui/
for f in WorkoutSessionController WorkoutState WorkoutCommand WorkoutNotificationState WorkoutSessionBus; do mv $A/ui/workout/$f.kt $C/ui/workout/; done
mv androidApp/schemas core/schemas
rm $C/data/DatabaseTransaction.kt   # replaced by expect/actual below
```

- [ ] **Step 3: KMP-only Room pieces.** In `AppDatabase.kt` add above the class:

```kotlin
@ConstructedBy(AppDatabaseConstructor::class)
```

and below it:

```kotlin
// Room's KSP generates the actual for each target; iOS cannot find the implementation reflectively.
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
```

(imports `androidx.room.ConstructedBy`, `androidx.room.RoomDatabaseConstructor`). In
`core/src/commonMain/kotlin/…/data/DatabaseTransaction.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data

/**
 * Runs [block] in one write transaction. Android keeps Room's own `withTransaction` so its semantics
 * don't move; the driver platforms (iOS, the JVM tests) use an immediate writer transaction.
 */
expect suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T
```

`DatabaseTransaction.android.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.withTransaction

actual suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T = withTransaction(block)
```

`DatabaseTransaction.jvm.kt` and `DatabaseTransaction.ios.kt` (identical bodies):

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

actual suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T =
    useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
```

(If `immediateTransaction` is a member of `Transactor` rather than an extension, drop its import.)

- [ ] **Step 4: Replace remaining JVM-only APIs in moved code**
  - `@VisibleForTesting` → keep the annotation, import `androidx.annotation.VisibleForTesting` (multiplatform artifact).
  - `@Volatile` (in `DerivedStateStore`) → `import kotlin.concurrent.Volatile`.
  - `kotlinx.coroutines.Dispatchers.IO` in common code needs `import kotlinx.coroutines.IO`.

Run: `./gradlew :core:compileKotlinJvm :core:compileKotlinIosSimulatorArm64 :core:compileKotlinIosArm64`
Fix every error with the common equivalent, never with an `expect` unless there is no common API:

| JVM-only | Common replacement |
|---|---|
| `Math.abs/max/min/round/pow/exp/ln` | `kotlin.math.*` (`abs`, `max`, `min`, `round`, `pow`, `exp`, `ln`) |
| `java.util.TreeMap` / `toSortedMap()` | build a map from `sortedBy { key }` (or `entries.sortedBy`) |
| `String.format` | `Decimal.format` / string templates |
| `Collections.x` | stdlib (`sorted`, `shuffled(random)`, `unmodifiable` → plain `toList()`) |
| `synchronized` / `AtomicInteger` | a `Mutex` in suspend code; otherwise restructure — ask before adding atomicfu |
| `Char.isLetter` locale variants, `String.toUpperCase(Locale)` | `uppercase()` / `lowercase()` |
| `java.io.IOException` | `kotlinx.io.IOException` |

Expected end state: all three compile tasks BUILD SUCCESSFUL.

- [ ] **Step 5: `:androidApp` build file** — remove the `ksp` plugin, `ksp { … }` block, the
  `sourceSets { getByName("androidTest").assets… }` block, and the dependencies now provided by `:core`
  (`androidx.room.runtime`, `androidx.room.ktx`, `ksp(androidx.room.compiler)`, `androidTestImplementation(room.testing)`,
  `okhttp`, `kotlinx.datetime`, `kotlinx.serialization.json`, `ktor.client.core`, `ktor.client.okhttp`,
  `testImplementation(ktor.client.mock)` if no app test uses it). Remove the
  `implementation(libs.kotlinx.serialization.core)` workaround and its comment — it existed for Room's
  `MigrationTestHelper` on the app's androidTest classpath, which no longer uses it, and `:core` now
  brings serialization 1.11 into the app runtime. **Keep** `androidTestImplementation(libs.androidx.espresso.core)`
  and its comment. Then run `./gradlew :androidApp:dependencies --configuration debugRuntimeClasspath | grep -i 'serialization-core'`
  and confirm a version ≥ 1.8.1 resolves.

- [ ] **Step 6: Move the tests with their subjects**

```bash
AT=androidApp/src/test/java/io/github/fowles/stochastic_strength
AA=androidApp/src/androidTest/java/io/github/fowles/stochastic_strength
JT=core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength
DT=core/src/androidDeviceTest/kotlin/io/github/fowles/stochastic_strength
mkdir -p $JT $DT/ui/workout core/src/jvmTest/resources
# JVM unit tests: everything under domain/ and data/, plus the summary-data tests
mv $AT/domain $AT/data $JT/
mkdir -p $JT/ui && mv $AT/ui/SummaryBlocksTest.kt $AT/ui/SummarySetTest.kt $JT/ui/
# resources: golden files (tracked) and the gitignored backtest data (untracked — mv, not jj)
mv androidApp/src/test/resources/golden core/src/jvmTest/resources/
mv androidApp/src/test/resources/backtest core/src/jvmTest/resources/
# Instrumented Room-backed tests → :core device tests
mv $AA/data $AA/domain $DT/
mv $AA/ui/workout/WorkoutSessionControllerTest.kt $AA/ui/workout/TimedSetDurationTest.kt $AA/ui/workout/RoutineAutoLoadTest.kt $DT/ui/workout/
# ...except these, which don't belong on the device:
mkdir -p $AA/domain/strava && mv $DT/domain/strava/StravaTokenStoreTest.kt $AA/domain/strava/   # Tink: stays in the app
mkdir -p $JT/domain/strava $JT/domain/backup
mv $DT/domain/strava/StravaJsonBuilderInstrumentedTest.kt $JT/domain/strava/
mv $DT/domain/backup/BackupJsonTest.kt $JT/domain/backup/BackupJsonDeviceParityTest.kt   # name clash with the unit BackupJsonTest
rm $DT/data/Migration19To20Test.kt $DT/data/Migration20To21Test.kt   # rewritten for the JVM in Step 7
```

Before moving `SummaryBlocksTest`/`SummarySetTest`, open them: if they test `WorkoutSummaryContent`
(Compose) rather than `WorkoutSummaryData`, leave them in the app. In the two files moved to `$JT`
from the device, delete `@RunWith(AndroidJUnit4::class)` and its imports and rename the class in
`BackupJsonDeviceParityTest.kt` to match its file. Then:
- `BacktestData.kt`: `File("src/test/resources/backtest")` → `File("src/jvmTest/resources/backtest")`;
  in `BackupGoldenTest` and `StravaJsonBuilderTest`: `src/test/resources/golden` → `src/jvmTest/resources/golden`.
- `.gitignore`: `/androidApp/src/test/resources/backtest/` → `/core/src/jvmTest/resources/backtest/`.
  Check `jj st` does **not** list `history.json`.
- Anything left in `androidApp/src/test` that no longer compiles because it uses a now-`internal`
  `:core` member: move that test to `$JT` too if its subject is in `:core`; otherwise make the member
  public with `@VisibleForTesting` (last resort).

- [ ] **Step 7: JVM database helpers and migration tests**

`core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/data/JvmDatabase.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.Dispatchers

/** The exported Room schemas (core/schemas), passed in by the Gradle test task. */
fun schemaDir(): Path = Paths.get(System.getProperty("room.schemaDir") ?: "schemas")

/** A fresh in-memory database on the bundled driver — the iOS configuration, run on the JVM. */
fun inMemoryAppDatabase(): AppDatabase =
    Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
```

`Migration20To21Test.kt` (JVM rewrite; same data, same assertions):

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration20To21Test {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-20-21").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun migrate20To21_addsStructureColumns_andKeepsExistingRowsAsThreeStraightSets() {
        helper.createDatabase(20).use { v20 ->
            v20.execSQL("INSERT INTO saved_workout (name, createdAt) VALUES ('Push', 5)")
            v20.execSQL("INSERT INTO saved_workout_exercise (workoutId, exerciseId, position, reps) VALUES (1, 7, 0, NULL)")
            v20.execSQL(
                "INSERT INTO workout_sets (sessionId, exerciseId, setNumber, targetWeight, targetReps) " +
                    "VALUES (1, 7, 1, 40.0, 5)"
            )
        }
        helper.runMigrationsAndValidate(21, listOf(AppDatabase.MIGRATION_20_21)).use { v21 ->
            v21.prepare("SELECT sets, circuitId, weight FROM saved_workout_exercise").use { st ->
                assertTrue(st.step())
                assertEquals(3L, st.getLong(0))
                assertTrue(st.isNull(1))
                assertTrue(st.isNull(2))
            }
            v21.prepare("SELECT circuitId FROM workout_sets").use { st ->
                assertTrue(st.step()); assertTrue(st.isNull(0))
            }
        }
    }
}
```

Rewrite `Migration19To20Test` the same way from its deleted device version (read it with
`jj file show -r @- androidApp/src/androidTest/java/io/github/fowles/stochastic_strength/data/Migration19To20Test.kt`
— `@-` is Task 10's commit, before the move): same inserts, same assertions, `helper.createDatabase(19)`,
`runMigrationsAndValidate(20, listOf(AppDatabase.MIGRATION_19_20))`, statements via `prepare`/`step`.

`MigrationChainTest.kt` — every migration, oldest exported schema to the current one, on the
driver iOS will use:

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.nio.file.Files
import org.junit.Rule
import org.junit.Test

class MigrationChainTest {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-chain").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    /** v9 is the oldest exported schema; validation compares the result against the newest one. */
    @Test
    fun oldestSchemaMigratesToCurrent_onTheBundledDriver() {
        helper.createDatabase(9).close()
        helper.runMigrationsAndValidate(CURRENT_VERSION, AppDatabase.ALL_MIGRATIONS.toList()).close()
    }

    private companion object {
        /** Keep equal to `@Database(version = …)`; bumped with every schema change. */
        const val CURRENT_VERSION = 21
    }
}
```

- [ ] **Step 8: Stability config for types that now come from another module.** Classes compiled
  outside the Compose compiler are inferred unstable. Rebuild and diff against the baseline:

Run: `./gradlew :androidApp:compileDebugKotlin --rerun-tasks && diff docs/superpowers/plans/2026-09-24-ios-kmp-core-baseline-composables.txt androidApp/build/compose_reports/*-composables.txt`

For every parameter that lost `stable`, add its fully-qualified class to
`androidApp/compose-stability.conf` under the `:core` heading from Task 8 — **only** if the class is an
immutable data holder (all `val`, replaced by `copy`). Expect at least `ui.workout.WorkoutState` and its
nested classes, `data.model.*` entities and `domain.model.*` models; you may use a package wildcard
(`io.github.fowles.stochastic_strength.data.model.*`) where every class in the package qualifies.
Never list a class with mutable state (`WorkoutRepository`, `DerivedStateStore`, the controller). Repeat
until the diff shows no regression.

- [ ] **Step 9: Run everything**

```bash
./gradlew :core:jvmTest :core:iosSimulatorArm64Test
./gradlew :core:connectedAndroidDeviceTest
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest
```

Expected: all PASS. `BeliefScoreTest` passes unmodified. Test totals (core + app) equal Task 1's
totals plus the tests added since (Decimal, golden, Strava client/token logic, migration chain).
If the device-test task name differs, find it with `./gradlew :core:tasks --all | grep -i connected`.

- [ ] **Step 10: Commit**

```bash
jj commit -m "refactor: domain, data and the workout controller move to the KMP :core module

Compiles for iosArm64 and iosSimulatorArm64. Room-backed tests run as :core device
tests; pure tests, the backtest and the migration-helper tests run on the JVM.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 12: DB v22 — `session_plan` + `session_plan_row`, and the repository's plan storage

**Files:**
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/data/model/SessionPlan.kt`
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/data/dao/SessionPlanDao.kt`
- Create: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/model/SessionPlanSnapshot.kt`
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/data/AppDatabase.kt` (entities, DAO, version 22, `MIGRATION_21_22`, `ALL_MIGRATIONS`)
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/WorkoutRepository.kt`
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/backup/WorkoutBackup.kt` (`DB_VERSION = 22`)
- Create: `core/schemas/io.github.fowles.stochastic_strength.data.AppDatabase/22.json` (generated by the build)
- Create: `core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/data/Migration21To22Test.kt`
- Create: `core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/domain/SessionPlanStorageTest.kt`
- Modify: `core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/data/MigrationChainTest.kt` (`CURRENT_VERSION = 22`)

**Interfaces:**
- Produces entities `SessionPlan(sessionId: Long, sessionReps: Int, rejectedIds: String)` and
  `SessionPlanRow(id: Long = 0, sessionId: Long, position: Int, exerciseId: Long, sets: Int, circuitId: Int?, sessionReps: Int, sessionWeight: Float, repsPinned: Boolean, weightPinned: Boolean, explicit: Boolean, ended: Boolean)`.
- Produces `AppDatabase.sessionPlanDao(): SessionPlanDao` with `getPlan(sessionId): SessionPlan?`,
  `getRows(sessionId): List<SessionPlanRow>`, `sessionIdsWithPlan(): List<Long>`, `upsertPlan(SessionPlan)`,
  `insertRows(List<SessionPlanRow>)`, `deleteRows(sessionId)`, `deletePlan(sessionId)` (all `suspend`).
- Produces (package `…domain.model`):
  `data class SessionPlanSnapshot(val sessionId: Long, val plan: WorkoutPlan, val done: Map<Long, Int>, val explicitIds: Set<Long>)`,
  `data class SavedSessionPlan(val session: WorkoutSession, val sessionReps: Int, val rejectedIds: Set<Long>, val rows: List<SessionPlanRow>, val exercisesById: Map<Long, Exercise>, val loggedSets: List<WorkoutSet>)`.
- Produces on `WorkoutRepository`: `suspend fun saveSessionPlan(snapshot: SessionPlanSnapshot)`,
  `suspend fun loadSessionPlan(sessionId: Long): SavedSessionPlan?`,
  `suspend fun closeSession(sessionId: Long, endTime: Long)`; `deleteSession` now also deletes the plan.

- [ ] **Step 1: Entities** — `SessionPlan.kt`

```kotlin
package io.github.fowles.stochastic_strength.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Plan-level half of an *open* session's live plan, kept so a relaunch can resume the workout
 * (iOS may kill a backgrounded app mid-workout). Finishing, closing or discarding the session deletes
 * it. Transient: never exported in backups.
 */
@Entity(tableName = "session_plan")
data class SessionPlan(
    @PrimaryKey val sessionId: Long,
    val sessionReps: Int,
    /** Exercise ids rejected this session, comma-separated — the plan's `sessionRejectedIds`. */
    val rejectedIds: String,
)

/**
 * One row of an open session's live plan, in plan order. Warmups and durations are not stored:
 * resume recomputes them from the weight, as the planner does.
 */
@Entity(tableName = "session_plan_row", indices = [Index("sessionId")])
data class SessionPlanRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val position: Int,
    val exerciseId: Long,
    val sets: Int,
    val circuitId: Int?,
    val sessionReps: Int,
    val sessionWeight: Float,
    val repsPinned: Boolean,
    val weightPinned: Boolean,
    /** The user chose this row; it is flagged, never dropped (the controller's `explicitIds`). */
    val explicit: Boolean,
    /**
     * The exercise is finished without all its sets logged — End exercise, HURT, or swapped out after
     * logging. Logged sets alone can't say so, and position is derived from `done`.
     */
    val ended: Boolean,
)
```

`SessionPlanDao.kt`:

```kotlin
package io.github.fowles.stochastic_strength.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow

@Dao
interface SessionPlanDao {
    @Query("SELECT * FROM session_plan WHERE sessionId = :sessionId")
    suspend fun getPlan(sessionId: Long): SessionPlan?

    @Query("SELECT * FROM session_plan_row WHERE sessionId = :sessionId ORDER BY position")
    suspend fun getRows(sessionId: Long): List<SessionPlanRow>

    @Query("SELECT sessionId FROM session_plan")
    suspend fun sessionIdsWithPlan(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: SessionPlan)

    @Insert
    suspend fun insertRows(rows: List<SessionPlanRow>)

    @Query("DELETE FROM session_plan_row WHERE sessionId = :sessionId")
    suspend fun deleteRows(sessionId: Long)

    @Query("DELETE FROM session_plan WHERE sessionId = :sessionId")
    suspend fun deletePlan(sessionId: Long)
}
```

- [ ] **Step 2: Write the failing migration test** — `Migration21To22Test.kt`

```kotlin
package io.github.fowles.stochastic_strength.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class Migration21To22Test {
    @get:Rule
    val helper = MigrationTestHelper(
        schemaDirectoryPath = schemaDir(),
        databasePath = Files.createTempDirectory("migration-21-22").resolve("test.db"),
        driver = BundledSQLiteDriver(),
        databaseClass = AppDatabase::class,
    )

    @Test
    fun migrate21To22_addsEmptyPlanTables_andKeepsAnOpenSession() {
        helper.createDatabase(21).use { v21 ->
            v21.execSQL("INSERT INTO workout_sessions (id, startTime, endTime) VALUES (1, 1000, NULL)")
            v21.execSQL(
                "INSERT INTO workout_sets (sessionId, exerciseId, setNumber, targetWeight, targetReps) " +
                    "VALUES (1, 7, 1, 40.0, 5)"
            )
        }
        helper.runMigrationsAndValidate(22, listOf(AppDatabase.MIGRATION_21_22)).use { v22 ->
            v22.prepare("SELECT COUNT(*) FROM session_plan").use { assertTrue(it.step()); assertEquals(0L, it.getLong(0)) }
            v22.prepare("SELECT COUNT(*) FROM session_plan_row").use { assertTrue(it.step()); assertEquals(0L, it.getLong(0)) }
            v22.prepare("SELECT endTime IS NULL FROM workout_sessions WHERE id = 1").use {
                assertTrue(it.step()); assertEquals(1L, it.getLong(0))
            }
            v22.prepare("SELECT COUNT(*) FROM workout_sets").use { assertTrue(it.step()); assertEquals(1L, it.getLong(0)) }
        }
    }
}
```

Run: `./gradlew :core:jvmTest --tests "*Migration21To22Test"` — Expected: FAIL (no `MIGRATION_21_22`).

- [ ] **Step 3: `AppDatabase`** — add `SessionPlan::class, SessionPlanRow::class` to `entities`,
  `version = 22`, `abstract fun sessionPlanDao(): SessionPlanDao`, and after `MIGRATION_20_21`:

```kotlin
internal val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `session_plan` (`sessionId` INTEGER NOT NULL, " +
                "`sessionReps` INTEGER NOT NULL, `rejectedIds` TEXT NOT NULL, PRIMARY KEY(`sessionId`))"
        )
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `session_plan_row` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`sessionId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `exerciseId` INTEGER NOT NULL, " +
                "`sets` INTEGER NOT NULL, `circuitId` INTEGER, `sessionReps` INTEGER NOT NULL, " +
                "`sessionWeight` REAL NOT NULL, `repsPinned` INTEGER NOT NULL, `weightPinned` INTEGER NOT NULL, " +
                "`explicit` INTEGER NOT NULL, `ended` INTEGER NOT NULL)"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_session_plan_row_sessionId` ON `session_plan_row` (`sessionId`)"
        )
    }
}
```

and append `MIGRATION_21_22` to `ALL_MIGRATIONS`. Build once (`./gradlew :core:compileKotlinJvm`) so
Room exports `core/schemas/…/22.json`; compare the three `createSql` strings in it with the ones above
(with `${TABLE_NAME}` substituted) and make the migration match the export exactly.
Set `WorkoutBackup.DB_VERSION = 22` (`MIN_DB_VERSION` stays 20: v20–21 exports import unchanged), and
`MigrationChainTest.CURRENT_VERSION = 22`.

Run: `./gradlew :core:jvmTest --tests "*Migration*"` — Expected: PASS (21→22, chain 9→22, 19→20, 20→21).

- [ ] **Step 4: Snapshot types** — `SessionPlanSnapshot.kt`

```kotlin
package io.github.fowles.stochastic_strength.domain.model

import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.SessionPlanRow
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet

/** An open session's committed plan, as the controller hands it to storage. */
data class SessionPlanSnapshot(
    val sessionId: Long,
    val plan: WorkoutPlan,
    val done: Map<Long, Int>,
    val explicitIds: Set<Long>,
)

/** What resume reads back: the stored plan, the exercises it names, and the sets already logged. */
data class SavedSessionPlan(
    val session: WorkoutSession,
    val sessionReps: Int,
    val rejectedIds: Set<Long>,
    val rows: List<SessionPlanRow>,
    val exercisesById: Map<Long, Exercise>,
    val loggedSets: List<WorkoutSet>,
)
```

- [ ] **Step 5: Write the failing storage tests** — `SessionPlanStorageTest.kt` (JVM, bundled driver)

```kotlin
package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.domain.model.PlannedExercise
import io.github.fowles.stochastic_strength.domain.model.SessionPlanSnapshot
import io.github.fowles.stochastic_strength.domain.model.WorkoutPlan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SessionPlanStorageTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WorkoutRepository
    private lateinit var squat: Exercise
    private lateinit var plank: Exercise
    private var sessionId = 0L

    @Before
    fun setUp() = runBlocking {
        db = inMemoryAppDatabase()
        db.exerciseDao().insertAll(listOf(
            Exercise(name = "Barbell Squat", primaryMuscle = MuscleGroup.QUADS, equipment = Equipment.BARBELL),
            Exercise(name = "Plank", primaryMuscle = MuscleGroup.CORE, equipment = Equipment.BODYWEIGHT, isTimed = true),
        ))
        val byName = db.exerciseDao().getActive().associateBy { it.name }
        squat = byName.getValue("Barbell Squat"); plank = byName.getValue("Plank")
        repo = WorkoutRepository(db)
        sessionId = db.workoutSessionDao().insert(WorkoutSession(startTime = 1_000L))
    }

    @After
    fun tearDown() = db.close()

    private fun snapshot(done: Map<Long, Int> = emptyMap()) = SessionPlanSnapshot(
        sessionId = sessionId,
        plan = WorkoutPlan(
            exercises = listOf(
                PlannedExercise(squat, sessionWeight = 102.5f, sessionReps = 5, sets = 3, circuitId = 1, weightPinned = true),
                PlannedExercise(plank, sessionWeight = 0f, sessionReps = 60, sets = 2, circuitId = 1, repsPinned = true),
            ),
            locationId = null,
            sessionReps = 8,
            sessionRejectedIds = setOf(9L, 4L),
        ),
        done = done,
        explicitIds = setOf(plank.id),
    )

    @Test
    fun saveThenLoad_roundTripsThePlan() = runBlocking {
        repo.saveSessionPlan(snapshot(done = mapOf(squat.id to 3, plank.id to 1)))
        val saved = repo.loadSessionPlan(sessionId) ?: error("plan was not stored")
        assertEquals(8, saved.sessionReps)
        assertEquals(setOf(4L, 9L), saved.rejectedIds)
        assertEquals(listOf(squat.id, plank.id), saved.rows.map { it.exerciseId })
        val (s, p) = saved.rows
        assertEquals(102.5f, s.sessionWeight); assertEquals(true, s.weightPinned); assertEquals(1, s.circuitId)
        assertEquals(true, s.ended)            // done 3 of 3
        assertEquals(false, s.explicit)
        assertEquals(60, p.sessionReps); assertEquals(true, p.repsPinned)
        assertEquals(false, p.ended)           // done 1 of 2
        assertEquals(true, p.explicit)
        assertEquals(setOf(squat.id, plank.id), saved.exercisesById.keys)
    }

    @Test
    fun saveReplacesThePreviousRows() = runBlocking {
        repo.saveSessionPlan(snapshot())
        val one = snapshot().let { it.copy(plan = it.plan.copy(exercises = it.plan.exercises.take(1))) }
        repo.saveSessionPlan(one)
        assertEquals(1, repo.loadSessionPlan(sessionId)!!.rows.size)
    }

    @Test
    fun saveAfterClose_isIgnored_andCloseDropsThePlan() = runBlocking {
        repo.saveSessionPlan(snapshot())
        repo.closeSession(sessionId, endTime = 5_000L)
        assertNull(repo.loadSessionPlan(sessionId))
        repo.saveSessionPlan(snapshot())                       // a late write from the controller
        assertNull(repo.loadSessionPlan(sessionId))
        assertEquals(5_000L, db.workoutSessionDao().getById(sessionId)!!.endTime)
    }

    @Test
    fun deleteSession_dropsThePlan_andALateWriteCannotResurrectIt() = runBlocking {
        repo.saveSessionPlan(snapshot())
        repo.deleteSession(sessionId)
        repo.saveSessionPlan(snapshot())
        assertEquals(emptyList<Long>(), db.sessionPlanDao().sessionIdsWithPlan())
    }
}
```

(If `ExerciseDao.getActive()` or an `Exercise`/`PlannedExercise` parameter is named differently, read
the class and match it — do not change production signatures for the test.)

Run: `./gradlew :core:jvmTest --tests "*SessionPlanStorageTest"` — Expected: FAIL (no `saveSessionPlan`).

- [ ] **Step 6: Implement in `WorkoutRepository`**

```kotlin
/**
 * Stores [snapshot] as its session's live plan, replacing the previous one. Skipped once the session
 * is finished or gone: the controller's writer can land after `closeSession`/`deleteSession`, and a
 * finished or discarded workout must never come back as a resumable one.
 */
suspend fun saveSessionPlan(snapshot: SessionPlanSnapshot) = db.transaction {
    val session = db.workoutSessionDao().getById(snapshot.sessionId)
    if (session == null || session.endTime != null) return@transaction
    val dao = db.sessionPlanDao()
    dao.upsertPlan(SessionPlan(
        sessionId = snapshot.sessionId,
        sessionReps = snapshot.plan.sessionReps,
        rejectedIds = snapshot.plan.sessionRejectedIds.sorted().joinToString(","),
    ))
    dao.deleteRows(snapshot.sessionId)
    dao.insertRows(snapshot.plan.exercises.mapIndexed { i, pe ->
        SessionPlanRow(
            sessionId = snapshot.sessionId,
            position = i,
            exerciseId = pe.exercise.id,
            sets = pe.sets,
            circuitId = pe.circuitId,
            sessionReps = pe.sessionReps,
            sessionWeight = pe.sessionWeight,
            repsPinned = pe.repsPinned,
            weightPinned = pe.weightPinned,
            explicit = pe.exercise.id in snapshot.explicitIds,
            ended = (snapshot.done[pe.exercise.id] ?: 0) >= pe.sets,
        )
    })
}

/** The live plan [saveSessionPlan] stored for [sessionId], or null when there is none to resume. */
suspend fun loadSessionPlan(sessionId: Long): SavedSessionPlan? {
    val session = db.workoutSessionDao().getById(sessionId) ?: return null
    val plan = db.sessionPlanDao().getPlan(sessionId) ?: return null
    val rows = db.sessionPlanDao().getRows(sessionId)
    return SavedSessionPlan(
        session = session,
        sessionReps = plan.sessionReps,
        rejectedIds = plan.rejectedIds.split(',').filter { it.isNotEmpty() }.map { it.toLong() }.toSet(),
        rows = rows,
        exercisesById = db.exerciseDao().getByIds(rows.map { it.exerciseId }).associateBy { it.id },
        // Unfiltered, like closeOrphanedSessions: every logged row counts toward position.
        loggedSets = db.workoutSetDao().getAllSetsForSessions(listOf(sessionId)),
    )
}

/** Finishes [sessionId] at [endTime]; its live plan is no longer needed. */
suspend fun closeSession(sessionId: Long, endTime: Long) = db.transaction {
    db.workoutSessionDao().updateEndTime(sessionId, endTime)
    deleteSessionPlan(sessionId)
}

private suspend fun deleteSessionPlan(sessionId: Long) {
    db.sessionPlanDao().deleteRows(sessionId)
    db.sessionPlanDao().deletePlan(sessionId)
}
```

and inside `deleteSession`'s transaction add `deleteSessionPlan(sessionId)`. Imports as needed.

- [ ] **Step 7: Run**

Run: `./gradlew :core:jvmTest` then `./gradlew :core:connectedAndroidDeviceTest`
Expected: PASS — including the device `MigrationTest` (it uses `ALL_MIGRATIONS`, so v22 is exercised
on framework SQLite) and `BackupManagerTest` (dbVersion 22 exports).

- [ ] **Step 8: Commit**

```bash
jj commit -m "feat: DB v22 stores an open session's live plan for resume

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 13: The controller persists its plan and can resume; startup sorts open sessions

**Files:**
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionController.kt`
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/WorkoutPlanner.kt` (add `restore`)
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/domain/WorkoutRepository.kt` (`closeOrphanedSessions`)
- Create: `core/src/jvmTest/kotlin/io/github/fowles/stochastic_strength/domain/OrphanedSessionSortingTest.kt`
- Modify: `core/src/androidDeviceTest/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionControllerTest.kt`

**Interfaces:**
- Consumes: `WorkoutRepository.saveSessionPlan / loadSessionPlan / closeSession` (Task 12), `SessionPlanSnapshot`, `SavedSessionPlan`, `SessionPlanRow`.
- Produces: `suspend fun WorkoutSessionController.resumeSession(sessionId: Long, weightUnit: WeightUnit): Boolean`;
  `fun WorkoutPlanner.restore(exercise: Exercise, row: SessionPlanRow): PlannedExercise`;
  `suspend fun WorkoutRepository.closeOrphanedSessions(now: Long = nowMs()): Long?` (returns the session to resume);
  `WorkoutRepository.RESUME_WINDOW_MS = 12 h`.

- [ ] **Step 1: Write the failing startup-sorting tests** — `OrphanedSessionSortingTest.kt` (JVM)

```kotlin
package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.SessionPlan
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class OrphanedSessionSortingTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: WorkoutRepository
    private val hour = 60 * 60 * 1000L
    private val now = 1_800_000_000_000L

    @Before
    fun setUp() { db = inMemoryAppDatabase(); repo = WorkoutRepository(db) }

    @After
    fun tearDown() = db.close()

    private suspend fun openSession(startedHoursAgo: Long, withPlan: Boolean, setHoursAgo: Long? = null): Long {
        val id = db.workoutSessionDao().insert(WorkoutSession(startTime = now - startedHoursAgo * hour))
        if (withPlan) db.sessionPlanDao().upsertPlan(SessionPlan(id, sessionReps = 8, rejectedIds = ""))
        if (setHoursAgo != null) db.workoutSetDao().insert(WorkoutSet(
            sessionId = id, exerciseId = 1, setNumber = 1, targetWeight = 50f, targetReps = 5,
            completedAt = now - setHoursAgo * hour,
        ))
        return id
    }

    @Test
    fun recentSessionWithPlan_isResumedAndLeftOpen() = runBlocking {
        val id = openSession(startedHoursAgo = 2, withPlan = true, setHoursAgo = 1)
        assertEquals(id, repo.closeOrphanedSessions(now))
        assertNull(db.workoutSessionDao().getById(id)!!.endTime)
        assertEquals(listOf(id), db.sessionPlanDao().sessionIdsWithPlan())
    }

    @Test
    fun startedButNothingLogged_isStillResumable() = runBlocking {
        val id = openSession(startedHoursAgo = 1, withPlan = true)
        assertEquals(id, repo.closeOrphanedSessions(now))
    }

    @Test
    fun staleSession_isClosedAtItsLastSet_andLosesItsPlan() = runBlocking {
        val id = openSession(startedHoursAgo = 14, withPlan = true, setHoursAgo = 13)
        assertNull(repo.closeOrphanedSessions(now))
        assertEquals(now - 13 * hour, db.workoutSessionDao().getById(id)!!.endTime)
        assertEquals(emptyList<Long>(), db.sessionPlanDao().sessionIdsWithPlan())
    }

    @Test
    fun sessionWithoutPlan_isClosedAsBefore() = runBlocking {
        val logged = openSession(startedHoursAgo = 1, withPlan = false, setHoursAgo = 0)
        val empty = openSession(startedHoursAgo = 1, withPlan = false)
        assertNull(repo.closeOrphanedSessions(now))
        assertEquals(now, db.workoutSessionDao().getById(logged)!!.endTime)
        assertNull(db.workoutSessionDao().getById(empty))
    }

    @Test
    fun twoCandidates_theNewestResumes_theOtherCloses() = runBlocking {
        val older = openSession(startedHoursAgo = 5, withPlan = true, setHoursAgo = 4)
        val newer = openSession(startedHoursAgo = 2, withPlan = true, setHoursAgo = 1)
        assertEquals(newer, repo.closeOrphanedSessions(now))
        assertEquals(now - 4 * hour, db.workoutSessionDao().getById(older)!!.endTime)
    }
}
```

Run: `./gradlew :core:jvmTest --tests "*OrphanedSessionSortingTest"` — Expected: FAIL (no `now` parameter / returns Unit).

- [ ] **Step 2: Implement the sorting in `WorkoutRepository.closeOrphanedSessions`**

```kotlin
/**
 * Sorts the sessions a dead process left open (`endTime IS NULL`). Call at process start, before
 * [replayDerivedState] and before any UI exists, so no live controller owns any of them.
 *
 * The newest one with a stored live plan and activity (its latest set, else its start) within
 * [RESUME_WINDOW_MS] stays open and is returned: the app resumes it. Every other one is closed as
 * always — no logged sets → deleted; otherwise `endTime` becomes its latest set's `completedAt`
 * (falling back to `startTime`) so its sets fold into the next replay — and its stored plan dropped.
 */
suspend fun closeOrphanedSessions(now: Long = nowMs()): Long? = db.transaction {
    val orphans = db.workoutSessionDao().getOpenSessions()
    if (orphans.isEmpty()) return@transaction null
    // Unfiltered: a session whose only set row has no completedAt (e.g. round-tripped
    // verbatim by backup import) still has a set row and must not be deleted as empty.
    val setsBySession = db.workoutSetDao().getAllSetsForSessions(orphans.map { it.id }).groupBy { it.sessionId }
    val withPlan = db.sessionPlanDao().sessionIdsWithPlan().toSet()
    fun lastActivity(s: WorkoutSession): Long =
        setsBySession[s.id]?.mapNotNull { it.completedAt }?.maxOrNull() ?: s.startTime
    val resume = orphans
        .filter { it.id in withPlan && now - lastActivity(it) <= RESUME_WINDOW_MS }
        .maxByOrNull { lastActivity(it) }
    for (session in orphans) {
        if (session.id == resume?.id) continue
        deleteSessionPlan(session.id)
        val sets = setsBySession[session.id]
        if (sets.isNullOrEmpty()) {
            db.workoutSessionDao().deleteById(session.id)
        } else {
            val latest = sets.mapNotNull { it.completedAt }.maxOrNull() ?: session.startTime
            db.workoutSessionDao().updateEndTime(session.id, latest)
        }
    }
    resume?.id
}
```

and in `WorkoutRepository`'s companion (create one if there is none):

```kotlin
/** How long a workout killed mid-session stays resumable before startup closes it instead. */
const val RESUME_WINDOW_MS = 12 * 60 * 60 * 1000L
```

Run: `./gradlew :core:jvmTest --tests "*OrphanedSessionSortingTest"` — Expected: PASS.

- [ ] **Step 3: `WorkoutPlanner.restore`** (add next to `restampDuration`; import `data.model.SessionPlanRow`)

```kotlin
/**
 * A stored session row rebuilt as the session had it: its own weight, reps, sets and pins — never
 * repriced, since the user may have adjusted them mid-workout — with warmups and duration recomputed
 * from that weight, exactly as pricing computes them.
 */
fun restore(exercise: Exercise, row: SessionPlanRow): PlannedExercise {
    val warmups = if (exercise.isTimed) emptyList() else computeWarmupSets(row.sessionWeight, exercise)
    return restampDuration(PlannedExercise(
        exercise = exercise,
        sessionWeight = row.sessionWeight,
        sessionReps = row.sessionReps,
        warmupSets = warmups,
        sets = row.sets,
        circuitId = row.circuitId,
        repsPinned = row.repsPinned,
        weightPinned = row.weightPinned,
    ))
}
```

- [ ] **Step 4: Write the failing controller tests** — add to `WorkoutSessionControllerTest` (device):

```kotlin
/** Polls storage until the controller's writer has stored a plan matching [predicate]. */
private suspend fun awaitSavedPlan(
    repo: WorkoutRepository, sessionId: Long, timeoutMs: Long = 2000,
    predicate: (SavedSessionPlan) -> Boolean = { true },
): SavedSessionPlan {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        repo.loadSessionPlan(sessionId)?.takeIf(predicate)?.let { return it }
        delay(20)
    }
    error("No matching stored plan for session $sessionId; had ${repo.loadSessionPlan(sessionId)}")
}

/** A second controller over the same database — what a relaunched process builds. */
private suspend fun relaunch(f: PreviewFixture, sessionId: Long): WorkoutSessionController {
    val c = WorkoutSessionController(f.db, f.repo, WorkoutSessionBus(), scope)
    assertTrue(c.resumeSession(sessionId, WeightUnit.KG))
    return c
}

private suspend fun startedFixture(count: Int): Pair<PreviewFixture, Long> {
    val f = previewFixture(count = count)
    f.controller.startFirstExercise()
    val s = awaitActive(f.controller)
    return f to s.sessionId
}

@Test
fun resume_midRest_landsInTheRestWithTheTimeLeft_andUndoWorks() = runBlocking {
    val (f, sessionId) = startedFixture(count = 2)
    val id = performSet(f.controller)
    awaitSavedPlan(f.repo, sessionId)
    val c = relaunch(f, sessionId)
    val rest = c.state.value as WorkoutState.Resting
    assertNull(rest.staged)
    assertTrue(rest.secondsRemaining in 1..WorkoutSessionController.REST_SECONDS)
    assertEquals(1, rest.done[id])
    c.undoLastSet()
    val back = awaitActive(c) { it.plannedExercise.exercise.id == id }
    assertEquals(0, back.setIndex)
    assertEquals(0, f.db.workoutSetDao().getSetsForSession(sessionId).size)
}

@Test
fun resume_afterTheRestExpired_landsOnTheNextSet() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    val id = performSet(f.controller)
    awaitSavedPlan(f.repo, sessionId)
    // The process died and the user came back ten minutes later.
    f.db.openHelper.writableDatabase.execSQL("UPDATE workout_sets SET completedAt = completedAt - 600000")
    val c = relaunch(f, sessionId)
    val s = c.state.value as WorkoutState.ActiveSet
    assertEquals(id, s.plannedExercise.exercise.id)
    assertEquals(1, s.setIndex)
    assertNull(s.warmupSetIndex)
}

@Test
fun resume_afterEndExercise_skipsTheEndedExercise() = runBlocking {
    val (f, sessionId) = startedFixture(count = 2)
    val first = performSet(f.controller)
    f.controller.skipRest()
    awaitActive(f.controller) { it.warmupSetIndex == null }
    f.controller.endCurrentExercise()
    f.controller.skipRest()                                  // commit the staged end
    val next = awaitActive(f.controller) { it.plannedExercise.exercise.id != first }
    awaitSavedPlan(f.repo, sessionId) { saved -> saved.rows.first { it.exerciseId == first }.ended }
    f.db.openHelper.writableDatabase.execSQL("UPDATE workout_sets SET completedAt = completedAt - 600000")
    val c = relaunch(f, sessionId)
    assertEquals(next.plannedExercise.exercise.id, (c.state.value as WorkoutState.ActiveSet).plannedExercise.exercise.id)
}

@Test
fun resume_afterHurt_movesPastTheHurtExercise() = runBlocking {
    val (f, sessionId) = startedFixture(count = 2)
    val hurt = performSet(f.controller, SetFeedback.HURT)
    awaitSavedPlan(f.repo, sessionId) { saved -> saved.rows.first { it.exerciseId == hurt }.ended }
    val c = relaunch(f, sessionId)
    assertTrue(c.state.value is WorkoutState.Resting)
    c.skipRest()
    assertTrue(awaitActive(c).plannedExercise.exercise.id != hurt)
}

@Test
fun resume_duringAStagedRest_isUndo() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    val before = awaitActive(f.controller)
    f.controller.stopWorkout()                               // staged: nothing committed yet
    awaitState<WorkoutState.Resting>(f.controller)
    awaitSavedPlan(f.repo, sessionId)
    val c = relaunch(f, sessionId)
    val s = c.state.value as WorkoutState.ActiveSet
    assertEquals(before.exerciseIndex, s.exerciseIndex)
    assertEquals(before.setIndex, s.setIndex)
    assertNull(f.db.workoutSessionDao().getById(sessionId)!!.endTime)
}

@Test
fun resume_keepsAnAdjustedWeight() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    val s = awaitActive(f.controller)
    val newWeight = s.plannedExercise.sessionWeight + 10f
    f.controller.setActiveSetWeight(newWeight)
    f.controller.skipRest()                                  // commit the staged adjust
    val adjusted = awaitActive(f.controller) { it.plannedExercise.sessionWeight != s.plannedExercise.sessionWeight }
    awaitSavedPlan(f.repo, sessionId) { it.rows[0].sessionWeight == adjusted.plannedExercise.sessionWeight }
    val c = relaunch(f, sessionId)
    assertEquals(adjusted.plannedExercise.sessionWeight, (c.state.value as WorkoutState.ActiveSet).plannedExercise.sessionWeight)
}

@Test
fun resume_midCircuit_continuesTheRoundRobin() = runBlocking {
    val (f, ids) = circuitSession(rounds = 2)
    val sessionId = awaitActive(f.controller).sessionId
    performSet(f.controller); f.controller.skipRest()        // ids[0], round 1
    performSet(f.controller)                                 // ids[1], round 1 — now resting
    awaitSavedPlan(f.repo, sessionId)
    f.db.openHelper.writableDatabase.execSQL("UPDATE workout_sets SET completedAt = completedAt - 600000")
    val c = relaunch(f, sessionId)
    val s = c.state.value as WorkoutState.ActiveSet
    assertEquals(ids[0], s.plannedExercise.exercise.id)
    assertEquals(1, s.setIndex)                              // round 2
}

@Test
fun finishing_dropsTheStoredPlan() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    awaitSavedPlan(f.repo, sessionId)
    f.controller.stopWorkout()
    f.controller.skipRest()
    awaitState<WorkoutState.Done>(f.controller)
    val deadline = System.currentTimeMillis() + 2000
    while (f.repo.loadSessionPlan(sessionId) != null && System.currentTimeMillis() < deadline) delay(20)
    assertNull(f.repo.loadSessionPlan(sessionId))
}

@Test
fun resume_withNoStoredPlan_returnsFalse() = runBlocking {
    val c = WorkoutSessionController(db, repository, WorkoutSessionBus(), scope)
    assertFalse(c.resumeSession(sessionId = 424242L, weightUnit = WeightUnit.KG))
    assertEquals(WorkoutState.Loading, c.state.value)
}
```

Imports to add: `io.github.fowles.stochastic_strength.domain.model.SavedSessionPlan`. Adjust helper
calls to the file's real signatures (`awaitState<T>(controller)`, `performSet`, `circuitSession`,
`previewFixture` exist today as shown in this plan's research; if one differs, adapt the call, not the
intent). In `resume_midRest…`, `performSet` may walk warmups first — that's fine, warmups aren't logged.

Run: `./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionControllerTest`
Expected: FAIL (no `resumeSession`).

- [ ] **Step 5: Implement in `WorkoutSessionController`**

Fields and writer (next to the other private state; the `init` gains a second `launch`):

```kotlin
/**
 * The newest committed plan waiting to be stored for resume. Conflated — only the latest matters —
 * and drained by one writer, so writes never race each other. The rest countdown re-sends an equal
 * snapshot every second; the writer skips those.
 */
private val planWrites = Channel<SessionPlanSnapshot>(Channel.CONFLATED)
```

```kotlin
init {
    // …existing launch that clears the notification state…
    scope.launch {
        var last: SessionPlanSnapshot? = null
        for (snapshot in planWrites) {
            if (snapshot == last) continue
            repository.saveSessionPlan(snapshot)
            last = snapshot
        }
    }
}
```

`setState` gains one line, plus the snapshot rule:

```kotlin
private fun setState(newState: WorkoutState) {
    _state.value = newState
    bus.notificationState.value = deriveNotificationState(newState)
    resumeSnapshotOf(newState)?.let { planWrites.trySend(it) }
}

/**
 * What a relaunch should come back to. A staged rest hasn't committed its action, so it stores the
 * undo target: resuming it is exactly what tapping Undo would have done.
 */
private fun resumeSnapshotOf(state: WorkoutState): SessionPlanSnapshot? {
    val committed: WorkoutState = (state as? WorkoutState.Resting)?.staged?.undoTarget ?: state
    return when (committed) {
        is WorkoutState.ActiveSet -> SessionPlanSnapshot(committed.sessionId, committed.plan, committed.done, explicitIds.toSet())
        is WorkoutState.Resting -> SessionPlanSnapshot(committed.sessionId, committed.plan, committed.done, explicitIds.toSet())
        else -> null
    }
}
```

`finishWorkout` stores the end through the repository so the plan goes with it:

```kotlin
private fun finishWorkout(sessionId: Long) {
    val endTime = nowMs()
    scope.launch {
        repository.closeSession(sessionId, endTime)
        setState(WorkoutState.Done(sessionId))
        // …unchanged…
    }
}
```

`resumeSession` (public, next to `initializeSession`):

```kotlin
/**
 * Rebuilds an open session after its process died, from what it last committed: the plan from
 * storage, position from the logged sets plus the rows stored as ended (derived, as always — never a
 * stored index), and the rest from the last set's timestamp. Returns false, leaving the controller on
 * Loading, when nothing was stored for [sessionId].
 */
suspend fun resumeSession(sessionId: Long, weightUnit: WeightUnit): Boolean {
    val saved = repository.loadSessionPlan(sessionId) ?: return false
    this.weightUnit = weightUnit
    sessionLocationId = saved.session.locationId
    val p = repository.buildPlanner(sessionLocationId, weightUnit)
    adoptPlanner(p)
    val rows = saved.rows.filter { it.exerciseId in saved.exercisesById }
    explicitIds.clear()
    explicitIds += rows.filter { it.explicit }.map { it.exerciseId }
    val plan = WorkoutPlan(
        exercises = rows.map { p.restore(saved.exercisesById.getValue(it.exerciseId), it) },
        locationId = sessionLocationId,
        sessionReps = saved.sessionReps,
        sessionRejectedIds = saved.rejectedIds,
    )
    val logged = saved.loggedSets.groupingBy { it.exerciseId }.eachCount()
    val done = rows.associate { row ->
        row.exerciseId to maxOf(logged[row.exerciseId] ?: 0, if (row.ended) row.sets else 0)
    }.filterValues { it > 0 }

    val last = saved.loggedSets.filter { it.completedAt != null }.maxByOrNull { it.completedAt!! }
    val lastIndex = last?.let { l -> plan.exercises.indexOfFirst { it.exercise.id == l.exerciseId } } ?: -1
    val restLeft = last?.completedAt?.let { ((it + REST_SECONDS * 1000L - nowMs()) / 1000L).toInt() } ?: 0
    if (last != null && lastIndex >= 0 && restLeft > 0) {
        // Undo stays available: the row id and its starting weight are on disk. A resumed HURT has
        // no captured hurt-state row, so its Undo leaves HURT in place — the cautious direction.
        setState(WorkoutState.Resting(
            plan = plan,
            exerciseIndex = lastIndex,
            completedSetIndex = last.setNumber - 1,
            sessionId = sessionId,
            secondsRemaining = restLeft.coerceAtMost(REST_SECONDS),
            lastFeedback = last.feedback,
            weightAtSetStart = last.targetWeight,
            currentSetRowId = last.id,
            done = done,
        ))
        startRestTimer()
    } else {
        activeSetFor(plan, done, sessionId)?.let(::setState) ?: finishWorkout(sessionId)
    }
    return true
}
```

Imports: `kotlinx.coroutines.channels.Channel` (already), `…domain.model.SessionPlanSnapshot`.

- [ ] **Step 6: Run the controller suite** — the new tests and all 76 existing ones.

Run: `./gradlew :core:connectedAndroidDeviceTest`
Expected: PASS. If a **gated-executor** test (`GatedDbExecutor`, `armBlockAt`, `callCount`) now fails
because the plan writer's DAO calls shift its call ordinals, fix the *test*: await the writer first
(`awaitSavedPlan(...)`) and then `resetCount()`/arm, so it gates only the call it names. Never disable
or delay the writer to make a test pass.

- [ ] **Step 7: Run everything else** — `./gradlew :core:jvmTest :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest` — PASS.

- [ ] **Step 8: Commit**

```bash
jj commit -m "feat: the workout controller stores its plan and resumes a killed session

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 14: Relaunch opens straight into the resumed workout

**Files:**
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/StochasticStrengthApp.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/MainActivity.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/AppNavigation.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/WorkoutViewModel.kt`

**Interfaces:**
- Consumes: `WorkoutRepository.closeOrphanedSessions(): Long?`, `WorkoutSessionController.resumeSession(...)` (Task 13).
- Produces: `StochasticStrengthApp.hasResumableSession: Boolean`, `StochasticStrengthApp.takeResumableSessionId(): Long?`;
  `AppNavigation(startInWorkout: Boolean = false)`.

- [ ] **Step 1: `StochasticStrengthApp`** — keep the id startup picked:

```kotlin
/**
 * The open session startup chose to resume (a workout the last process was killed in). The workout
 * screen takes it exactly once; after that the app behaves as if it had never died.
 */
@Volatile private var resumableSessionId: Long? = null
val hasResumableSession: Boolean get() = resumableSessionId != null
fun takeResumableSessionId(): Long? = resumableSessionId.also { resumableSessionId = null }
```

and in `onCreate` the `runBlocking` block's last line becomes the assignment's value:

```kotlin
resumableSessionId = runBlocking(Dispatchers.IO) {
    container.seedExerciseLibrary()
    DebugSeeder.seedIfEmpty(database, workoutRepository)
    // Synchronous, and ahead of the backfill's replay: an open session belongs to a live
    // controller, and no UI (so no session) can exist yet at this point in onCreate. The one
    // recent session with a stored plan is left open to resume; the rest are closed.
    workoutRepository.closeOrphanedSessions()
}
```

- [ ] **Step 2: Navigation** — `MainActivity` passes the flag:

```kotlin
AppNavigation(startInWorkout = (application as StochasticStrengthApp).hasResumableSession)
```

and `AppNavigation`:

```kotlin
@Composable
fun AppNavigation(startInWorkout: Boolean = false) {
    val navController = rememberNavController()
    // A workout killed mid-session reopens where it stopped: straight onto the workout screen, once,
    // with Home underneath so finishing it lands where it always does.
    var resumeHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (startInWorkout && !resumeHandled) {
            resumeHandled = true
            navController.navigate("workout")
        }
    }
    NavHost(navController = navController, startDestination = "home") {
        // …unchanged…
    }
}
```

(Plain `navigate`, not `navigateIfResumed`: this is not a tap, and it must happen even though the
screen has only just been created.)

- [ ] **Step 3: `WorkoutViewModel.init`** — after the profile reads and before `resolveLocation()`:

```kotlin
// A workout the last process was killed in: pick it up where it stopped instead of planning anew.
app.takeResumableSessionId()?.let { id ->
    if (controller.resumeSession(id, _weightUnit.value)) return@launch
}
```

(`return@launch` leaves only this first `launch` block; the command, notification and summary
collectors in the other `launch` blocks still start, so the foreground service starts from the
resumed state's notification.)

- [ ] **Step 4: Build and verify on the emulator**

Run: `./gradlew :androidApp:installDebug`, then on the emulator:
1. Start a workout, finish any warmups, log one working set (you're now resting).
2. `adb shell am force-stop io.github.fowles.stochastic_strength` (process death; the session stays open).
3. `adb shell am start -n io.github.fowles.stochastic_strength/.MainActivity`
4. Expected: the app opens on the **rest screen** with the remaining rest time (not Home, not a new
   plan), and the workout notification is back. Capture `adb exec-out screencap -p > /tmp/resume.png`
   and look at it. Tap Skip → the next set is the right one.
5. Back on Home via finishing (Stop → Save) — Home is underneath, the summary shows the logged set.

- [ ] **Step 5: Run the suites** — `./gradlew :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest` — PASS.

- [ ] **Step 6: Commit**

```bash
jj commit -m "feat: a relaunch after process death opens straight into the resumed workout

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 15: "End workout…" — Save to history or Discard

**Files:**
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionController.kt` (`discardWorkout`)
- Modify: `core/src/androidDeviceTest/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionControllerTest.kt`
- Create: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/EndWorkoutDialog.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/SetActionsMenu.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/WorkoutScreen.kt`
- Modify: `androidApp/src/main/java/io/github/fowles/stochastic_strength/ui/workout/WorkoutViewModel.kt`
- Create: `androidApp/src/androidTest/java/io/github/fowles/stochastic_strength/ui/workout/EndWorkoutDialogTest.kt`

**Interfaces:**
- Produces: `fun WorkoutSessionController.discardWorkout()`, `fun WorkoutViewModel.discardWorkout()`;
  `@Composable internal fun EndWorkoutDialog(onSave: () -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit)`;
  `SetActionsMenu(..., onEndWorkout: () -> Unit)` (replaces `onStopWorkout`).
- Save stays `stopWorkout()` exactly as today (staged rest → Done → replay).

- [ ] **Step 1: Write the failing controller tests** (device; reuse Task 13's `startedFixture`)

```kotlin
@Test
fun discard_deletesTheSessionItsSetsAndPlan_thenLeaves() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    performSet(f.controller)
    f.controller.skipRest()
    awaitActive(f.controller)
    awaitSavedPlan(f.repo, sessionId)
    val nav = async { f.controller.navigationEvent.first() }
    f.controller.discardWorkout()
    assertEquals(NavigationEvent.WorkoutCompleted, withTimeout(2000) { nav.await() })
    assertNull(f.db.workoutSessionDao().getById(sessionId))
    assertEquals(0, f.db.workoutSetDao().getSetsForSession(sessionId).size)
    delay(200)                                   // let a late plan write land, if one were coming
    assertNull(f.repo.loadSessionPlan(sessionId))
}

@Test
fun discard_beforeAnySet_leavesNothingBehind() = runBlocking {
    val (f, sessionId) = startedFixture(count = 1)
    val nav = async { f.controller.navigationEvent.first() }
    f.controller.discardWorkout()
    withTimeout(2000) { nav.await() }
    assertNull(f.db.workoutSessionDao().getById(sessionId))
}

@Test
fun discard_keepsHurt() = runBlocking {
    val (f, _) = startedFixture(count = 2)
    val hurt = performSet(f.controller, SetFeedback.HURT)
    f.controller.skipRest()
    awaitActive(f.controller) { it.plannedExercise.exercise.id != hurt }
    val nav = async { f.controller.navigationEvent.first() }
    f.controller.discardWorkout()
    withTimeout(2000) { nav.await() }
    assertTrue(f.db.exerciseHurtStateDao().get(hurt)!!.isHurt)
}
```

Imports: `kotlinx.coroutines.async`, `kotlinx.coroutines.flow.first`, `kotlinx.coroutines.withTimeout`.
Run the class — Expected: FAIL (no `discardWorkout`).

- [ ] **Step 2: Implement `discardWorkout`** (next to `stopWorkout`)

```kotlin
/**
 * Abandons the workout: its session, sets and stored plan are deleted through History's delete path
 * (replay included), then the screen leaves. HURT and "no equipment" exclusions stay — the injury
 * and the gym are real whether or not this workout is kept. The dialog that calls this is the
 * confirmation, so there is no staged rest.
 */
fun discardWorkout() {
    val sessionId = when (val s = _state.value) {
        is WorkoutState.ActiveSet -> s.sessionId
        is WorkoutState.Resting -> s.sessionId
        else -> return
    }
    restTimerJob?.cancel()
    timedSetTimerJob?.cancel()
    launchOnce {
        // Loading first: the notification clears and no further plan snapshot is taken.
        setState(WorkoutState.Loading)
        repository.deleteSession(sessionId)
        _navigationEvent.send(NavigationEvent.WorkoutCompleted)
    }
}
```

Run the controller class — Expected: PASS.

- [ ] **Step 3: The dialog** — `EndWorkoutDialog.kt`

```kotlin
package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** Ending a workout early: keep what was logged, or drop the whole session. */
@Composable
internal fun EndWorkoutDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("End workout?") },
        text = { Text("Save what you've logged to your history, or discard this workout entirely.") },
        confirmButton = { TextButton(onClick = onSave) { Text("Save to history") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = onDiscard) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            }
        },
    )
}
```

- [ ] **Step 4: Wire it**
  - `SetActionsMenu`: rename parameter `onStopWorkout` → `onEndWorkout`; the last item's text
    `"Stop workout"` → `"End workout…"` (the ellipsis character `…`, because it opens a dialog).
  - `WorkoutViewModel`: add `fun discardWorkout() = controller.discardWorkout()` next to `stopWorkout()`.
  - `WorkoutScreen` (where `SetActionsMenu` is built, ~line 229): add
    `var showEndDialog by remember { mutableStateOf(false) }` beside `showWeightDialog`, pass
    `onEndWorkout = { showEndDialog = true }`, and render beside the weight dialog:

```kotlin
if (showEndDialog) {
    EndWorkoutDialog(
        onSave = { showEndDialog = false; viewModel.stopWorkout() },
        onDiscard = { showEndDialog = false; viewModel.discardWorkout() },
        onDismiss = { showEndDialog = false },
    )
}
```

- [ ] **Step 5: Compose test** — `EndWorkoutDialogTest.kt` (androidApp instrumented)

```kotlin
package io.github.fowles.stochastic_strength.ui.workout

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EndWorkoutDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun eachButtonReportsItsChoice() {
        val picked = mutableListOf<String>()
        rule.setContent {
            EndWorkoutDialog(
                onSave = { picked += "save" },
                onDiscard = { picked += "discard" },
                onDismiss = { picked += "dismiss" },
            )
        }
        rule.onNodeWithText("Save to history").performClick()
        rule.onNodeWithText("Discard").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("save", "discard", "dismiss"), picked)
    }
}
```

Run: `./gradlew :androidApp:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.ui.workout.EndWorkoutDialogTest` — PASS.

- [ ] **Step 6: Run everything** — `./gradlew :core:jvmTest :core:connectedAndroidDeviceTest :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest` — PASS. Re-read the compose report diff (Task 8 Step 3 command): the new `EndWorkoutDialog` lines are additions, nothing regressed.

- [ ] **Step 7: Commit**

```bash
jj commit -m "feat: End workout… offers Save to history or Discard

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 16: CLAUDE.md, full verification, emulator pass

**Files:**
- Modify: `CLAUDE.md`
- Delete: `docs/superpowers/plans/2026-09-24-ios-kmp-core-baseline-composables.txt` (served its purpose)

- [ ] **Step 1: Update `CLAUDE.md`** — keep its voice (dense, rule-first). Required changes:
  - **Commands**: the block from this plan's "Commands" section (with any task names corrected);
    the single-class examples become `./gradlew :core:jvmTest --tests "*WorkoutPlannerTest"` and
    `./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=<fqcn>`.
  - **Test locations** sentence: pure-domain tests + backtest + JVM migration-helper tests live in
    `core/src/jvmTest`; Room-backed tests (DAO, repository, replay, controller, legacy migrations) in
    `core/src/androidDeviceTest`; Compose/TalkBack/ViewModel/Tink tests in `androidApp/src/androidTest`.
  - **Architecture**: two modules. `:core` (KMP: android, jvm, iosArm64, iosSimulatorArm64) holds
    `data/`, `domain/`, `AppContainer`, `util/` (`Decimal.format`, `nowMs`), `platform/` (`Logger`) and
    the workout controller files in `ui/workout/`; it must never depend on Compose and must keep
    compiling for iOS (`:core:compileKotlinIosSimulatorArm64`). `:androidApp` holds everything Android.
    `StochasticStrengthApp` wraps `AppContainer`; platform pieces are `TokenVault`, `StravaNotifier`,
    `StravaCredentials`, `Logger`. Shared code uses `Decimal.format` (never `String.format`),
    `nowMs()` (never `System.currentTimeMillis()`), kotlinx-datetime, kotlinx-serialization-json's
    tree API, Ktor.
  - **Compose stability**: `:core` types used as composable parameters are listed in
    `androidApp/compose-stability.conf` (they can't carry `@Immutable`); the report is
    `androidApp/build/compose_reports/*-composables.txt`.
  - **Workout session**: replace the "No restore after process death…It never resumes a session."
    paragraph with the resume rule: the controller stores its committed plan (`session_plan` /
    `session_plan_row`; a staged rest stores its undo target) through one latest-wins writer in
    `setState`; `closeOrphanedSessions` still runs synchronously in `onCreate` ahead of replay but
    leaves the newest open session with a stored plan and activity within 12 h open and returns it
    (all others close exactly as before, plan dropped); the app then opens straight into the workout
    and `resumeSession` rebuilds it — `done` = logged sets, or `sets` for rows stored `ended`; rest
    from the last set's `completedAt`. Writes are skipped once a session is closed or gone.
  - **End workout…**: the set ⋮ item; Save = the old Stop (staged rest → Done); Discard =
    `deleteSession` (History's path), no staged rest, keeps HURT and location exclusions.
  - **Database**: "Room, version 22, schemas exported to `core/schemas/`". Android keeps Room's
    SupportSQLite path (no driver); JVM tests/iOS use `BundledSQLiteDriver`. Migrations override only
    `migrate(connection)`; `AppDatabase.ALL_MIGRATIONS` is the one list (builder + tests). The
    `transaction {}` helper is `withTransaction` on Android, `useWriterConnection` elsewhere.
  - **Backtest path**: `core/src/jvmTest/resources/backtest/history.json` (gitignored).
  - Remove the note that the kotlinx-serialization workaround exists (it was removed); keep the
    `espresso-core` note.

- [ ] **Step 2: Full verification from clean**

```bash
./gradlew clean
./gradlew :core:jvmTest :core:iosSimulatorArm64Test :core:compileKotlinIosArm64
./gradlew :core:connectedAndroidDeviceTest
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:connectedDebugAndroidTest :androidApp:lint
```

Expected: all green; `BeliefScoreTest` unmodified and passing; lint reports no new errors versus
`main`. Record the totals (core JVM, core device, app unit, app device) for the report.

- [ ] **Step 3: Emulator pass (upgrade path first)**
  1. Build the pre-plan APK from a **read-only** git worktree (the sanctioned exception in CLAUDE.md):
     `git worktree add /tmp/ss-base <commit id of the change before Task 1>`, copy `local.properties`
     in, `JAVA_HOME=… ./gradlew -p /tmp/ss-base :app:assembleDebug`, then
     `adb uninstall io.github.fowles.stochastic_strength; adb install /tmp/ss-base/app/build/outputs/apk/debug/app-debug.apk`.
  2. Launch it (debug seeding creates history), start a workout, log a set, and leave the app on the
     rest screen. `adb shell am force-stop io.github.fowles.stochastic_strength`.
  3. `adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk` (the new build) and launch.
     Expected: DB 21→22 migrates; the v21 open session has no stored plan, so it is **closed** (not
     resumed); History shows it with its set; the app opens on Home. `git worktree remove --force /tmp/ss-base`.
  4. Start a workout, log a set; while resting `adb shell am force-stop …`; relaunch. Expected: opens on
     the rest screen with time left; notification back.
  5. ⋮ → End workout… → Discard. Expected: Home; History has no entry for it.
  6. Start another, log a set, ⋮ → End workout… → Save to history. Expected: staged rest → Done summary.
  7. Screenshot each expected screen (`adb exec-out screencap -p > /tmp/step-N.png`) and look at them.

- [ ] **Step 4: Commit**

```bash
jj commit -m "docs: CLAUDE.md for the two-module KMP layout, resume and End workout

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

Report: "commits are on `@-`", the four test totals, the emulator results, and anything deferred.
