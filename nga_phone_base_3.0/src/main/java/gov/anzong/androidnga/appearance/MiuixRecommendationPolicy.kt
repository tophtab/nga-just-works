package gov.anzong.androidnga.appearance

/** Process-owned startup opportunity; contains no Activity or Android state. */
class MiuixRecommendationPolicy {
    private var mMainCreated = false

    /** Even an ineligible/restored first Main consumes this process's opportunity. */
    @Synchronized
    fun onMainCreated(
        restoredActivity: Boolean,
        miuixStyle: Boolean,
        dontRemind: Boolean,
    ): Boolean {
        if (mMainCreated) {
            return false
        }
        mMainCreated = true
        return !restoredActivity && isEligible(miuixStyle, dontRemind, false)
    }

    companion object {
        const val KEY_DONT_REMIND = "key_miuix_recommendation_dont_remind"

        /** Recheck immediately before showing a sheet deferred by another startup dialog. */
        @JvmStatic
        fun isEligible(
            miuixStyle: Boolean,
            dontRemind: Boolean,
            appearanceExitInProgress: Boolean,
        ): Boolean {
            return !miuixStyle && !dontRemind && !appearanceExitInProgress
        }
    }
}
