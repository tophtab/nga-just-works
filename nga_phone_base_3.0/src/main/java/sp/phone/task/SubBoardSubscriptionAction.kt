package sp.phone.task

/** Maps the requested subscription state to NGA's type-specific add/del endpoint action. */
object SubBoardSubscriptionAction {

    @JvmStatic
    fun forTarget(boardType: Int, subscribed: Boolean): String {
        // NGA's board type 1 uniquely reverses add/del semantics.
        return if (boardType == 1) {
            if (subscribed) "del" else "add"
        } else {
            if (subscribed) "add" else "del"
        }
    }
}
