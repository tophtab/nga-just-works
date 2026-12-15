package gov.anzong.androidnga.activity.compose.drawer

/** Identity-keyed callers own replacement; one keyed instance records its reveal lifecycle. */
internal class MiuixProfileRevealState {
    private var started = false
    var completed = false
        private set

    fun needsAnimation(): Boolean = !completed

    fun startIfNeeded(): Boolean {
        if (completed || started) return false
        started = true
        return true
    }

    fun finish() {
        started = true
        completed = true
    }

    fun clear() {
        started = false
        completed = false
    }
}