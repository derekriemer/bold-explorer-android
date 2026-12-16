# ADR 0003: Session lifecycle when the app is removed from recents

Status: accepted (issue #54)

## Context
Swiping the app away left `LocationForegroundService` (START_STICKY) and the process alive, with
GPS running, a "tracking active" notification, and the debug haptic heartbeat still buzzing, while
beacon audio stopped via `GpsViewModel.onCleared()`. Navigation/recording state lives in the
ViewModel and is lost with the Activity, so a surviving service has no session behind it.

## Decision
Swiping away **always ends active navigation, recording and debug outputs** (policy 1). Rationale:
session state is not persisted, so a surviving session cannot be resumed or safely saved to a known
trail (#52, #57); battery and location use must never be invisible.

- `onTaskRemoved` -> `GpsBackgroundSession.endAllSessions()`, stop tracking, `stopSelf()`.
- The service returns `START_NOT_STICKY`; a process restart never revives a session-less service.
- `LocationSubscriberRegistry` is the declared list of features holding location. The service and
  `AccuracyHapticMonitor` register; `releaseAll()` revokes everyone. Debug haptics only collect and
  tick while registered.
- The notification names the active work and has a Stop action (`ACTION_STOP_ALL`).

Future background features must register and be excluded from teardown deliberately.

## Consequences
The Stop action clears session modes but the GPS ViewModel's own UI state is not reset if the
Activity is still open; a follow-up should have the ViewModel observe `GpsBackgroundSession`.
