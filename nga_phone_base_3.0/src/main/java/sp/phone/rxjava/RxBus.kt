package sp.phone.rxjava

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/**
 * SharedFlow-backed in-process event bus replacing the legacy RxJava2 PublishProcessor.
 */
object RxBus {

    private val scope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    private val _events = MutableSharedFlow<Any>(extraBufferCapacity = 64)
    val events: SharedFlow<Any> = _events.asSharedFlow()

    @JvmStatic
    fun getInstance(): RxBus = this

    fun post(obj: Any) {
        _events.tryEmit(obj)
    }

    fun interface EventListener<T> {
        fun onEvent(event: T)
    }

    fun interface Subscription {
        fun cancel()
    }

    fun <T : Any> subscribe(clazz: Class<T>, listener: EventListener<T>): Subscription {
        val job: Job = scope.launch {
            _events.collect { event ->
                if (clazz.isInstance(event)) {
                    @Suppress("UNCHECKED_CAST")
                    listener.onEvent(event as T)
                }
            }
        }
        return Subscription { job.cancel() }
    }

    inline fun <reified T : Any> flowOf(): Flow<T> = events.filterIsInstance()
}
