# iPhone app via KMP — sub-project 2: UI to Compose Multiplatform (Android only)

Status: approved design, 2026-09-24. Program decisions and sub-project 1 are in
`2026-09-24-ios-kmp-core-design.md`; this document specifies sub-project 2 only.

## Goal and done-ness

Move every screen, ViewModel, the navigation graph and the theme out of `:androidApp` into a new
Kotlin Multiplatform `:ui` module built on Compose Multiplatform. Android looks and behaves exactly
as before. **iOS proof is a compile gate only**: `:ui:compileKotlinIosSimulatorArm64` passes from the
move onward; no Xcode project, no iOS rendering (that is sub-project 3's first job).

## 1. Modules and what moves

```
:core        unchanged, plus LocationResolver and AppContainer.start() (below)
:ui          NEW — KMP (android, iosArm64, iosSimulatorArm64) + Compose Multiplatform.
             All of ui/: screens, ViewModels, AppNavigation, theme (typography + fixed fallback
             palette), components, vendored icons. Entry point:
               @Composable fun App(container: AppContainer, platform: UiPlatform)
:androidApp  MainActivity (setContent { App(container, AndroidUiPlatform(...)) }),
             StochasticStrengthApp, WorkoutNotificationService + WorkoutCommandReceiver,
             StravaCallbackActivity, DebugSeeder, Android implementations (Tink, Logger,
             StravaNotifier, UiPlatform pieces)
```

Packages stay `io.github.fowles.stochastic_strength.*`, so `compose-stability.conf` entries and test
names keep resolving.

Three pieces of Android code leave the ViewModels outright rather than hiding behind a seam:

1. **Startup handoff → `AppContainer.start()`** (a sub-project 1 carry-forward). Exercise-library
   seeding, `closeOrphanedSessions()` and the resumable-session id move into `:core`;
   `hasResumableSession` / `takeResumableSessionId()` live on the container.
   `StochasticStrengthApp.onCreate` calls `container.start()` inside its existing `runBlocking`,
   then `DebugSeeder`, then `launchDerivedStateBackfill()` — the same order as today. iOS will call
   the same `start()`.
2. **Location matching → `:core` `LocationResolver`.** The 100 m haversine match against
   `KnownLocation`s, the placeholder-named insert for an unknown fix, and the background rename after
   reverse geocoding become common code over a thin `LocationProvider` interface
   (`suspend fun currentCoords(): Pair<Double, Double>?`,
   `suspend fun reverseGeocode(lat: Double, lng: Double): String?`). The existing timeouts (5 s fix,
   15 s geocode) move with it; `"%.4f, %.4f".format` becomes `Decimal.format`. Behavior is
   unchanged: location never blocks workout start, and a denied permission reads as "unavailable".
3. **Foreground-service start leaves `WorkoutViewModel`.** `:androidApp` collects
   `workoutSessionBus.notificationState` in the application scope and starts
   `WorkoutNotificationService` on each null → non-null transition — the trigger the ViewModel uses
   today. `:ui` needs no live-surface seam; iOS will hang HealthKit and the Live Activity off the
   same bus in sub-project 3.

`AppContainer` reaches composables through a `LocalAppContainer` composition local provided by
`App`. `:ui` imports no `android.*` outside `androidMain`.

## 2. The `UiPlatform` seam

```kotlin
// :ui commonMain
class UiPlatform(
    val locationProvider: LocationProvider,   // :core interface, consumed by LocationResolver
    val haptics: Haptics,                     // restOver()
    val permissions: PermissionRequester,
    val dynamicColorScheme: @Composable (dark: Boolean) -> ColorScheme? = { null },
)

interface Haptics { fun restOver() }

interface PermissionRequester {
    /** A launcher; [then] runs once the host is resumed, whatever the answer. */
    @Composable fun rememberRequest(permission: AppPermission, then: () -> Unit): () -> Unit
}
enum class AppPermission { Location, Notifications }
```

Android implementations wrap today's code unchanged:

- `LocationProvider`: fused-location `lastLocation` + `Geocoder` (including the address-to-name rule).
- `Haptics.restOver()`: the existing four-thud `VibrationEffect` composition. It is passed to
  `WorkoutSessionController` as `onVibrate`; the controller doesn't change.
- `PermissionRequester`: `checkSelfPermission` + `rememberLauncherForActivityResult(RequestPermission)`
  + `rememberResumedAction`. The Home screen requests Location before starting a workout, and the
  workout screen requests Notifications on PlanPreview, exactly as today.
- `dynamicColorScheme`: `dynamicLight/DarkColorScheme`. `StochasticStrengthTheme` (now in `:ui`)
  uses `platform.dynamicColorScheme(dark) ?: fixedPalette(dark)`; the fixed palette is what iOS will
  show.

These are replaced by common code, with no seam:

| Today | Becomes |
|---|---|
| `Intent(ACTION_VIEW)`: YouTube card, About/GitHub, Strava auth URL (Workout, Summary) | `LocalUriHandler.openUri` |
| SAF `CreateDocument` / `OpenDocument` + `contentResolver` streams (History backup) | FileKit save/pick launchers; the ViewModel takes a `PlatformFile` and reads/writes bytes through one byte-level function. Filename `stochastic-strength-backup.json` and MIME `application/json` unchanged |
| `androidx.activity.compose.BackHandler` (workout mid-set, editor discard confirm) | Compose Multiplatform common `BackHandler` (on iOS it intercepts the back-swipe; verify in sub-project 3) |
| `android.util.Log` in `SavedWorkoutEditViewModel`, `WorkoutViewModel`, `StravaExportController` | the container's `Logger` |
| `SavedStateHandle` in the saved-workout editor (strings, a Long, a Boolean) | the same API from JetBrains lifecycle, via `createSavedStateHandle()` in the initializer; the stored values are already primitives or JSON strings |
| `LocalLifecycleOwner` / `withResumed` (`rememberResumedAction`, `navigateIfResumed`) | the same API, common in JetBrains lifecycle |

`StravaCallbackActivity` (the OAuth deep link) stays in `:androidApp`; iOS OAuth is sub-project 3.

## 3. Libraries, navigation, ViewModels

Latest stable only, matched to what Android resolves today:

| | Now | After |
|---|---|---|
| Compose | androidx BOM 2026.09.00 (ui 1.12.1, material3 1.4.0) | CMP plugin 1.12.1 + `org.jetbrains.compose.material3:material3` 1.9.0; on Android these resolve to the same androidx ui 1.12.1 / material3 1.4.0 |
| Lifecycle / ViewModel / SavedState | androidx 2.11.0 | `org.jetbrains.androidx.lifecycle:*` 2.11.0, `org.jetbrains.androidx.savedstate` 1.4.0 |
| Navigation | androidx `navigation-compose` 2.10.1, string routes | `org.jetbrains.androidx.navigation:navigation-compose` 2.9.2, type-safe routes |
| Vico | `com.patrykandpatrick.vico:compose-m3` 3.2.3 | unchanged (already multiplatform, same packages) |
| Reorderable | `sh.calvin.reorderable:reorderable` 3.1.0 | unchanged (publishes iOS targets) |
| Icons | `material-icons-core` + `-extended` | dropped; the ~19 icons used are vendored as `ImageVector` sources in `ui/icons/` (Apache-2.0 path data) |
| File pickers | SAF | `io.github.vinceglb:filekit-dialogs-compose` 0.16.0 |

**Accepted: navigation on Android goes from androidx 2.10.1 down to the 2.9.7 that JetBrains 2.9.2
maps to.** 2.10 is beta on the JetBrains side and the app uses nothing added in 2.10. Bump when
JetBrains 2.10 is stable.

**Routes** become `@Serializable` types: `Home`, `About`, `History`, `Workouts`, `WorkoutEdit(id)`,
`Locations`, `Location(id)`, `Exercises`, `Exercise(id)`, `DebugCoefficient(exerciseId)`, `Workout`,
`Summary(sessionId)`. `navigateIfResumed` / `popBackStackIfResumed` keep the resumed-only rule; the
workout-done navigation stays a plain `navigate` (it arrives from a channel, not a tap). The
resume auto-jump keeps its `rememberSaveable` guard and becomes
`currentDestination?.hasRoute<Workout>() != true`.

**ViewModels** extend plain `ViewModel` and take what they use in the constructor (`container`,
plus a route id and/or `platform` where needed). Screens create them with
`viewModel { XViewModel(container, …) }`, which deletes the hand-written `ViewModelProvider.Factory`
companions.

**Build.** `:ui` uses `com.android.kotlin.multiplatform.library` like `:core`, plus the
`org.jetbrains.compose`, Kotlin compose-compiler and kotlinx-serialization plugins.
`compose-stability.conf` moves to `:ui`, and the compiler report is read from
`ui/build/compose_reports/`. `:androidApp` depends on `:ui` and drops every Compose, navigation and
icon dependency it no longer uses directly. `espresso-core` stays pinned in whichever module runs
Compose instrumented tests.

## 4. Tests

| Tests | Home |
|---|---|
| Pure logic: `ChartRangeTest`, `KeyedBlocksTest`, `RowPlaceTest`, `LinkNodeDescriptionTest`, `ChartMarkerLabelTest`, `DebugLineChartTimezoneTest`, `ExerciseChartGroupingTest`, `ExerciseChartSeriesTest` | `:ui` `commonTest` (runs as an Android host test; `iosSimulatorArm64Test` comes free) |
| Compose UI: `CircuitBlockListCustomActionsTest`, `EntryRowCustomActionsTest`, `ExercisePreviewRowCustomActionsTest`, `PlanPreviewContentTest`, `EndWorkoutDialogTest`, `ExerciseProgressionChartTest` (+ `SemanticsTestUtils`) | a shared `uiTest` source set written against common `androidx.compose.ui.test.v2.runComposeUiTest`; `androidDeviceTest` depends on it and runs it on the emulator. Sub-project 3 can wire `iosSimulatorArm64Test` to it |
| Room-backed ViewModel tests: `SavedWorkoutsViewModelsTest`, `ExerciseCoefficientDetailViewModelTest`, `HistoryDeleteTest`; plus `ResumedActionTest` | `:ui` `androidDeviceTest` |
| `StravaTokenStoreTest` (Tink) | stays in `:androidApp` |

No `:ui` JVM/desktop target: common Compose UI tests can't run on the local Android JVM, and we
decided not to add a third target for speed. The TalkBack tests keep running against real Android
semantics.

**New tests:**
- `:core` jvmTest `LocationResolverTest`: known location within 100 m, nearest of several, unknown
  → placeholder insert then rename, geocode `null`/timeout keeps the placeholder, no fix → unavailable.
- `:core` jvmTest `AppContainerStartTest`: seeds, sorts orphans, and hands out the resumable id exactly once.
- `:ui` androidDeviceTest: backup export → import round trip through the byte-level function the
  FileKit path calls.

## 5. Order of work and gates

Each step is one or more commits, and Android works after every one.

1. **Seams and swaps in place, still inside `:androidApp`**, one at a time:
   - `AppContainer.start()`
   - `LocationResolver` into `:core` (+ `LocationProvider` interface)
   - service start out of `WorkoutViewModel`
   - `Logger` in UI code
   - `LocalUriHandler`
   - common `BackHandler`
   - vendored icons, icon dependencies dropped
   - FileKit
   - `UiPlatform` + Android implementations (haptics, permissions, location, dynamic color)
   - ViewModels onto `viewModel {}` initializers + `LocalAppContainer`
   - type-safe routes
2. **Create `:ui` and move `ui/` into it** on the JetBrains artifacts, with `compose-stability.conf`.
   From here on `:ui` compiles for `iosSimulatorArm64`; an iOS `actual` is added only if a library
   forces one, and then as a stub.
3. **Port the tests** to the layout in §4.
4. **Update CLAUDE.md**: module layout, `:ui` test commands, compose report path, the `UiPlatform`
   rule, the startup handoff living in `AppContainer.start()`.

**Gates at every step:** all unit and instrumented suites green; `BeliefScoreTest` unchanged; the
compose compiler report's skippable set unchanged, diffed against a report captured before step 1;
from step 2, `./gradlew :ui:compileKotlinIosSimulatorArm64` passes.

**Final emulator pass:**
- Visual parity: dynamic color and every vendored icon.
- Start a workout: location prompt, known location resolves; at a new spot a placeholder name is
  then replaced by the geocoded one.
- The notification prompt appears on plan preview, and the foreground notification starts.
- The rest-over vibration fires.
- Back is blocked mid-set; the editor's discard confirm still shows on back.
- Backup export, then destructive import and additive import.
- The YouTube link opens; the Strava connect round trip completes.
- Kill mid-rest → resumes into the rest.
- Saved-workout editor survives process death with its unsaved edits.

**Main risk:** build wiring (the CMP plugin with AGP 9's KMP library plugin, and the `uiTest`
source-set plumbing), not behavior. On Android the CMP artifacts resolve to the same androidx
binaries shipped today, which is why every behavioral change happens in step 1, before the build
changes.

## Out of scope

Any Swift or Xcode project, rendering on iOS, iOS implementations of `UiPlatform`/`LocationProvider`,
HealthKit, Live Activity, iOS OAuth, library upgrades beyond those listed (Vico 3.3.x, reorderable),
Navigation 3, and distribution.

## 6. Amendments found while planning (2026-09-24)

These supersede the sections above where they conflict.

1. **The UI still uses JVM-only APIs**, which the spec missed: `java.time` / `SimpleDateFormat` /
   `DateTimeFormatter` (history calendar and months, exercise charts, `formatDateTime`, debug
   chart), `"%…".format` (location placeholder, `CrossTuningBars`, history durations) and
   `System.currentTimeMillis()` / `System.nanoTime()`. They get the sub-project 1 treatment in place
   before the move: kotlinx-datetime, `Decimal.format`, `nowMs()`, `Random.Default`. Month and
   weekday names become English (`MonthNames.ENGLISH_*`, a fixed narrow weekday list), where they
   used to follow the device locale. That's consistent with the English-only decision from sub-project 1.
2. **`LocationProvider` belongs to `AppContainer`, not `UiPlatform`.** Its only consumer is the
   `:core` `LocationResolver`, which the container builds (`container.locationResolver`). `UiPlatform`
   keeps `haptics`, `permissions` and `dynamicColorScheme`.
3. **The debug seeder goes through the container.** `HomeViewModel` calls `DebugSeeder` after
   profile setup, and startup calls it too. `AppContainer` takes a
   `debugSeeder: suspend (AppDatabase, WorkoutRepository) -> Unit` (default no-op); `start()` runs
   it, and `HomeViewModel` calls `container.seedDebugData()`. The build-variant `DebugSeeder` objects
   stay in `:androidApp`.
4. **Test inventory corrected.** `PlanPreviewContentTest`, `ExerciseProgressionChartTest` and
   `ExerciseCoefficientDetailViewModelTest` are pure JVM tests today, so they go to `commonTest`. The
   Compose UI tests are `CircuitBlockListCustomActionsTest`, `EntryRowCustomActionsTest`,
   `ExercisePreviewRowCustomActionsTest`, `EndWorkoutDialogTest` and `ResumedActionTest`. The
   Room-backed ViewModel tests are `SavedWorkoutsViewModelsTest` and `HistoryDeleteTest`.
5. **The `org.jetbrains.compose` Gradle plugin is not applied yet.** `:ui` uses explicit
   `org.jetbrains.compose.*` coordinates plus the Kotlin compose-compiler plugin. The JetBrains
   plugin's extras (resources, iOS framework packaging) are sub-project 3's concern.
