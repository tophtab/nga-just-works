package sp.phone.ai.summary

import sp.phone.ai.AiConfig
import java.util.concurrent.Executor

/**
 * Owns one summary request. Public actions run on the UI executor; all callbacks are marshalled
 * onto that same executor. Generation and owner checks also cover callbacks after cancellation.
 */
class SummaryController @JvmOverloads constructor(
    private val configs: ConfigSource,
    private val model: Model,
    private val executor: Executor,
    private val currentTarget: () -> String?,
    private val listener: Listener,
    private val configExecutor: Executor? = null,
) {

    fun interface Cancelable {
        fun cancel()

        companion object {
            val NONE: Cancelable = Cancelable { }
        }
    }

    fun interface ConfigSource {
        @Throws(Exception::class)
        fun load(): AiConfig?
    }

    interface Callback {
        /** Cumulative projections of one model message; input sources do not publish progress. */
        fun onProgress(answer: String?, reasoning: String?) {
        }

        fun onSuccess(text: String?)

        fun onError(safeMessage: String?)
    }

    fun interface InputSource {
        /** Compose input using this request's validated configuration snapshot. */
        fun load(config: AiConfig, callback: Callback): Cancelable
    }

    fun interface Model {
        fun summarize(config: AiConfig, prompt: String, callback: Callback): Cancelable
    }

    enum class Status { IDLE, LOADING, SUCCESS, ERROR }

    class State(
        val status: Status,
        answer: String?,
        reasoning: String?,
        errorMessage: String?,
    ) {
        val answer: String = answer ?: ""
        val reasoning: String = reasoning ?: ""
        val errorMessage: String = errorMessage ?: ""

        val text: String
            get() = if (status == Status.ERROR) errorMessage else answer

        val copyText: String
            get() = if (status == Status.SUCCESS || status == Status.ERROR) answer else ""
    }

    interface Listener {
        fun onState(state: State)

        fun onConfigurationRequired()
    }

    private val updatesLock = Any()

    // Guarded by updatesLock. At most one model-update runnable is queued across generations.
    private var queuedUpdate: Pending? = null
    private var updateScheduled = false
    private var generation = 0L
    private var active: Pending? = null

    var state: State = State(Status.IDLE, "", "", "")
        private set

    private class Pending(
        val generation: Long,
        val target: String,
    ) {
        var input: Cancelable = Cancelable.NONE
        var model: Cancelable = Cancelable.NONE
        var inputDelivered = false
        var complete = false

        // Guarded by the controller's updatesLock; transport callbacks never read UI-owned fields.
        var snapshot: State = State(Status.LOADING, "", "", "")
        var updatesClosed = false
    }

    fun start(target: String, source: InputSource) {
        cancel()
        val request = Pending(generation, target)
        active = request
        if (!isCurrent(request)) {
            return
        }
        if (configExecutor == null) {
            val config = loadConfig(request)
            if (config == null || !isCurrent(request)) {
                return
            }
            publish(State(Status.LOADING, "", "", ""))
            if (!isCurrent(request)) {
                return
            }
            beginInput(request, config, source)
        } else {
            publish(State(Status.LOADING, "", "", ""))
            if (!isCurrent(request)) {
                return
            }
            loadConfigAsync(request) { config ->
                beginInput(request, config, source)
            }
        }
    }

    private fun beginInput(request: Pending, config: AiConfig, source: InputSource) {
        try {
            val input = source.load(
                config,
                object : Callback {
                    override fun onSuccess(prompt: String?) {
                        executor.execute { acceptInput(request, config, prompt) }
                    }

                    override fun onError(message: String?) {
                        executor.execute {
                            if (isCurrent(request) && !request.inputDelivered) {
                                request.inputDelivered = true
                                fail(request, message)
                            }
                        }
                    }
                },
            )
            if (isCurrent(request) && !request.inputDelivered) {
                request.input = input
            } else {
                input.cancel()
            }
        } catch (_: RuntimeException) {
            fail(request, "无法读取总结内容，请重试")
        }
    }

    private fun acceptInput(request: Pending, initialConfig: AiConfig, prompt: String?) {
        if (!isCurrent(request) || request.inputDelivered) {
            return
        }
        request.inputDelivered = true
        loadConfigAsync(request) { config ->
            beginSummarize(request, initialConfig, config, prompt)
        }
    }

    private fun beginSummarize(
        request: Pending,
        initialConfig: AiConfig,
        config: AiConfig,
        prompt: String?,
    ) {
        if (!sameConfig(initialConfig, config)) {
            fail(request, "AI 配置已变化，请重新发起总结")
            return
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            fail(request, "没有可用于总结的内容")
            return
        }
        try {
            val call = model.summarize(
                config,
                prompt,
                object : Callback {
                    override fun onProgress(answer: String?, reasoning: String?) {
                        enqueueModelUpdate(request, Status.LOADING, answer, reasoning)
                    }

                    override fun onSuccess(text: String?) {
                        enqueueModelUpdate(request, Status.SUCCESS, text, "")
                    }

                    override fun onError(message: String?) {
                        enqueueModelUpdate(request, Status.ERROR, message, "")
                    }
                },
            )
            if (isCurrent(request)) {
                request.model = call
            } else {
                call.cancel()
            }
        } catch (_: RuntimeException) {
            fail(request, "无法发起 AI 总结，请检查配置后重试")
        }
    }

    private fun enqueueModelUpdate(
        request: Pending,
        status: Status,
        text: String?,
        reasoning: String?,
    ) {
        synchronized(updatesLock) {
            if (request.updatesClosed) {
                return
            }
            val previous = request.snapshot
            request.snapshot = when (status) {
                Status.LOADING -> State(status, text, reasoning, "")
                Status.SUCCESS -> State(status, text, previous.reasoning, "")
                Status.ERROR -> State(status, previous.answer, previous.reasoning, text)
                else -> throw IllegalArgumentException("Invalid model update status")
            }
            request.updatesClosed = status != Status.LOADING
            queuedUpdate = request
            if (updateScheduled) {
                return
            }
            updateScheduled = true
        }
        executor.execute(::deliverModelUpdate)
    }

    private fun deliverModelUpdate() {
        var request: Pending?
        var snapshot: State?
        synchronized(updatesLock) {
            request = queuedUpdate
            snapshot = request?.snapshot
            queuedUpdate = null
            updateScheduled = false
        }
        val activeRequest = request ?: return
        val currentSnapshot = snapshot ?: return
        if (!isCurrent(activeRequest)) {
            return
        }
        if (currentSnapshot.status == Status.LOADING) {
            publish(currentSnapshot)
        } else {
            finish(activeRequest, currentSnapshot)
        }
    }

    private fun loadConfigAsync(request: Pending, onLoaded: (AiConfig) -> Unit) {
        val bgExecutor = configExecutor
        if (bgExecutor == null) {
            val config = loadConfig(request)
            if (config != null && isCurrent(request)) {
                onLoaded(config)
            }
            return
        }
        try {
            bgExecutor.execute {
                val result = try {
                    Result.success(configs.load())
                } catch (e: Exception) {
                    Result.failure<AiConfig?>(e)
                }
                executor.execute {
                    if (!isCurrent(request)) {
                        return@execute
                    }
                    result.fold(
                        onSuccess = { config ->
                            if (config == null) {
                                cancel()
                                listener.onConfigurationRequired()
                            } else if (isCurrent(request)) {
                                onLoaded(config)
                            }
                        },
                        onFailure = {
                            fail(request, "无法读取 AI 配置，请在 AI 设置中重新保存")
                        },
                    )
                }
            }
        } catch (_: RuntimeException) {
            fail(request, "无法读取 AI 配置，请在 AI 设置中重新保存")
        }
    }

    private fun loadConfig(request: Pending): AiConfig? {
        return try {
            val config = configs.load()
            if (config == null) {
                if (isCurrent(request)) {
                    cancel()
                    listener.onConfigurationRequired()
                }
                null
            } else {
                config
            }
        } catch (_: Exception) {
            fail(request, "无法读取 AI 配置，请在 AI 设置中重新保存")
            null
        }
    }

    private fun isCurrent(request: Pending): Boolean {
        if (active !== request || generation != request.generation || request.complete) {
            return false
        }
        if (request.target != currentTarget()) {
            cancel()
            return false
        }
        return true
    }

    private fun fail(request: Pending, message: String?) {
        if (!isCurrent(request)) {
            return
        }
        val failure: State
        synchronized(updatesLock) {
            if (request.updatesClosed) {
                return
            }
            request.updatesClosed = true
            failure = State(
                Status.ERROR,
                request.snapshot.answer,
                request.snapshot.reasoning,
                message,
            )
            request.snapshot = failure
            if (queuedUpdate === request) {
                queuedUpdate = null
            }
        }
        finish(request, failure)
    }

    private fun finish(request: Pending, result: State) {
        if (!isCurrent(request)) {
            return
        }
        request.complete = true
        request.input.cancel()
        request.model.cancel()
        publish(result)
    }

    private fun publish(next: State) {
        state = next
        listener.onState(state)
    }

    fun cancel() {
        generation++
        val previous = active
        active = null
        synchronized(updatesLock) {
            if (previous != null) {
                previous.updatesClosed = true
                previous.snapshot = State(Status.IDLE, "", "", "")
            }
            queuedUpdate = null
            // Keep updateScheduled until its runnable drains, even after retry or dismissal.
        }
        if (previous != null) {
            previous.input.cancel()
            previous.model.cancel()
        }
        state = State(Status.IDLE, "", "", "")
    }

    companion object {
        private fun sameConfig(first: AiConfig, second: AiConfig): Boolean {
            return first.endpoint == second.endpoint &&
                first.model == second.model &&
                first.apiKey == second.apiKey &&
                first.profilePrompt == second.profilePrompt
        }
    }
}
