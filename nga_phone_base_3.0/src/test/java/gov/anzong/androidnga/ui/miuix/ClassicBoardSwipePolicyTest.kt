package gov.anzong.androidnga.ui.miuix

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import sp.phone.view.ClassicBoardSwipePolicy

class ClassicBoardSwipePolicyTest {
    /** Cross-check device fixture coordinates only; this does not execute Android dispatch. */
    @Test fun nativeFixtureSwipeExpectationsAgreeWithTheProductionDirectionPolicy() {
        val root = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .first { File(it, "nga_phone_base_3.0/src/main").isDirectory }
        val source = File(root, "nga_phone_base_3.0/src/androidTest/java/sp/phone/view/ClassicBoardSwipeInstrumentedTest.java").readText()
        val scenario = source.substringAfter("void headerAndListBothDirectionsCancelChildAndDoNotWrap()")
            .substringBefore("@Test public void verticalLockAndTapStayNative()")
        val initial = Regex("selected = ([0-9]+)").find(source)!!.groupValues[1].toInt()
        val start = Regex("void swipe[^\\n]+event\\(0,([0-9]+),y\\)").find(source)!!.groupValues[1].toFloat()
        val steps = Regex("f\\.swipe\\([0-9]+,([0-9]+)\\);assertEquals\\((?:\"[^\"]*\",)?([0-9]+),f\\.selected\\);")
            .findAll(scenario).toList()
        assertEquals("Every native-fixture swipe assertion must be checked", 6, steps.size)
        var selected = initial
        steps.forEachIndexed { step, match ->
            val end = match.groupValues[1].toFloat()
            val direction = ClassicBoardSwipePolicy.direction(end - start, 1f, 12f)
            selected = ClassicBoardSwipePolicy.target(selected, 3, direction) ?: selected
            assertEquals("native fixture step $step, x=$start to $end", match.groupValues[2].toInt(), selected)
        }
    }

    @Test fun directionRequiresHorizontalTravelBeyondSlopAndDominance() {
        val slop = 12f
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(12f, 0f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(20f, 20f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NONE, ClassicBoardSwipePolicy.direction(8f, -30f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.NEXT, ClassicBoardSwipePolicy.direction(-40f, 4f, slop))
        assertEquals(ClassicBoardSwipePolicy.Direction.PREVIOUS, ClassicBoardSwipePolicy.direction(40f, -4f, slop))
    }

    @Test fun targetsAreNonWrappingAndIgnoreInvalidOrSingleTabScopes() {
        val previous = ClassicBoardSwipePolicy.Direction.PREVIOUS
        val next = ClassicBoardSwipePolicy.Direction.NEXT
        val none = ClassicBoardSwipePolicy.Direction.NONE
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 3, previous))
        assertEquals(1, ClassicBoardSwipePolicy.target(0, 3, next))
        assertEquals(0, ClassicBoardSwipePolicy.target(1, 3, previous))
        assertEquals(2, ClassicBoardSwipePolicy.target(1, 3, next))
        assertEquals(1, ClassicBoardSwipePolicy.target(2, 3, previous))
        assertEquals(null, ClassicBoardSwipePolicy.target(2, 3, next))
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 1, next))
        assertEquals(null, ClassicBoardSwipePolicy.target(3, 3, previous))
        assertEquals(null, ClassicBoardSwipePolicy.target(0, 3, none))
    }
}
