package gov.anzong.androidnga.launcher

/** Pure alias-only policy; the Android adapter never exposes a setter for the real MainActivity. */
object LauncherIconPolicy {
    enum class Alias { CLASSIC, MIUIX }

    enum class Status { ALREADY_SYNCED, APPLIED, CLASSIC_FALLBACK, FAILED }

    interface Components {
        fun isMainEnabled(): Boolean
        fun isEnabled(alias: Alias): Boolean
        fun resolvesToMain(alias: Alias): Boolean
        fun setEnabled(alias: Alias, enabled: Boolean)
        fun setAtomically(selected: Alias)
    }

    class Result(
        @JvmField val status: Status,
        @JvmField val failure: RuntimeException?,
    )

    /** Keep the persisted appearance as the only input; never predict a preference write. */
    @JvmStatic
    fun sync(miuixStyle: Boolean, atomic: Boolean, components: Components): Result {
        val selected = if (miuixStyle) Alias.MIUIX else Alias.CLASSIC
        return try {
            requireMain(components)
            if (isSelected(components, selected)) {
                return Result(Status.ALREADY_SYNCED, null)
            }
            select(components, selected, atomic)
            requireSelected(components, selected)
            Result(Status.APPLIED, null)
        } catch (failure: RuntimeException) {
            try {
                restoreClassic(components, atomic)
                requireSelected(components, Alias.CLASSIC)
                Result(Status.CLASSIC_FALLBACK, failure)
            } catch (recoveryFailure: RuntimeException) {
                failure.addSuppressed(recoveryFailure)
                Result(Status.FAILED, failure)
            }
        }
    }

    private fun restoreClassic(components: Components, atomic: Boolean) {
        requireMain(components)
        if (isSelected(components, Alias.CLASSIC)) {
            return
        }
        if (atomic) {
            try {
                select(components, Alias.CLASSIC, true)
                requireSelected(components, Alias.CLASSIC)
                return
            } catch (_: RuntimeException) {
                // An OEM can reject the batch API. Recovery may use enable-before-disable;
                // it must never remove the last working launcher just to restore exclusivity.
            }
        }
        select(components, Alias.CLASSIC, false)
    }

    private fun select(components: Components, selected: Alias, atomic: Boolean) {
        requireMain(components)
        if (atomic) {
            components.setAtomically(selected)
        } else {
            components.setEnabled(selected, true)
            // Verify the replacement's real MAIN/LAUNCHER resolution BEFORE retiring the old one.
            if (!components.isEnabled(selected) || !components.resolvesToMain(selected)) {
                throw IllegalStateException("Replacement launcher does not resolve to Main: $selected")
            }
            requireMain(components)
            components.setEnabled(other(selected), false)
        }
    }

    private fun isSelected(components: Components, selected: Alias): Boolean {
        return components.isEnabled(selected) && !components.isEnabled(other(selected)) &&
            components.resolvesToMain(selected)
    }

    private fun requireSelected(components: Components, selected: Alias) {
        requireMain(components)
        if (!isSelected(components, selected)) {
            throw IllegalStateException("Launcher readback did not select $selected")
        }
    }

    private fun requireMain(components: Components) {
        if (!components.isMainEnabled()) {
            throw IllegalStateException("Real MainActivity must remain enabled")
        }
    }

    private fun other(alias: Alias): Alias {
        return if (alias == Alias.CLASSIC) Alias.MIUIX else Alias.CLASSIC
    }
}
