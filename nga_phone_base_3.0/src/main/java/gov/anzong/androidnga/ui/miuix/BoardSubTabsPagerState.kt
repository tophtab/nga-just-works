package gov.anzong.androidnga.ui.miuix

/** Interaction tickets coordinate pager motion, never requests or subscription data. */
internal class BoardSubTabsPagerState {
    class Scope internal constructor(val ownerToken: String, internal val keys: List<String>)
    class Ticket internal constructor(
        internal val scope: Scope,
        internal val business: Boolean,
        internal val target: Int?,
        internal val indexAtStart: Int,
        internal var moved: Boolean = false,
    )
    class Move(val index: Int, val ticket: Ticket)
    class Selection(val ownerToken: String, val key: String)
    class Indicator internal constructor(internal val ticket: Ticket, val selectedIndex: Int)

    var scope: Scope? = null
        private set
    private var observed = ""
    private var committed = ""
    private var active: Ticket? = null
    private var pagerSettledIndex: Int? = null
    private var indicatorSettledIndex: Int? = null
    private var latestIndicator: Indicator? = null

    fun sync(ownerToken: String, orderedKeys: List<String>, selectedKey: String): Move? {
        if (ownerToken.isBlank() || orderedKeys.any(String::isBlank) ||
            orderedKeys.distinct().size != orderedKeys.size || (orderedKeys.isNotEmpty() && selectedKey !in orderedKeys)
        ) {
            scope = null
            active = null
            observed = ""
            committed = ""
            pagerSettledIndex = null
            indicatorSettledIndex = null
            latestIndicator = null
            return null
        }
        val previous = scope
        if (previous == null || previous.ownerToken != ownerToken || previous.keys != orderedKeys) {
            val next = Scope(ownerToken, orderedKeys.toList())
            scope = next
            observed = selectedKey
            committed = selectedKey
            return align(next, orderedKeys.indexOf(selectedKey).coerceAtLeast(0))
        }
        // Unrelated adapter publications can carry the last observed route until our selection
        // is acknowledged. Do not cancel a real drag/click or reinterpret that echo as a return.
        if (selectedKey == observed) return null
        observed = selectedKey
        if (selectedKey == committed) return null
        committed = selectedKey
        return align(previous, orderedKeys.indexOf(selectedKey))
    }

    private fun align(owner: Scope, index: Int): Move {
        val ticket = Ticket(owner, business = false, target = index, indexAtStart = index)
        active = ticket
        pagerSettledIndex = null
        indicatorSettledIndex = null
        latestIndicator = null
        return Move(index, ticket)
    }

    fun click(owner: Scope, key: String): Move? {
        if (owner !== scope || owner.keys.size <= 1) return null
        val index = owner.keys.indexOf(key)
        if (index < 0 || (key == committed && active == null)) return null
        val ticket = Ticket(owner, business = true, target = index, indexAtStart = index)
        active = ticket
        pagerSettledIndex = null
        indicatorSettledIndex = null
        latestIndicator = null
        return Move(index, ticket)
    }

    fun drag(owner: Scope, indexAtStart: Int = owner.keys.indexOf(committed).coerceAtLeast(0)): Ticket? {
        if (owner !== scope || owner.keys.size <= 1) return null
        if (indexAtStart !in owner.keys.indices) return null
        return Ticket(owner, business = true, target = null, indexAtStart = indexAtStart).also {
            active = it
            pagerSettledIndex = null
            indicatorSettledIndex = null
            latestIndicator = null
        }
    }

    /** Accessibility and wheel paging may settle without any touch-drag start. */
    fun adoptSettledPage(owner: Scope, index: Int): Ticket? {
        if (owner !== scope || index !in owner.keys.indices) return null
        val ticket = active
        if (ticket != null && (ticket.target == null || ticket.target == index)) return null
        return if (owner.keys[index] != committed) drag(owner)
        else if (ticket != null) align(owner, index).ticket
        else null
    }

    /** Current pager preview used only for the visual tab selection, never for routing. */
    fun preview(ticket: Ticket, selectedIndex: Int): Indicator? {
        if (!isCurrent(ticket) || selectedIndex !in ticket.scope.keys.indices) return null
        if (ticket.target != null && selectedIndex != ticket.target) return null
        if (selectedIndex != ticket.indexAtStart) ticket.moved = true
        latestIndicator?.let {
            if (it.ticket === ticket && it.selectedIndex == selectedIndex) return it
        }
        indicatorSettledIndex = null
        return Indicator(ticket, selectedIndex).also { latestIndicator = it }
    }

    /** A new motion revokes an earlier pager-idle observation. */
    fun moving(ticket: Ticket) {
        if (!isCurrent(ticket)) return
        ticket.moved = true
        pagerSettledIndex = null
    }

    fun cancel(ticket: Ticket): Move? {
        if (ticket !== active || ticket.scope !== scope) return null
        return align(ticket.scope, ticket.scope.keys.indexOf(committed).coerceAtLeast(0))
    }

    fun settled(ticket: Ticket, index: Int): Selection? {
        if (!isCurrent(ticket) || index !in ticket.scope.keys.indices) return null
        if (ticket.target != null && index != ticket.target) return null
        if (ticket.target == null && !ticket.moved) return null
        if (latestIndicator?.let { it.ticket === ticket && it.selectedIndex != index } == true) return null
        pagerSettledIndex = index
        return completeIfSettled(ticket, index)
    }

    /** The scrollable row has settled its bounds, or the stock segmented control has accepted
     * the target. Neither can navigate without the current pager ticket also settling. */
    fun indicatorSettled(indicator: Indicator): Selection? {
        val ticket = indicator.ticket
        if (!isCurrent(ticket) || indicator !== latestIndicator) return null
        val index = indicator.selectedIndex
        if (ticket.target != null && index != ticket.target) return null
        if (ticket.target == null && !ticket.moved) return null
        indicatorSettledIndex = index
        return completeIfSettled(ticket, index)
    }

    private fun isCurrent(ticket: Ticket): Boolean = ticket === active && ticket.scope === scope

    companion object {
        /** Pager.currentPage is the page nearest its snap position, including during a drag. */
        fun previewIndex(currentPage: Int, pageCount: Int): Int {
            if (pageCount <= 0) return 0
            return currentPage.coerceIn(0, pageCount - 1)
        }
    }

    private fun completeIfSettled(ticket: Ticket, index: Int): Selection? {
        if (ticket !== active || ticket.scope !== scope || index !in ticket.scope.keys.indices) return null
        if (ticket.target != null && index != ticket.target) return null
        if (pagerSettledIndex != index || indicatorSettledIndex != index) return null
        active = null
        if (!ticket.business) return null
        val key = ticket.scope.keys[index]
        if (key == committed) return null
        committed = key
        return Selection(ticket.scope.ownerToken, key)
    }
}
