package sp.phone.mvp.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Callable

/**
 * Lightweight Coroutines dispatcher for legacy Java callers migrating off `Observable.fromCallable`.
 */
object ArticleAsyncRunner {
    private val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun interface Consumer<T> {
        fun accept(value: T)
    }

    fun interface ErrorConsumer {
        fun accept(error: Throwable)
    }

    @JvmStatic
    @JvmOverloads
    fun <T> run(
        callable: Callable<T>,
        onSuccess: Consumer<T>,
        onError: ErrorConsumer? = null,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Job = sharedScope.launch {
        try {
            val result = withContext(ioDispatcher) { callable.call() }
            onSuccess.accept(result)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError?.accept(t)
        }
    }
}
