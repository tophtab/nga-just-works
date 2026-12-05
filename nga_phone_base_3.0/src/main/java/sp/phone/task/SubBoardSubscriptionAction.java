package sp.phone.task;

/** Maps the requested subscription state to NGA's type-specific add/del endpoint action. */
public final class SubBoardSubscriptionAction {
    private SubBoardSubscriptionAction() {
    }

    public static String forTarget(int boardType, boolean subscribed) {
        // NGA's board type 1 uniquely reverses add/del semantics.
        return boardType == 1
                ? (subscribed ? "del" : "add")
                : (subscribed ? "add" : "del");
    }
}
