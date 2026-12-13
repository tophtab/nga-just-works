package androidx.lifecycle

// Controlled JVM boundary, not Android lifecycle/Bundle evidence.
class SavedStateHandle(initial: Map<String, Any?> = emptyMap()) {
    private val values = initial.toMutableMap()
    @Suppress("UNCHECKED_CAST") operator fun <T> get(key: String): T? = values[key] as T?
    operator fun <T> set(key: String, value: T?) { values[key] = value }
    fun snapshot(): Map<String, Any?> = values.toMap()
}
