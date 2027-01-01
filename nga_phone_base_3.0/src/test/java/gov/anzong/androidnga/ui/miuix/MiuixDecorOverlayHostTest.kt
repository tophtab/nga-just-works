package gov.anzong.androidnga.ui.miuix

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.fragment.app.FragmentActivity
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MiuixDecorOverlayHostTest {

    @Test
    fun fragmentActivityUnwrapsNestedWrappersAndGuardsCycles() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val nested = ContextWrapper(ContextWrapper(activity))
            val cyclic = object : ContextWrapper(null) {
                override fun getBaseContext(): Context = this
            }

            assertSame(activity, activity.fragmentActivity())
            assertSame(activity, nested.fragmentActivity())
            assertNull(RuntimeEnvironment.getApplication().fragmentActivity())
            assertNull(cyclic.fragmentActivity())
        }
    }

    @Test
    fun createComposeViewConfiguresIdSaveStateNavOwnerAndOptionalContent() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val emptyView = MiuixDecorOverlayHost.createComposeView(activity)
            val contentView = MiuixDecorOverlayHost.createComposeView(activity) {}

            for (view in listOf(emptyView, contentView)) {
                assertNotEquals(View.NO_ID, view.id)
                assertFalse(view.isSaveEnabled)
                assertSame(activity, view.findViewTreeNavigationEventDispatcherOwner())
            }
            assertNotEquals(emptyView.id, contentView.id)
            assertFalse(emptyView.hasComposition)
        }
    }

    @Test
    fun attachIsIdempotentAndDetachRespectsExpectedParent() {
        Robolectric.buildActivity(FragmentActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val decor = activity.window.decorView as ViewGroup
            val view = MiuixDecorOverlayHost.createComposeView(activity) {}

            val initialChildCount = decor.childCount
            val firstParent = MiuixDecorOverlayHost.attach(activity, view)
            assertSame(decor, firstParent)
            assertSame(decor, view.parent)
            assertEquals(initialChildCount + 1, decor.childCount)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, view.layoutParams.width)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, view.layoutParams.height)

            // Re-attaching an already-attached view returns its existing parent without duplicating.
            assertSame(decor, MiuixDecorOverlayHost.attach(activity, view))
            assertEquals(initialChildCount + 1, decor.childCount)

            // Mismatched expectedParent leaves the view attached to its actual parent.
            val otherParent = FrameLayout(activity)
            MiuixDecorOverlayHost.detach(view, expectedParent = otherParent)
            assertSame(decor, view.parent)

            // Matching expectedParent detaches the view cleanly.
            MiuixDecorOverlayHost.detach(view, expectedParent = decor)
            assertNull(view.parent)
            assertEquals(initialChildCount, decor.childCount)

            // Detaching without expectedParent removes from current parent, and null is a safe no-op.
            assertSame(decor, MiuixDecorOverlayHost.attach(activity, view))
            assertTrue(view.parent === decor)
            MiuixDecorOverlayHost.detach(view)
            assertNull(view.parent)
            MiuixDecorOverlayHost.detach(null)
        }
    }
}
