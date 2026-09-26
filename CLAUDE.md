# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

```bash
# Build
./gradlew :androidApp:assembleDebug

# :core JVM tests (pure-domain, backtest, JVM migration helpers)
./gradlew :core:jvmTest

# :core iOS tests / compile check
./gradlew :core:iosSimulatorArm64Test
./gradlew :core:compileKotlinIosSimulatorArm64

# :core Room-backed tests (DAO, repository, replay, controller, migrations; requires
# connected device/emulator)
./gradlew :core:connectedAndroidDeviceTest

# :ui pure UI tests (commonTest, run on the Android host JVM)
./gradlew :ui:testAndroidHostTest

# :ui Compose + Room-backed ViewModel tests (uiTest + androidDeviceTest; requires connected
# device/emulator)
./gradlew :ui:connectedAndroidDeviceTest

# :ui iOS tests / compile check
./gradlew :ui:iosSimulatorArm64Test
./gradlew :ui:compileKotlinIosSimulatorArm64

# :androidApp instrumented tests (Tink token store only; requires connected device/emulator)
./gradlew :androidApp:connectedDebugAndroidTest

# iOS app (XcodeGen; needs `brew install xcodegen`); builds the Kotlin framework via Gradle, and
# the StochasticStrengthLiveActivity widget extension embedded in the app
cd iosApp && xcodegen && xcodebuild -project StochasticStrength.xcodeproj -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17,OS=26.5' -derivedDataPath build/DerivedData build

# iOS app log (os.Logger, incl. HealthWorkout / StartupReconcile lines) from the booted Simulator
xcrun simctl spawn booted log stream --level debug --predicate 'subsystem == "io.github.fowles.stochastic-strength"'

# Run a single test class
./gradlew :core:jvmTest --tests "*WorkoutPlannerTest"
./gradlew :core:connectedAndroidDeviceTest -Pandroid.testInstrumentationRunnerArguments.class=<fqcn>

# Lint
./gradlew :androidApp:lint
```

`JAVA_HOME` is not set on the dev machine: export
`JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"` before any gradle call.
Pure-domain tests, the backtest and JVM migration-helper tests live in `core/src/jvmTest`;
Room-backed tests (DAO, repository, replay, controller, legacy migrations) live in
`core/src/androidDeviceTest`; `core/src/iosTest` holds `IosDatabaseTest` (container on a temp-dir
file DB: `start()` seeds and hands out the resumable id, and the seed survives a reopen) and
`IosBackupRoundTripTest` (`BackupManager` export, a destructive import checked against sessions,
sets and exercises names/ids, an additive import checked for creating exercises/sessions missing
from the target database, and a transaction-rollback-on-exception test for the iOS
`transaction {}` actual, all through the backup JSON on the same kind of file DB). Pure UI
tests live in `ui/src/commonTest` (run by `testAndroidHostTest` and by `iosSimulatorArm64Test`);
Compose UI tests written against the common `runComposeUiTest` API live in `ui/src/uiTest` — not a
Kotlin source set itself (a source set reached from both the default-hierarchy test tree and
`androidDeviceTest`'s tree makes KGP warn "Invalid Source Set Dependency Across Trees"), but a
plain directory added via `kotlin.srcDir` to both `androidDeviceTest` and `iosSimulatorArm64Test`,
so `connectedAndroidDeviceTest` (emulator) and `:ui:iosSimulatorArm64Test` (iOS Simulator) each
compile and run the same test sources. Room-backed ViewModel tests and the backup round-trip test
(`BackupRoundTripTest`) live in `ui/src/androidDeviceTest`. `ui/src/iosTest` holds `StoredTokensDecodingTest` (the
Keychain itself is unreachable from an unsigned Kotlin/Native test executable — `SecItemAdd` fails
`errSecNotAvailable` — so `KeychainTokenVault`'s JSON decode is pulled out into a pure function and
tested that way), `BridgeLoggerTest`, and the iOS keep-alive decisions as pure functions:
`WorkoutKeepAliveTest`, `RestAlarmStepTest`, `LiveActivityContentTest`, `StartupReconcileTest`
(HealthKit, UserNotifications and ActivityKit themselves are verified only in the Simulator).
`androidApp/src/androidTest` holds only the Tink-backed `StravaTokenStoreTest`.

## Version control

This repo is managed with **jj (Jujutsu)** on a git backend (`.jj/` present; git sits at a
detached HEAD that jj drives — `git branch --show-current` printing nothing is normal). Work
jj-natively; do not create git branches or `git commit` onto the detached HEAD.

- **Finish a change with `jj commit -m "..."`** — it describes the working copy and opens a fresh
  empty change on top, in one step. Do NOT use `jj describe` alone, and do NOT "open" a commit
  ahead of the work with `jj new -m`: in jj the working copy *is* a commit, so edits land in `@`
  as they are made, and the next task's edits silently land in the previous commit.
- **Commit finished work by default** — when a change is complete and tests pass, commit it in the
  same turn. Don't ask first. Commit at every checkpoint a skill would call a `git commit`
  (TDD red/green/refactor, each plan/subagent task).
- **Stop at commits.** The user owns the upstream side: never `jj git push`, `git push`, move a
  bookmark, or open a PR. Report "commits are on `@-`" and let them reshape.
- **Sync by rebasing, never merging**: `jj rebase -d <trunk change>` when trunk moves underneath.
- **For isolation use `jj workspace add`, not `git worktree`** — a git worktree on a colocated repo
  is the split-brain colocation exists to avoid. The one sanctioned exception is a *read-only*
  worktree at an old commit to build historical code (e.g. the backtest baseline): copy
  `local.properties` in, `git worktree remove --force` after, never edit there.
- `jj commit` snapshots the **entire** working copy — don't touch repo files while a subagent is
  running, or your edits get swept into that subagent's commit. (`.superpowers/` is gitignored for
  this reason; keep it that way.) `jj op log` undoes jj mistakes.

## Architecture

Three modules. **`:core`** is Kotlin Multiplatform (android, jvm, iosArm64, iosSimulatorArm64) and
holds `data/`, `domain/`, `AppContainer`, `util/` (`Decimal.format`, `nowMs`), `platform/`
(`Logger`, `LocationProvider`) and the workout controller files in `ui/workout/`; it must never
depend on Compose and must keep compiling for iOS (`./gradlew :core:compileKotlinIosSimulatorArm64`).
`LocationProvider` is a `:core` platform interface consumed by `:core`'s `LocationResolver`
(`container.locationResolver`), so location resolution stays out of the UI layer. **`:ui`** is
Kotlin Multiplatform + Compose Multiplatform (android, iosArm64, iosSimulatorArm64) and holds the
whole UI: screens, ViewModels, navigation (type-safe `Routes.kt`, `object Route` +
`NavigationBackHandler` from `navigationevent-compose`), theme and vendored icons (`AppIcons`,
Apache-2.0). Its entry point is `App(container, platform)`; it must never import `android.*`,
`androidx.activity.*`, `androidx.core.*` or `java.*` outside `src/androidMain`, and must keep
compiling for iOS (`./gradlew :ui:compileKotlinIosSimulatorArm64`). ViewModels are plain
`ViewModel`s built through the `containerViewModel { container -> ... }` helper in `ui/App.kt`
(reading the `AppContainer` via `LocalAppContainer`) — there is no `application as
StochasticStrengthApp` anywhere. `UiPlatform` is the small per-platform surface `:ui` needs:
haptics, permissions (`Location`, `WorkoutInBackground`), `sendToBackground` (mid-set Back →
`moveTaskToBack`; a no-op on iOS, so the same swipe is simply swallowed there — the Home gesture is
the only way out mid-set), `versionName`, `buildNumber`, `dynamicColorScheme`.
**`:androidApp`** holds everything that must stay Android-only:
`MainActivity`, `StochasticStrengthApp`, `StravaCallbackActivity`, `DebugSeeder`, the notification
service/receiver, and the Android implementations (`TokenVault`, `StravaNotifier`,
`StravaCredentials`, `Logger`, `LocationProvider`, `UiPlatform`). Package
`io.github.fowles.stochastic_strength`; min SDK 33, target 36. **`iosApp/`** is an XcodeGen project
— `project.yml` is the source of truth; the generated `.xcodeproj`, `Info.plist`s and
entitlements are gitignored — with a thin SwiftUI shell (`StochasticStrengthApp.swift`: `@main`
App, `AppDelegate` calling `IosApp.shared.start(bridge:)`, `ComposeView` hosting
`IosApp.shared.mainViewController()`, and `SwiftBridgeImpl` wrapping `os.Logger` and
`ActivityKitPresenter`) whose `preBuildScripts` phase runs `:ui:embedAndSignAppleFrameworkForXcode`
to produce the static `StochasticStrengthKit` framework that `:ui` builds. All iOS platform logic
is Kotlin, in `:ui` `iosMain` (`io.github.fowles.stochastic_strength.ios`: `IosApp`,
`IosUiPlatform`, `IosLocationProvider`, `KeychainTokenVault`, `LoggingStravaNotifier`
(Strava on iOS is deferred, spec §6.25: connect/export do not work there yet),
`HealthWorkoutSession`, `HealthKitWorkout`, `WorkoutKeepAlive`, `Countdown`,
`RestAlarmCollector`, `UserNotificationsRestAlarm`, `LiveActivity`, `StartupReconcile`) — Swift
exists only where there is no ObjC API (`os.Logger`, ActivityKit, App Intents, the widget
extension), reached through the one `SwiftBridge` interface (`logInfo`/`logWarn` +
`liveActivities: LiveActivityPresenter`) Swift implements and passes to `IosApp.start`.
`IosApp.start` is the iOS twin of `StochasticStrengthApp.onCreate`: it builds the `AppContainer`
(database = `buildAppDatabase()` from `:core` `iosMain`, `iosMain` mirroring
`androidMain`'s own builder) and runs `container.start()` synchronously before
`mainViewController()` can be called. Build-time values (app version, Strava client id/secret)
reach this Kotlin as the generated `io.github.fowles.stochastic_strength.ios.IosBuildConfig`
object (`:ui:generateIosBuildConfig`, from `gradle.properties`); the single source of the app
version is `gradle.properties`'s `appVersionName`/`appVersionCode`, which `:androidApp` also reads.
No XML layouts, no DI framework:
`AppContainer` builds the process singletons (`database`, `workoutRepository`,
`derivedStateStore`, `backupManager`, `stravaExporter`, `workoutSessionBus`, `applicationScope`,
`locationResolver`) identically on every platform. `AppContainer.start()` is the startup handoff —
library seed → debug seed → `closeOrphanedSessions` → resumable session id — run **synchronously**
from `StochasticStrengthApp.onCreate`, followed by the backfill and an app-scope collector that
starts `WorkoutNotificationService` on each null→live `notificationState` transition. Shared code
uses `Decimal.format` (never `String.format`), `nowMs()` (never `System.currentTimeMillis()`),
kotlinx-datetime, kotlinx-serialization-json's tree API, and Ktor — never platform-only APIs.

**Keeping a workout alive on iOS.** `IosApp.start` first reconciles what a dead process left
(`StartupReconcile`: with a resumable session the recovered HealthKit session, the Live Activity and
a pending `rest-over` are adopted; without one they are discarded, ended and cancelled), then starts
three collectors on `WorkoutSessionBus`, all on `applicationScope` with `Dispatchers.Main`:
`WorkoutKeepAlive` (an `HKWorkoutSession` begun when the workout goes live, saved to Health on
`SessionEnd.Saved`, discarded on `SessionEnd.Discarded` — the running session is what keeps the
process alive when locked), `RestAlarmCollector` (one time-sensitive local notification, id
`rest-over`, scheduled on entering a rest and cancelled on leaving it; `ForegroundNotificationPolicy`
hides only it in the foreground) and `LiveActivityCollector` (a flat `LiveActivityContent` for
`SwiftBridge.liveActivities`; countdowns are end dates, and ticks within `COUNTDOWN_TOLERANCE_MS`
are the same countdown, so ActivityKit sees only real changes; it also ends the activity
unconditionally on `sessionEnded` — a no-op when nothing is showing — so a resumed session that
finishes before this collector subscribes still clears its leftover activity). Their decisions are
pure functions tested in `ui/src/iosTest`; the HealthKit/UserNotifications/ActivityKit glue is thin
and verified only in the Simulator — the unsigned Kotlin/Native test executable reaches no
entitlement-gated service. `WorkoutSessionBus.sessionEnded` (`Saved(startMs, endMs)` | `Discarded`,
emitted by `finishWorkout` and `discardWorkout`, `replay = 1` so a collector that subscribes late —
after the startup reconcile — still sees a resumed session's immediate finish) exists for iOS;
Android ignores it. `AppPermission.WorkoutInBackground` is
POST_NOTIFICATIONS on Android and notifications + Health on iOS. The Live Activity renders in the
`StochasticStrengthLiveActivity` widget extension (`iosApp/LiveActivity/`), which links no Kotlin:
`iosApp/Shared/` (`WorkoutActivityAttributes`, `WorkoutButtonIntent`) compiles into both targets and
each target has its own `WorkoutCommandSink` — the app's calls `IosApp.send(action:)` with a Kotlin
`LiveActivityButtons` id, the extension's is a no-op, since a `LiveActivityIntent` performs in the
app's process. **Known limit:** the controller lives in `WorkoutViewModel`, so after a process death
with a background relaunch no controller exists until the app is opened; Live Activity buttons
pressed then are dropped (the rest notification still fires, and opening the app resumes the session).

```
core/src/commonMain/.../
  data/           Room entities, DAOs, AppDatabase + migrations, seed data (ExerciseLibrary)
  domain/         WorkoutRepository, WorkoutPlanner, circuit structure, sequencing, formatting
  domain/belief/  per-exercise estimates: fold, pooling, prescriber, debug trace
  domain/policy/  PrescriptionPolicy + PolicyFacts (set-log rules on top of the estimate)
  domain/progression/  ReplayEngine, BeliefSessionStep, chart series
  domain/derived/ DerivedStateStore (in-memory projections)   domain/history/  highlights, quips
  domain/backup/  JSON export/import                          domain/strava/   OAuth + upload
  platform/       Logger, LocationProvider; ui/workout/  WorkoutState, WorkoutSessionController
core/src/{androidMain,jvmMain,iosMain}/.../data/  DatabaseTransaction.<platform>.kt (see below)
ui/src/commonMain/.../
  ui/<screen>/    composables + ViewModels; ui/components/ shared (CircuitChrome, pickers, charts)
  App.kt          App(container, platform) entry, LocalAppContainer, containerViewModel helper
  Routes.kt       type-safe navigation routes (object Route)
androidApp/src/main/.../
  MainActivity, StochasticStrengthApp, StravaCallbackActivity, DebugSeeder
  location/  notification/   GPS → KnownLocation; workout foreground service; UiPlatform impl
```

**Navigation** (`AppNavigation.kt`, type-safe `Route` destinations from `Routes.kt`): `Home →
Workout → Home`. The workout screen renders its own Done summary; `Route.Summary(sessionId)` is
reached from history. Home also leads to `Route.Workouts` / `Route.WorkoutEdit(id)`, history,
locations, exercises (→ `Route.Exercise(id)` → `Route.DebugCoefficient(exerciseId)`), about.

**Compose stability**: `ui/compose-stability.conf` declares Kotlin's collection interfaces
stable, plus `:core` model types (which can't carry `@Immutable` — `:core` isn't compiled by the
Compose compiler) by package (`data.model.*`, `domain.model.*`, and other data-only types listed
individually). Skippability is a **compile-time** property: read
`"ui/build/compose_reports/Stochastic Strength:ui-composables.txt"` after a build (a parameter
with no `stable` prefix blocks skipping; quote the path — it has a space and a colon). Never write
a runtime recomposition test. Every `:ui` compile, Android or iOS, overwrites that same report, so
`compileAndroidMain` must be the last `:ui` compile before reading it, and a later
`compileDebugAndroidTestKotlin` overwrites it with its own (empty) one — regenerate with
`./gradlew :ui:compileAndroidMain --rerun-tasks` after running instrumented tests, before reading.

### Workout session

`WorkoutState` (sealed) is owned by `WorkoutSessionController`; `WorkoutViewModel` delegates.

```
Loading → PlanPreview → ActiveSet ⇄ Resting → Done
```

- **Position is derived, never stored.** `ActiveSet`/`Resting` carry `done` (completed working
  sets per exercise id); `WorkoutSequence.next(plan.exercises, done)` is the single rule for what
  comes next (controller, notification, rest screen). An exercise id appears at most once in a plan.
- Warmups are a sub-state of `ActiveSet` (`warmupSetIndex`), entered only at an exercise's first
  set. A 90 s rest (`DurationCalculator.REST_SECONDS`) follows every set.
- **Staged rests**: swap, adjust weight, end exercise, stop, and warmups-done pass through
  `Resting(staged = StagedAction(undoTarget, commitTarget))`. Undo restores `undoTarget`; the
  commit applies the state **first**, then persists side effects (`persistSwap`).
- HURT ends the exercise (it drops out of remaining circuit rounds). A mid-exercise swap gives the
  replacement only the remaining sets. In-session removal (`withoutRow`) must **not** renumber
  circuit ids — logged rows already carry them — so a lone tagged row is legal mid-session.
- Preview edits that suspend go through `applyPreviewDelta` (a non-suspend transform over the
  *live* state); never write back a snapshot taken before a suspend. Taps that write before moving
  state go through `launchOnce`.
- Ending the workout sets `endTime`, shows `Done`, and runs `repository.finishSession()` (replay)
  itself; the Done button only waits for that and navigates.
- **End workout…** (the set ⋮ item) opens a Save/Discard dialog. Save is the old Stop: it stages a
  rest (undo restores `ActiveSet`) and commits into `Done` like any other staged action. Discard
  runs `deleteSession` — History's delete path — directly, no staged rest; it keeps HURT and
  location-exclusion side effects (only the session and its sets go).
- **Resume after process death.** The controller keeps its committed plan on disk
  (`session_plan` / `session_plan_row`, written through one latest-wins writer in `setState`; a
  staged rest stores its `undoTarget`) so a killed process can be reconstructed, not just closed.
  `WorkoutRepository.closeOrphanedSessions()` still runs **synchronously**, inside
  `AppContainer.start()`, called from `StochasticStrengthApp.onCreate` ahead of the startup replay
  (an open session exists only under
  a live controller, or is the one session startup chose to resume, so closing before any UI can
  exist is what keeps this from racing a session the user has just started) — but now the newest
  open session is left open and returned instead
  of closed when it has a stored plan and its last activity is within the 12 h resume window; every
  other orphan closes exactly as before (plan dropped, `endTime` = latest set's `completedAt` or
  `startTime`, empty sessions deleted). The app then opens straight into the returned session and
  `WorkoutSessionController.resumeSession` rebuilds it: `done` per exercise is its logged-set count,
  or `sets` for a row stored `ended`; if the last logged set's rest hasn't elapsed the controller
  restarts `Resting` with the time left, otherwise it derives `ActiveSet` from `done` or finishes
  the session at that last set's time (the process died mid-rest, possibly hours ago — the workout
  ended there, not at this relaunch). Plan writes are skipped once a session is closed or gone (the
  writer can land after `closeSession`/`deleteSession`). Auto-navigation into the resumed workout
  is skipped when the restored back stack is already on the workout screen. A destructive backup
  import clears the plan tables; `loadSessionPlan` returns null for a closed session.

### Plans, saved workouts, circuits

- Rows carry `sets` (1–10) and a nullable `circuitId`; **adjacent** rows sharing an id are a
  circuit done round-robin. Storage, `WorkoutPlan.exercises` and ViewModel state stay flat; logic
  reads `CircuitStructure.blocks` (a solo row is a block of one; `rounds` = largest member `sets`;
  `Block.roundsDone` is the late-joiner rule). Never branch on `circuitId != null`.
- `CircuitEdits` (link / unlink / moveBlock / remove / setRounds) is the shared editing vocabulary
  for the editor and the plan preview. Link nodes toggle membership; drags move whole blocks.
  Circuits may be uneven (`saveSessionAsWorkout` saves each member at the rounds it got); the
  round chip shows the block maximum and `setRounds` re-levels the block.
- The shared row is `ui/components/CircuitChrome.kt` (`ExerciseRowScaffold`, `LinkNodeHost`,
  `ValueStepper`, `keyedBlocks`); reordering uses `sh.calvin.reorderable`. `CircuitBlockList` is
  the one list both the editor and the plan preview render: it owns the reorder state, the
  block-per-item structure, the drag elevation and the link-node wiring, and each screen supplies
  only its row body. A swiped row reports its live offset back through `SwipeOffsetRelay` so its
  link node follows it; the two screens' swipe *meanings* (preview: reveal the reason row; editor:
  remove) stay in the row body.
- `PlannedExercise.repsPinned` / `weightPinned` mark user-set values. `WorkoutPlanner.reprice`
  (private `withWeight`) is the **single pricing rule** and the only place that honours pins: a
  pinned weight bypasses `PrescriptionPolicy` and nothing reprices it; the rep-range slider
  reprices only unpinned reps. The UI shows the live suggestion beside a differing pin
  (`SuggestionNote`). Stepper taps move whole grid increments via `WeightFormatter.step`
  (2.5 kg / 5 lb); `clampToGrid` is the floor rule.
- `WorkoutPlanner.planExplicit` prices user-chosen rows: they bypass the rested-muscle and
  location filters, are flagged in the UI and never dropped, and raw stored values are clamped
  there (imports are not sanitized on write). The controller tracks which ids are explicit; rows
  carry no origin flag. The exercise-count slider is a **minimum** (restock on swipe-away only
  below `targetCount`); lowering it trims only *plain* rows — never explicit, pinned or circuit
  members — latest first, so a plan may sit above `targetCount`.
- `saved_workout` / `saved_workout_exercise` hold user-authored workouts with optional per-row
  `reps` and literal `weight` (kg, never progresses). An unnamed workout is stored with an empty
  name and shown under a derived one (`SavedWorkoutNaming`). The editor saves only on Done (back
  discards, with a confirm); a new workout (`NEW_WORKOUT_ID`) is inserted on its first non-empty
  save and the editor never deletes a row. Off-session suggestions come from
  `WorkoutRepository.rowSuggester()`. Every edit snapshots name/entries/dirty **and the persisted
  id** to a `SavedStateHandle`; after process death the editor restores from that snapshot instead
  of the stored row, and saves back onto the id it already wrote (or it would insert a duplicate).
  **Android only**: Compose Multiplatform persists neither the `SavedStateHandle` nor the back
  stack across process death on iOS, so a killed-and-relaunched iOS session reopens at Home with
  the edit lost (the workout session itself still resumes — that's DB-backed). Accepted as-is
  (2026-09-25): iOS users expect a killed app to start fresh.
- `workout_sets.circuitId` records a finished session's structure (summary, Strava description,
  save-as-workout); `setNumber` stays per-exercise and dense.
- **Starting a workout follows a routine when one is evident**, otherwise it is random.
  `WorkoutRoutine` labels each recent session by the *set of exercise ids it logged*, matched
  against a saved workout's — sessions store no origin, so this reads history that predates the
  feature and an edited session simply reads as unlabeled. The smallest period 1..3 whose last two
  cycles agree wins, and must contain one real repeat: `AA`→A, `ABA`→B, `ABCA`→B, but `AB`→random.
  An unlabeled session ends the run. `initializeSession` returns the workout it opened with (the
  ViewModel announces it in the existing snackbar) and **skips `adjustExerciseCount`** — the count
  slider is a minimum for a generated plan, not a licence to pad what the user wrote down. The ⋮
  menu's "Randomize me!" (`randomizeWorkout`) opts back out: fresh generation, `explicitIds`
  cleared, rep range and target kept.
- Location: `LocationService` resolves GPS to the nearest `KnownLocation`; `buildPlanner` filters
  out that location's `LocationExcludedExercise` rows (none when unknown). Excluded siblings still
  vote in pooling, so a prescription never depends on where the user stands.

### Progression (belief stack + policy)

Each loaded exercise has a `Belief` — `bestGuessLn` (ln of fresh 1RM, kg), `uncertainty`
(ln-units²), `updatedAt`. These are **estimates, not measurements**. All progression state is
derived: `DerivedStateStore` (in memory) holds beliefs, `MuscleGroupStrength`, `baseline_history`
and `coefficient_history`, rebuilt from scratch by `WorkoutRepository.replayDerivedState()`
(`ReplayEngine` → `BeliefSessionStep`, idempotent) on app start, finish, session delete and
import. Fitted constants live in `BeliefConfig` (in `Belief.kt`), each labeled
`semantic`/`fitted`/`flat`, and are pinned by the backtest gate.

Per session, `BeliefSessionStep.step`:
1. **Pre-fold pooling** (`BeliefPooling.effective`) — the held-out state for scoring and the cold
   prior for first-time exercises.
2. **Fold** (`BeliefFold.foldSession`): age uncertainty by idle days, then fold each set in id
   order. A set implies a ln-1RM interval (`SetIntervals`: rep-max formula + feedback bucket),
   shifted by `fatiguePerSetEstimate·(rank−1)` where rank is **per exercise** (unaffected by
   circuit interleaving). Inside the interval confirms (uncertainty shrinks); outside takes one
   step toward the violated boundary. `HURT`/feedback-less sets carry no interval but count toward
   rank; zero-coefficient exercises are skipped. The fold is local.
3. **Post-fold pooling**: each exercise votes `bestGuessLn − ln(coef)`, weighted
   `1/(uncertainty + crossLiftIndependenceEstimate²)`; the effective estimate blends own with the
   leave-one-out sibling prediction. Never mutates stored beliefs. Consumers (trace, charts) read
   the result's breakdown (`own`/`sibling`/`siblingShare`/`voterWeight`) — never re-derive it.

Cold-start seeds are synthesized live during replay (`ExerciseSeedExpansion`): each per-muscle
`BaselineOverride` (only migration/import write these; otherwise `StartingWeights` for the user's
sex/level) × the *current* `ExerciseCoefficients`. A new coefficient table needs no migration.

**Prescription** = estimator → prescriber → policy:
- `BeliefPrescriber.targetE1rm` backs off `cautionMargin` standard deviations (≈ 70%
  `targetSuccessChance`).
- `PrescriptionPolicy.prescribe`: HURT backoff (15%/event, 14-day half-life, floor 0.6,
  muscle-level) → grid round + overload nudge (+1 increment when the last feedback session was all
  RIR ≥ 2) → **demonstrated-capacity cap** on the rounded weight (a failed weight can't be
  re-prescribed for 28 days). `COOLDOWN_MS` (2 days) is the planner's rested-muscle filter.
  Policy is plain set-log arithmetic (`PolicyFacts`, over a **time window** `FACTS_WINDOW_MS`,
  never a row count) with `semantic` constants, invisible to the backtest.
- 1RM formula: https://arxiv.org/pdf/2603.17495 (`DefaultProgressionEngine`).
- The debug trace (`PrescriptionTraceBuilder`) and the planner share
  `WorkoutRepository.prescriptionContext`; display code reports `Prescription` fields and never
  re-implements pipeline math.

`ExerciseCoefficients.byName` is a baked artifact (`guess^0.75`; anchors 1.0 and 0.0 unchanged).
The guesses and compression live in the **test tree** (`CoefficientGuesses`,
`CoefficientCompression`); `ExerciseCoefficientsTest` guards exact equality. Re-fitting means
re-baking the table.

The backtest (`core/src/jvmTest/.../backtest/`, real history in
`core/src/jvmTest/resources/backtest/history.json`, gitignored) replays through the same
`BeliefSessionStep`. `BeliefScoreTest` pins the held-out score; `BeliefPolicyBacktestTest`
certifies the failed-weight invariant. Fold/pooling/config changes must keep the gate green;
**re-baselining is a human decision**.

### Database

Room, version 22, schemas exported to `core/schemas/`. The app has real users: every version bump
gets a `Migration` in `AppDatabase.Companion` plus a `MigrationNToMTest`; there is no destructive
fallback of any kind (a failed open must crash, never reset). Migrations override only
`migrate(connection: SQLiteConnection)`; `AppDatabase.ALL_MIGRATIONS` is the one list, used by both
the builder and the migration tests. Android keeps Room's SupportSQLite path (no bundled driver);
JVM tests and iOS use `BundledSQLiteDriver`. The `transaction {}` helper is `expect`/`actual`:
`withTransaction` on Android, `useWriterConnection { immediateTransaction { ... } }` on JVM/iOS. No
foreign keys or unique constraints: integrity lives in `WorkoutRepository` transactions. Backup
accepts `MIN_DB_VERSION..DB_VERSION` and defaults missing keys; additive import matches exercises
and locations by name, and skips a session whose `startTime` already exists locally (`startTime`
alone is the identity — an open session in an old backup is the same session as its closed local
twin).

`espresso-core` is pinned in `:ui`'s `androidDeviceTest` dependencies although nothing imports it:
compose ui-test's transitive version crashes on current API levels.
