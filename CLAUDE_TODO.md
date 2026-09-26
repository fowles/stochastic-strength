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

- **A `rest-over` delivered while the app is in the foreground still lands in the lock-screen /
  Notification Center list.** `ForegroundNotificationPolicy` answers `willPresent` with no options,
  which hides the banner (seen in the 3b Simulator pass), but the delivered alert was later listed on
  the lock screen ("Rest over · Next: Set 2 · Farmer's Carry", 2m ago) for a rest the user had
  already watched run out in the app. Consider `removeDeliveredNotificationsWithIdentifiers(["rest-over"])`
  when a rest ends in the foreground (and when a rest is left, which also clears a stale one from a
  dead process — `RestAlarm.cancel()` removes only *pending* requests).

