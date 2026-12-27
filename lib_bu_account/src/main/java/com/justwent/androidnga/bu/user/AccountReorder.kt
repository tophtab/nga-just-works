package com.justwent.androidnga.bu.user

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justwen.androidnga.module.account.R
import com.justwent.androidnga.bu.UserManager
import com.justwent.androidnga.bu.UserOrderPolicy
import kotlin.math.abs

@Composable
internal fun rememberAccountReorder(scrollState: ScrollState): AccountReorder {
    val accounts = UserManager.accountState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val order = remember(accounts, lifecycle, scrollState) {
        AccountReorder(accounts, lifecycle, scrollState)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { order.cancel() }
    LaunchedEffect(order, accounts.value.version) { order.cancelIfStale(accounts.value.version) }
    return order
}

/** A drag previews the order of one snapshot. Only release can publish a new account order. */
internal class AccountReorder(
    private val accounts: State<UserManager.AccountState>,
    private val lifecycle: Lifecycle,
    private val scrollState: ScrollState,
) {
    private class DragSession(val version: Long, initialPreview: UserOrderPolicy.Drag) {
        var preview by mutableStateOf(initialPreview)
        var pointerY: Float? = null
    }

    private var drag by mutableStateOf<DragSession?>(null)
    private val handles = mutableMapOf<String, LayoutCoordinates>()
    private var viewport: LayoutCoordinates? = null
    private val preview get() = drag?.takeIf { it.version == accounts.value.version }?.preview
    val users get() = preview?.users ?: accounts.value.users
    val activeIndex get() = preview?.activeIndex ?: accounts.value.activeIndex

    fun cancel() {
        drag = null
    }

    fun cancelIfStale(version: Long) {
        if (drag?.let { it.version != version } == true) cancel()
    }

    private fun start(id: String) {
        if (drag != null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val snapshot = UserManager.accountState.value
        if (snapshot.version != accounts.value.version) return
        val preview = UserOrderPolicy.beginDrag(snapshot.users, snapshot.activeIndex, id) ?: return
        drag = DragSession(snapshot.version, preview)
    }

    private fun moveToRootY(session: DragSession, y: Float) {
        val current = session.preview
        // These are geometry slots, not target UIDs: composing a preview can move the
        // handle while the finger stays still, so use the ranked position in the list.
        val centers = current.users.mapNotNull { user ->
            val coordinates = handles[user.userId]?.takeIf { it.isAttached } ?: return@mapNotNull null
            coordinates.localToRoot(Offset(0f, coordinates.size.height / 2f)).y.takeIf(Float::isFinite)
        }
        if (centers.size != current.users.size) return
        val nearest = centers.minByOrNull { abs(it - y) } ?: return
        val target = current.users[centers.count { it < nearest }].userId
        session.preview = UserOrderPolicy.moveDuringDrag(current, target)
    }

    private fun move(id: String, position: Offset) {
        val session = drag?.takeIf { it.preview.sourceUserId == id } ?: return
        val handle = handles[id]?.takeIf { it.isAttached } ?: return
        val y = handle.localToRoot(position).y.takeIf(Float::isFinite) ?: return
        session.pointerY = y
        moveToRootY(session, y)
    }

    private fun finish(id: String) {
        val session = drag?.takeIf { it.preview.sourceUserId == id } ?: return
        cancel()
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val result = UserOrderPolicy.finishDrag(session.preview) ?: return
        UserManager.commitUserOrder(session.version, session.preview.originalUsers, result.users)
    }

    @Composable
    fun ScrollList(
        modifier: Modifier = Modifier,
        verticalArrangement: Arrangement.Vertical = Arrangement.Top,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        // The scroll content is taller than the window. Its parent supplies the visible edges.
        Box(Modifier.fillMaxSize().then(modifier).onGloballyPositioned { viewport = it }) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
        val density = LocalDensity.current
        val session = drag
        LaunchedEffect(this, session, density) {
            if (session == null) return@LaunchedEffect
            val edgeSize = with(density) { 64.dp.toPx() }
            val maxSpeed = with(density) { 720.dp.toPx() }
            var previous = withFrameNanos { it }
            while (true) {
                val frame = withFrameNanos { it }
                if (drag !== session || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) break
                val seconds = ((frame - previous) / 1_000_000_000f).coerceIn(0f, 0.05f)
                previous = frame
                val y = session.pointerY ?: continue
                val bounds = viewport?.takeIf { it.isAttached && it.size.height > 0 } ?: continue
                val top = bounds.localToRoot(Offset.Zero).y
                val bottom = top + bounds.size.height
                val edge = edgeSize.coerceAtMost(bounds.size.height / 2f)
                val fraction = when {
                    y < top + edge -> -((top + edge - y) / edge).coerceIn(0f, 1f)
                    y > bottom - edge -> ((y - (bottom - edge)) / edge).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (fraction == 0f) continue
                // Use the positions from the frame following the preceding scroll step.
                // This also resolves the final visible slot once the scroll hits a boundary.
                moveToRootY(session, y)
                scrollState.scrollBy(fraction * maxSpeed * seconds)
            }
        }
    }

    @Composable
    fun Handle(id: String, color: Color, modifier: Modifier = Modifier) {
        val description = stringResource(R.string.miuix_account_reorder)
        DisposableEffect(this, id) {
            onDispose {
                handles.remove(id)
                if (drag?.preview?.sourceUserId == id) cancel()
            }
        }
        Canvas(
            modifier.testTag("account_reorder_$id").size(48.dp)
                .semantics { contentDescription = description }
                .onGloballyPositioned { handles[id] = it }
                .pointerInput(this, id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { start(id) },
                        onDragEnd = { finish(id) },
                        onDragCancel = { if (drag?.preview?.sourceUserId == id) cancel() },
                        onDrag = { change, _ ->
                            change.consume()
                            move(id, change.position)
                        },
                    )
                }
                .padding(15.dp),
        ) {
            for (row in 0..2) for (column in 0..1) {
                drawCircle(
                    color = color,
                    radius = size.minDimension * .07f,
                    center = Offset(size.width * (.35f + column * .3f), size.height * (.2f + row * .3f)),
                )
            }
        }
    }
}
