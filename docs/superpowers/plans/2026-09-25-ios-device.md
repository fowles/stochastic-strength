# iOS sub-project 4 (on a real iPhone) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and sign the iOS app for the user's own iPhone (free Personal Team now, paid team later) through one gitignored file, take the version from `gradle.properties`, let `:androidApp` configure without release-signing properties, fix the two keep-alive bugs, and verify everything on the device.

**Architecture:** Layered xcconfigs (`Base.xcconfig` committed, `Version.xcconfig` generated, `Local.xcconfig` per machine) feed indirection variables (`SS_*`) that `project.yml`'s *target* settings reference, so XcodeGen presets can never shadow them. The rest end becomes a wall-clock `restEndsAtMs` on `WorkoutState.Resting`, which the ticker derives `secondsRemaining` from and which the iOS collectors use directly. The delivered `rest-over` is cleared whenever the user is in the app.

**Tech Stack:** XcodeGen 2.46, xcodebuild / `xcrun devicectl`, Gradle (AGP, KMP), Kotlin/Native UserNotifications + Foundation, Room-backed controller tests.

**Spec:** `docs/superpowers/specs/2026-09-25-ios-device-design.md`

## Global Constraints

- Version control is **jj**: finish each task with `jj commit -m "..."`; never push, never move a bookmark, never `git commit`. Don't touch repo files while a subagent runs.
- Before any gradle call: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
- **Never uninstall the app from the Simulator** (automation can't re-grant HealthKit). Installing a new build over the existing one (`xcrun simctl install booted <app>`) is fine. **Never uninstall the app from the Android emulator** (it holds a release-signed build; use `:androidApp:installReleaseLocal` to update it).
- Simulator destination: `platform=iOS Simulator,name=iPhone 17,OS=26.5`. Bundle id `io.github.fowles.stochastic-strength`. Log subsystem `io.github.fowles.stochastic-strength`.
- `.gitignore` entries for a new generated/local file land **before** the file is created (jj snapshots every new file).
- `:core` must keep compiling for iOS (`./gradlew :core:compileKotlinIosSimulatorArm64`); `:ui` must keep compiling for iOS (`./gradlew :ui:compileKotlinIosSimulatorArm64`).
- Every claim of a Simulator/emulator/device result needs a screenshot or log line as evidence in the task report.
- Free team entitlements: HealthKit only. Paid team: HealthKit + `com.apple.developer.usernotifications.time-sensitive`.

---

### Task 1: Layered xcconfig signing

**Files:**
- Modify: `.gitignore`
- Create: `iosApp/Config/Base.xcconfig`
- Create: `iosApp/Config/Local.xcconfig.example`
- Create: `iosApp/App/Full.entitlements`
- Create: `iosApp/App/PersonalTeam.entitlements`
- Modify: `iosApp/project.yml`

**Interfaces:**
- Produces: build-setting variables `SS_CODE_SIGN_IDENTITY`, `SS_CODE_SIGN_STYLE`, `SS_DEVELOPMENT_TEAM`, `SS_ENTITLEMENTS` (`Full` | `PersonalTeam`), `SS_MARKETING_VERSION`, `SS_CURRENT_PROJECT_VERSION`; `Base.xcconfig` includes `Version.xcconfig` (Task 2 writes it) then `Local.xcconfig`.

- [ ] **Step 1: Ignore the local and generated xcconfigs first**

In `.gitignore`, replace the XcodeGen block:

```
# XcodeGen output and Xcode build products (iosApp/project.yml is the source of truth)
/iosApp/*.xcodeproj
/iosApp/App/Info.plist
/iosApp/App/StochasticStrength.entitlements
/iosApp/LiveActivity/Info.plist
/iosApp/build/
```

with:

```
# XcodeGen output and Xcode build products (iosApp/project.yml is the source of truth)
/iosApp/*.xcodeproj
/iosApp/App/Info.plist
/iosApp/LiveActivity/Info.plist
/iosApp/build/
# Per-machine signing (from Local.xcconfig.example) and the version generated from gradle.properties
/iosApp/Config/Local.xcconfig
/iosApp/Config/Version.xcconfig
```

Then delete the stale generated file: `rm -f iosApp/App/StochasticStrength.entitlements`.

- [ ] **Step 2: Write `iosApp/Config/Base.xcconfig`**

```
// Signing and version for both targets. project.yml's target settings read these SS_* variables,
// so nothing XcodeGen presets can shadow them. Defaults sign "to run locally": Simulator only.
// A device build needs Local.xcconfig (copy Local.xcconfig.example).

SS_CODE_SIGN_IDENTITY = -
SS_CODE_SIGN_STYLE = Manual
SS_DEVELOPMENT_TEAM =
// Full = HealthKit + time-sensitive notifications; PersonalTeam = HealthKit only (a free
// Apple ID cannot provision time-sensitive notifications).
SS_ENTITLEMENTS = Full

// Overwritten by Version.xcconfig, which scripts/write-version-xcconfig.sh generates from
// gradle.properties; these only show a build that never ran xcodegen.
SS_MARKETING_VERSION = 0
SS_CURRENT_PROJECT_VERSION = 0

#include? "Version.xcconfig"
#include? "Local.xcconfig"
```

- [ ] **Step 3: Write `iosApp/Config/Local.xcconfig.example`**

```
// Copy to Local.xcconfig (gitignored) to build for a device. Find your team id in Xcode →
// Settings → Accounts → (your Apple ID) → the team's "Team ID", or in the Apple Developer portal.

SS_DEVELOPMENT_TEAM = ABCDE12345
SS_CODE_SIGN_STYLE = Automatic
SS_CODE_SIGN_IDENTITY = Apple Development

// Free Apple ID (Personal Team) only: it cannot provision time-sensitive notifications.
// Delete this line once the team is a paid Apple Developer Program membership.
SS_ENTITLEMENTS = PersonalTeam
```

- [ ] **Step 4: Write the two entitlements files**

`iosApp/App/Full.entitlements`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>com.apple.developer.healthkit</key>
	<true/>
	<key>com.apple.developer.healthkit.access</key>
	<array/>
	<key>com.apple.developer.usernotifications.time-sensitive</key>
	<true/>
</dict>
</plist>
```

`iosApp/App/PersonalTeam.entitlements`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>com.apple.developer.healthkit</key>
	<true/>
	<key>com.apple.developer.healthkit.access</key>
	<array/>
</dict>
</plist>
```

- [ ] **Step 5: Rewire `iosApp/project.yml`**

Replace the top-level `settings:` block (the one with `CODE_SIGN_IDENTITY`, `CODE_SIGN_STYLE`, `DEVELOPMENT_TEAM`, `ENABLE_USER_SCRIPT_SANDBOXING`, `MARKETING_VERSION`, `CURRENT_PROJECT_VERSION`) with:

```yaml
configFiles:
  Debug: Config/Base.xcconfig
  Release: Config/Base.xcconfig
settings:
  base:
    # The Gradle phase writes outside the sandbox.
    ENABLE_USER_SCRIPT_SANDBOXING: NO
```

In the `StochasticStrength` target: delete the whole `entitlements:` block (path + properties), and add to its `settings.base`:

```yaml
        CODE_SIGN_IDENTITY: "$(SS_CODE_SIGN_IDENTITY)"
        CODE_SIGN_STYLE: "$(SS_CODE_SIGN_STYLE)"
        DEVELOPMENT_TEAM: "$(SS_DEVELOPMENT_TEAM)"
        CODE_SIGN_ENTITLEMENTS: "App/$(SS_ENTITLEMENTS).entitlements"
        MARKETING_VERSION: "$(SS_MARKETING_VERSION)"
        CURRENT_PROJECT_VERSION: "$(SS_CURRENT_PROJECT_VERSION)"
```

In the `StochasticStrengthLiveActivity` target's `settings.base`, add the same lines **except** `CODE_SIGN_ENTITLEMENTS`:

```yaml
        CODE_SIGN_IDENTITY: "$(SS_CODE_SIGN_IDENTITY)"
        CODE_SIGN_STYLE: "$(SS_CODE_SIGN_STYLE)"
        DEVELOPMENT_TEAM: "$(SS_DEVELOPMENT_TEAM)"
        MARKETING_VERSION: "$(SS_MARKETING_VERSION)"
        CURRENT_PROJECT_VERSION: "$(SS_CURRENT_PROJECT_VERSION)"
```

The `.entitlements` files live in `App/`, which is a source directory; confirm XcodeGen does not add them to Copy Bundle Resources (they have no build phase by default — check `grep -n entitlements iosApp/StochasticStrength.xcodeproj/project.pbxproj` after generating shows only file references and `CODE_SIGN_ENTITLEMENTS`, no `PBXBuildFile` for them).

- [ ] **Step 6: Generate, then check the resolved settings**

Run:
```bash
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -showBuildSettings 2>/dev/null | grep -E '^ +(CODE_SIGN_IDENTITY|CODE_SIGN_STYLE|DEVELOPMENT_TEAM|CODE_SIGN_ENTITLEMENTS|MARKETING_VERSION|CURRENT_PROJECT_VERSION) ='
```
Expected (no `Local.xcconfig`, no `Version.xcconfig` yet): `CODE_SIGN_IDENTITY = -`, `CODE_SIGN_STYLE = Manual`, `DEVELOPMENT_TEAM =` (empty), `CODE_SIGN_ENTITLEMENTS = App/Full.entitlements`, `MARKETING_VERSION = 0`, `CURRENT_PROJECT_VERSION = 0`. The `0` versions are expected until Task 2.

- [ ] **Step 7: Build for the Simulator and check the embedded entitlements**

Run (from repo root):
```bash
cd iosApp && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build 2>&1 | tail -3
codesign -d --entitlements - build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app 2>&1 | grep -E 'healthkit|time-sensitive'
```
Expected: `** BUILD SUCCEEDED **`; the entitlements show `com.apple.developer.healthkit` and `com.apple.developer.usernotifications.time-sensitive`.

Then prove the switch works, with a command-line override standing in for `Local.xcconfig`:
```bash
cd iosApp && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData SS_ENTITLEMENTS=PersonalTeam build 2>&1 | tail -1
codesign -d --entitlements - build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app 2>&1 | grep -c time-sensitive
```
Expected: `** BUILD SUCCEEDED **`, then `0`. Rebuild once more without the override so the Simulator build is back to `Full`.

- [ ] **Step 8: Install over the existing Simulator app and smoke-launch**

```bash
xcrun simctl install booted iosApp/build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app
xcrun simctl launch booted io.github.fowles.stochastic-strength
sleep 5; xcrun simctl io booted screenshot "$SCRATCH/task1-launch.png"
```
(`$SCRATCH` = the session scratchpad.) Expected: the app's Home screen, no crash. Do **not** uninstall first.

- [ ] **Step 9: Commit**

```bash
jj commit -m "build(ios): layered xcconfig signing; entitlements chosen per team

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Version from gradle.properties

**Files:**
- Create: `iosApp/scripts/write-version-xcconfig.sh`
- Modify: `iosApp/project.yml`
- Modify: `CLAUDE_TODO.md` (remove the `MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` entry)

**Interfaces:**
- Consumes: `SS_MARKETING_VERSION`, `SS_CURRENT_PROJECT_VERSION` from Task 1.
- Produces: `iosApp/Config/Version.xcconfig`; script usage `write-version-xcconfig.sh [--fail-if-changed]`.

- [ ] **Step 1: Write the script**

`iosApp/scripts/write-version-xcconfig.sh` (then `chmod +x`):

```bash
#!/bin/sh
# Writes Config/Version.xcconfig from gradle.properties' appVersionName / appVersionCode, the one
# source of the app version. Rewrites the file only when its contents change.
#
# --fail-if-changed: the Xcode pre-build phase. Xcode resolved build settings before this phase
# ran, so a build that just changed the file is using the stale version: fail it, and the next
# build picks the new one up.
set -eu

here="$(cd "$(dirname "$0")" && pwd)"
props="$here/../../gradle.properties"
out="$here/../Config/Version.xcconfig"

prop() {
    value="$(sed -n "s/^$1=//p" "$props" | tail -n 1)"
    if [ -z "$value" ]; then
        echo "error: $1 is missing from $props" >&2
        exit 1
    fi
    printf '%s' "$value"
}

name="$(prop appVersionName)"
code="$(prop appVersionCode)"
content="// Generated from gradle.properties by scripts/write-version-xcconfig.sh. Do not edit.
SS_MARKETING_VERSION = $name
SS_CURRENT_PROJECT_VERSION = $code"

if [ -f "$out" ] && [ "$(cat "$out")" = "$content" ]; then
    exit 0
fi
printf '%s\n' "$content" > "$out"
if [ "${1:-}" = "--fail-if-changed" ]; then
    echo "error: Version changed to $name ($code); build again." >&2
    exit 1
fi
```

- [ ] **Step 2: Run it standalone**

```bash
iosApp/scripts/write-version-xcconfig.sh && cat iosApp/Config/Version.xcconfig
iosApp/scripts/write-version-xcconfig.sh --fail-if-changed; echo "exit=$?"
```
Expected: the file shows `SS_MARKETING_VERSION = 5.1` and `SS_CURRENT_PROJECT_VERSION = 51` (the values in `gradle.properties` today); the second run prints `exit=0` (unchanged). Confirm `jj st` does **not** list `iosApp/Config/Version.xcconfig`.

- [ ] **Step 3: Hook it into XcodeGen and the build**

In `iosApp/project.yml`, under `options:` add:

```yaml
  # Every xcodegen run writes a current Config/Version.xcconfig.
  preGenCommand: scripts/write-version-xcconfig.sh
```

In the `StochasticStrength` target's `preBuildScripts`, insert **before** "Build Kotlin framework":

```yaml
      - name: Check version
        basedOnDependencyAnalysis: false
        script: |
          "$SRCROOT/scripts/write-version-xcconfig.sh" --fail-if-changed
```

- [ ] **Step 4: Verify the resolved version and a Simulator build**

```bash
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build 2>&1 | tail -1
/usr/libexec/PlistBuddy -c 'Print :CFBundleShortVersionString' -c 'Print :CFBundleVersion' build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app/Info.plist
/usr/libexec/PlistBuddy -c 'Print :CFBundleVersion' build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app/PlugIns/StochasticStrengthLiveActivity.appex/Info.plist
```
Expected: `** BUILD SUCCEEDED **`, `5.1`, `51`, and `51` for the extension.

- [ ] **Step 5: Verify a version bump fails once, then succeeds**

Temporarily set `appVersionCode=52` in `gradle.properties`, then run the same xcodebuild (without re-running xcodegen) twice:
- first run: `** BUILD FAILED **` with `error: Version changed to 5.1 (52); build again.`
- second run: `** BUILD SUCCEEDED **`, and PlistBuddy prints `52` for `CFBundleVersion`.

Restore `appVersionCode=51`, run `iosApp/scripts/write-version-xcconfig.sh`, rebuild once, and confirm `51` again. `jj diff gradle.properties` must be empty afterwards.

- [ ] **Step 6: Drop the literals' TODO entry**

In `CLAUDE_TODO.md`, delete the bullet beginning "**`iosApp/project.yml`'s `MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` are literals".

- [ ] **Step 7: Commit**

```bash
jj commit -m "build(ios): bundle version generated from gradle.properties

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: `:androidApp` configures without release-signing properties

**Files:**
- Modify: `androidApp/build.gradle.kts:26-47`
- Modify: `CLAUDE_TODO.md` (remove the `STOCHASTIC_UPLOAD_*` entry; the "Sub-project 4" heading goes if it is now empty)

**Interfaces:** none.

The four properties live in `~/.gradle/gradle.properties` on this machine; a `-P` on the command line overrides them, and a blank value counts as missing, which is how the steps below simulate a fresh machine.

- [ ] **Step 1: Understand the failure (no reproduction)**

Lines 26-34 call `providers.gradleProperty(...).get()`, which throws `Cannot query the value of this provider because it has no value available` while `:androidApp` configures on a machine without the properties. It can't be reproduced here without editing `~/.gradle/gradle.properties`, which is off-limits. So this task's contract is **blank counts as missing**, and Step 3 exercises it with `-PSTOCHASTIC_UPLOAD_STORE_FILE=`.

- [ ] **Step 2: Make release signing conditional**

Replace the `signingConfigs { ... }` block and the `release { signingConfig = ... }` line so the section reads:

```kotlin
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
```

(leave `releaseLocal` and everything after unchanged). Above the `android {` block add:

```kotlin
// Release signing comes from ~/.gradle/gradle.properties. Without it the project still configures
// (an iOS build's Gradle phase, a debug build), and only packaging a release fails, by name.
val uploadSigning = listOf(
    "STOCHASTIC_UPLOAD_STORE_FILE",
    "STOCHASTIC_UPLOAD_STORE_PASSWORD",
    "STOCHASTIC_UPLOAD_KEY_ALIAS",
    "STOCHASTIC_UPLOAD_KEY_PASSWORD",
).associateWith { providers.gradleProperty(it).orNull?.takeIf(String::isNotBlank) }
val missingUploadSigning = uploadSigning.filterValues { it == null }.keys
```

After the `android { }` block add:

```kotlin
if (missingUploadSigning.isNotEmpty()) {
    val message = "Release signing needs ${missingUploadSigning.joinToString()} (set them in ~/.gradle/gradle.properties)."
    tasks.matching { it.name.startsWith("package") && it.name.contains("Release") }.configureEach {
        doFirst { throw GradleException(message) }
    }
}
```

- [ ] **Step 3: Verify all four cases**

```bash
./gradlew :ui:compileKotlinIosSimulatorArm64 -PSTOCHASTIC_UPLOAD_STORE_FILE= 2>&1 | tail -2
./gradlew :androidApp:assembleDebug -PSTOCHASTIC_UPLOAD_STORE_FILE= 2>&1 | tail -2
./gradlew :androidApp:assembleRelease -PSTOCHASTIC_UPLOAD_STORE_FILE= 2>&1 | grep -E "Release signing needs|BUILD"
./gradlew :androidApp:assembleRelease 2>&1 | tail -2
```
Expected: `BUILD SUCCESSFUL`; `BUILD SUCCESSFUL`; `Release signing needs STOCHASTIC_UPLOAD_STORE_FILE (set them in ~/.gradle/gradle.properties).` and `BUILD FAILED`; `BUILD SUCCESSFUL` (real properties → signed release as before). Then confirm `apksigner verify --print-certs androidApp/build/outputs/apk/release/androidApp-release.apk` (from `~/Library/Android/sdk/build-tools/<latest>/apksigner`) prints a signer — the normal path still signs.

- [ ] **Step 4: Drop the TODO entry**

In `CLAUDE_TODO.md` delete the bullet beginning "**`androidApp/build.gradle.kts` reads `STOCHASTIC_UPLOAD_*`", and the `## Sub-project 4 (from the 3a final review, 2026-09-25)` heading if nothing remains under it.

- [ ] **Step 5: Commit**

```bash
jj commit -m "build(android): configure without release-signing properties; fail only when packaging a release

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: The rest end is a wall-clock time (Fix 1)

**Files:**
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutState.kt` (`Resting`)
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutNotificationState.kt` (`Resting`)
- Modify: `core/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionController.kt` (constructor, lines ~195-212, ~655-695, ~954-973, ~991-1005, ~1123-1127, every `nowMs()`)
- Modify: `core/src/androidDeviceTest/kotlin/io/github/fowles/stochastic_strength/ui/workout/WorkoutSessionControllerTest.kt`
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/RestAlarmCollector.kt`
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/LiveActivity.kt`
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/Countdown.kt` (kdoc only)
- Modify: `ui/src/iosTest/kotlin/io/github/fowles/stochastic_strength/ios/RestAlarmStepTest.kt`
- Modify: `ui/src/iosTest/kotlin/io/github/fowles/stochastic_strength/ios/LiveActivityContentTest.kt`
- Modify: `CLAUDE_TODO.md` (remove "A suspended mid-rest ticker schedules a second, late `rest-over`")

**Interfaces:**
- Produces: `WorkoutState.Resting.restEndsAtMs: Long` (epoch ms, required, placed right after `secondsRemaining`); `WorkoutNotificationState.Resting.endsAtMs: Long` (required, last parameter); `WorkoutSessionController(..., clock: () -> Long = ::nowMs)` as the last constructor parameter; `restAlarmStep(scheduledFireAtMs: Long?, state: WorkoutNotificationState?): RestAlarmStep` (the `nowMs` parameter is removed).

- [ ] **Step 1: Add the clock seam to the test fixtures**

In `WorkoutSessionControllerTest`, add near the other helpers:

```kotlin
    /** A clock the test moves by hand: the controller reads time only through it. */
    private class FakeClock(@Volatile var nowMs: Long = System.currentTimeMillis()) {
        fun advance(ms: Long) { nowMs += ms }
    }

    private suspend fun awaitRest(
        c: WorkoutSessionController, timeoutMs: Long = 3000,
        predicate: (WorkoutState.Resting) -> Boolean,
    ): WorkoutState.Resting {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = c.state.value
            if (s is WorkoutState.Resting && predicate(s)) return s
            delay(20)
        }
        error("No matching Resting; was ${c.state.value}")
    }
```

Give `previewFixture` a `clock: () -> Long = { System.currentTimeMillis() },` parameter (after `locationSetup`) and pass it: `WorkoutSessionController(freshDb, freshRepo, WorkoutSessionBus(), scope, clock = clock)`. Give `relaunch` the same: `private suspend fun relaunch(f: PreviewFixture, sessionId: Long, clock: () -> Long = { System.currentTimeMillis() })` → `WorkoutSessionController(f.db, f.repo, WorkoutSessionBus(), scope, clock = clock)`. Give `startedFixture` a `clock` parameter forwarded to `previewFixture`.

- [ ] **Step 2: Write the failing tests**

```kotlin
    @Test
    fun rest_endsAtTheLoggedSetsTimePlusTheRest() = runBlocking {
        val clock = FakeClock()
        val (f, sessionId) = startedFixture(count = 1, clock = clock::nowMs)
        performSet(f.controller)
        val rest = f.controller.state.value as WorkoutState.Resting
        val completedAt = f.db.workoutSetDao().getSetsForSession(sessionId).mapNotNull { it.completedAt }.max()
        assertEquals(completedAt + WorkoutSessionController.REST_SECONDS * 1000L, rest.restEndsAtMs)
        assertEquals(WorkoutSessionController.REST_SECONDS, rest.secondsRemaining)
    }

    @Test
    fun aStalledTicker_catchesUp_withoutMovingTheRestEnd() = runBlocking {
        val clock = FakeClock()
        val (f, _) = startedFixture(count = 1, clock = clock::nowMs)
        performSet(f.controller)
        val rest = f.controller.state.value as WorkoutState.Resting
        // The process was suspended for a minute: the ticker missed ~60 ticks.
        clock.advance(60_000)
        val caughtUp = awaitRest(f.controller) { it.secondsRemaining == WorkoutSessionController.REST_SECONDS - 60 }
        assertEquals(rest.restEndsAtMs, caughtUp.restEndsAtMs)
        clock.advance(30_000)
        awaitActive(f.controller, timeoutMs = 3000)
    }

    @Test
    fun resume_midRest_endsAtTheLoggedSetPlusTheRest() = runBlocking {
        val clock = FakeClock()
        val (f, sessionId) = startedFixture(count = 2, clock = clock::nowMs)
        performSet(f.controller)
        awaitSavedPlan(f.repo, sessionId)
        val completedAt = f.db.workoutSetDao().getSetsForSession(sessionId).mapNotNull { it.completedAt }.max()
        clock.advance(30_500)
        val c = relaunch(f, sessionId, clock = clock::nowMs)
        val rest = c.state.value as WorkoutState.Resting
        assertEquals(completedAt + WorkoutSessionController.REST_SECONDS * 1000L, rest.restEndsAtMs)
        assertEquals(60, rest.secondsRemaining)   // ceil(59.5 s)
    }
```

- [ ] **Step 3: Run them to confirm they fail**

```bash
./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionControllerTest
```
Expected: compilation fails (`restEndsAtMs`, `clock` unresolved). That is the red state.

- [ ] **Step 4: Add the fields**

`WorkoutState.Resting`, directly after `val secondsRemaining: Int,`:

```kotlin
        /** When the rest ends, epoch ms. [secondsRemaining] is derived from it each tick, so a
         * ticker that stalls (a suspended process) catches up instead of moving the end. */
        val restEndsAtMs: Long,
```

`WorkoutNotificationState.Resting`:

```kotlin
    data class Resting(
        val secondsRemaining: Int,
        val progressMax: Int,
        val upNextLabel: String,
        /** When the rest ends, epoch ms — the same instant on every tick of one rest. */
        val endsAtMs: Long,
    ) : WorkoutNotificationState
```

- [ ] **Step 5: Thread the clock and the end through the controller**

1. Constructor: add `private val clock: () -> Long = ::nowMs,` as the last parameter. Replace **every** `nowMs()` in the file with `clock()` (lines ~197, 256, 287, 660, 676, 1032 — `grep -n "nowMs()"` must print nothing afterwards; keep the `nowMs` import, it is the default).
2. Add to the class body:

```kotlin
    /** Whole seconds until [endMs], rounded up: 89.2 s left shows as 90 until it is really 89. */
    private fun secondsUntil(endMs: Long): Int = ((endMs - clock() + 999) / 1000).toInt().coerceAtLeast(0)
```

3. `resumeSession` (~line 197): replace

```kotlin
        val restLeft = last?.completedAt?.let { ((it + REST_SECONDS * 1000L - nowMs()) / 1000L).toInt() } ?: 0
```
with
```kotlin
        val restEndsAt = last?.completedAt?.let { it + REST_SECONDS * 1000L }
        val restLeft = restEndsAt?.let(::secondsUntil) ?: 0
```
and in its `WorkoutState.Resting(...)` add `restEndsAtMs = restEndsAt!!,` after `secondsRemaining = restLeft.coerceAtMost(REST_SECONDS),` (`restLeft > 0` implies non-null).

4. `recordFeedback`: before `val rowId = database.workoutSetDao().insert(`, add `val completedAt = clock()`; use `completedAt = completedAt,` in the `WorkoutSet(...)`; in its `WorkoutState.Resting(...)` add `restEndsAtMs = completedAt + REST_SECONDS * 1000L,` after `secondsRemaining = REST_SECONDS,`. (The same instant `resumeSession` would derive from the row.)
5. `stageRest`: add `restEndsAtMs = clock() + REST_SECONDS * 1000L,` after `secondsRemaining = REST_SECONDS,`.
6. Replace `startRestTimer`:

```kotlin
    private fun startRestTimer() {
        restTimerJob?.cancel()
        restTimerJob = scope.launch {
            while (true) {
                // Sub-second ticks so the displayed second never skips; state changes once a second.
                delay(REST_TICK_MS)
                val current = _state.value as? WorkoutState.Resting ?: return@launch
                val left = secondsUntil(current.restEndsAtMs)
                if (left <= 0) {
                    onVibrate()
                    advanceAfterRest()
                    return@launch
                }
                if (left != current.secondsRemaining) setState(current.copy(secondsRemaining = left))
            }
        }
    }
```
and add `private const val REST_TICK_MS = 250L` to the `companion object`.
7. `deriveNotificationState`'s `WorkoutNotificationState.Resting(...)`: add `endsAtMs = state.restEndsAtMs,`.

- [ ] **Step 6: Run the controller tests**

```bash
./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.ui.workout.WorkoutSessionControllerTest
./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.fowles.stochastic_strength.ui.workout.TimedSetDurationTest
```
Expected: all pass, including the three new tests and the existing `resume_midRest_landsInTheRestWithTheTimeLeft_andUndoWorks` / `resume_afterTheRestExpired_landsOnTheNextSet`.

- [ ] **Step 7: Update the iOS tests to the new contract (red)**

In `RestAlarmStepTest`: the fixture becomes
```kotlin
    private val rest = WorkoutNotificationState.Resting(secondsRemaining = 90, progressMax = 90, upNextLabel = "Next: Set 2 · Bench", endsAtMs = now + 90_000)
```
and every `restAlarmStep(a, b, t)` call drops its third argument. `aNewRestReplacesTheOld` becomes:
```kotlin
    @Test
    fun aNewRestReplacesTheOld() {
        val next = rest.copy(endsAtMs = now + 120_000)
        assertEquals(RestAlarmStep.Schedule(now + 120_000, rest.upNextLabel), restAlarmStep(now + 90_000, next))
    }
```
`aWholeRestSchedulesOnceAndCancelsOnce` builds its ticks as `(90 downTo 1).map { rest.copy(secondsRemaining = it) }` (unchanged) and calls `restAlarmStep(scheduled, s)`. Add:
```kotlin
    @Test
    fun aStalledTickerIsStillTheSameRest() {
        // Suspended for 40 s: the next tick reports 50 s left at a time the old rule read as a
        // new rest ending 40 s later. The end is carried, so nothing is rescheduled.
        assertEquals(RestAlarmStep.None, restAlarmStep(now + 90_000, rest.copy(secondsRemaining = 50)))
    }
```

In `LiveActivityContentTest`: the fixture gets `endsAtMs = now + 90_000`. `aNewRestUpdates` becomes:
```kotlin
    @Test
    fun aNewRestUpdates() {
        val shown = liveActivityContent(rest, now)
        val next = rest.copy(endsAtMs = now + 120_000)
        assertEquals(LiveActivityStep.Update(liveActivityContent(next, now + 30_000)), liveActivityStep(shown, next, now + 30_000))
    }
```
Add:
```kotlin
    @Test
    fun aRestShowsItsCarriedEndWhateverTheTickTime() {
        assertEquals(now + 90_000, liveActivityContent(rest.copy(secondsRemaining = 50), now + 45_000).countdownEndEpochMs)
    }
```

Run `./gradlew :ui:iosSimulatorArm64Test` — expected: compile failure (`endsAtMs` exists but `restAlarmStep` still takes three arguments). Red.

- [ ] **Step 8: Use the carried end in the collectors**

`RestAlarmCollector.kt`:

```kotlin
/**
 * Entering a rest schedules its end; the same rest ticking changes nothing; a new rest replaces
 * it; leaving the rest for any reason (skip, undo, rest over, Save, Discard) cancels it.
 */
internal fun restAlarmStep(scheduledFireAtMs: Long?, state: WorkoutNotificationState?): RestAlarmStep {
    if (state !is WorkoutNotificationState.Resting) {
        return if (scheduledFireAtMs != null) RestAlarmStep.Cancel else RestAlarmStep.None
    }
    return if (scheduledFireAtMs == state.endsAtMs) RestAlarmStep.None
    else RestAlarmStep.Schedule(state.endsAtMs, state.upNextLabel)
}
```
and in `RestAlarmCollector.run` call `restAlarmStep(scheduled, state)`; drop the now-unused `nowMs` import.

`LiveActivity.kt`, the `Resting` branch of `liveActivityContent`:
```kotlin
    is WorkoutNotificationState.Resting -> LiveActivityContent(
        LiveActivityKind.Rest, "Resting", state.upNextLabel, state.endsAtMs,
        listOf(LiveActivityButton(LiveActivityButtons.SKIP_REST, "Skip")),
    )
```

`Countdown.kt` kdoc for `COUNTDOWN_TOLERANCE_MS`: replace "The bus reports a countdown as seconds remaining" with "A timed set reports its countdown as seconds remaining (a rest carries its end)".

- [ ] **Step 9: Run the iOS and pure tests**

```bash
./gradlew :ui:iosSimulatorArm64Test :core:jvmTest :core:compileKotlinIosSimulatorArm64 :ui:testAndroidHostTest :androidApp:assembleDebug
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 10: Drop the TODO entry and commit**

Delete the `CLAUDE_TODO.md` bullet "**A suspended mid-rest ticker schedules a second, late `rest-over`.**".

```bash
jj commit -m "fix(workout): a rest ends at a wall-clock time, so a stalled ticker can't move it

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Clear a delivered `rest-over` once the user is in the app (Fix 2)

**Files:**
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/RestAlarmCollector.kt` (`RestAlarm` interface)
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/UserNotificationsRestAlarm.kt`
- Modify: `ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ios/IosApp.kt`
- Modify: `CLAUDE_TODO.md` (remove "A `rest-over` delivered while the app is in the foreground still lands…"; drop the "iOS keep-alive" heading if empty)

**Interfaces:**
- Consumes: `restAlarmStep` from Task 4 (unchanged here).
- Produces: `RestAlarm.clearDelivered()`.

Clearing when a rest *ends* would be wrong: with HealthKit keeping the process alive, the ticker ends the rest the moment the alert reaches the lock screen and would erase it. The rule is "the user is looking at the app".

- [ ] **Step 1: Extend the interface**

In `RestAlarmCollector.kt`:

```kotlin
/** The scheduled rest-over notification. It outlives the process — that is its purpose. */
interface RestAlarm {
    fun schedule(fireAtEpochMs: Long, body: String)
    fun cancel()
    /** Removes a rest-over already delivered — once the user is in the app it has done its job. */
    fun clearDelivered()
}
```

- [ ] **Step 2: Implement it, and clear in the foreground presentation**

In `UserNotificationsRestAlarm`:

```kotlin
    override fun clearDelivered() = center.removeDeliveredNotificationsWithIdentifiers(listOf(REST_OVER_ID))
```

Replace `ForegroundNotificationPolicy.userNotificationCenter(... willPresentNotification ...)` body with:

```kotlin
        val identifier = willPresentNotification.request.identifier
        if (showsInForeground(identifier)) {
            withCompletionHandler(
                UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
            )
        } else {
            withCompletionHandler(0uL)
            // Hidden, but still delivered: without this it lands in Notification Center for a rest
            // the user watched run out in the app.
            center.removeDeliveredNotificationsWithIdentifiers(listOf(identifier))
        }
```

- [ ] **Step 3: Clear on becoming active**

In `IosApp`, add a field:

```kotlin
    // NSNotificationCenter keeps block observers until removed; the app lives as long as this does.
    private var becameActiveObserver: Any? = null
```

and in `start`, right after `val restAlarm = UserNotificationsRestAlarm(logger)`:

```kotlin
        // Opening the app answers any rest-over waiting in Notification Center (including one a
        // dead process left behind).
        becameActiveObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue,
        ) { _ -> restAlarm.clearDelivered() }
```

with imports `platform.Foundation.NSNotificationCenter`, `platform.Foundation.NSOperationQueue`, `platform.UIKit.UIApplicationDidBecomeActiveNotification`.

- [ ] **Step 4: Compile and run the iOS tests**

```bash
./gradlew :ui:compileKotlinIosSimulatorArm64 :ui:iosSimulatorArm64Test
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Simulator check — foreground rest end leaves nothing behind**

Build and install over the existing app (never uninstall):
```bash
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build 2>&1 | tail -1
xcrun simctl install booted build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app
xcrun simctl launch booted io.github.fowles.stochastic-strength
```
Start a workout, log one working set, and leave the app **in the foreground** for the full 90 s rest. Then lock the Simulator (Device → Lock, or `osascript -e 'tell application "Simulator" to activate' -e 'tell application "System Events" to keystroke "l" using command down'`) and wake it (`xcrun simctl ui booted` does not wake; press the Home shortcut `cmd+shift+h` via the same `osascript` pattern). Screenshot the lock screen: `xcrun simctl io booted screenshot "$SCRATCH/task5-lock-foreground.png"`. Expected: **no** "Rest over" entry. Capture the log: `xcrun simctl spawn booted log show --last 3m --predicate 'subsystem == "io.github.fowles.stochastic-strength"' | tail -40`.

If the entry is still listed, the removal inside `willPresent` ran before the system filed the notification: move that one call into `dispatch_after(dispatch_time(DISPATCH_TIME_NOW, NSEC_PER_SEC.toLong()), dispatch_get_main_queue()) { ... }` (imports from `platform.darwin`), rebuild, and repeat this step.

- [ ] **Step 6: Simulator check — an away rest-over is shown, then cleared on return**

Log another set, press Home (`cmd+shift+h`) immediately, and wait past the rest end (≥ 95 s). Screenshot the Notification Center/lock screen: expected **one** "Rest over" entry (`task5-away-delivered.png`). Relaunch with `xcrun simctl launch booted io.github.fowles.stochastic-strength`, then lock/wake and screenshot again: expected the entry is **gone** (`task5-away-cleared.png`).

- [ ] **Step 7: Drop the TODO entry and commit**

Delete the `CLAUDE_TODO.md` bullet "**A `rest-over` delivered while the app is in the foreground still lands in the lock-screen / Notification Center list.**" and the `## iOS keep-alive (from 3b, 2026-09-25)` heading if nothing remains under it.

```bash
jj commit -m "fix(ios): clear a delivered rest-over once the user is in the app

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 8: Full suite (after Tasks 4–5)**

```bash
./gradlew :core:jvmTest :core:iosSimulatorArm64Test :ui:testAndroidHostTest :ui:iosSimulatorArm64Test :core:connectedAndroidDeviceTest :ui:connectedAndroidDeviceTest :androidApp:assembleDebug :androidApp:lint
```
Expected: `BUILD SUCCESSFUL`. Report the per-module test counts.

---

### Task 6: Layout nits — compare, then fix or drop

**Files:**
- Investigate: `ui/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/home/HomeScreen.kt` (and wherever the Welcome strength-level chips are — `grep -rn "Intermediate" ui/src/commonMain`), `ui/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/history/MonthCalendar.kt`, `HistoryScreen.kt`, the exercises list screen (`grep -rln "equipment" ui/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/exercises`)
- Modify: whichever of those the comparison shows is wrong
- Modify: `CLAUDE_TODO.md` (remove the three iOS layout bullets and the "iOS (from the 3a Simulator pass…)" heading)

**Interfaces:** none.

The three CLAUDE_TODO items: the Welcome screen's "Intermediate" chip wraps to two lines on iPhone 17 (402 pt wide); the History calendar fills only ~60% of the width, left-aligned; the Exercises list with the Cable Machine filter shows a "Back" section header with no rows under it.

- [ ] **Step 1: Android at the same width**

Update the emulator's build without uninstalling: `./gradlew :androidApp:installReleaseLocal` (`adb` is `~/Library/Android/sdk/platform-tools/adb`). Put the emulator at 402 dp: `adb shell wm size 1206x2622 && adb shell wm density 480`. Screenshot each of the three screens (`adb exec-out screencap -p > "$SCRATCH/task6-android-<screen>.png"`). The Welcome screen shows only for a fresh profile — if it cannot be reached without wiping data, compare the same chip row wherever it also appears (profile/settings), and say so. Reset afterwards: `adb shell wm size reset && adb shell wm density reset`.

- [ ] **Step 2: iOS at 402 pt**

In the iPhone 17 Simulator (installed over, never uninstalled), screenshot the same three screens (`xcrun simctl io booted screenshot "$SCRATCH/task6-ios-<screen>.png"`).

- [ ] **Step 3: Classify each item**

For each of the three, one of: **shared bug** (wrong on both → fix in `commonMain`), **iOS-only** (fix in `commonMain` so both render right, never an `iosMain` fork of a screen), or **acceptable** (e.g. a font-metric difference the user would not notice — drop it, with the screenshot pair as the reason). The empty "Back" header is a logic question, not a metric: find where section headers are built for a filtered list and check whether a header can be emitted for a muscle group whose rows are all filtered out; if so it is a shared bug regardless of platform.

- [ ] **Step 4: Fix the real ones, test-first where logic is involved**

For the empty-header case, if it is a filtering bug: write a failing `commonTest` for the function that groups filtered exercises into sections (a group whose members are all filtered out yields no section), make it pass. For the chip and calendar: layout changes (e.g. the chip row sized by content / `maxLines = 1` with a smaller style; the calendar filling `Modifier.fillMaxWidth()` with weighted cells) — verify by re-screenshotting both platforms.

- [ ] **Step 5: Verify and commit**

```bash
./gradlew :ui:testAndroidHostTest :ui:compileKotlinIosSimulatorArm64 :ui:compileAndroidMain
```
Rebuild/install over on both (Android `installReleaseLocal`, iOS as in Task 5 Step 5), re-screenshot the fixed screens, and put the before/after paths in the report. Delete the three bullets (and their heading) from `CLAUDE_TODO.md` — fixed or dropped, each is closed.

```bash
jj commit -m "fix(ui): <what was fixed>; drop <what was accepted>

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
(Write the real summary in the message.)

---

### Task 7: First device install (main session, user present)

Not a subagent task: it needs the user's Apple ID and hands.

- [ ] **Step 1: User steps** (ask the user to do these and confirm each):
  1. Xcode → Settings → Accounts → add their Apple ID (creates the Personal Team and the Apple Development certificate).
  2. Connect the iPhone by cable, trust the Mac, and turn on Settings → Privacy & Security → Developer Mode (the phone restarts).
  3. `cp iosApp/Config/Local.xcconfig.example iosApp/Config/Local.xcconfig` and put their team id in it (keep `SS_ENTITLEMENTS = PersonalTeam`).

- [ ] **Step 2: Confirm the ignores held and find the device**

```bash
jj st          # must not list Local.xcconfig or Version.xcconfig
security find-identity -v -p codesigning     # expect one "Apple Development: …" identity
xcrun devicectl list devices                 # note the iPhone's identifier (UDID)
```

- [ ] **Step 3: Release build for the device**

```bash
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -configuration Release -destination "platform=iOS,id=<UDID>" -derivedDataPath build/DerivedData -allowProvisioningUpdates build 2>&1 | tail -5
codesign -d --entitlements - build/DerivedData/Build/Products/Release-iphoneos/StochasticStrength.app 2>&1 | grep -E 'healthkit|time-sensitive|team-identifier'
```
Expected: `** BUILD SUCCEEDED **`; entitlements include HealthKit and the team id, and **no** time-sensitive key. If signing fails, read the error to the user verbatim (it usually names the missing account/device step) — do not retry blindly.

- [ ] **Step 4: Install**

```bash
xcrun devicectl device install app --device <UDID> build/DerivedData/Build/Products/Release-iphoneos/StochasticStrength.app
```
The first launch needs the user to trust the developer: Settings → General → VPN & Device Management → their Apple ID → Trust.

---

### Task 8: Device pass D1–D9 (main session, user taps)

**Method for every row:** the user launches from the home screen — **never from Xcode's Run button** (a debugger-attached app is never suspended and would pass D2 falsely). After each row, pull the log:

```bash
log collect --device-udid <UDID> --last 15m --output "$SCRATCH/<row>.logarchive"
log show "$SCRATCH/<row>.logarchive" --info --debug --predicate 'subsystem == "io.github.fowles.stochastic-strength"' | tail -80
```
If `log collect` needs root, ask the user to run it with `sudo` (or use Console.app with the phone selected, filtered to the subsystem). Our Swift logger already marks messages `privacy: .public`; confirm on the first archive that lines are not `<private>`. Visual evidence = screenshots the user takes (AirDrop them to the Mac into `$SCRATCH`). Record each row's result, evidence path and any timing in a results table as you go.

- [ ] **D1 — install and first launch:** location, notification and Health prompts appear on the relevant first use; after granting, Health → Sharing → Apps lists Stochastic Strength with Workouts write on.
- [ ] **D2 — lock-screen keep-alive:** start a workout, log a set, lock the phone immediately. Stay locked through ≥ 3 rests (unlocking only to log each set) and then one lock of ≥ 10 min mid-workout. Pass: every rest-over sounds within ±2 s of 90 s after its set (note the times); the log shows controller activity through the locked periods (no gap longer than the lock); unlocking shows the right screen; exactly one rest-over per rest (Fix 1).
- [ ] **D3 — Live Activity:** on the lock screen the countdown matches the app's; tap Skip during a rest and a feedback button during a set with the app backgrounded — the app state follows. Then swipe-kill the app mid-rest and tap a Live Activity button: expected dropped (documented limit, spec §3 of the 3b spec) — record, don't fix.
- [ ] **D4 — rest-over on the free team:** it arrives with sound while locked (no "not scheduled" warning in the log — the `.timeSensitive` request without the entitlement is tolerated); turn on a Focus mode (e.g. Do Not Disturb) for one rest and record whether it breaks through (expected: held); run one rest to its end with the app in the foreground, then check Notification Center is empty of rest-over (Fix 2).
- [ ] **D5 — Health save:** finish one workout with Save: Health → Browse → Activity → Workouts shows a Strength Training workout with the right start and end; run a second and Discard: nothing new in Health.
- [ ] **D6 — haptics and background mode:** the rest-end haptic is felt in the foreground; the install was accepted with `workout-processing` in `UIBackgroundModes` and the log shows the HK session starting (`HealthWorkout` lines).
- [ ] **D7 — backup under the real sandbox:** export to On My iPhone and to iCloud Drive (both files appear in Files with a plausible size); AirDrop `core/src/jvmTest/resources/backtest/history.json` to the phone, save it to Files, import it **additively** then **destructively**; after each, History shows the sessions and an exercise chart renders. Time each import from tap to History updating.
- [ ] **D8 — process-death resume:** mid-rest, swipe-kill; relaunch inside the rest: it resumes in the rest with the right time left, the Live Activity is still there and updates, and the rest-over still fires once. Then: swipe-kill mid-rest, wait until ≥ 30 s after the rest's end, relaunch: it opens at the next set (`ActiveSet`), no stale Live Activity, no second rest-over.
- [ ] **D9 — layout:** the three Task 6 screens look right on the phone (screenshots).

**On a failure:** stop the pass, use superpowers:systematic-debugging on the evidence, fix (with a test where a pure function allows), rebuild and reinstall over (`devicectl ... install app` again — that keeps the app's data), re-run the row. A row may also be closed by the user explicitly accepting it as a CLAUDE_TODO entry. Commit each fix with `jj commit -m`.

---

### Task 9: Documentation and memory

**Files:**
- Modify: `CLAUDE.md`
- Modify: `docs/superpowers/specs/2026-09-25-ios-device-design.md` (append §7 amendments)
- Modify: `CLAUDE_TODO.md` (only entries the pass opened)
- Modify: memory `project_ios_kmp.md` and `MEMORY.md`

- [ ] **Step 1: CLAUDE.md**

In the Commands block, under the iOS app build line, add:

```bash
# iOS app on a device (needs iosApp/Config/Local.xcconfig — copy Local.xcconfig.example; a free
# Apple ID keeps SS_ENTITLEMENTS = PersonalTeam). Install, then launch from the home screen — never
# from Xcode's debugger when checking keep-alive (a debugged app is never suspended).
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -configuration Release -destination "platform=iOS,id=<UDID>" -derivedDataPath build/DerivedData -allowProvisioningUpdates build
xcrun devicectl device install app --device <UDID> iosApp/build/DerivedData/Build/Products/Release-iphoneos/StochasticStrength.app
```

In the Architecture paragraph about `iosApp/`, replace "the generated `.xcodeproj`, `Info.plist`s and entitlements are gitignored" with "the generated `.xcodeproj` and `Info.plist`s are gitignored; signing and version reach both targets as `SS_*` variables from `Config/Base.xcconfig`, which includes the generated `Config/Version.xcconfig` (written from `gradle.properties` by `scripts/write-version-xcconfig.sh` on every `xcodegen`; a version bump fails the next build once — build again) and the per-machine, gitignored `Config/Local.xcconfig` (team, Automatic signing, and `SS_ENTITLEMENTS = PersonalTeam` on a free Apple ID, which cannot provision time-sensitive notifications; the entitlements are the committed `App/Full.entitlements` / `App/PersonalTeam.entitlements`)". Update the "single source of the app version" sentence to include the iOS bundle version. Mention that `:androidApp` configures without `STOCHASTIC_UPLOAD_*` and fails only when packaging a release. In the keep-alive paragraph, note that a rest carries `restEndsAtMs` (the ticker derives seconds from it) and that a delivered `rest-over` is removed when the app becomes active or presents it in the foreground.

- [ ] **Step 2: Spec amendments**

Append `## 7. Amendments (execution, 2026-09-25)` to the spec: the `SS_*` indirection (why: XcodeGen target presets would shadow a project-level xcconfig), the 250 ms rest tick, any Fix 2 `dispatch_after` change, the Task 6 outcomes, and the D1–D9 results table (result, evidence path, timings, notes — e.g. D4's Focus behaviour, D7's import times).

- [ ] **Step 3: Memory**

Update `project_ios_kmp.md` with sub-project 4's outcome (commit range, the account facts: free team = HealthKit yes / time-sensitive no / 7-day re-sign / no TestFlight; device-verified results; open items) and its line in `MEMORY.md`.

- [ ] **Step 4: Commit**

```bash
jj commit -m "docs: sub-project 4 device results, CLAUDE.md signing/version notes

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
