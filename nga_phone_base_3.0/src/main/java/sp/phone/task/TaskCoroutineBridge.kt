package sp.phone.task

import gov.anzong.androidnga.common.util.NLog
import gov.anzong.androidnga.common.util.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared Coroutines transport helpers for fire-and-forget and callback tasks. */
object TaskCoroutineBridge {

    internal val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun <T> launchIo(
        ioDispatcher: CoroutineDispatcher,
        onError: ((Throwable) -> Unit)?,
        onSuccess: (T) -> Unit,
        block: suspend () -> T,
    ): Job = sharedScope.launch {
        suspendRunCatching { withContext(ioDispatcher) { block() } }
            .onSuccess(onSuccess)
            .onFailure { onError?.invoke(it) }
    }

    internal fun launchFireAndForget(
        tag: String,
        block: suspend () -> Unit,
    ): Job = sharedScope.launch {
        suspendRunCatching { block() }
            .onFailure { NLog.e(tag, it.message ?: it.javaClass.simpleName) }
    }

    fun <T> runAsync(
        work: () -> T,
        onResult: (T) -> Unit,
        onError: ((Throwable) -> Unit)? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = launchIo(ioDispatcher, onError, onResult) { work() }
}
