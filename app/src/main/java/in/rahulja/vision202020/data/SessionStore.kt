package `in`.rahulja.vision202020.data

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.rahulja.vision202020.domain.SessionSnapshot
import `in`.rahulja.vision202020.domain.SessionSnapshotCodec
import `in`.rahulja.vision202020.domain.TimerStatus
import kotlinx.coroutines.flow.first

/** Separate file so session saves never re-emit user preferences (and vice versa). */
val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "vision_session")

/**
 * Persists the active session so a process death or OS service restart resumes the
 * same countdown instead of silently dropping it.
 */
class SessionStore(private val dataStore: DataStore<Preferences>) {

    /**
     * Returns the saved session only if it belongs to the current boot. When the boot count is
     * unavailable (-1) a deadline far ahead of elapsedRealtime, or a screen-off time ahead of it,
     * means the clock restarted.
     *
     * If the snapshot was also saved with bootCount == -1 (device doesn't support boot count),
     * we trust its deadline — the far-future heuristic only applies when the snapshot has a real
     * boot count but the current device doesn't. However, a future screenOffAtMs is always
     * treated as corruption (clock restart or bad data) regardless of boot count.
     */
    suspend fun load(currentBootCount: Int, nowElapsedMs: Long = SystemClock.elapsedRealtime()): SessionSnapshot? {
        val raw = dataStore.data.first()[Keys.SESSION]
        val snapshot = SessionSnapshotCodec.decode(raw) ?: return null
        if (snapshot.bootCount != currentBootCount) return null
        // A screen-off time in the future is always impossible — clock restarted or data corrupt.
        if (snapshot.screenOffAtMs > nowElapsedMs) return null
        // Far-future deadline heuristic: only when snapshot has real boot count but current doesn't.
        if (currentBootCount == -1 && snapshot.bootCount != -1 && snapshot.farFuture(nowElapsedMs)) {
            return null
        }
        return snapshot
    }

    private fun SessionSnapshot.farFuture(nowElapsedMs: Long): Boolean {
        val limit = nowElapsedMs + MAX_AHEAD_MS
        return when (val s = status) {
            is TimerStatus.Working -> !s.isScreenPaused && s.deadlineTimestampMs > limit
            is TimerStatus.RestBreak -> s.breakStartedTimestampMs > limit
            is TimerStatus.Snoozed -> s.deadlineTimestampMs > limit
            is TimerStatus.Idle -> false
        }
    }

    suspend fun save(snapshot: SessionSnapshot) {
        dataStore.edit { preferences ->
            preferences[Keys.SESSION] = SessionSnapshotCodec.encode(snapshot)
        }
    }

    suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.remove(Keys.SESSION)
        }
    }

    /** Removes the session key that used to live in the shared preferences file. */
    suspend fun clearLegacy(prefsStore: DataStore<Preferences>) {
        prefsStore.edit { preferences ->
            preferences.remove(Keys.SESSION)
        }
    }

    private companion object {
        // Derived from PreferenceLimits.WORK_MINUTES.max (30 min) plus margin for
        // clock drift (NTP slew, manual clock change) and restore latency after boot.
        // If boot count is unknown (-1) but snapshot has a real boot count, a deadline
        // beyond this limit indicates clock corruption.
        const val MAX_AHEAD_MS = 45 * 60 * 1000L
    }

    private object Keys {
        val SESSION = stringPreferencesKey("active_session_snapshot")
    }
}
