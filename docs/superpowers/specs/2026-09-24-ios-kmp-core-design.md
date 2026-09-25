# iPhone app via Kotlin Multiplatform — program design + sub-project 1 (shared core)

Status: approved design, 2026-09-24. Sub-project 1 is specified in detail; sub-projects 2–4 are
scoped here and get their own spec → plan → implementation cycles.

## Program-level decisions

- **Audience:** the same dev-friend group as Android, distributed through **TestFlight**. Apple
  Developer Program membership is not yet settled, so nothing before sub-project 4 may depend on it
  (Simulator only until then).
- **Sharing:** Kotlin Multiplatform. Domain, data (Room KMP), the workout session state machine
  **and the UI** (Compose Multiplatform) are shared. iOS writes Swift only where Apple requires it
  (HealthKit, the Live Activity widget extension, app entry).
- **Minimum iOS: 26.** Required for `HKWorkoutSession` on iPhone.
- **iOS v1 feature scope:** background rest timer, backup export/import (Files app), Strava export,
  location-aware plans — all four.
- **Mid-workout survival on iOS** is three layers:
  1. an `HKWorkoutSession` (strength training) keeps the process alive while the phone is locked —
     the iOS equivalent of Android's foreground service, and it records the workout to Apple Health;
  2. a scheduled local notification (time-sensitive) delivers the rest-over alert even if the
     process is dead; cancelled/rescheduled on skip, undo and adjust;
  3. **persist + resume** (DB v22, both platforms): the live plan is stored so a relaunch — HealthKit
     crash recovery, a Live Activity action, or the user reopening the app — rebuilds the workout.
- Known limit: iOS cannot play a custom vibration pattern from the background; the rest alert uses
  the standard notification alert.

Verified (WWDC25 "Track workouts with HealthKit on iOS and iPadOS"): `HKWorkoutSession` runs on iPhone
from iOS 26, keeps running while locked (a one-time prompt grants locked-device data access), and the
system relaunches a crashed app with `shouldHandleActiveWorkoutRecovery` /
`recoverActiveWorkoutSession`. **Unverified, to settle in sub-project 3's first prototype:** any
required background-mode key or capability beyond HealthKit; `HKWorkoutBuilder.discardWorkout()`
availability on iPhone; strength-training activity type on iPhone sessions.

### Module layout (layout A)

```
:core        KMP (android, iosArm64, iosSimulatorArm64; JVM tests) — domain/, data/ (Room KMP),
             workout session state machine, AppContainer, platform interfaces
:ui          KMP + Compose Multiplatform — screens, ViewModels, navigation, theme   (sub-project 2)
:androidApp  Activity, foreground service, Strava callback, Android interface impls, dynamic color
iosApp/      Xcode project: SwiftUI entry hosting Compose, HealthKit, Live Activity extension,
             CoreLocation, Keychain                                                   (sub-project 3)
```

The build enforces that `:core` cannot import Compose.

### Sub-projects, in order

1. **Shared core extraction (Android only)** — this document, below.
2. **UI to Compose Multiplatform (Android only):** screens and ViewModels into `:ui`; Vico,
   `sh.calvin.reorderable` and navigation swapped for their multiplatform artifacts; dynamic color
   stays on Android, iOS gets a fixed palette.
3. **iOS app (Simulator first):** Compose-in-SwiftUI host, HealthKit session + recovery, rest
   notification, Live Activity with feedback buttons (App Intents), CoreLocation + `CLGeocoder`,
   Keychain `TokenStore`, Strava OAuth, backup via the Files app.
4. **Distribution:** developer account, signing, HealthKit entitlement, TestFlight.

Android looks unchanged to the user after sub-projects 1 and 2, apart from the two sub-project-1
features (resume, End workout…).

---

## Sub-project 1: shared core extraction

### 1. What moves where

**`:core`** (packages stay `io.github.fowles.stochastic_strength.*`; every move is a file move):

- all of `domain/` (belief, policy, progression, derived, history, backup, strava logic,
  `WorkoutRepository`);
- all of `data/` (entities, DAOs, `AppDatabase`, migrations, `ExerciseLibrary` seed);
- from `ui/workout/`: `WorkoutSessionController`, `WorkoutState`, `WorkoutCommand`,
  `WorkoutNotificationState`, `WorkoutSessionBus`. (`@VisibleForTesting` → its multiplatform
  `androidx.annotation` artifact.)
- **`AppContainer`**: a plain class owning today's `StochasticStrengthApp` singletons (`database`,
  `workoutRepository`, `derivedStateStore`, `backupManager`, `stravaExporter`, `workoutSessionBus`,
  `applicationScope`). `StochasticStrengthApp` becomes a thin wrapper that builds it; iOS builds the
  same container. Still no DI framework.
- **Platform interfaces** — the only things a platform implements:

  | Interface | Android | iOS (sub-project 3) |
  |---|---|---|
  | `DatabaseFactory` (path + driver) | `AndroidSQLiteDriver`, `stochastic_strength.db` | `BundledSQLiteDriver`, Application Support |
  | `TokenStore` | Tink AEAD (existing) | Keychain |
  | `LocationProvider` (fix → lat/long; `reverseGeocode`) | GPS + `Geocoder` | CoreLocation + `CLGeocoder` |
  | `WorkoutLiveSurface` (driven by `WorkoutNotificationState`) | foreground notification | Live Activity + HealthKit session |
  | `RestAlarm` (schedule/cancel rest-over alert) | existing in-service timer | `UNUserNotificationCenter` |
  | `Logger` | `Log.i` | `os_log` |

  `WorkoutViewModel`'s `Geocoder` naming of new locations moves behind `LocationProvider.reverseGeocode`.

**`:app` becomes `:androidApp`** and keeps: the Activity, `WorkoutNotificationService` +
`WorkoutCommandReceiver`, `StravaCallbackActivity`, the Android interface implementations, and — until
sub-project 2 — all ViewModels and Compose screens.

**Tests follow their code.** Domain tests and the backtest move to `:core` and run on the JVM. Room-
backed tests (DAO, repository, replay, backup, routine, controller, migrations) move from
instrumented to JVM on `BundledSQLiteDriver`. Instrumented tests remain only for genuinely Android
code: the TalkBack custom-actions tests, `ResumedActionTest`, `StravaTokenStoreTest` (Tink), and the
one full-chain migration test on the Android driver (§3).

### 2. JVM-only APIs and their replacements

| Today | Replacement | Notes |
|---|---|---|
| `System.currentTimeMillis()` | injected `kotlin.time.Clock` | Planner, repository (incl. default-parameter `now`s), token store, controller |
| `"%.Nf".format(x)` (22 files) | one common `Decimal.format(x, places)` | Must round identically to `String.format` (HALF_UP); a table-driven test pins it on JVM and iOS |
| `SimpleDateFormat`, `java.time` | kotlinx-datetime | History calendar/months, trace dates, Strava ISO-8601 instants |
| `org.json` | kotlinx-serialization-json **tree API** (`JsonObject`/`JsonArray`) | Keep the hand-written field-by-field mapping so backup's default-missing-keys and `MIN_DB_VERSION..DB_VERSION` semantics are unchanged; not `@Serializable` |
| OkHttp | Ktor client (OkHttp engine on Android, Darwin on iOS) | `StravaApiClient` only; `StravaAuthException` stops extending `java.io.IOException` |
| Tink + `android.util.Base64` | `TokenStore` interface + `kotlin.io.encoding.Base64` | `StravaTokenStore`'s expiry logic becomes common |
| `android.util.Log` | `Logger` | logcat stays the Android diagnostics channel |
| `@Immutable` on core models | removed from `:core`; `compose-stability.conf` lists `Exercise`, `WarmupSet`, `PlannedExercise`, `SavedWorkoutEntry`, `RowSuggester` | Re-read `app-composables.txt`; the skippable set must not shrink |

**Output must not change.** Backup export and Strava JSON are checked byte-for-byte against golden
files produced by the pre-change build, in addition to the existing round-trip and builder tests.

### 3. Database

- **Schema unchanged except v22 (§4).** `app/schemas/` moves to `core/schemas/`; the exported JSON
  for versions 1–21 stays byte-identical after the port — the check that the port didn't change the schema.
- **Migrations:** every `migrate(db: SupportSQLiteDatabase)` becomes
  `migrate(connection: SQLiteConnection)` using `connection.execSQL(...)`; the SQL strings are
  copied verbatim (all existing migrations are pure `execSQL`). No destructive fallback anywhere; a
  failed open still crashes.
- **Drivers:** Android `AndroidSQLiteDriver` (same framework SQLite, same file — real users'
  databases are opened by the same engine); iOS and JVM tests `BundledSQLiteDriver`.
- **Transactions:** one `suspend fun <T> AppDatabase.transaction(block: suspend () -> T): T` in
  `:core` over `useWriterConnection { it.immediateTransaction { … } }` replaces the 7
  `withTransaction` call sites (repository ×6, `BackupManager.export`).
- DAOs are already all `suspend`/`Flow` — no change. The builder sets `Dispatchers.IO` as the query
  coroutine context on both platforms.
- **Migration tests:** `MigrationTest`, `Migration12To13Test`, `Migration15To16Test`,
  `Migration19To20Test`, `Migration20To21Test`, and the new `Migration21To22Test` run on the JVM with
  Room's multiplatform `MigrationTestHelper`. One instrumented test additionally runs the full
  v1→v22 chain on `AndroidSQLiteDriver` — the combination real users execute.

### 4. Persist + resume (DB v22)

**Storage.** New table `session_plan_row`: `sessionId`, `position`, `exerciseId`, `sets`,
`circuitId`, `sessionReps`, `sessionWeight`, `repsPinned`, `weightPinned`, `explicit` (the
controller's `explicitIds`). Plan-level `sessionRejectedIds` is persisted alongside (a small
companion table keyed by `sessionId`). Warmups and `estimatedSeconds` are not stored — resume
recomputes them as the planner does. Rows exist only for an **open** session: finishing, closing or
discarding a session deletes them. The table is transient and is **not** in backups. No foreign keys
or unique constraints, per house rules.

**Writes.** At session start (the PlanPreview → first ActiveSet transition), and on every
*committed* in-session plan change — swap, adjust weight, end exercise, HURT, in-session removal —
inside the same transaction as that change's other writes. The plan preview is never persisted.

**Resume** rebuilds through the live-session rules; position is still never stored:

- `done` from the session's logged `workout_sets`; `WorkoutSequence.next(plan.exercises, done)`
  picks the set. The persisted plan is the post-commit plan, so `plan + done` reconstructs position
  (the plan must reflect ended/HURT exercises exactly as the live state does).
- If the last logged set's `completedAt + REST_SECONDS` is in the future → `Resting` with the
  remaining seconds; otherwise → `ActiveSet`.
- If the resumed exercise has no working set logged, its warmups restart from the first.

**Deliberately not restored** (each falls back to the state already on disk):

- a staged rest's pending action — the swap/adjust/end/stop had not committed, so resume equals Undo;
- undo of the just-logged set — the set stays logged;
- the rest quip.

**Startup.** `closeOrphanedSessions` still runs synchronously in `onCreate` (and in the iOS
equivalent) ahead of the startup replay, and now sorts open sessions:

1. has plan rows **and** activity (last set's `completedAt`, else `startTime`) within **12 hours**
   → **resume candidate**: left open; the app navigates **automatically** into the workout screen
   and the controller rebuilds from the database;
2. stale, or no plan rows (includes every pre-v22 open session) → closed exactly as today (no sets →
   deleted; else `endTime` = latest set's `completedAt`, falling back to `startTime`);
3. more than one candidate (shouldn't happen) → the newest resumes, the rest close per rule 2.

The open session stays out of startup replay, as a live session does today. On iOS, HealthKit's
crash-recovery relaunch lands in case 1.

### 5. End workout…

The set ⋮ menu's **"Stop workout"** becomes **"End workout…"**, opening a confirmation dialog:

- **Save to history** — exactly today's Stop: staged rest (Undo works) → Done summary → replay.
- **Discard workout** — deletes the session, its sets and its plan rows via
  `WorkoutRepository.deleteSession` (the path History's delete uses, including its replay), then
  returns Home. No staged rest: the dialog was the confirmation. Available before any set is logged.
  **Kept on discard:** "no equipment" location exclusions (facts about the location) and HURT state
  (the injury is real; matches History delete).
- **Cancel.**

Both end the platform surface (`WorkoutLiveSurface`, `RestAlarm`); on iOS, Save finishes the
HealthKit workout and Discard discards it. With an explicit exit, killing the app is no longer the
way to abandon a workout, so resume can treat every recent open session as intended.

### 6. Order of work and checks

Each step is a commit (or several), and Android works after every one:

1. **Gradle restructure** — `:app` → `:androidApp`, empty KMP `:core`. All suites green.
2. **Library swaps in place** (still inside `:androidApp`), one at a time, each against golden
   output: `Clock`; `Decimal.format` (+ table test); kotlinx-datetime; kotlinx-json tree API (golden
   backup + Strava JSON); Ktor; `TokenStore`; `Logger`; `@Immutable` → stability config (+ compiler
   report). Swapping first makes the later move pure relocation.
3. **Room KMP port** — `transaction {}`, `SQLiteConnection` migrations, drivers, schema-JSON
   identity; migration tests on JVM and on the Android driver.
4. **Move into `:core`** — `domain/`, `data/`, controller files, `AppContainer`, with their tests
   (now JVM). `:core` must also compile for `iosSimulatorArm64`.
5. **DB v22 persist + resume, End workout…** — migration + test, startup sorting, controller resume,
   dialog.
6. **CLAUDE.md** — module layout, new test commands, the resume rule (replacing "It never resumes a
   session"), End workout semantics.

**Gates at every step:** all unit and instrumented tests green; `BeliefScoreTest` held-out score
unchanged (no belief math moves); the compose compiler report's skippable set unchanged; from step 4,
`:core` builds for iOS.

**Tests added:** `Decimal.format` table; golden backup/Strava JSON; `Migration21To22Test`; controller
resume (mid-rest, rest expired, after swap, mid-circuit, after HURT, killed during staged rest →
undo semantics); startup sorting (fresh / stale / legacy no-plan / multiple candidates); End workout
Save and Discard (rows gone, Home, session excluded from replay).

**Final device pass (emulator):** upgrade an existing install carrying a v21 database with real
history; start a workout; kill the process mid-rest; relaunch → lands in the rest with the right
time; End workout → Discard; End workout → Save.

**Main risk:** subtle behavior drift in the library swaps (number rounding, calendar time zones, JSON
escaping). Mitigated by doing them first, singly, each against golden output before any code moves.

### 7. Amendments found while planning (2026-09-24)

These supersede the sections above where they conflict.

1. **Android keeps Room's SupportSQLite path** (no `setDriver`), not `AndroidSQLiteDriver`: zero change
   for real users' databases, and the controller tests' gated-executor seams keep working. JVM tests and
   iOS use `BundledSQLiteDriver`. Room always calls `migrate(connection)`; on Android without a driver it
   receives a `SupportSQLiteConnection`, so connection-only migrations run on the user path unchanged.
2. **Room-backed instrumented tests move to `:core`'s `androidDeviceTest`**, not to the JVM (their
   fixtures depend on Android Room executors and they need `:core` internals). The JVM gets the pure
   tests, the backtest, and the `MigrationTestHelper` migration tests (19→20, 20→21, 21→22) via Room's
   JVM helper. The legacy hand-built migration tests stay instrumented on framework SQLite — the user path.
3. **Golden JSON is semantic, not byte-identical.** org.json writes object keys in hash order and
   `40.0` as `40`; the gate is "parses to the same tree, numbers compared by value" plus "the old
   golden file still imports to the same `WorkoutBackup`".
4. **No `Clock` injection.** `System.currentTimeMillis()` becomes a common `nowMs()` helper over
   `kotlin.time.Clock.System`; injecting time was not needed by anything in this sub-project.
5. **`Decimal.format` always uses `.`**; `String.format` used the device locale. The app is
   English-only. Java rounds the *shortest* decimal representation HALF_UP (verified: `1.005` → `1.01`,
   `0.15` → `0.2`), which is what `Decimal.format` reproduces.
6. **Platform interfaces in sub-project 1 are only the ones with a consumer in `:core`:** `TokenVault`
   (Tink; the Keychain on iOS — stores the three Strava token fields), `Logger`, `StravaNotifier` (toasts + notification, split out of `StravaExporter`),
   `StravaCredentials` (from `BuildConfig`). `LocationProvider`, `WorkoutLiveSurface` and `RestAlarm`
   are deferred to sub-projects 2/3: their consumers (ViewModels, the service) stay in `:androidApp`
   here, and `WorkoutSessionBus.notificationState` already is the live-surface feed.
7. **Persisted plan rows carry `ended`.** `done` is *not* purely derivable from logged sets: End
   exercise, HURT and a swap-after-logging mark an exercise finished without logging a set. Resume
   computes `done[id] = max(logged set count, if ended then sets else 0)`. Plan-level `sessionReps` and
   `sessionRejectedIds` live in a `session_plan` table (one row per open session).
8. **A resumed rest keeps Undo** for the last logged set (the row id and weight are on disk). A resumed
   *HURT* rest has no captured hurt-state row, so Undo there deletes the set but leaves HURT in place —
   the conservative direction, consistent with Discard keeping HURT.
9. **Plan writes go through one hook in `setState`**: a latest-wins writer persists the committed plan
   (a staged rest persists its *undo* target). The write is skipped once the session is closed or gone,
   so a late write can never resurrect plan rows for a finished or discarded session.
10. **Discard navigates Home through the existing `NavigationEvent.WorkoutCompleted`.**

### Out of scope for sub-project 1

Any Compose Multiplatform work, library swaps for Vico/reorderable/navigation, any Swift or Xcode
project, HealthKit, notifications on iOS, and distribution.
