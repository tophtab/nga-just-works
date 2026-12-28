package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.fragment.app.FragmentActivity
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeOwner
import com.justwen.androidnga.ui.compose.miuix.MiuixChromeState
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.db.AppDatabase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sp.phone.ui.fragment.SettingsFragment
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiuixSettingsTransitionTest {
    class Host : FragmentActivity(), MiuixChromeOwner {
        override val isMiuixStyle = true
        override val miuixChrome = MiuixChromeState()
        override fun onTitleChanged(title: CharSequence?, color: Int) {
            super.onTitleChanged(title, color)
            miuixChrome.updateTitle(title)
        }
    }

    private fun withSettings(check: MiuixComposeTestWindow.(Host, SettingsFragment, ComposeView) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        ContextUtils.setApplication(app)
        AppDatabase.init(app)
        Robolectric.buildActivity(Host::class.java).setup().use { owner ->
            val activity = owner.get()
            MiuixComposeTestWindow(activity).use { window ->
                val fragment = SettingsFragment()
                activity.supportFragmentManager.beginTransaction().add(fragment, "settings").commitNow()
                val view = fragment.requireView() as ComposeView
                view.setParentCompositionContext(window.recomposer)
                activity.addContentView(view, ViewGroup.LayoutParams(-1, -1))
                try {
                    window.drawFrames(24)
                    window.check(activity, fragment, view)
                } finally {
                    activity.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
                    (view.parent as? ViewGroup)?.removeView(view)
                }
            }
        }
    }

    private fun ComposeView.nodes(): List<SemanticsNode> {
        val owner = (getChildAt(0) as ViewRootForTest).semanticsOwner
        fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        return flatten(owner.unmergedRootSemanticsNode)
    }

    @Test fun openingAndReturningStayContinuous() = withSettings { activity, fragment, view ->
        fun sample(): List<Int> = view.nodes()
            .filter { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
            .map { it.positionInRoot.x.roundToInt() }

        fun frames() = List(38) { drawFrames(1); sample() }
        fun settled() {
            assertTrue(sample() == listOf(0))
            assertFalse(activity.isFinishing)
        }
        settled()
        fragment.openCategory(SettingsFragment.CATEGORY_READING)
        val enter = frames()
        settled()
        activity.onBackPressedDispatcher.onBackPressed()
        val exit = frames()
        settled()
        for ((i, run) in listOf(enter, exit).withIndex()) {
            assertTrue(run.all { it.isNotEmpty() })
            val slide = run.filter { it.size == 2 }.map { it.max() }
            assertTrue(slide.distinct().size >= 5)
            assertTrue(slide.zipWithNext().all { (a, b) -> if (i == 0) a >= b else a <= b })
        }
        fragment.openCategory(SettingsFragment.CATEGORY_READING)
        drawFrames(5)
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(frames().all { it.isNotEmpty() })
        settled()
    }
}
