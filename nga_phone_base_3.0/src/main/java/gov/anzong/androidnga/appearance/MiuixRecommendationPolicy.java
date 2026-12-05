package gov.anzong.androidnga.appearance;

/** Process-owned startup opportunity; contains no Activity or Android state. */
public final class MiuixRecommendationPolicy {
    public static final String KEY_DONT_REMIND = "key_miuix_recommendation_dont_remind";

    private boolean mMainCreated;

    /** Even an ineligible/restored first Main consumes this process's opportunity. */
    public synchronized boolean onMainCreated(boolean restoredActivity, boolean miuixStyle,
                                              boolean dontRemind) {
        if (mMainCreated) {
            return false;
        }
        mMainCreated = true;
        return !restoredActivity && isEligible(miuixStyle, dontRemind, false);
    }

    /** Recheck immediately before showing a sheet deferred by another startup dialog. */
    public static boolean isEligible(boolean miuixStyle, boolean dontRemind,
                                     boolean appearanceExitInProgress) {
        return !miuixStyle && !dontRemind && !appearanceExitInProgress;
    }
}
