# Failure Modes & Mitigations

| # | Failure Mode | Detection | Mitigation | Residual Risk |
|---|--------------|-----------|------------|---------------|
| 1 | **Foreground service killed by OS** (low memory, battery optimization) | Service `onDestroy()` called; `START_STICKY` triggers `onStartCommand()` with null intent | Service returns `START_STICKY`; on restart, `SessionRestorer` restores the snapshot from `DataStoreSessionStore` and re-registers ticker | Brief gap (≤ few seconds) before ticker resumes; user sees no break if gap < tick interval |
| 2 | **Ticker misses deadline** (Doze, thread starvation) | Next tick compares `elapsedRealtime()` vs stored deadline; drift detected immediately | Deadline-based timing: if `now ≥ deadline`, transition fires immediately; no accumulated drift | If device sleeps > tick interval, break fires late but never early |
| 3 | **Clock skew / NTP / user time change** | Not directly detected — wall clock never used for timing | All deadlines and intervals use `SystemClock.elapsedRealtime()` (monotonic); wall clock (`currentTimeMillis()`) used only for display | Display timestamps may jump; timing logic unaffected |
| 4 | **Process death** (OOM, crash) | `DataStoreSessionStore` snapshot saved on every state change via `SessionWriteLane` | Same-boot service restart: `SessionRestorer` validates boot count + exact future-anchor bounds and restores; `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` clear the snapshot and start fresh only when `startOnBoot` is enabled | Unsaved state between last snapshot and death lost (max one sync lane delay) |
| 5 | **Permission revoked** (`SYSTEM_ALERT_WINDOW`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`) | `Settings.canDrawOverlays()`, `NotificationManagerCompat.areNotificationsEnabled()`, `NotificationManager.canUseFullScreenIntent()` checked before each use | Degrade gracefully: overlay → full-screen notification; notification actions filtered by `BreakActionPolicy`; widget/tile remain functional | User may miss break if all notification channels blocked; widget/tile still trigger |
| 6 | **BootCompleted not received** (some OEMs) | Absence of restore/auto-start after boot; `MY_PACKAGE_REPLACED` also fires on update | `BootReceiver` clears stale snapshots on both actions and starts a fresh session when `startOnBoot` is enabled; otherwise the session starts when the user taps Start | No automatic background recovery on affected OEMs; user starts manually |
| 7 | **DataStore corruption** | `SerializationException` / `CorruptionException` caught on read | Catch → log → reset to clean `Idle` state; corrupt file deleted | Current session lost; app starts fresh next launch |
| 8 | **Overlay window leaked** | `WindowManagerGlobal` leak detection (strict mode); `onDestroy()` not called | `dismissOverlay()` in `onDestroy()`; `ComposeView.disposeComposition()`; `WindowManager.removeView()` in `finally` block | Leak possible if process killed before `onDestroy()`; OS reclaims on process death |
| 9 | **Widget/tile out of sync** | Not applicable — both observe `StateFlow` from the app-scoped `TimerStateStore` | No polling, no IPC; `StateFlow` emits to all collectors (widget, tile, UI) atomically | None — single source of truth |
| 10 | **Strict mode bypass attempt** | Hold-to-confirm gesture detected on break screen; notification action intents validated | Skip only via hold-to-confirm (≥ 2s) on break screen; notification actions filtered by `BreakActionPolicy` | Determined user could still force-close app; no technical bypass of hold-to-confirm |

---

## Taxonomy Summary

| Category | Modes |
|----------|-------|
| **OS / Platform** | 1, 2, 3, 6 |
| **Process / Data** | 4, 7 |
| **Permissions** | 5 |
| **Resource Leaks** | 8 |
| **Architecture** | 9 |
| **User / Security** | 10 |

## Detection Strategy

- **Proactive**: Permission checks before use (`canDrawOverlays()`, `areNotificationsEnabled()`)
- **Reactive**: Exception handling (`SerializationException`, `WindowLeaked`)
- **Self-healing**: `START_STICKY`, deadline comparison, `StateFlow` reactivity
- **Bootstrap**: `BootReceiver` handles `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED`; service restore runs in controller start via `SessionRestorer`

## Mitigation Principles

1. **Monotonic time only** for all timing — eliminates clock-skew class entirely
2. **Snapshot on every state change** — bounds data loss to one tick
3. **Degrade, don't crash** — permissions optional; core timer runs without overlay/notifications
4. **Single source of truth** — app-scoped `TimerStateStore` + persisted `DataStoreSessionStore` snapshots eliminate sync bugs
5. **User intent required for bypass** — hold-to-confirm prevents accidental/automated skip

## Residual Risk Assessment

| Risk | Likelihood | Impact | Accepted? |
|------|------------|--------|-----------|
| Break fires late after deep Doze | Medium | Low (user still gets break) | Yes |
| Session lost on OOM between snapshots | Low | Low (one tick) | Yes |
| Overlay never shows if permission revoked | Medium | Medium (fallback to notification) | Yes |
| No auto-start/restore on OEM without BOOT_COMPLETED | Low | Medium (user starts manually) | Yes |
| Determined user force-closes to skip | Low | Low (intentional act) | Yes |

All residual risks accepted: core invariant (20-20-20 cadence) holds; UX degrades gracefully.