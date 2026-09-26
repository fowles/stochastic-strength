# iPhone app via KMP — sub-project 4: on a real iPhone

Status: approved design, 2026-09-25. Sub-project 3 (the Simulator app) is in
`2026-09-25-ios-app-design.md`; this document specifies sub-project 4 only. Strava on iOS stays
deferred (that spec's §6.25).

## Goal and done-ness

Get the app onto the user's own iPhone (iOS 26, no Dynamic Island), signed with a **free Apple ID
(Personal Team) now, a paid Apple Developer Program membership later**, and verify on the device
everything the Simulator could not. Done means: the project builds for the Simulator unchanged and
for a device through one gitignored local file; the version comes from `gradle.properties`;
`:androidApp` configures without release-signing properties; the two open keep-alive bugs are
fixed; and every row of the device pass (§4) passes or is explicitly accepted by the user as a
CLAUDE_TODO entry.

**TestFlight is out of scope** (Apple: TestFlight is paid-membership only). It is a later plan, 4b,
once the user enrolls (§6).

## 1. What the account allows (verified 2026-09-25 against Apple's pages)

From [Supported capabilities (iOS)](https://developer.apple.com/help/account/reference/supported-capabilities-ios)
(raw HTML table, "Apple Developer" = free column) and
[Compare memberships](https://developer.apple.com/support/compare-memberships/):

| | Free (Personal Team) | Paid (ADP) |
|---|---|---|
| HealthKit | yes | yes |
| Background modes | yes | yes |
| Time Sensitive Notifications | **no** | yes |
| Live Activities (local updates) | no entitlement needed | same |
| Profile / App ID lifetime | 7 days (rebuild to renew) | 1 year |
| Limits | 3 devices, 3 apps/device, 10 App IDs per 7 days | — |
| TestFlight | **no** | yes |

The app plus its widget extension use 2 App IDs. On a free team `rest-over` keeps asking for
`.timeSensitive`; without the entitlement iOS is expected to deliver it at `.active` (a Focus mode
may hold it). That fallback is a device check (D4), not a code change.

## 2. Build and signing plumbing

**Layered xcconfigs.** `iosApp/Config/Base.xcconfig` (committed) holds today's values —
`CODE_SIGN_IDENTITY = -`, `CODE_SIGN_STYLE = Manual`, empty `DEVELOPMENT_TEAM`,
`APP_ENTITLEMENTS = Full` — then `#include? "Version.xcconfig"` and `#include? "Local.xcconfig"`, in
that order, so local values win. `project.yml` drops its literal signing and version settings and
attaches `Base.xcconfig` to the project's configurations (`configFiles`). With no `Local.xcconfig`
the build is exactly today's: ad-hoc, Simulator only.

- **Entitlements** become two committed, hand-written plists, since XcodeGen generates one per
  target: `App/Full.entitlements` (HealthKit + time-sensitive) and `App/PersonalTeam.entitlements`
  (HealthKit only). The app target sets `CODE_SIGN_ENTITLEMENTS = App/$(APP_ENTITLEMENTS).entitlements`;
  `project.yml` drops its generated `entitlements:` block. The widget extension has none.
- **`iosApp/Config/Local.xcconfig`** (gitignored) is written once by the user from the committed
  `Local.xcconfig.example`: `DEVELOPMENT_TEAM`, `CODE_SIGN_STYLE = Automatic`,
  `CODE_SIGN_IDENTITY = Apple Development`, and `APP_ENTITLEMENTS = PersonalTeam` on a free team.
  Moving to the paid team is editing the team id and removing that last line.
- **`.gitignore` gets `Local.xcconfig` and `Version.xcconfig` before either file exists** — jj
  tracks any new file on its next snapshot.

**Version wiring.** `iosApp/scripts/write-version-xcconfig.sh` reads `appVersionName` /
`appVersionCode` from `gradle.properties` (plain shell, no JVM) and writes
`Config/Version.xcconfig` (`MARKETING_VERSION`, `CURRENT_PROJECT_VERSION`), rewriting it only when
the contents differ. It runs:

1. as XcodeGen's `options.preGenCommand`, so every `xcodegen` produces a current file;
2. as the app target's first pre-build script: if it rewrote the file, the build fails with
   "Version changed to X (N); build again". Xcode resolves xcconfigs before any build phase, so
   this build already read the stale value; failing once beats a stale build number.

`IosBuildConfig` keeps reading `gradle.properties` as today, so app and bundle agree. The literal
`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` leave `project.yml`.

**`:androidApp` without release-signing properties.** The `release` signing config is created only
when all four `STOCHASTIC_UPLOAD_*` properties are present. When any is missing, configuration
succeeds (iOS Gradle phases and debug builds work on a fresh machine) and every `package*Release*`
task — `release` and `releaseLocal` — fails at execution naming the missing properties, so an
unsigned release is never produced silently.

**Verification** (no device needed): a Simulator build with no `Local.xcconfig` behaves as today; a
device build with one (`-destination generic/platform=iOS`) signs and provisions; bumping
`appVersionCode` fails the build once, then succeeds with the new `CFBundleVersion` in the built
`Info.plist`; with the upload properties hidden, `:ui:compileKotlinIosSimulatorArm64` passes and
`:androidApp:assembleRelease` fails with the message.

## 3. The two keep-alive fixes (before the device pass)

**Fix 1 — the rest end is a wall-clock time.** `WorkoutState.Resting` gains `restEndsAtMs: Long`,
set wherever a rest is built: `clock() + REST_SECONDS·1000` for a normal or staged rest, and the
last set's `completedAt + REST_SECONDS·1000` in `resumeSession` (today's rule, stated as a time).
`secondsRemaining` stays for the UI but the ticker **recomputes** it each tick as
`ceil((restEndsAtMs − clock()) / 1000)` instead of decrementing, and the rest ends on the first tick
with `clock() ≥ restEndsAtMs` — a ticker stalled for 40 s catches up and cannot move the end. The
controller takes `clock: () -> Long = ::nowMs` as a constructor parameter (the same seam style as
`timedSetSeconds`); every `nowMs()` in the controller goes through it.

`WorkoutNotificationState.Resting` carries `endsAtMs`. `restAlarmStep` and `LiveActivityContent`
use it directly for rests, and "same rest" becomes exact equality; `countdownEnd` /
`COUNTDOWN_TOLERANCE_MS` remain only for the timed-set countdown. Android's notification service
keeps using `secondsRemaining`. Timed sets have the same shape of problem; they are out of scope
unless the device pass shows it (then a CLAUDE_TODO entry).

**Fix 2 — a `rest-over` is cleared once the user is in the app.** Clearing the delivered alert when
a rest ends would be wrong: with HealthKit keeping the process alive, the ticker ends the rest at
the moment the alert lands on the lock screen, and would erase the alert the user needs. The rule
is "the user is looking at the app":

- `ForegroundNotificationPolicy.willPresent`, for `rest-over`, hides the banner (as today) and then
  removes that delivered notification.
- On the app becoming active, any delivered `rest-over` is removed (this also clears one left by a
  dead process).
- `RestAlarm` gains `clearDelivered()`; `cancel()` still removes only pending requests.

**Testing.** Controller device tests with the fake clock: jumping time mid-rest gives the right
remaining seconds and ends the rest at its original time; a resumed rest ends at
`completedAt + 90 s`. `RestAlarmStepTest`: stalled and irregular ticks carrying the same `endsAtMs`
schedule once. `LiveActivityContentTest` updated for the field. Fix 2's notification-list behaviour
is Simulator-verified (rest ends in the foreground, then lock and check the list) — the one step
without a unit test. Simulator checks never reinstall the app.

## 4. The device pass

**Method.** Release build for `generic/platform=iOS` with the user's `Local.xcconfig`, installed with
`xcrun devicectl device install app` and **launched from the home screen with no debugger
attached** — a debugger-attached app is never suspended and would pass the keep-alive checks
falsely. The pass runs in the main session (every step needs the user's hands; the user does all
taps and anything touching their Apple ID). Evidence: after each scenario the device log is pulled
with `log collect --device --last <n>m` and filtered to subsystem
`io.github.fowles.stochastic-strength` (Console.app if that needs root); `os.Logger` lines are
checked for `<private>` redaction in Release (fix: `privacy: .public` in `SwiftBridgeImpl`); visual
results come from the user's screenshots. Nothing is marked passed without evidence.

| # | Check | Passes when |
|---|---|---|
| D1 | Install, first launch | Location, notification and Health prompts appear; the Health grant sticks |
| D2 | **Lock-screen keep-alive** | Locked through ≥ 3 rests and one ≥ 10 min lock: each rest-over fires on time (±2 s); the log shows the ticker running; unlock shows the right state; no second rest-over (Fix 1) |
| D3 | Live Activity | Lock-screen countdown matches the app; its buttons act while the app is backgrounded; after a swipe-kill they are dropped as documented (known limit — recorded, not fixed) |
| D4 | rest-over on a free team | Fires with sound while locked at `.active`, no scheduling error; behaviour under a Focus mode recorded; a rest ending in the foreground leaves nothing in Notification Center (Fix 2) |
| D5 | Health save | Save writes a Strength Training workout with correct start/end; Discard writes nothing |
| D6 | Haptics, background mode | Rest-end haptic felt; the device accepts `workout-processing` and the HK session starts |
| D7 | Backup under the real sandbox | Export to On My iPhone and to iCloud Drive; import the real `history.json` (55 sessions, AirDropped) destructively and additively; replay completes; timings recorded |
| D8 | Process-death resume | Swipe-kill mid-rest and relaunch inside the rest: resumes with the right time left, adopting the pending rest-over and the Live Activity. Kill, wait past the rest, relaunch: opens at `ActiveSet` |
| D9 | Layout nits | Each compared on the emulator at 402 dp first; fixed if real, dropped if it is accepted iOS font metrics; confirmed on the device |

D9 covers the three CLAUDE_TODO layout items: the wrapped "Intermediate" chip, the narrow History
calendar, the empty "Back" header under the Cable Machine filter.

**Failures** go through superpowers:systematic-debugging: fix, add a test where a pure function
allows, rebuild, re-run that row. Out of scope: the 7-day profile expiry (rebuild when it happens),
the 12 h resume window, Dynamic Island (no island on this phone; stays Simulator-verified).

## 5. Plan shape

One plan, executed with subagent-driven development except tasks 7–8, which run in the main session:

1. `.gitignore` entries, `Base.xcconfig`, both entitlements files, `Local.xcconfig.example`,
   `project.yml` — verified by a Simulator build.
2. Version script, `preGenCommand`, stale-version pre-build check — verified by a version bump.
3. `:androidApp` lazy release signing — verified with the properties hidden.
4. Fix 1 (TDD in `:core`, then the iOS collectors) — JVM, device and iOS tests, Simulator check.
5. Fix 2 — Simulator check.
6. Layout nits — emulator compare, then fix or drop.
7. **User step:** Apple ID in Xcode, `Local.xcconfig`, phone paired with Developer Mode on; then a
   device build and install.
8. **Device pass D1–D9.**
9. `CLAUDE.md` (device build command, `Local`/`Version.xcconfig` roles and the fail-once version
   bump, the no-debugger rule), this spec's amendments with the results table, CLAUDE_TODO entries
   removed as closed, memory.

The full test suite runs after tasks 4–6. Each task ends with `jj commit`.

## 6. Later: 4b, TestFlight (after enrolling)

Not designed here. Known shape: `Local.xcconfig` switches to the paid team with
`APP_ENTITLEMENTS = Full`; D2–D4 are re-run with the time-sensitive entitlement; the
free→paid switch changes the signing team, which iOS will not install over, so it is backup export
on the free install → delete → install paid → import; then archive, App Store Connect record,
TestFlight upload and friend invites.
