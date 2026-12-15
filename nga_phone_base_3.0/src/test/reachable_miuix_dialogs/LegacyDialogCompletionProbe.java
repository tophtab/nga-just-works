package sp.phone.ui.fragment.dialog;

/** Runs against the product completion gate, without Android or fabricated UI. */
public final class LegacyDialogCompletionProbe {
    private static int assertions;
    private static void check(boolean condition, String label) {
        assertions++;
        if (!condition) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        final int[] confirms = {0}, cancels = {0}, finishes = {0};
        LegacyDialogCompletion confirmed = new LegacyDialogCompletion(true);
        check(confirmed.confirm(() -> {
            confirms[0]++;
            check(!confirmed.cancel(() -> cancels[0]++), "reentrant cancellation ignored");
        }), "first confirmation accepted");
        check(!confirmed.confirm(() -> confirms[0]++), "double confirm ignored");
        check(!confirmed.cancel(() -> cancels[0]++), "back after confirm ignored");
        check(confirmed.finishDismiss(() -> finishes[0]++), "finish accepted");
        check(!confirmed.finishDismiss(() -> finishes[0]++), "duplicate finish ignored");
        check(confirms[0] == 1 && cancels[0] == 0 && finishes[0] == 1, "exactly one result and release");

        LegacyDialogCompletion cancelled = new LegacyDialogCompletion(true);
        check(cancelled.cancel(() -> cancels[0]++), "back/outside cancellation accepted");
        check(!cancelled.cancelForHost(() -> cancels[0]++), "host destruction cannot cancel twice");
        check(!cancelled.confirm(() -> confirms[0]++), "cancel prevents retained button action");

        LegacyDialogCompletion jsAlert = new LegacyDialogCompletion(false);
        check(!jsAlert.cancel(() -> cancels[0]++), "JS alert is not user-cancelable");
        check(jsAlert.isOpen(), "rejected cancellation leaves alert open");
        check(!jsAlert.finishDismiss(() -> finishes[0]++), "open dialog cannot finish");
        check(jsAlert.cancelForHost(() -> cancels[0]++), "destroyed WebView settles pending JS result");
        check(!jsAlert.cancelForHost(() -> cancels[0]++), "JS result settled once");

        LegacyDialogCompletion restored = new LegacyDialogCompletion(true);
        check(restored.dismissSilently(), "view teardown closes presentation without callback");
        check(restored.finishDismiss(null), "view teardown releases once");
        check(!restored.confirm(() -> confirms[0]++), "removed host cannot run action");
        check(!restored.isOpen(), "removed state stays closed");
        check(LegacyDialogCompletion.clampProgress(-1) == 0, "negative progress clamps");
        check(LegacyDialogCompletion.clampProgress(37) == 37, "progress retained");
        check(LegacyDialogCompletion.clampProgress(101) == 100, "overflow progress clamps");
        System.out.println("LegacyDialogCompletionProbe: " + assertions + " assertions passed");
    }
}
