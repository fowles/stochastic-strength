# iOS app 3c (backup half): History export/import on iOS. Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** History's ⋮ **Export history** / **Import history** work on iOS against the Files app ("On My iPhone"): export writes the same `stochastic-strength-backup.json`, and destructive (**Replace all**) and additive (**Add**) import read it back. About shows the `gradle.properties` version. The Strava half of spec §4 is deferred and recorded as such.

**Architecture:** Spec §4 expects **no new code**: the export/import path is already shared. `HistoryScreenContent` (`:ui` commonMain) uses FileKit 0.16's `rememberFileSaverLauncher` / `rememberFilePickerLauncher`, and `HistoryViewModel` does `PlatformFile.writeString` / `readString` around the pure `exportJson()` / `importJson()` over `:core`'s `BackupManager` + `BackupJsonBuilder`/`BackupJsonParser`. This plan adds one iOS test for the part no test has run on iOS yet (BackupManager's transactions on the `BundledSQLiteDriver` file database), then verifies the FileKit dialogs in the Simulator. Each dialog risk that has a known fix gets a conditional branch with exact code, applied only if its Simulator check fails.

**Tech Stack:** Kotlin 2.4.20 / Kotlin Multiplatform, Compose Multiplatform 1.12.1, FileKit 0.16.0 (`filekit-dialogs-compose`), Room KMP (`BundledSQLiteDriver` on iOS), XcodeGen, Xcode 26.6, iOS 26.5 Simulator.

**Spec:** `docs/superpowers/specs/2026-09-25-ios-app-design.md`: §4 "Sub-project 3c" (only the **Backup** paragraph and the non-Strava pass items bind this plan), §5, and the §6 amendments, which supersede earlier sections.

## What FileKit 0.16 does on iOS (read from its published klib, 2026-09-25)

The rest of this plan relies on these facts. They were read from `filekit-dialogs-iosSimulatorArm64Main.klib` / `filekit-core-iosSimulatorArm64Main.klib` IR strings and KDoc. No sources are published.

- **Saver** (`platformOpenFileSaver`, on `Dispatchers.Main`): builds the name with `buildFileSaverSuggestedName(suggestedName, defaultExtension)`, which gives `stochastic-strength-backup.json` (`/` and `:` sanitized). It writes an **empty placeholder** at `NSTemporaryDirectory()/<name>`, then presents `UIDocumentPickerViewController(forExportingURLs:)` (a *move*, not `asCopy`) from `UIApplication.keyWindow.rootViewController`'s top-most presented controller. On pick it takes the destination URL, starts security-scoped access, **deletes the moved placeholder at the destination**, stops access, and returns that URL as the `PlatformFile`. Our `writeString` then creates the file fresh. `allowedExtensions` is "Ignored on iOS". If there is no presenter, it throws `FileKitDialogException("No active view controller is available to present the file saver.")`.
- **Picker** (`FileKitType.File(extensions = listOf("json"))`): `UIDocumentPickerViewController(forOpeningContentTypes:)` with `UTType.typeWithFilenameExtension("json")` (= `public.json`), opened **in place** (not a copy), so the URL is security-scoped.
- **Reads and writes** (`readString`/`writeString`, filekit-core `appleMain`): run on `Dispatchers.IO` through `ScopedRawSource`/`ScopedRawSink`, which wrap `startAccessingSecurityScopedResource`/`stop…`. Security-scoped access is FileKit's job, not ours.
- **No init, no Info.plist keys.** `UIDocumentPickerViewController` needs no usage string. `UISupportsDocumentBrowser`, `LSSupportsOpeningDocumentsInPlace` and `UIFileSharingEnabled` only expose the *app's own* Documents folder in Files. We never write there, so none of them is added.
- Available for fallbacks: `io.github.vinceglb.filekit.dialogs.shareFile(file, shareSettings)` ("Shares a file using the iOS share sheet", `UIActivityViewController`); `io.github.vinceglb.filekit.cacheDir` and `io.github.vinceglb.filekit.div` (`dir / "name"`); the iOS `FileKitDialogSettings` has a `presenter` property ("The view controller used to present native dialogs").

## iOS risks and how this plan handles each

| # | Risk | Handling |
|---|---|---|
| R1 | BackupManager's `db.transaction {}` (iOS actual: `useWriterConnection { immediateTransaction { … } }`) with dozens of DAO calls, then `replayDerivedState()`, has never run on iOS. On Android it is covered only by device tests. | Task 2: `IosBackupRoundTripTest` in `core/src/iosTest`, on a temp-dir file DB, the same shape as `IosDatabaseTest`. If it fails, the fix lands in Task 2. |
| R2 | The saver's presenter lookup (`keyWindow` → top-most) under our SwiftUI `UIViewControllerRepresentable` host finds nothing, so the snackbar reads "Export failed: No active view controller…" (or nothing appears). | Simulator check (Task 3 Step 3). **Branch A** passes an explicit presenter through `FileKitDialogSettings(presenter = …)`. |
| R3 | The destination write fails or leaves 0 bytes (the placeholder was deleted and the new file must be created under the destination's scope). | Simulator check plus the file inspected on the host with `jq` (Task 3 Step 3). **Branch B** switches iOS export to the share sheet ("Save to Files"), with the same filename. |
| R4 | The import picker greys out the `.json` file (content type mismatch). | Simulator check (Task 3 Step 4). **Branch C** drops the extension filter on iOS only. `BackupJsonParser` already rejects non-backups with a message. |
| R5 | The Simulator does not enforce the app sandbox as a device does, so a green Simulator pass does not prove security-scoped access on hardware. | Accepted. Recorded as a sub-project 4 device check (Task 4 amendment). |
| R6 | The document picker is an out-of-process remote view. Like the HealthKit consent sheet (3b), automation taps may not reach it. | Simulator check. **Fallback:** ask the user in chat to make the named taps by hand in the Simulator window, then continue from the screenshot. Never reinstall to "reset" anything. |
| R7 | Same-name export: the exporter may ask Replace / Keep Both, or save `stochastic-strength-backup 2.json`. | Observed and recorded, not failed. Either is acceptable. |
| R8 | Large files: `readString` loads the whole file, and `BackupJsonParser.parse` runs on `viewModelScope` (Main). | Accepted: identical on Android, and backups are small (hundreds of KB). No change. |
| R9 | Cancel: dismissing either picker must return `null` (no snackbar, no crash). | Simulator check (Task 3 Step 5). |
| R10 | A backup written by the Android app (the real phone-switch case) doesn't import on iOS. Same `BackupJsonBuilder`, so unlikely, but only a real Android file proves it. | Task 3 Step 5a: export on the emulator, `adb pull`, add to the Simulator's Files, Replace all + Add, then restore. |

## Global Constraints

- Min iOS **26.0**; iPhone only; portrait only. Bundle id `io.github.fowles.stochastic-strength`.
- **No Apple Developer account**: sign "to run locally" (`CODE_SIGN_IDENTITY = "-"`), no team, no provisioning profile. Nothing may require signing.
- **Filename and MIME unchanged** (spec §4): `suggestedName = "stochastic-strength-backup"`, `defaultExtension = "json"`, import filter `json`. Android behaviour must not change. Any iOS-only divergence goes through an `expect`/`actual` in `:ui` with an Android `actual` that keeps today's value.
- Kotlin first: iOS code is Kotlin in `:ui` `iosMain`. No Swift for backup (UIKit/FileKit have ObjC APIs).
- `:core` never depends on Compose; `:ui` never imports `android.*`/`java.*` outside `androidMain`. Shared code uses `nowMs()`.
- Only pure or DB-backed logic gets `iosTest` tests. The file dialogs are verified in the Simulator (they are UIKit remote views that the unsigned test executable can't drive).
- Every gradle call needs `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.
- Version control is jj: finish each task with `jj commit -m "..."` whose message ends with a blank line + `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never push, never `git commit`, never move a bookmark. Check `jj st` before each commit: only this task's files.
- **Gates after every task:** `./gradlew :core:jvmTest :ui:testAndroidHostTest :core:compileKotlinIosSimulatorArm64 :ui:compileKotlinIosSimulatorArm64 :core:iosSimulatorArm64Test :ui:iosSimulatorArm64Test :androidApp:assembleDebug` green, and the Xcode build succeeds:
  `cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build` → `** BUILD SUCCEEDED **`. `BeliefScoreTest` unchanged. The compose report's skippable set is unchanged. Tasks 1, 2 and 4 touch no `:ui` code, and a Task 3 branch that touches `HistoryScreen.kt` must re-check it: `./gradlew :ui:compileAndroidMain --rerun-tasks`, then diff `"ui/build/compose_reports/Stochastic Strength:ui-composables.txt"` against the pre-change copy.
- **Simulator: iPhone 17, iOS 26.5**, driven with `mcp__Claude_Code_iOS_Simulator__control` (`attach`, `launch`, `screenshot`, `tap`, `swipe`, `text`). **Never uninstall or erase the app or the Simulator.** A reinstall re-prompts for HealthKit, and automation can't tap that consent sheet. Rebuild with `xcodebuild`, then `launch` with `app_path = iosApp/build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app`. That installs over the existing install and keeps the data container and the Health authorization.
- **The Simulator's data is test data, but treat it as a user's.** Export a restore point before the first import. The pass must end with History matching that restore point.
- App logs: `xcrun simctl spawn booted log stream --level info --predicate 'subsystem == "io.github.fowles.stochastic-strength"'` (background, output to the scratchpad).
- Files in "On My iPhone" are on the host under the Simulator's `group.com.apple.FileProvider.LocalStorage` app group. List them with:
  `find "$(xcrun simctl get_app_container booted com.apple.DocumentsApp groups | awk '/FileProvider.LocalStorage/ {print $2}')" -name 'stochastic-strength-backup*.json' -exec ls -l {} \;`
  If that `awk` prints nothing, use `find ~/Library/Developer/CoreSimulator/Devices/$(xcrun simctl list devices booted -j | jq -r '.devices[][] | select(.state=="Booted") | .udid')/data/Containers/Shared/AppGroup -path '*File Provider Storage*' -name 'stochastic-strength-backup*.json'`.
  Read-only: never edit or delete these files from the host. The one exception is Task 3 Step 5a adding a new `stochastic-strength-backup-android.json`.

## File Structure

```
docs/superpowers/specs/2026-09-25-ios-app-design.md   §6: Strava deferral (Task 1); backup findings + pass (Task 4)
core/src/iosTest/kotlin/io/github/fowles/stochastic_strength/domain/backup/IosBackupRoundTripTest.kt  NEW (Task 2)
Only if a Task 3 branch fires:
  ui/src/commonMain/.../ui/history/BackupPlatform.kt          NEW  expect declarations (+ shared name constants)
  ui/src/androidMain/.../ui/history/BackupPlatform.android.kt NEW  today's values
  ui/src/iosMain/.../ui/history/BackupPlatform.ios.kt         NEW  the iOS fix
  ui/src/commonMain/.../ui/history/HistoryScreen.kt           use them
  ui/src/commonMain/.../ui/history/HistoryViewModel.kt        (Branch B only) exportViaShare
CLAUDE.md, this plan (Task 4)
```

`...` = `kotlin/io/github/fowles/stochastic_strength`. `ui/src/androidMain` does not exist yet; the Kotlin Android KMP plugin picks it up by convention when created.

---

### Task 1: Spec amendment: the Strava half of 3c is deferred

**Files:**
- Modify: `docs/superpowers/specs/2026-09-25-ios-app-design.md` (append §6 item 25)

**Interfaces:** none (docs only).

- [x] **Step 1: Append to §6**, after item 24:

```markdown
25. **3c is split; the Strava half is deferred (user decision, 2026-09-25).** 3c's plan
    (`docs/superpowers/plans/2026-09-25-ios-app-3c-backup.md`) covers only **backup** and the About
    version check. Everything under §4 **Strava** moves unchanged to a later plan: the
    `StravaCredentials.redirectUri` / auth-URL test parameterization, the custom-scheme redirect and
    its `project.yml` URL scheme, `onOpenURL` → `IosApp.handleUrl` and its `iosTest` parsing tests,
    `IosStravaNotifier` and its foreground-banner rule, and the `expect`/`actual` Ktor engine. So do
    the Strava items of the 3c Simulator pass: the real connect → export round trip, re-export from
    Summary, and Strava tokens surviving a relaunch. Until then iOS keeps 3a's `LoggingStravaNotifier`,
    and a Strava connect on iOS is not expected to work, because the Android redirect URI can't
    return to the app. The real-OAuth Keychain round trip that amendment 6 (Task 4) assigned to 3c
    moves with it. Amendment 10's smoke test remains the Keychain's only in-app verification until then.
    This amendment does not redesign Strava.
```

- [x] **Step 2: Gates.** Docs only: run `jj st` (only the spec changed). No build is needed.
- [x] **Step 3: Commit**

```bash
jj commit -m "docs(spec): defer the Strava half of iOS sub-project 3c

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: `IosBackupRoundTripTest`: BackupManager + backup JSON over the iOS database

Closes R1. This is a characterization test: it is expected to pass on the first run. A failure is a real iOS bug in the export/import path, not a test to adjust.

**Files:**
- Create: `core/src/iosTest/kotlin/io/github/fowles/stochastic_strength/domain/backup/IosBackupRoundTripTest.kt`

**Interfaces:**
- Consumes (all existing): `buildAppDatabase(path: String): AppDatabase` (`:core` iosMain `data/IosDatabase.kt`); `WorkoutRepository(db)`; `WorkoutRepository.deleteSession(sessionId: Long)`; `BackupManager(db, repository)` with `export(): WorkoutBackup`, `importDestructive(WorkoutBackup)`, `importAdditive(WorkoutBackup): AdditiveResult`; `BackupJsonBuilder.build(WorkoutBackup): String`; `BackupJsonParser.parse(String): WorkoutBackup`.
- Produces: nothing new for later tasks.

- [x] **Step 1: Write the test**

```kotlin
package io.github.fowles.stochastic_strength.domain.backup

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.buildAppDatabase
import io.github.fowles.stochastic_strength.data.model.Equipment
import io.github.fowles.stochastic_strength.data.model.Exercise
import io.github.fowles.stochastic_strength.data.model.MuscleGroup
import io.github.fowles.stochastic_strength.data.model.SetFeedback
import io.github.fowles.stochastic_strength.data.model.WorkoutSession
import io.github.fowles.stochastic_strength.data.model.WorkoutSet
import io.github.fowles.stochastic_strength.domain.WorkoutRepository
import io.github.fowles.stochastic_strength.util.nowMs
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * History's export/import minus the file dialogs: [BackupManager] and the backup JSON over the
 * iOS database (a file DB on `BundledSQLiteDriver`, whose `transaction {}` is
 * `useWriterConnection { immediateTransaction { … } }`). On Android the same path is covered by
 * `BackupManagerTest` and `BackupRoundTripTest`, which run only on a device.
 */
class IosBackupRoundTripTest {
    @OptIn(ExperimentalForeignApi::class)
    private val path = NSTemporaryDirectory() + "ios-backup-test-${nowMs()}.db"
    private val db: AppDatabase = buildAppDatabase(path)
    private val repository = WorkoutRepository(db)
    private val backupManager = BackupManager(db, repository)

    @OptIn(ExperimentalForeignApi::class)
    @AfterTest
    fun cleanUp() {
        db.close()
        listOf("", "-wal", "-shm").forEach { NSFileManager.defaultManager.removeItemAtPath(path + it, null) }
    }

    /** One finished session with one Bench Press set, starting at [startTime]. */
    private suspend fun logSession(startTime: Long): Long {
        val exerciseId = db.exerciseDao().getAll().firstOrNull { it.name == "Bench Press" }?.id
            ?: db.exerciseDao().insert(
                Exercise(id = 0, name = "Bench Press", primaryMuscle = MuscleGroup.CHEST, equipment = Equipment.BARBELL)
            )
        val sessionId = db.workoutSessionDao().insert(WorkoutSession(startTime = startTime, endTime = startTime + 1_000))
        db.workoutSetDao().insert(
            WorkoutSet(
                sessionId = sessionId, exerciseId = exerciseId, setNumber = 1,
                targetWeight = 60f, targetReps = 5, actualReps = 5, feedback = SetFeedback.RIR_2_4,
                completedAt = startTime + 500,
            )
        )
        return sessionId
    }

    private suspend fun exportJson(): String = BackupJsonBuilder.build(backupManager.export())

    @Test
    fun destructiveImportRestoresExactlyTheExportedHistory() = runBlocking {
        logSession(startTime = 1_000)
        val json = exportJson()
        logSession(startTime = 5_000) // logged after the export: Replace all must drop it

        backupManager.importDestructive(BackupJsonParser.parse(json))

        assertEquals(listOf(1_000L), db.workoutSessionDao().getAll().map { it.startTime })
        assertEquals(1, db.workoutSetDao().getAll().size)
    }

    @Test
    fun additiveImportBringsBackADeletedSessionAndIsIdempotent() = runBlocking {
        logSession(startTime = 1_000)
        val deleted = logSession(startTime = 2_000)
        val backup = BackupJsonParser.parse(exportJson())
        repository.deleteSession(deleted)

        val first = backupManager.importAdditive(backup)
        assertEquals(1, first.sessionsAdded)
        assertEquals(0, first.exercisesCreated)
        assertEquals(setOf(1_000L, 2_000L), db.workoutSessionDao().getAll().map { it.startTime }.toSet())
        assertEquals(2, db.workoutSetDao().getAll().size)

        assertEquals(0, backupManager.importAdditive(backup).sessionsAdded, "re-importing adds nothing")
    }
}
```

- [x] **Step 2: Run it**

Run: `export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" && ./gradlew :core:iosSimulatorArm64Test --tests "*IosBackupRoundTripTest"`
Expected: PASS (2 tests). Also check the task report shows 2 tests *ran*, not 0. The `--tests` filter on a native test task matches class names, so `*IosBackupRoundTripTest` must match.

If it fails to **compile** on a model constructor (a parameter renamed since `BackupRoundTripTest` was written), fix the call to match `core/src/commonMain/.../data/model/`. That is a test typo, not a finding.
If an **assertion or exception** fails: stop and use superpowers:systematic-debugging. The fix lands in `:core` commonMain or iosMain in this task, with the root cause stated in the commit message, and Task 4 records it as a §6 finding. Do not weaken the assertions.

- [x] **Step 3: Gates** (Global Constraints list, plus the Xcode build).
- [x] **Step 4: Commit**

```bash
jj commit -m "test(ios): backup export + destructive/additive import round trip over the iOS database

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Simulator backup pass (with conditional fixes)

Covers R2–R4, R6, R7 and R9, plus spec §4's non-Strava pass items: backup export, destructive import, additive import, and About's version. Record every step's result (screenshot names, snackbar text, host `ls -l`) in `.superpowers/sdd/2026-09-25-ios-app-3c-backup/task-3-report.md` (gitignored). Task 4 turns it into the amendment.

**Files:** none unless a branch fires (see each branch).

**Interfaces:**
- Produces (only if Branch B or C fires), in `:ui` package `io.github.fowles.stochastic_strength.ui.history`:
  `internal const val BACKUP_BASE_NAME = "stochastic-strength-backup"`, `internal const val BACKUP_EXTENSION = "json"`,
  Branch A `internal expect fun backupDialogSettings(): FileKitDialogSettings`,
  Branch B `internal expect val shareBackup: (suspend (String) -> Unit)?` and `HistoryViewModel.exportViaShare()`,
  Branch C `internal expect val backupPickerExtensions: List<String>?`.

- [x] **Step 1: Build and launch over the existing install**

```bash
cd /Users/mfk/dev/stochastic-strength/iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build
```

Then `control attach`, start the log stream (Global Constraints), and `control launch` with `app_path = iosApp/build/DerivedData/Build/Products/Debug-iphonesimulator/StochasticStrength.app`. **No `simctl uninstall`.** If the app lands in a resumed workout, finish it with End workout… → Save, so History has a stable set to compare against.

- [x] **Step 2: Baseline.** Home → History. Screenshot it, and write down the session count and the newest session's date and time. If History is empty, log one short workout first (one set, End workout… → Save): an empty backup proves nothing. Then do the version check: Home → About should show "Version 5.1 (build 51)", matching `gradle.properties`'s `appVersionName=5.1` / `appVersionCode=51`. To show the value comes from `gradle.properties` and not `project.yml`'s literal `MARKETING_VERSION`, also run
  `grep -n 'VERSION' ui/build/generated/iosBuildConfig/kotlin/io/github/fowles/stochastic_strength/ios/IosBuildConfig.kt`: it shows the same two values, and `IosUiPlatform` reads `IosBuildConfig.VERSION_NAME`/`VERSION_CODE`.

- [x] **Step 3: Export (the restore point).** History ⋮ → **Export history**. The export sheet should appear with the name `stochastic-strength-backup.json`. Choose **On My iPhone** (top level) → Save/Move. (R6: if taps don't reach the sheet, ask the user in chat to make exactly those taps in the Simulator window, then continue.) Expected: the snackbar reads **"History exported."**, then on the host:

```bash
F="$(find "$(xcrun simctl get_app_container booted com.apple.DocumentsApp groups | awk '/FileProvider.LocalStorage/ {print $2}')" -name 'stochastic-strength-backup.json' | head -1)"
ls -l "$F" && jq '{format, formatVersion, dbVersion, sessions: (.tables.workoutSessions | length), sets: (.tables.workoutSets | length)}' "$F"
cp "$F" "<your scratchpad dir>/restore-point.json"
```

  The file must be non-empty, with `dbVersion` 22 and `sessions` equal to the Step 2 count. (The copy is a read-only safety net outside the Simulator; never copy it back by hand.)
  - Snackbar "Export failed: No active view controller…", or no sheet appears at all → **Branch A**, then redo this step.
  - Sheet works, but the snackbar reads "Export failed: …" or the file is 0 bytes or missing → **Branch B**, then redo this step via the share sheet.
  - Export a second time to the same place and record R7's behaviour (Replace prompt, or a `… 2.json`). If a second file appears, the later import steps use the **first** file.

- [x] **Step 4: Destructive import.** First make History differ from the restore point: delete the newest session (its trash icon, "Delete session" → Delete) and note the count. Then ⋮ → **Import history**. The picker should open with `stochastic-strength-backup.json` selectable under On My iPhone. Pick it → **Replace all**. Expected: snackbar **"History replaced."**; History's count and newest session match Step 2; open that session's exercise from Exercises and its chart renders (derived state replayed).
  - `.json` file shown greyed out / unselectable → **Branch C**, then redo this step.
  - Snackbar "Import failed: …" mentioning permission or "couldn't be opened" → security-scoped read failed (R5's cousin). Capture the log stream, stop, and use superpowers:systematic-debugging. No pre-written fix: FileKit already wraps reads in scoped access, so this would be new information.

- [x] **Step 5: Additive import and idempotence.** Delete the newest session again. ⋮ → Import history → the same file → **Add**. Expected snackbar: "Imported 1 sessions (0 new exercises, 0 sets skipped, 0 saved workouts)." History matches Step 2 again. Repeat Import → Add with the same file: expected "Imported 0 sessions (…)", and History is unchanged.
  Cancel paths (R9): open Export and dismiss the sheet (Cancel), then open Import and dismiss the picker. Expected: no snackbar, no crash, History unchanged.

- [x] **Step 5a: Import a backup exported by the Android app (the phone-switch case; user-requested 2026-09-25).**
  1. Android side, on the running emulator (`adb devices` must list one; if none, start the AVD from `emulator -list-avds` in the background and wait for `adb wait-for-device` + `sys.boot_completed`). Build and install over the existing install: `./gradlew :androidApp:installDebug` (**never** `adb uninstall`, `pm clear` or a wipe; the emulator's data is treated as a user's too). Launch with `adb shell monkey -p io.github.fowles.stochastic_strength -c android.intent.category.LAUNCHER 1`. Drive the UI with `adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml <scratchpad>` to find bounds, `adb shell input tap X Y` to tap, and `adb exec-out screencap -p > <scratchpad>/a-N.png` to check. Home → History (if History is empty, log one short workout and Save first) → ⋮ → **Export history** → in the system save dialog pick **Downloads** → Save. Expected snackbar "History exported.".
  2. `adb shell ls -l /sdcard/Download/ | grep stochastic-strength-backup`, then `adb pull` the newest one to `<scratchpad>/android-backup.json`. `jq '{format, formatVersion, dbVersion, sessions: (.tables.workoutSessions | length), sets: (.tables.workoutSets | length)}'` on it: `dbVersion` 22, `sessions` > 0. Record the counts and the newest session's `startTime`.
  3. Put it in the iOS Simulator's Files, as `stochastic-strength-backup-android.json` (a new name, so it never touches the restore point): copy it into the "On My iPhone" directory found by the Global Constraints `find` (the directory holding `stochastic-strength-backup.json`). Adding a new file there is the one sanctioned host write; never modify or delete existing files. If Files doesn't show it (check in the picker), fall back to asking the user in chat to drag `<scratchpad>/android-backup.json` onto the Simulator window and save it to On My iPhone.
  4. iOS: History ⋮ → Import history → `stochastic-strength-backup-android.json` → **Replace all** (a new phone restoring the old one). Expected snackbar **"History replaced."**; History's session count equals the Android file's `sessions`; the newest session's date matches its `startTime`; an exercise chart from that history renders. Then Import → the same file → **Add**: expected "Imported 0 sessions (…)".
  5. Restore: Import → the Step 3 restore point `stochastic-strength-backup.json` → **Replace all**. History matches Step 2 again. (Step 6 confirms.)
  - Any "Import failed: …" here that Steps 4–5 didn't show is a cross-platform format bug: capture the message and the log stream, stop, and use superpowers:systematic-debugging (fix in `:core` `domain/backup/`, with a regression test in `IosBackupRoundTripTest` built from the offending JSON shape, never from the user's file).

- [x] **Step 6: End state.** History matches Step 2 (count and newest session). If it doesn't, Import → **Replace all** from the restore-point file restores it. Record that you did.

- [x] **Step 7: If any branch fired**, run the full Global Constraints gates, including the compose-report diff for `HistoryScreen.kt`, then redo Steps 3–6 from the start on the fixed build (built and launched as in Step 1, no uninstall). Then commit the branch's files only:

```bash
jj commit -m "fix(ios): <branch A/B/C one-line summary> so History export/import works on iOS

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

  If no branch fired, there is nothing to commit in this task.

#### Branch A: explicit presenter (only if Step 3 shows "No active view controller")

Not needed: "No active view controller" did not occur in the pass.

`ui/src/commonMain/kotlin/io/github/fowles/stochastic_strength/ui/history/BackupPlatform.kt` (create; if Branch B/C already created it, add only the `expect` line):

```kotlin
package io.github.fowles.stochastic_strength.ui.history

import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings

/** Settings for History's export/import dialogs; iOS names the presenting view controller. */
internal expect fun backupDialogSettings(): FileKitDialogSettings
```

`ui/src/androidMain/kotlin/io/github/fowles/stochastic_strength/ui/history/BackupPlatform.android.kt`:

```kotlin
package io.github.fowles.stochastic_strength.ui.history

import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings

internal actual fun backupDialogSettings(): FileKitDialogSettings = FileKitDialogSettings.createDefault()
```

`ui/src/iosMain/kotlin/io/github/fowles/stochastic_strength/ui/history/BackupPlatform.ios.kt`:

```kotlin
package io.github.fowles.stochastic_strength.ui.history

import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

/** FileKit's own lookup (`keyWindow`) finds nothing under our SwiftUI host; walk the scene's key window. */
internal actual fun backupDialogSettings(): FileKitDialogSettings =
    FileKitDialogSettings(presenter = topViewController())

private fun topViewController(): UIViewController? {
    val window = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }
        .firstOrNull { it.isKeyWindow() }
    var top = window?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}
```

(If the iOS `FileKitDialogSettings` constructor has other required parameters, pass them as named arguments with the defaults shown in its KDoc: `title = null`, `canCreateDirectories = true`. The compile error names them.)

In `HistoryScreen.kt`, both launchers take it:
- `rememberFileSaverLauncher(dialogSettings = FileKitDialogSettings.createDefault())` → `rememberFileSaverLauncher(dialogSettings = backupDialogSettings())`
- `rememberFilePickerLauncher(type = …)` → `rememberFilePickerLauncher(type = …, dialogSettings = backupDialogSettings())`

Reading it at composition is fine: the root controller is created once per process and never replaced. Drop the now-unused `FileKitDialogSettings` import from `HistoryScreen.kt` if nothing else uses it.

#### Branch B: share-sheet export on iOS (only if the export write fails or leaves 0 bytes)

Not needed: the export write did not fail and the file was not 0 bytes in the pass.

`BackupPlatform.kt` (commonMain; create or extend):

```kotlin
package io.github.fowles.stochastic_strength.ui.history

internal const val BACKUP_BASE_NAME = "stochastic-strength-backup"
internal const val BACKUP_EXTENSION = "json"

/**
 * Where the file saver can't write the backup (iOS), writes the JSON to a cache file named
 * `stochastic-strength-backup.json` and opens the system share sheet ("Save to Files").
 * Null where the file saver works (Android).
 */
internal expect val shareBackup: (suspend (String) -> Unit)?
```

`BackupPlatform.android.kt`:

```kotlin
internal actual val shareBackup: (suspend (String) -> Unit)? = null
```

`BackupPlatform.ios.kt`:

```kotlin
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.dialogs.shareFile
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.writeString

internal actual val shareBackup: (suspend (String) -> Unit)? = { json ->
    val file = FileKit.cacheDir / "$BACKUP_BASE_NAME.$BACKUP_EXTENSION"
    file.writeString(json)
    FileKit.shareFile(file)
}
```

`HistoryViewModel.kt`: add next to `exportTo`:

```kotlin
    /** iOS export: hand the backup to the share sheet (no snackbar on success, since the sheet reports nothing). */
    fun exportViaShare() {
        val share = shareBackup ?: return
        viewModelScope.launch {
            try {
                share(exportJson())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "Export failed: ${e.message}")
            }
        }
    }
```

(import `kotlin.coroutines.cancellation.CancellationException`).

`HistoryScreen.kt`:
- `HistoryScreenContent` gains a last parameter `onShareExport: (() -> Unit)? = null`. The existing call in `ui/src/androidDeviceTest/.../HistoryDeleteTest.kt` compiles unchanged.
- The **Export history** item's `onClick` body becomes:

```kotlin
                                menuExpanded = false
                                if (onShareExport != null) {
                                    onShareExport()
                                } else {
                                    exportLauncher.launch(
                                        suggestedName = BACKUP_BASE_NAME,
                                        defaultExtension = BACKUP_EXTENSION,
                                    )
                                }
```

- `HistoryScreen` passes `onShareExport = if (shareBackup != null) viewModel::exportViaShare else null`.

Redo Step 3 via the share sheet: **Save to Files** → On My iPhone → Save. The same host `ls`/`jq` checks apply; the filename is unchanged.

#### Branch C: unfiltered picker on iOS (only if the `.json` file is greyed out)

Not needed: the `.json` file was not greyed out in the pass.

`BackupPlatform.kt` (commonMain; create or extend):

```kotlin
package io.github.fowles.stochastic_strength.ui.history

/**
 * The import picker's extension filter. iOS passes null (any file) because its `public.json`
 * filter hid our own backup; `BackupJsonParser` rejects a non-backup with a message.
 */
internal expect val backupPickerExtensions: List<String>?
```

`BackupPlatform.android.kt`: `internal actual val backupPickerExtensions: List<String>? = listOf("json")`
`BackupPlatform.ios.kt`: `internal actual val backupPickerExtensions: List<String>? = null`

`HistoryScreen.kt`: `type = FileKitType.File(extensions = listOf("json"))` becomes
`type = backupPickerExtensions?.let { FileKitType.File(extensions = it) } ?: FileKitType.File()`.
(If `FileKitType.File()` has no no-arg form, use `FileKitType.File(extensions = null)`; the compile error decides.)

Redo Step 4; also pick a non-JSON file once (any file in the picker, e.g. a screenshot saved to Files, if one exists) and expect the parser's error snackbar, not a crash. Skip that sub-check if Files holds no other file.

---

### Task 4: CLAUDE.md, spec amendments, full suites, mark the plan complete

**Files:**
- Modify: `CLAUDE.md`, `docs/superpowers/specs/2026-09-25-ios-app-design.md` (§6 items 26–27), this plan (checkboxes)

- [x] **Step 1: Spec amendments.** Append to §6:

```markdown
26. **Backup on iOS goes through FileKit 0.16 unchanged** <or: "…with <branch> (<one line>)">.
    The saver is `UIDocumentPickerViewController(forExportingURLs:)` over an empty temp placeholder,
    which FileKit then deletes at the destination before our `writeString` creates the file. The
    picker opens `public.json` in place. FileKit's `readString`/`writeString` start and stop
    security-scoped access themselves. No Info.plist keys and no FileKit init are needed. The
    filename (`stochastic-strength-backup.json`) and the Android MIME are unchanged.
    `IosBackupRoundTripTest` (`core/src/iosTest`) covers `BackupManager` + the backup JSON on the iOS
    database <state: passed first run / found and fixed …>. **Sub-project 4 device check:** the
    Simulator does not enforce the app sandbox as a device does, so export to and import from Files
    must be re-run on hardware.
27. **3c backup Simulator pass (iPhone 17, iOS 26.5), <date>.** <From the Task 3 report: About
    version; export (snackbar, host file size, `jq` counts); same-name re-export behaviour (R7);
    destructive import; additive import + idempotent re-import; cancel paths; Android-exported backup
    imported on iOS (Replace all: counts match the Android file; Add again: 0 new); end state equal to the
    restore point; any manual taps the user made (R6), and which branch fired, if any.>
```

  Replace every `<…>` with the observed facts. Leave no angle-bracket text in the spec.

- [x] **Step 2: CLAUDE.md**
  - Test paragraph: "`core/src/iosTest` holds `IosDatabaseTest` (…)" becomes "`core/src/iosTest` holds `IosDatabaseTest` (…) and `IosBackupRoundTripTest` (`BackupManager` export + destructive/additive import through the backup JSON on the same kind of file DB)".
  - iOS paragraph, after the `LoggingStravaNotifier` mention: "(Strava on iOS is deferred, spec §6.25: connect/export do not work there yet.)"
  - Only if a Task 3 branch fired: one sentence in the iOS paragraph naming `ui/history/BackupPlatform.kt`, its `expect`s, and why (for example "iOS exports through the share sheet because FileKit's exporter left an empty file").
- [x] **Step 3: Full suites.** Run `./gradlew :core:jvmTest :core:iosSimulatorArm64Test :ui:testAndroidHostTest :ui:iosSimulatorArm64Test :androidApp:assembleDebug`, then `:core:connectedAndroidDeviceTest :ui:connectedAndroidDeviceTest` on the emulator (`BackupRoundTripTest` and `HistoryDeleteTest` must stay green, which matters most if Branch B changed `HistoryScreenContent`), then the Xcode build. All green. If the compose report was read after the instrumented tests, regenerate it first with `./gradlew :ui:compileAndroidMain --rerun-tasks`.
- [x] **Step 4: Mark every checkbox in this plan done**, mark each unused Branch "not needed" in one line under its heading, then commit:

```bash
jj commit -m "docs: 3c backup spec amendments and CLAUDE.md; mark the 3c backup plan complete

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

Commits are on `@-`. Do not push.
