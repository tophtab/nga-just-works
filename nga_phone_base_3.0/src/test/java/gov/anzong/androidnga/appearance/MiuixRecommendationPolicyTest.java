package gov.anzong.androidnga.appearance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MiuixRecommendationPolicyTest {

    @Test
    public void onlyFreshClassicCreationWithoutOptOutClaimsColdStart() {
        for (boolean restored : new boolean[]{false, true}) {
            for (boolean miuix : new boolean[]{false, true}) {
                for (boolean dismissed : new boolean[]{false, true}) {
                    MiuixRecommendationPolicy process = new MiuixRecommendationPolicy();
                    assertEquals("restored=" + restored + ", miuix=" + miuix
                                    + ", dismissed=" + dismissed,
                            !restored && !miuix && !dismissed,
                            process.onMainCreated(restored, miuix, dismissed));
                }
            }
        }
    }

    @Test
    public void recreationAndNewMainInSameProcessNeverClaimAgain() {
        MiuixRecommendationPolicy process = new MiuixRecommendationPolicy();
        assertTrue(process.onMainCreated(false, false, false));
        assertFalse(process.onMainCreated(true, false, false));
        assertFalse(process.onMainCreated(false, false, false));
    }

    @Test
    public void restoredProcessDoesNotDeferRecommendationToLaterMain() {
        MiuixRecommendationPolicy process = new MiuixRecommendationPolicy();
        assertFalse(process.onMainCreated(true, false, false));
        assertFalse(process.onMainCreated(false, false, false));
        assertTrue(new MiuixRecommendationPolicy().onMainCreated(false, false, false));
    }

    @Test
    public void switchingFromMiuixToClassicInSameProcessDoesNotBecomeColdStart() {
        MiuixRecommendationPolicy process = new MiuixRecommendationPolicy();
        assertFalse(process.onMainCreated(false, true, false));
        assertFalse(process.onMainCreated(false, false, false));
    }

    @Test
    public void persistentOptOutSuppressesEveryNewProcess() {
        assertFalse(new MiuixRecommendationPolicy().onMainCreated(false, false, true));
        assertFalse(new MiuixRecommendationPolicy().onMainCreated(false, false, true));
    }

    @Test
    public void ordinaryDismissalCanRecommendAgainOnlyInNewProcess() {
        MiuixRecommendationPolicy process = new MiuixRecommendationPolicy();
        assertTrue(process.onMainCreated(false, false, false));
        assertFalse(process.onMainCreated(false, false, false));
        assertTrue(new MiuixRecommendationPolicy().onMainCreated(false, false, false));
    }

    @Test
    public void displayGateRechecksAppearanceOptOutAndExitBeforeDeferredShow() {
        for (boolean miuix : new boolean[]{false, true}) {
            for (boolean dismissed : new boolean[]{false, true}) {
                for (boolean exiting : new boolean[]{false, true}) {
                    assertEquals(!miuix && !dismissed && !exiting,
                            MiuixRecommendationPolicy.isEligible(miuix, dismissed, exiting));
                }
            }
        }
    }
}
