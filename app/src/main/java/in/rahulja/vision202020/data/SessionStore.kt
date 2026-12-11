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
     * Returns the saved session only if its bootCount equals currentBootCount. Both -1 (boot count
     * unavailable) is trusted ONLY for a plausible snapshot: codec validation plus the
     * future-anchor checks below must pass first, so a cross-boot resurrection still requires the
     * BOOT_COMPLETED clear to have failed (logged by BootReceiver, no retry) AND a deadline that
     * is plausible in this boot. A future screenOffAtMs always rejects (clock restart/corrupt).
     */
    suspend fun load(currentBootCount: Int, nowElapsedMs: Long = SystemClock.elapsedRealtime()): SessionSnapshot? {
        val raw = dataStore.data.first()[Keys.SESSION]
        val snapshot = SessionSnapshotCodec.decode(raw) ?: return null
        if (snapshot.bootCount != currentBootCount) return null
        // A screen-off time in the future is always impossible — clock restarted or data corrupt.
        if (snapshot.screenOffAtMs > nowElapsedMs) return null
        // Future anchors are impossible from a live process: a deadline can be at most one total
        // ahead of now (plus grace for the tick that saved it), a break can start at most grace ago.
        when (val status = snapshot.status) {
            is TimerStatus.Working ->
                if (status.deadlineTimestampMs > nowElapsedMs + status.totalSeconds * 1000L + FUTURE_ANCHOR_GRACE_MS) return null

            is TimerStatus.Snoozed ->
                if (status.deadlineTimestampMs > nowElapsedMs + status.totalSeconds * 1000L + FUTURE_ANCHOR_GRACE_MS) return null

            is TimerStatus.RestBreak ->
                if (status.breakStartedTimestampMs > nowElapsedMs + FUTURE_ANCHOR_GRACE_MS) return null

            is TimerStatus.Idle -> Unit
        }
        return snapshot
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
        const val FUTURE_ANCHOR_GRACE_MS = 60_000L
    }

    private object Keys {
        val SESSION = stringPreferencesKey("active_session_snapshot")
    }
}
