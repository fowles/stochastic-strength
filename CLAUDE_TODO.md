# CLAUDE TODO

Bugs / cleanup ideas noticed out of scope. Triage and address when convenient.

Only open work belongs here. Something decided, accepted or finished is not a todo — it goes in
`CLAUDE.md` if the next reader needs it, and nowhere if they don't.

## iOS (from the 3a Simulator pass, 2026-09-25)

- **Welcome screen: "Intermediate" wraps to two lines inside its chip on iPhone 17** (402 pt).
  Check the same width on Android; probably iOS font metrics — shrink the chip text or let the
  row size by content.
- **History calendar only fills ~60% of the width on iPhone 17**, left-aligned. Compare with
  Android at the same width before calling it an iOS issue.
- **Exercises list, Cable Machine filter: the "Back" section header shows with no rows under it.**
  Compare with Android before calling it an iOS issue.

## iOS keep-alive (from 3b, 2026-09-25)

- **A suspended mid-rest ticker schedules a second, late `rest-over`.** If the process is suspended
  mid-rest with no HealthKit session running (e.g. Health access denied), the controller's
  `delay(1000)` rest ticker stalls; on return `now + secondsRemaining` has shifted by more than
  `COUNTDOWN_TOLERANCE_MS`, so `RestAlarmCollector` schedules a second `rest-over` at the later time
  (hidden in the foreground, but it fires if the user leaves the app again), and the Live Activity's
  end date jumps with it. Fix: give `Resting` a wall-clock rest end in `:core` and derive the
  remaining seconds from it, so the ticker can stall without moving the end.
- **A `rest-over` delivered while the app is in the foreground still lands in the lock-screen /
  Notification Center list.** `ForegroundNotificationPolicy` answers `willPresent` with no options,
  which hides the banner (seen in the 3b Simulator pass), but the delivered alert was later listed on
  the lock screen ("Rest over · Next: Set 2 · Farmer's Carry", 2m ago) for a rest the user had
  already watched run out in the app. Consider `removeDeliveredNotificationsWithIdentifiers(["rest-over"])`
  when a rest ends in the foreground (and when a rest is left, which also clears a stale one from a
  dead process — `RestAlarm.cancel()` removes only *pending* requests).

## Sub-project 4 (from the 3a final review, 2026-09-25)

- **`androidApp/build.gradle.kts` reads `STOCHASTIC_UPLOAD_*` properties with `.get()`**, so
  configuring `:androidApp` fails outright on a machine with no release-signing properties set
  (e.g. an Xcode build's Gradle framework phase on a fresh machine, which only needs `:ui`).
  Default them or make the read lazy so `:androidApp` isn't required to configure cleanly for an
  iOS-only build.
- **`iosApp/project.yml`'s `MARKETING_VERSION` / `CURRENT_PROJECT_VERSION` are literals that
  duplicate `gradle.properties`** (`appVersionName`/`appVersionCode`) until sub-project 4 wires a
  generated `Version.xcconfig` — see spec §1 and §6 amendment 3. Keep them in sync by hand until
  then.
