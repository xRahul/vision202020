package `in`.rahulja.vision202020.data.session

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.rahulja.vision202020.data.session.SessionSnapshotCodec
import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import kotlinx.coroutines.flow.first

/** Separate file so session saves never re-emit user preferences (and vice versa). */
val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "vision_session")

/**
 * Persists the active session so a process death or OS service restart resumes the
 * same countdown instead of silently dropping it.
 */
class DataStoreSessionStore(private val dataStore: DataStore<Preferences>) : SessionRepository {

    /**
     * Returns the saved session only if its bootCount equals currentBootCount. A current boot
     * count of -1 means boot identity is unavailable, so NOTHING is ever restored (fail-safe;
     * the BOOT_COMPLETED clear plus a real bootCount is the normal path) — a saved -1 also
     * mismatches any real current count. A future screenOffAtMs always rejects.
     */
    // Convenience load stamping the current monotonic time at the platform boundary.
    suspend fun load(currentBootCount: Int): SessionSnapshot? = load(currentBootCount, SystemClock.elapsedRealtime())

    override suspend fun load(currentBootCount: Int, nowElapsedMs: Long): SessionSnapshot? {
        if (currentBootCount == -1) return null
        val raw = dataStore.data.first()[Keys.SESSION]
        val snapshot = SessionSnapshotCodec.decode(raw) ?: return null
        if (snapshot.bootCount != currentBootCount) return null
        // A screen-off time in the future is always impossible — clock restarted or data corrupt.
        if (snapshot.screenOffAtMs > nowElapsedMs) return null
        // Exact future anchors (no grace): a live process sets a running deadline at most one
        // total ahead of the save time, and a break never starts in the future. A PAUSED
        // Working deadline is stale/ignored downstream (resume uses remainingAtPauseMs), so
        // the deadline bound applies only when pauseReason == NONE.
        when (val status = snapshot.status) {
            is TimerStatus.Working ->
                if (status.pauseReason == PauseReason.NONE &&
                    status.deadlineTimestampMs > nowElapsedMs + status.totalSeconds * 1000L
                ) {
                    return null
                }

            is TimerStatus.Snoozed ->
                if (status.deadlineTimestampMs > nowElapsedMs + status.totalSeconds * 1000L) return null

            is TimerStatus.RestBreak ->
                if (status.breakStartedTimestampMs > nowElapsedMs) return null

            is TimerStatus.Idle -> Unit
        }
        return snapshot
    }

    override suspend fun save(snapshot: SessionSnapshot) {
        dataStore.edit { preferences ->
            preferences[Keys.SESSION] = SessionSnapshotCodec.encode(snapshot)
        }
    }

    override suspend fun clear() {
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

    private object Keys {
        val SESSION = stringPreferencesKey("active_session_snapshot")
    }
}
