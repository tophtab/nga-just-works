package sp.phone.view

import java.util.Random

/** Keeps only the previous resource ID, so separate loading views share repeat avoidance. */
class LoadingTipSelector(private val random: Random) {

    private var previousTip: Int = 0

    /** The catalog contains unique, nonzero string resource IDs. Zero means no tip. */
    fun next(eligibleTips: List<Int>): Int {
        if (eligibleTips.isEmpty()) {
            return 0
        }

        val previousIndex = eligibleTips.indexOf(previousTip)
        val excludePrevious = eligibleTips.size > 1 && previousIndex >= 0
        val choiceCount = eligibleTips.size - if (excludePrevious) 1 else 0
        var index = random.nextInt(choiceCount)
        if (excludePrevious && index >= previousIndex) {
            index++
        }

        previousTip = eligibleTips[index]
        return previousTip
    }
}
