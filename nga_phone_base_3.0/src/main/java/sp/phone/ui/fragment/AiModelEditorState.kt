package sp.phone.ui.fragment

import java.util.Collections

/** Transient model choices for one settings draft. Contains no endpoint or credentials. */
class AiModelEditorState {

    enum class LoadStatus {
        LOADING,
        READY,
        EMPTY,
        FAILED,
    }

    private var models: List<String> = emptyList()
    private var customModel: String = ""
    private var selectedModel: String? = null
    private var loadStatus: LoadStatus = LoadStatus.EMPTY
    private var generation: Long = 0L
    private var open: Boolean = false

    fun open(currentModel: String): Long {
        close()
        open = true
        customModel = currentModel
        selectedModel = if (models.contains(currentModel)) currentModel else null
        loadStatus = LoadStatus.LOADING
        return generation
    }

    fun isActive(requestGeneration: Long): Boolean = open && generation == requestGeneration

    fun modelsLoaded(requestGeneration: Long, result: List<String>): Boolean {
        if (!isActive(requestGeneration) || loadStatus != LoadStatus.LOADING) {
            return false
        }
        loadStatus = if (result.isEmpty()) LoadStatus.EMPTY else LoadStatus.READY
        if (result.isNotEmpty()) {
            models = Collections.unmodifiableList(ArrayList(result))
        }
        // Discovery only changes the choices. It never changes the current input or selection.
        return true
    }

    fun loadFailed(requestGeneration: Long): Boolean {
        if (!isActive(requestGeneration) || loadStatus != LoadStatus.LOADING) {
            return false
        }
        loadStatus = LoadStatus.FAILED
        return true
    }

    fun getModels(): List<String> {
        val selected = selectedModel
        if (selected == null || models.contains(selected)) {
            return models
        }
        // A refresh may omit a model selected while loading. Keep that choice visible this time.
        val choices = ArrayList(models)
        choices.add(selected)
        return Collections.unmodifiableList(choices)
    }

    fun getLoadStatus(): LoadStatus = loadStatus

    fun selectModel(model: String?) {
        selectedModel = model
    }

    fun selectCustom() {
        selectedModel = null
    }

    fun isCustom(): Boolean = selectedModel == null

    fun setCustomModel(model: String) {
        customModel = model
    }

    fun getCustomModel(): String = customModel

    fun getModel(): String? = if (isCustom()) customModel else selectedModel

    fun close() {
        generation++
        open = false
        customModel = ""
        selectedModel = null
    }

    fun clearModels() {
        close()
        models = emptyList()
    }
}
