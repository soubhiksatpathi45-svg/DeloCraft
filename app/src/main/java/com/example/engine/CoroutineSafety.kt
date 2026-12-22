package com.example.engine

import kotlin.coroutines.cancellation.CancellationException

/**
 * Like [runCatching], except [CancellationException] is always rethrown so structured
 * concurrency cancellation is never converted into a user-facing error dialog.
 */
internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Throwable) {
        Result.failure(e)
    }
}
