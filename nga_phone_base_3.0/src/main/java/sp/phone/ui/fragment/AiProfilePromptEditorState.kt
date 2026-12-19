package sp.phone.ui.fragment

import sp.phone.ai.AiProfilePrompt

/** Separates the accepted settings draft from edits in an open, cancellable prompt dialog. */
class AiProfilePromptEditorState {

    private var prompt: AiProfilePrompt = AiProfilePrompt.DEFAULT
    private var selectedStyle: AiProfilePrompt.Style? = null
    private var customText: String = ""
    private var editing: Boolean = false
    private var generation: Long = 0L

    fun reset(value: AiProfilePrompt) {
        close()
        prompt = value
    }

    fun getPrompt(): AiProfilePrompt = prompt

    fun open(): Long {
        close()
        selectedStyle = prompt.style
        customText = prompt.customText
        editing = true
        return generation
    }

    fun isEditing(): Boolean = editing

    fun isActive(editorGeneration: Long): Boolean = editing && generation == editorGeneration

    fun getSelectedStyle(): AiProfilePrompt.Style? = selectedStyle

    fun selectStyle(style: AiProfilePrompt.Style?) {
        if (editing) {
            selectedStyle = style
        }
    }

    fun getCustomText(): String = customText

    fun setCustomText(text: String) {
        if (editing) {
            customText = text
        }
    }

    fun confirm(): AiProfilePrompt {
        check(editing) { "Profile prompt editor is closed" }
        // Validation must succeed before the accepted draft is replaced or the dialog is closed.
        val updated = AiProfilePrompt(selectedStyle, customText)
        prompt = updated
        close()
        return prompt
    }

    fun close() {
        generation++
        editing = false
        selectedStyle = null
        customText = ""
    }
}
