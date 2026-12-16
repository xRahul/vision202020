package `in`.rahulja.vision202020.domain.util

import kotlinx.coroutines.CancellationException

/** Like [runCatching], but rethrows [CancellationException] so cancelled coroutines still stop. */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}
