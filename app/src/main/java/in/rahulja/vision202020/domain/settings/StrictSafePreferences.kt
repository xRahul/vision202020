package `in`.rahulja.vision202020.domain.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

/**
 * Fail-closed preferences used whenever a DataStore read fails: shipped defaults
 * with strict mode on, so a read failure can never authorize skipping a break.
 * Single owner for the service, ViewModel, break screen, tile and widget fallbacks.
 */
val STRICT_SAFE_PREFERENCES: UserPreferences = UserPreferences(strictMode = true)

/** This read model, but forced fail-closed (used to retain last-known values safely). */
fun UserPreferences.strictSafeCopy(): UserPreferences = copy(strictMode = true)

/**
 * Replaces a failed [Flow] with one [fallback] emission, then completes.
 * Cancellation always propagates. [onError] observes the failure (logging, error
 * events) before the fallback is emitted.
 */
fun Flow<UserPreferences>.strictSafeOnError(
    fallback: suspend () -> UserPreferences = { STRICT_SAFE_PREFERENCES },
    onError: (Throwable) -> Unit = {}
): Flow<UserPreferences> = catch { exception ->
    if (exception is CancellationException) throw exception
    onError(exception)
    emit(fallback())
}
