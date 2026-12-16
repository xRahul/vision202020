package `in`.rahulja.vision202020.domain.port

import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot

/** Narrow persistence port for the active session snapshot (survives process death). */
interface SessionRepository {
    suspend fun load(currentBootCount: Int, nowElapsedMs: Long): SessionSnapshot?
    suspend fun save(snapshot: SessionSnapshot)
    suspend fun clear()
}
