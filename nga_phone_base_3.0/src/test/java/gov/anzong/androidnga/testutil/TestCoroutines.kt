package gov.anzong.androidnga.testutil

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.coroutines.ContinuationInterceptor

internal suspend fun drain(steps: Int = 16) {
    repeat(steps) { yield() }
}

internal fun runVmTest(
    block: suspend CoroutineScope.(vmScope: CoroutineScope, dispatcher: CoroutineDispatcher) -> Unit,
) = runBlocking {
    val dispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
    val vmScope = CoroutineScope(coroutineContext + SupervisorJob())
    try {
        block(vmScope, dispatcher)
    } finally {
        vmScope.cancel()
    }
}
