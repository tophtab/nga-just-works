package gov.anzong.androidnga.ui.miuix

import android.graphics.Bitmap
import android.graphics.RenderNode
import android.os.Handler
import android.os.SystemClock
import android.view.PixelCopy
import android.view.ViewGroup
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Drives Compose content in one test window without changing the process-wide frame scheduler. */
internal class MiuixComposeTestWindow(private val activity: FragmentActivity) : AutoCloseable {
    val decor = activity.window.decorView
    private val looper = shadowOf(activity.mainLooper)
    private val clock = BroadcastFrameClock()
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock)
    val recomposer = Recomposer(scope.coroutineContext)
    private val host = ComposeView(activity).apply { setParentCompositionContext(recomposer) }
    private val overlays = mutableListOf<Pair<ComposeView, Recomposer>>()
    private val frame = RenderNode("Miuix test frame")

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
        activity.setContentView(host)
    }

    fun setContent(content: @Composable () -> Unit) = host.setContent(content)

    fun addOverlay(content: @Composable () -> Unit) {
        // Page and overlay observe each other through window state, not a shared composition.
        val owner = Recomposer(scope.coroutineContext)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { owner.runRecomposeAndApplyChanges() }
        val overlay = ComposeView(activity).apply {
            setParentCompositionContext(owner)
            setContent(content)
        }
        (decor as ViewGroup).addView(overlay, -1, -1)
        overlays += overlay to owner
    }

    fun drawFrames(count: Int = 4) {
        repeat(count) {
            looper.idleFor(Duration.ofMillis(16))
            Snapshot.sendApplyNotifications()
            clock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            looper.idle()
            if (decor.width > 0 && decor.height > 0) {
                decor.draw(frame.beginRecording(decor.width, decor.height))
                frame.endRecording()
            }
        }
    }

    fun semantics(unmerged: Boolean = false): List<SemanticsNode> {
        val owner = (host.getChildAt(0) as ViewRootForTest).semanticsOwner
        fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
        return nodes(if (unmerged) owner.unmergedRootSemanticsNode else owner.rootSemanticsNode)
    }

    fun capture(): Bitmap {
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        var result = -1
        PixelCopy.request(activity.window, bitmap, { result = it }, Handler(activity.mainLooper))
        looper.idle()
        assertEquals(PixelCopy.SUCCESS, result)
        return bitmap
    }

    override fun close() {
        overlays.forEach { (overlay, owner) ->
            overlay.disposeComposition()
            (decor as ViewGroup).removeView(overlay)
            owner.cancel()
        }
        overlays.clear()
        host.disposeComposition()
        (host.parent as? ViewGroup)?.removeView(host)
        recomposer.cancel()
        scope.cancel()
        looper.idle()
    }
}
