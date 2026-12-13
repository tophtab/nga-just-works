package fixture;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import gov.anzong.androidnga.StartupTiming;

/** Runs the production timing helper against deterministic framework boundaries. */
public final class StartupTimingProbe {
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        StartupTiming.begin();
        long started = android.os.SystemClock.now;
        android.os.SystemClock.now += 100L;
        StartupTiming.applicationReady();
        Activity activity = new Activity();
        View decor = activity.getWindow().getDecorView();
        ViewGroup content = activity.findViewById(android.R.id.content);
        content.setChildCount(0);
        content.setShown(true);
        final boolean[] gateReady = {false};

        StartupTiming.observeFirstMainDraw(activity);
        StartupTiming.observeMainInteractiveReady(activity, () -> gateReady[0]);
        android.os.SystemClock.now += 100L;
        long drawn = android.os.SystemClock.now;
        decor.getViewTreeObserver().dispatchOnDraw();
        require(!TimingLogs.contains("firstMainDrawNs="), "posted reporting must not run inside onDraw");
        android.os.SystemClock.now += 100L;
        Environment.flush();
        require(TimingLogs.contains("firstMainDrawNs="), "first main draw boundary should be recorded");
        require(TimingLogs.contains("firstMainDrawNs=" + (drawn - started)), "draw timestamp must exclude queued reporting delay");
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "first draw is not interaction eligibility");

        decor.getViewTreeObserver().dispatchOnPreDraw();
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "an empty content root must defer interaction eligibility");
        content.setChildCount(1);
        decor.getViewTreeObserver().dispatchOnPreDraw();
        Environment.flush();
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "blocked startup state must defer eligibility");
        gateReady[0] = true;
        decor.setWindowFocus(false);
        decor.getViewTreeObserver().dispatchOnPreDraw();
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "a window without focus is not interaction-eligible");
        decor.setWindowFocus(true);
        decor.getViewTreeObserver().dispatchOnPreDraw();
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "eligibility must be reported after traversal");
        gateReady[0] = false;
        Environment.flush();
        require(!TimingLogs.contains("mainInteractionEligibleNs="), "queued callback must recheck startup blockers");
        gateReady[0] = true;
        decor.getViewTreeObserver().dispatchOnPreDraw();
        Environment.flush();
        require(TimingLogs.contains("mainInteractionEligibleNs="), "ready focused content should record eligibility");
        require(TimingLogs.contains("mainInteractiveReady=unmeasured"), "root eligibility must not claim verified input readiness");
        require(TimingLogs.contains("afterFirstMainDrawNs="), "interactive readiness must report its distance from first draw");
        require(TimingLogs.count("mainInteractionEligibleNs=") == 1, "eligibility boundary must be one-shot");
        System.out.println("PASS timing-boundaries");
    }
}