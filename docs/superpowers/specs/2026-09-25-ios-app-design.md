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

**Strava.**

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
export, destructive import, additive import; About shows the `gradle.properties` version.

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
