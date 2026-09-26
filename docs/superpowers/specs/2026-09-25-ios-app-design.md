# iPhone app via KMP — sub-project 3: the iOS app (Simulator first)

Status: approved design, 2026-09-25. Program decisions are in `2026-09-24-ios-kmp-core-design.md`;
sub-project 2 (the shared `:ui`) is in `2026-09-24-ios-kmp-ui-design.md`. This document specifies
sub-project 3 only.

## Goal and done-ness

Make the shared app run on iOS in the Simulator with the full v1 feature scope: persistence and
resume, location-aware plans, background rest timer, Live Activity, Apple Health, Strava export and
backup. **No Apple Developer account:** nothing may depend on signing or a provisioning profile; the
build signs "to run locally" and entitlements are embedded for the Simulator only. Device, signing and
TestFlight are sub-project 4. Min iOS 26, iPhone only, portrait (as Android).

**One spec, three plans**, executed in order, each ending in a Simulator-verified state:

- **3a** — app shell, persistence, `UiPlatform`, location, Keychain, Logger: the whole app usable
  offline in the Simulator.
- **3b** — HealthKit keep-alive + recovery, scheduled rest notification, Live Activity with buttons.
  Opens with a throwaway spike.
- **3c** — Strava OAuth + notifier, backup verification.

## 1. Architecture and the Swift↔Kotlin boundary

**Kotlin owns the app; Swift is a thin shell.** Platform implementations are Kotlin (`:ui`
`iosMain`) by default; Swift only where Apple has no ObjC API (app entry, `os.Logger`, ActivityKit,
App Intents, the widget extension).

```
iosApp/                       XcodeGen project.yml → StochasticStrength.xcodeproj (gitignored)
  App/        (Swift)         @main SwiftUI App hosting IosApp.mainViewController();
                              onOpenURL → IosApp.handleUrl; SwiftBridgeImpl (os.Logger,
                              LiveActivityPresenter over ActivityKit); App Intents → IosApp.send(cmd)
  LiveActivity/ (Swift ext)   widget extension: ActivityConfiguration UI only, links no Kotlin.
                              WorkoutActivityAttributes.swift is compiled into both targets
:ui iosMain   (Kotlin)        IosApp: builds AppContainer, runs start() at launch,
                              mainViewController() = ComposeUIViewController { App(container, IosUiPlatform) };
                              IosUiPlatform, IosLocationProvider, KeychainTokenVault, IosStravaNotifier,
                              RestAlarmCollector, WorkoutKeepAlive (HealthKit), LiveActivityCollector
```

- **Project:** XcodeGen (`brew install xcodegen`). `iosApp/project.yml` declares targets, Info.plist
  keys, entitlements, URL scheme and the Gradle build phase; the generated `.xcodeproj` is gitignored.
- **Framework:** a static framework built from `:ui` (which carries `:core` via `api`), produced by a
  pre-build script phase running `embedAndSignAppleFrameworkForXcode`. No CocoaPods/SPM. The
  `org.jetbrains.compose` Gradle plugin is added only if the first build shows packaging needs it.
- **One Kotlin interface crosses into Swift:**
  `SwiftBridge { val logger: Logger; val liveActivities: LiveActivityPresenter }`, implemented in
  Swift and passed to `IosApp.start(bridge)`. `LiveActivityPresenter { update(content); end() }`
  takes a flat `LiveActivityContent` (kind, title, subtitle, rest end date, which buttons) — Swift
  never sees the sealed `WorkoutNotificationState`.
- **Startup mirrors Android:** `application(didFinishLaunching)` → `IosApp.start(bridge)`: build the
  container (DB `Application Support/stochastic_strength.db`, `BundledSQLiteDriver`), run
  `container.start()` synchronously (`runBlocking`), reconcile platform leftovers (§3), start the bus
  collectors.
- **Build-time values:** a Gradle task generates an `iosMain` Kotlin source with the Strava client
  id/secret from gradle properties (Android's `BuildConfig` equivalent; empty when unset). The app
  version moves to `gradle.properties` as the single source: `:androidApp` reads it; a Gradle task
  writes `iosApp/Version.xcconfig`, which `project.yml` uses for `MARKETING_VERSION` /
  `CURRENT_PROJECT_VERSION`.

## 2. Sub-project 3a — app running in the Simulator

Order of work (each step one or more commits; Android green after every one):

1. **`Logger.warn`.** `Logger` stops being a `fun interface`:
   `info(tag, message)` + `warn(tag, message, throwable: Throwable? = null)`. Android:
   `Log.w(tag, msg, t)`. Call sites that were `Log.e`/`Log.w` before the port go back to `warn`. iOS
   (Swift `os.Logger`): `info` → `.info`, `warn` → `.error` with `throwable.stackTraceToString()`
   appended.
2. **XcodeGen skeleton + first render.** App target (iOS 26, iPhone, portrait), Gradle framework
   phase, `ComposeUIViewController` showing `App(...)`. First, because build wiring is the risk.
3. **Real container:** iOS database builder, `start()` at launch; `KeychainTokenVault`
   (`kSecClassGenericPassword`, one item holding the three token fields as JSON); a `StravaNotifier`
   that only logs (replaced in 3c).
4. **`IosUiPlatform`:**
   - `haptics.restOver()` — `UINotificationFeedbackGenerator` `.warning`, created per call; holds no
     view controller.
   - `permissions` — Location: `CLLocationManager.requestWhenInUseAuthorization`; the background
     permission: see §3. `then` runs on the delegate/completion answer.
   - `sendToBackground` — no-op (iOS has no public API).
   - `versionName` / `buildNumber` — from the bundle.
   - `dynamicColorScheme` — default null → the fixed palette.
5. **`IosLocationProvider`:** `CLLocationManager.requestLocation` in `suspendCancellableCoroutine`;
   `CLGeocoder.reverseGeocodeLocation` with Android's name rule (thoroughfare, else locality).
   `LocationResolver`'s existing timeouts bound both.
6. **iOS UI tests:** `iosSimulatorArm64Test` `dependsOn(uiTest)`. It already reaches `commonTest`
   through `iosTest` — the same shape as `androidDeviceTest` — so `uiTest` never depends on
   `commonTest`. If `runComposeUiTest` cannot run under the K/N simulator test runner, record that
   and keep `uiTest` Android-only.

**Back-swipe.** CMP's iOS back gesture feeds `NavigationBackHandler`. Mid-set the handler is enabled
and `sendToBackground` is a no-op, so the swipe is swallowed: blocked, where Android backgrounds; the
Home gesture is the way out. The editor's discard confirm works unchanged. If CMP's iOS back gesture
is off by default, 3a enables it in the `ComposeUIViewController` configuration.

**Tests (`iosSimulatorArm64Test`):** `IosDatabaseTest` (container on a temp-dir file DB, `start()`
seeds and hands out the resumable id, reopen works); `KeychainTokenVaultTest` (save/load/clear;
verifies the Simulator keychain works unsigned). Android: a `Logger.warn` severity test.

**3a Simulator pass:** first launch seeds the library; start a workout → location prompt, known
location matches; full workout → Done; History and charts render; mid-set back-swipe is blocked;
kill from Xcode mid-rest → relaunch lands in the rest; the saved-workout editor survives process
death with its edits; the background-permission prompt appears on plan preview.

## 3. Sub-project 3b — keeping a workout alive

**Spike first** (throwaway, in a `jj workspace`, deleted after; answers recorded as amendments here):

1. An unsigned Simulator build with HealthKit, App Group and time-sensitive-notification
   entitlements runs, and HealthKit authorization appears.
2. The background-mode key an iPhone `HKWorkoutSession` needs (expected
   `UIBackgroundModes: workout-processing`).
3. `.traditionalStrengthTraining` starts on iPhone.
4. `HKLiveWorkoutBuilder.discardWorkout()` exists and works on iPhone.
5. The iOS crash-recovery entry point (`recoverActiveWorkoutSession` at launch, or otherwise).
6. The iOS 26 HealthKit symbols are visible in Kotlin/Native's `platform.HealthKit`.
7. The `delay(1000)` rest countdown keeps ticking with the Simulator locked while a session runs.

Fallbacks: a "no" on 6 moves only `WorkoutKeepAlive` behind `SwiftBridge`; a "no" on 1 ships the
code compiled and runtime-degraded, with verification moved to sub-project 4.

**`:core` addition:** `WorkoutSessionBus.sessionEnded: SharedFlow<SessionEnd>`, with
`SessionEnd = Saved(startMs, endMs) | Discarded`, emitted by the controller in `finishWorkout` and
`discardWorkout`. Android ignores it. Controller test for both paths.

**Permission rename:** `AppPermission.Notifications` → `WorkoutInBackground` ("whatever the platform
needs to keep a workout going in the background"). Android: `POST_NOTIFICATIONS`, unchanged. iOS:
notification authorization + HealthKit share authorization for workouts. Still requested on
PlanPreview.

**Three collectors on the bus**, started by `IosApp`:

- **`WorkoutKeepAlive` (HealthKit).** `notificationState` null → live: start an `HKWorkoutSession`
  (strength training, indoor) + live builder from the session's `startTime`. `Saved`: end collection
  and finish the workout (it appears in Apple Health). `Discarded`: `discardWorkout`.
- **`RestAlarmCollector`.** Entering `Resting` schedules one `UNNotificationRequest` with fixed id
  `rest-over` at now + seconds remaining, interruption level time-sensitive. Leaving `Resting` for any
  reason (skip, undo, adjust, rest over, Save, Discard) cancels it; a new rest replaces it (same id).
  The notification-center delegate suppresses `rest-over` in the foreground (the in-app haptic
  fires). The pending notification survives process death — that is its purpose.
- **`LiveActivityCollector`.** Maps `WorkoutNotificationState` → `LiveActivityContent` →
  `SwiftBridge.liveActivities.update`, or `end()` on null. The rest countdown is an end date rendered
  with `Text(timerInterval:)`, so per-second ticks are deduped and ActivityKit is updated only on a
  content change. Buttons match the Android notification: warmup **Done**, timed-set **Start**,
  feedback **0-1 / 2-4 / 5+ more** — each a Swift `LiveActivityIntent` calling
  `IosApp.send(WorkoutCommand)` onto `commandFlow`. Tapping the body opens the app.

**Startup reconcile** (in `IosApp.start`, after `container.start()`):

| | recovered HK session / Live Activity / pending `rest-over` |
|---|---|
| resumable session | adopt the HK session (or start one) and the Live Activity; the collectors take over once the UI resumes the controller |
| none | discard the recovered HK session, end leftover Live Activities, cancel `rest-over` |

**Known limit (accepted).** The controller lives in `WorkoutViewModel`, so it exists only while the
UI is composed. After a process death with a background relaunch (HealthKit recovery, a Live Activity
intent), no controller exists until the user opens the app: Live Activity buttons pressed then are
dropped (the intent no-ops when no controller is live). The rest notification still fires, and
opening the app resumes the session. Moving the controller into the container would lift this; out of
scope.

**Tests (iOS):** pure `RestAlarmCollector` decisions (state sequence → schedule/cancel);
state → `LiveActivityContent` mapping incl. dedupe; the reconcile decision table.

**3b Simulator pass:** lock mid-rest → countdown continues, rest-over notification arrives; the Live
Activity shows the rest timer and its feedback buttons log the set; Save → workout in the Health app;
Discard → nothing in Health; kill mid-rest → notification still fires, relaunch resumes.

## 4. Sub-project 3c — Strava and backup

**Strava.** (Deferred out of 3c by §6.25.)

- `StravaCredentials(clientId, clientSecret, redirectUri)`; `StravaApiClient` drops its
  `REDIRECT_URI` constant. Android passes today's
  `https://io.github.fowles.stochastic_strength/strava/callback` (byte-identical auth URL, pinned by
  the existing test). iOS passes
  `stochasticstrength://io.github.fowles.stochastic_strength/strava/callback` — same host, since
  Strava matches the host against the app's Authorization Callback Domain — registered as a URL
  scheme in `project.yml`.
- Flow: the UI already opens the auth URL with `LocalUriHandler` (Safari on iOS); Strava redirects
  to the scheme; SwiftUI `onOpenURL` → `IosApp.handleUrl` → Kotlin extracts `code` →
  `exporter.handleAuthCallback(code)` / `recordAuthError`, mirroring `StravaCallbackActivity`. The
  cancelled-auth spinner fix rides on lifecycle resume, which is common.
- `IosStravaNotifier`: a local notification with Android's titles/texts when authorized, else log
  only. The notification-center delegate shows Strava banners in the foreground (only `rest-over` is
  suppressed).
- Ktor engine: `defaultHttpClient()` becomes `expect`/`actual` (OkHttp on Android/JVM, Darwin on
  iOS) instead of relying on ServiceLoader discovery.
- Unverified until the 3c pass: Strava accepting a custom-scheme `redirect_uri`. Fallback:
  `ASWebAuthenticationSession` with the same scheme (still unsigned).

**Backup.** No new code if FileKit behaves: verify export to Files ("On My iPhone"), destructive and
additive import from it. Filename and MIME unchanged. Any iOS-specific FileKit fix lands here.

**Tests:** the Strava auth-URL test parameterized over the redirect URI; `handleUrl` parsing in
`iosTest` (code present, `error=access_denied`, foreign URL ignored).

**3c Simulator pass:** real Strava connect → export round trip; re-export from Summary; backup
export, destructive import, additive import; About shows the `gradle.properties` version; Strava
tokens survive a relaunch (Keychain).

## 5. Gates and documentation

- **Every step:** all existing suites green; `:core`/`:ui` compile for iOS; `BeliefScoreTest`
  unchanged; the compose report's skippable set unchanged. From 3a step 2: `xcodegen` then
  `xcodebuild -scheme StochasticStrength -destination 'platform=iOS Simulator,name=iPhone 17'`
  succeeds, and `./gradlew :ui:iosSimulatorArm64Test` is green.
- **CLAUDE.md:** `iosApp/` and XcodeGen, build/run commands, `iosSimulatorArm64Test` running
  `uiTest`, the `SwiftBridge` rule (Swift only where there is no ObjC API), bus-driven platform
  surfaces and `sessionEnded`, the `WorkoutInBackground` permission, the dead-process Live Activity
  limit.

## Out of scope

Signing, a physical device, TestFlight and the provisioned HealthKit entitlement (sub-project 4);
iPad, landscape, localization; `ASWebAuthenticationSession` unless the custom-scheme redirect fails;
moving the workout controller into the container.

## 6. Amendments found while planning/executing 3a, 3b and 3c

1. `Logger` stays a `fun interface`, not a plain `interface`: `warn(tag, message, throwable =
   null)` has a default body that falls back to `info(tag, "$message: $throwable")`, so the
   `Logger { _, _ -> }` SAM lambdas already used across the test tree keep compiling unchanged.
   `AndroidLogger` overrides `warn` with `Log.w(tag, message, throwable)`; iOS's `BridgeLogger`
   (Task 7) overrides it to call `SwiftBridge.logWarn` with the throwable's stack trace appended,
   which os.Logger logs at `.error`.
2. The iOS database builder — `buildAppDatabase(path = defaultDatabasePath())` and
   `defaultDatabasePath()` — lives in `:core` `iosMain` (`data/IosDatabase.kt`), mirroring
   `androidMain`'s `buildAppDatabase(context)`, not in `:ui`. `:ui`'s `IosApp.start` just calls it.
3. The app version reaches iOS Kotlin through the generated `IosBuildConfig`
   (`:ui:generateIosBuildConfig`, from `appVersionName`/`appVersionCode` in `gradle.properties`,
   plus the Strava client id/secret) rather than through an Info.plist read. `Info.plist`'s
   `MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` stay fixed literals in `iosApp/project.yml`
   (they only gate the install, never read by the app) until sub-project 4 wires them to
   `gradle.properties`; there is no `Version.xcconfig` in 3a, contrary to §1's build-time-values
   paragraph.
4. Bundle id is `io.github.fowles.stochastic-strength` — underscores are illegal in bundle ids, so
   it differs from the Kotlin package `io.github.fowles.stochastic_strength`.
5. One shared `addressName(subThoroughfare, thoroughfare, locality, adminArea)` rule
   (`core/src/commonMain/.../domain/location/AddressName.kt`) names geocoded places on both
   platforms: Android's `Geocoder.Address` and iOS's `CLPlacemark` each extract the same four
   fields and hand them to the shared rule, so a location's name no longer depends on which
   platform reverse-geocoded it.
6. Per-task findings:
   - **Task 2 (compose Gradle plugin):** not needed. The static framework links and
     `ComposeUIViewController` renders with only the Kotlin `compose` compiler plugin
     (`alias(libs.plugins.kotlin.compose)`) already applied in `ui/build.gradle.kts` — no
     `org.jetbrains.compose` Gradle plugin was added.
   - **Task 4 (Keychain in unsigned tests):** confirmed unreachable. `SecItemAdd` returns `-25291`
     (`errSecNotAvailable`) from the unsigned Kotlin/Native test executable, which has no keychain
     access group. `KeychainTokenVaultTest` was dropped; `KeychainTokenVault`'s JSON decode was
     extracted into a pure `decodeStoredTokens(String?): StoredTokens` function, covered by
     `ui/src/iosTest/.../ios/StoredTokensDecodingTest.kt` (malformed JSON, a non-primitive field,
     and a null input all read as logged out). The Keychain path itself — save, load, clear, a
     real round trip — is verified by sub-project 3c's real Strava OAuth exchange running in the
     signed-to-run-locally Simulator app, not by a unit test.
   - **Task 5 (CLGeocoder deprecation):** not an error. `CLGeocoder.reverseGeocodeLocation` compiles
     cleanly against the iOS 26.5 SDK's Kotlin/Native bindings; no deprecation diagnostic was
     raised, so `IosLocationProvider` uses it as planned with no `MKReverseGeocodingRequest` fallback.
   - **Task 7 (`enableBackGesture`):** CMP 1.12.1's `ComposeUIViewControllerConfiguration` has no
     `enableBackGesture` property to set — `IosApp.mainViewController()` calls the no-argument
     `ComposeUIViewController { App(c, platform) }` and takes whatever the default configuration
     gives it. Whether the edge swipe reaches `NavigationBackHandler` at all is left to the
     Simulator pass (Task 9 Step 1.5) rather than decided here.
   - **Task 8 (iOS Compose UI tests):** `runComposeUiTest` runs under the Kotlin/Native Simulator
     test runner. `ui/src/uiTest/kotlin` is not itself a Kotlin source set — a source set reached
     by both the default-hierarchy test tree (`iosSimulatorArm64Test` → `iosTest` → `commonTest`)
     and `androidDeviceTest`'s tree makes KGP warn "Invalid Source Set Dependency Across Trees" at
     configuration time. Instead `ui/build.gradle.kts` adds `src/uiTest/kotlin` as a plain
     `kotlin.srcDir` on both `getByName("androidDeviceTest")` and `getByName("iosSimulatorArm64Test")`,
     so the same test sources compile and run in both trees without ever being their own source
     set. `:ui:iosSimulatorArm64Test` runs commonTest + iosTest (`StoredTokensDecodingTest`) + the
     `uiTest` directory — 61 tests.
7. **3a Simulator pass (iPhone 17, iOS 26.5), 2026-09-25.** Passed: fresh install seeds the library;
   profile setup; the location prompt, then the simulated fix geocoded to "San Francisco, CA"; the
   notification prompt on plan preview; a set logged, the rest counting down, the rest running out
   into the next set (the haptic path runs; the Simulator has no haptics); terminate mid-rest →
   relaunch lands in the rest with the right time left; End workout → Save → Done summary;
   History, calendar and the exercise chart render; About shows "Version 5.1 (build 51)". The edge
   back-swipe **does** reach `NavigationBackHandler` with CMP 1.12.1's default configuration: it
   pops ordinary screens, is swallowed mid-set, and shows the saved-workout editor's discard
   confirm. **Not met:** the saved-workout editor's unsaved edits do not survive a terminate —
   the relaunch opens at Home. Compose Multiplatform on iOS does not persist `SavedStateHandle`
   (or the back stack) across process death, so the Android process-death restore has no iOS
   counterpart. **Accepted by the user (2026-09-25)**: not fixed; iOS users expect a killed app to start fresh.
8. **`IosApp.start`'s `runBlocking { c.start() }` may never switch to `Dispatchers.Main` inside the
   blocking section** — the calling thread *is* the main thread at app launch, so a hop back onto
   it from inside `runBlocking` deadlocks (and trips the launch watchdog on device). 3b's reconcile
   reads the resumable session id synchronously right after `c.start()` returns, and does its own
   main-thread platform work outside the blocking section (launched separately on
   `applicationScope` with `Dispatchers.Main`). This rule is now a kdoc on `IosApp.start`.
9. **§1's `SwiftBridge` sketch (`val logger: Logger; val liveActivities: LiveActivityPresenter`) is
   superseded by 3a's actual shape**: `SwiftBridge { fun logInfo(tag, message); fun
   logWarn(tag, message) }` — plain string methods, not a `Logger`-typed property — implemented by
   `BridgeLogger` on the Kotlin side. §1's kdoc rule loosens accordingly: no sealed types, flows or
   coroutines cross into Swift; plain data holders and strings are fine. 3b adds `liveActivities:
   LiveActivityPresenter`, whose `update` takes a flat Kotlin data class (`LiveActivityContent`),
   consistent with that loosened rule.
10. **Keychain smoke test (real Simulator app, not a unit test)**, run once from a temporary
    addition to `IosApp.start` (added, exercised, then reverted — not committed): `save("a", "r",
    1)` → `load()` → `clear()` → `load()` against a scratch `KeychainTokenVault(service =
    "io.github.fowles.stochastic_strength.smoke")`, each step's result logged via `BridgeLogger`.
    Result: WORKS — see the smoke log in
    `.superpowers/sdd/2026-09-25-ios-app-3a/final-fix-report.md`. Confirms `SecItemAdd` /
    `SecItemCopyMatching` / `SecItemDelete` succeed in the signed-to-run-locally Simulator app
    (unlike the unsigned K/N test executable, amendment 6 Task 4), so the real Keychain path is
    exercised at least once outside of 3c's OAuth flow.
11. **3b spike: Q1 — entitlements, HealthKit sheet, time-sensitive, App Group: YES.** Throwaway
    spike, iPhone 17 / iOS 26.5 Simulator, 2026-09-25, bundle id `…stochastic-strength.spike`. The
    unsigned (`CODE_SIGN_IDENTITY = "-"`) build embeds all four entitlements (HealthKit,
    HealthKit access `[]`, time-sensitive, App Group) in the binary's `__TEXT,__entitlements`
    section — `codesign -d --entitlements -` prints an empty dict for "-" signing, so check the
    section (`xcrun segedit … -extract __TEXT __entitlements`), not codesign. The Health access sheet
    appeared ("Workouts" write toggle) and the log read `Q1 HealthKit auth ok=true error=null`; a
    time-sensitive request fired 10 s later on the lock screen as a banner labeled "TIME SENSITIVE";
    `containerURLForSecurityApplicationGroupIdentifier` returned a non-null container URL.
    **Finding:** HealthKit validates the purpose strings at request time and throws an uncaught
    `NSInvalidArgumentException` (*The string "Spike." is an invalid value for
    NSHealthUpdateUsageDescription*) — the app crashes. The plan's real strings (Task 3) are full
    sentences and pass this check; never ship a placeholder. Fallback "Q1 no" does **not** apply.
    **App Group:** not added (unchanged rule) — the spike shows it would work if Task 7 needs one.
12. **3b spike: Q2 — background-mode key: `UIBackgroundModes: [workout-processing]`.** With the key,
    a running session kept the app alive while locked. With the key **removed** (rebuilt, verified
    absent from `Info.plist`), the session still started, reached running, and ticks continued
    across a 30 s lock; healthd logged the process as `BackgroundRunning: suspended 0 -> 0` and
    "Showing Background activity pill", and nothing warned about a missing mode. So the Simulator
    does **not** enforce the key; whether a device does is a sub-project 4 check. Task 3 keeps
    `UIBackgroundModes: [workout-processing]` (the documented key; harmless if unneeded).
13. **3b spike: Q3 — `.traditionalStrengthTraining` starts on iPhone: YES.** `HKWorkoutSession(
    healthStore, configuration, error)` returned a session with no error; `beginCollection`
    completed `ok=true` with the session still `state=1` (NotStarted) at that moment, and it read
    `state=2` (Running) by the next 1 s tick. Save produced `HKWorkout (50)` (50 = traditional
    strength training), and Health → Workouts → Show All Data showed one workout: Workout Type
    "Traditional Strength Training", 1m 28.45s, Source "Stochastic Strength", Indoor Workout "Yes".
    The `.functionalStrengthTraining` fallback was not needed; Task 3 keeps the traditional type and
    Task 9 checks for "Traditional Strength Training". (That spike workout, 2:29:30–2:30:58 PM on
    2026-09-25, may remain in the Simulator's Health store after the spike was uninstalled — Task 9
    must not count it.)
14. **3b spike: Q4 — `HKLiveWorkoutBuilder.discardWorkout()`: exists and works: YES.** Start, 10 s
    running, then `discardWorkout()` + `session.end()`: no error, and Health still listed only the
    one saved workout. A recovered session (Q5) discarded the same way. Fallback "Q4 no" does not
    apply; Task 3's `discard()` stands as written.
15. **3b spike: Q5 — crash-recovery entry point: `HKHealthStore.recoverActiveWorkoutSessionWithCompletion`.**
    In Kotlin/Native it is an **extension function** (`platform.HealthKit.recoverActiveWorkoutSessionWithCompletion`,
    completion `(HKWorkoutSession?, NSError?) -> Unit`) that must be imported explicitly — without
    the import the call is "Unresolved reference". Start, then `simctl terminate`: the system did
    **not** relaunch the app on its own (runningboard reported the termination; no launch in the
    ~29 s before the manual relaunch). On the manual relaunch, the call at launch returned
    `<HKWorkoutSession … running [Primary]> state=2 error=null`, and its `associatedWorkoutBuilder()`
    discarded cleanly. With nothing to recover it returns `session=null error=null`. Task 8 calls
    this entry point; the "none found" degrade is not needed.
16. **3b spike: Q6 — iOS 26 HealthKit symbols in Kotlin/Native (2.4.20): YES, all present**, with
    three spelling differences from the plan's code that fail to compile as written:
    - NSUInteger/NSInteger enums are **top-level constants**, not nested members:
      `import platform.HealthKit.HKWorkoutActivityTypeTraditionalStrengthTraining` (`ULong`) and
      `import platform.HealthKit.HKWorkoutSessionLocationTypeIndoor` (`Long`); likewise
      `HKWorkoutSessionStateRunning` etc. (NotStarted 1, Running 2, Ended 3). Task 3's
      `HKWorkoutActivityType.HKWorkoutActivityTypeTraditionalStrengthTraining` /
      `HKWorkoutSessionLocationType.HKWorkoutSessionLocationTypeIndoor` are unresolved.
    - `recoverActiveWorkoutSessionWithCompletion` needs its own import (item 15).
    - `UNMutableNotificationContent` properties can't be assigned (`title = …` → "'val' cannot be
      reassigned"); use `setTitle(…)`, `setBody(…)`, `setSound(…)`,
      `setInterruptionLevel(UNNotificationInterruptionLevel.UNNotificationInterruptionLevelTimeSensitive)`
      (that one *is* a Kotlin enum). Task 5's `UserNotificationsRestAlarm` must use the setters.
    Present as the plan expects: `HKWorkoutSession(healthStore =, configuration =, error =)`
    constructor, `associatedWorkoutBuilder()`, `discardWorkout()`, `beginCollectionWithStartDate`,
    `endCollectionWithEndDate`, `finishWorkoutWithCompletion`, `requestAuthorizationToShareTypes(
    Set<*>?, readTypes = Set<*>?, completion)`. Fallback "Q6 no" does not apply. (Had it applied,
    the plan's finer version — only `HealthKitWorkout` behind `SwiftBridge` — would have been
    adopted over §3's "`WorkoutKeepAlive` behind `SwiftBridge`".)
17. **3b spike: Q7 — `delay(1000)` countdown keeps ticking while locked with a session running: YES.**
    A `delay(1000)` loop on `Dispatchers.Main` logged one tick per ~1001 ms of wall clock through a
    60 s lock (ticks 49…111, `wall=` deltas 1000–1002 ms, no gap) while a workout session ran.
    Control: with **no** session, the same loop froze on lock (a 25 s gap, tick 23 → 24). So the
    in-app rest timer stays honest while locked *because* the HealthKit session keeps the process
    running — it depends on `WorkoutKeepAlive` having begun the session. The frozen-timer knock-ons
    (late second `rest-over`, Live Activity end-date jump) do not arise; no `:core` wall-clock
    change and no CLAUDE_TODO entry are needed. Task 9 Step 1.2 expects the timer to keep running.
18. **`IosApp.send(action: String)` replaces §3's `IosApp.send(WorkoutCommand)`.** The intent
    carries a Kotlin-owned button id (`LiveActivityButtons`), mapped by `commandForButton`, keeping
    sealed types out of Swift (amendment 9). One `WorkoutButtonIntent` serves every button.
19. **The rest Live Activity carries Skip**, matching the Android notification (§3's button list
    omitted it).
20. **`WorkoutNotificationState.Resting` has no end time**, so iOS derives one per tick
    (now + remaining) and treats ends within 2 s (`COUNTDOWN_TOLERANCE_MS`) as the same countdown,
    in both the rest alarm and the Live Activity. `:core` is unchanged.
21. **The Health workout begins at the open session's `startTime`** (read from the database), and a
    resumed session with nothing recovered gets a new HealthKit session when its controller goes
    live — the reconcile table's "(or start one)".
22. **The widget extension also compiles `iosApp/Shared/WorkoutButtonIntent.swift`**, with a
    per-target `WorkoutCommandSink` (the extension's is a no-op). No App Group: Task 7 confirmed in
    the Simulator that a `LiveActivityIntent`'s `perform()` runs in the app's process, so the app's
    sink reaches `IosApp.send` directly. `MARKETING_VERSION`/`CURRENT_PROJECT_VERSION` moved to
    `project.yml`'s top-level settings, shared by both targets.
23. **Accepted edges of the startup reconcile** (not hit in the 3b pass):
    - The collectors start only after reconcile (≤ 5 s), so a resumed session that finishes at once
      (the process died in its final rest) can emit `SessionEnd.Saved` before `WorkoutKeepAlive` and
      `LiveActivityCollector` subscribe. This is closed, not accepted: `WorkoutSessionBus.sessionEnded`
      replays its last emission (`replay = 1`), so a late-subscribing collector still sees it — the
      adopted HealthKit session is saved and the leftover Live Activity is ended on the same launch,
      not "discarded by the next launch's reconcile" as an earlier draft of this line claimed. The
      separate late-HealthKit-recovery edge below (F6) is unaffected and stays accepted.
    - A HealthKit recovery answer arriving after the 5 s timeout is accepted as a rare edge:
      `HealthKitWorkout` still adopts the recovered session although reconcile already decided
      `recovered=false`, so with no resumable session the stale session stays active and the next
      workout reuses it instead of beginning a new one — its Health workout gets the dead session's
      start date.
24. **3b Simulator pass (iPhone 17, iOS 26.5), 2026-09-25.** Q1 was "yes", so nothing is deferred to
    sub-project 4 on entitlement grounds; the device-only checks (Q2's background-mode key, real
    haptics) stay with sub-project 4. Screenshots and the full results table are in
    `.superpowers/sdd/2026-09-25-ios-app-3b/task-9-report.md`. **Passed:**
    - Fresh install (uninstalled, then launched): on the first plan preview the notification prompt
      appeared, then the Health access sheet ("Workouts" write), in that order.
    - Lock mid-rest: the Live Activity counted the rest down on the lock screen, and at zero a
      "Rest over" banner labeled **TIME SENSITIVE** arrived; the Live Activity had already moved to
      the next set (the in-app timer kept running while locked, spike Q7). After unlock the app was
      on that set.
    - Foreground rest running out: no banner (screenshots across the rest end).
    - Live Activity buttons on the lock screen: **2-4 more** logged the set (row in `workout_sets`,
      app in sync after unlock), **Skip** ended the rest, warmup **Done** advanced Warm-up 1 → 2 of 3
      (the app showed warm-up 2), timed-set **Start** started the plank countdown (and the plank
      then logged into a rest). The **Dynamic Island** works on the iPhone 17 Simulator: compact
      view (timer icon + countdown) on the Home screen, long-press expands it with the buttons;
      **Skip** and **5+ more** from the expanded island both acted (the latter logged RIR 5+).
    - Save: `workout saved to Health`; Health → Workouts → Show All Data listed a
      **Traditional Strength Training** workout, 3:25:57–3:32:25 PM (6m 28s), Source
      "Stochastic Strength", Indoor — the session's exact start and end; the Live Activity was gone.
    - Discard: `workout session discarded`; the session and its sets were deleted; no new Health
      workout and no rest notification followed.
    - Kill mid-rest (`simctl terminate`, then lock): the rest-over arrived on time with the process
      dead. The process was relaunched in the background ~16 s after the kill, before the app was
      opened (cause not identified — it coincided with answering the system's "continue to allow
      Live Activities?" prompt on the lock screen); that launch logged `StartupReconcile: resumable=true recovered=true`.
      Opening the app then landed in the workout (Set 2, the rest having run out), one Live
      Activity, and Save produced exactly one new Health workout (2m 36s).
    - Dead-process limit (§3): after the kill, Skip on the leftover Live Activity did nothing; the
      activity froze at 0:00 when the rest ran out, until the app was opened.
    - Reconcile without a resumable session: a leftover HealthKit session from a previous install
      on the fresh install, and — deliberately — a killed mid-rest session whose stored plan was
      deleted from the database before relaunch both logged `resumable=false recovered=true`
      followed by `workout session discarded`; in the second case the Live Activity was gone, the
      pending rest-over never fired, the session was closed as an orphan, and Health gained no
      workout.
    **Observed, not failed:** the first lock-screen render after allowing Live Activities showed a
    countdown ~40 s short (0:36 where ~1:18 was due) once; every later reading matched the real end.
    A `rest-over` delivered in the foreground (banner hidden) still appeared later in the lock-screen
    notification list — logged in `CLAUDE_TODO.md`.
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
26. **Backup on iOS goes through FileKit 0.16 unchanged.** Per the FileKit 0.16 klib, the saver is
    `UIDocumentPickerViewController(forExportingURLs:)` over an empty temp placeholder, which FileKit
    then deletes at the destination before our `writeString` creates the file. Per the FileKit 0.16
    klib, the picker opens `public.json` in place. FileKit's `readString`/`writeString` start and
    stop security-scoped access themselves. No Info.plist keys and no FileKit init are needed. The
    filename (`stochastic-strength-backup.json`) and the Android MIME are unchanged.
    `IosBackupRoundTripTest` (`core/src/iosTest`) checks that a destructive import restores sessions,
    sets and exercises (names and ids) exactly, that an additive import creates exercises/sessions
    missing from the target database, and that the iOS `transaction {}` actual rolls back on an
    exception, and passed on its first run. **Sub-project 4 device check:** the Simulator does not
    enforce the app sandbox as a device does, so export to and import from Files must be re-run on
    hardware; the Simulator pass held only one session, so hardware should also re-run with a
    real-sized history.
27. **3c backup Simulator pass (iPhone 17, iOS 26.5), 2026-09-25.** Every check passed on the
    unmodified build; no branch (A, B or C) fired, so Task 3 made no commit. About showed
    "Version 5.1 (build 51)", matching `gradle.properties`. Export wrote a non-empty
    `stochastic-strength-backup.json` (34559 bytes) with `dbVersion` 22 and `sessions` matching the
    History baseline (1 session); the snackbar read "History exported." Same-name re-export (R7)
    showed iOS's own "Replace Existing Items?" prompt (Replace / Keep Both / Stop, distinct from
    Android's silent SAF auto-suffix); Keep Both was chosen to preserve the restore point, giving
    `stochastic-strength-backup 2.json`. Destructive import (Replace all) restored History to match
    the baseline (count, date/time, exercise, location), and its exercise chart rendered, confirming
    replayed derived state. Additive import (Add) brought the deleted session back once ("Imported 1
    sessions…") and was idempotent on a second Add ("Imported 0 sessions…"). Both export and import
    cancel paths returned with no snackbar, no crash and no new file in On My iPhone. A backup
    exported by the Android app (Step 5a) — the
    emulator's already-installed release 5.1 (51) build, since `installDebug` hit
    `INSTALL_FAILED_UPDATE_INCOMPATIBLE` and nothing was uninstalled — imported on iOS both
    destructively and additively; its one bodyweight session (Diamond Push-Up, `ExerciseCoefficients`
    0.0) had no chart to check on either platform, so that check fell back to Step 4's Dumbbell Fly
    session. No manual taps were needed: automation reached the exporter, the picker and the Replace
    prompt. End state matched the restore point.
