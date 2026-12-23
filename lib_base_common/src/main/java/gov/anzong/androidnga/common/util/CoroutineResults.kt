package gov.anzong.androidnga.common.util

import kotlin.coroutines.cancellation.CancellationException

/**
 * Like [runCatching], but always rethrows [CancellationException] so coroutine
 * cancellation is never swallowed as a failure.
 */
inline fun <T> suspendRunCatching(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (t: Throwable) {
    Result.failure(t)
}
