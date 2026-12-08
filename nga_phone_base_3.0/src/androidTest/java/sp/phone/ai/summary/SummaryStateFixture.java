package sp.phone.ai.summary;

/** Native test fixture only. Keeps the production State constructor package-private. */
public final class SummaryStateFixture {
    private SummaryStateFixture() { }

    public static SummaryController.State state(SummaryController.Status status,
            String answer, String reasoning, String errorMessage) {
        return new SummaryController.State(status, answer, reasoning, errorMessage);
    }
}
