# CLAUDE TODO

Bugs / cleanup ideas noticed out of scope. Triage and address when convenient.

Only open work belongs here. Something decided, accepted or finished is not a todo — it goes in
`CLAUDE.md` if the next reader needs it, and nowhere if they don't.

## iOS (from the 3a Simulator pass, 2026-09-25)

- **Saved-workout editor loses unsaved edits after process death on iOS.** On Android the editor
  restores from its `SavedStateHandle` snapshot; on iOS, Compose Multiplatform persists neither the
  `SavedStateHandle` nor the back stack across process death, so a relaunch opens at Home (the
  workout itself resumes fine — that is DB-backed). Fix would be an iOS saved-state store (e.g.
  encode the root `SavedStateRegistry` bundle to a file on `applicationDidEnterBackground`, restore
  in `IosApp.mainViewController`) — decide whether it is worth it; iOS users expect a force-quit
  to reset anyway, only a jetsam kill while backgrounded is the real case.
- **Welcome screen: "Intermediate" wraps to two lines inside its chip on iPhone 17** (402 pt).
  Check the same width on Android; probably iOS font metrics — shrink the chip text or let the
  row size by content.
- **History calendar only fills ~60% of the width on iPhone 17**, left-aligned. Compare with
  Android at the same width before calling it an iOS issue.
- **Exercises list, Cable Machine filter: the "Back" section header shows with no rows under it.**
  Compare with Android before calling it an iOS issue.
