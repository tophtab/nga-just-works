package com.justwen.androidnga.ui.compose.classic

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.customview.widget.ViewDragHelper
import gov.anzong.androidnga.base.util.DeviceUtils
import kotlin.math.abs

/**
 * Pure policy deciding whether 3-button-navigation edge swipe-back should attach to an Activity.
 */
object EdgeSwipeBackPolicy {
    fun shouldEnable(
        isMiuixStyle: Boolean,
        nativeSplitTransition: Boolean,
        swipeBackEnabled: Boolean,
        isRootActivity: Boolean,
        hasNavigationButtons: Boolean,
    ): Boolean = !nativeSplitTransition &&
        swipeBackEnabled &&
        !isRootActivity &&
        hasNavigationButtons
}

/**
 * Lightweight dependency-free edge swipe-back container matching legacy 6.5.1 SwipeBackHelper:
 * - 10dp left + right + bottom edge trigger zones (EDGE_ALL)
 * - Dimmed scrim + directional edge shadow
 * - API 30+ dynamic Activity.setTranslucent(true) only while dragging, returning to false on settle
 */
class EdgeSwipeBackLayout(
    context: Context,
    private val onEdgeDragStart: () -> Unit,
    private val onSwipeBackFinish: () -> Unit,
    private val onDragSettledCancelled: () -> Unit,
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val edgeSizePx = (10f * density).toInt().coerceAtLeast(1)
    private val shadowWidthPx = (16f * density).toInt().coerceAtLeast(1)
    private val leftShadow = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(0x00000000, 0x44000000),
    )
    private val rightShadow = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(0x44000000, 0x00000000),
    )
    private val bottomShadow = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(0x44000000, 0x00000000),
    )

    private var contentView: View? = null
    private var contentLeft = 0
    private var contentTop = 0
    private var scrollPercent = 0f
    private var activeEdge = 0
    private var finishing = false

    private val dragHelper: ViewDragHelper = ViewDragHelper.create(
        this,
        1.0f,
        object : ViewDragHelper.Callback() {
            override fun tryCaptureView(child: View, pointerId: Int): Boolean {
                if (child !== contentView) return false
                val edge = when {
                    dragHelper.isEdgeTouched(ViewDragHelper.EDGE_LEFT, pointerId) -> ViewDragHelper.EDGE_LEFT
                    dragHelper.isEdgeTouched(ViewDragHelper.EDGE_RIGHT, pointerId) -> ViewDragHelper.EDGE_RIGHT
                    dragHelper.isEdgeTouched(ViewDragHelper.EDGE_BOTTOM, pointerId) -> ViewDragHelper.EDGE_BOTTOM
                    else -> 0
                }
                if (edge == 0) return false
                activeEdge = edge
                onEdgeDragStart()
                return true
            }

            override fun getViewHorizontalDragRange(child: View): Int =
                if (activeEdge == ViewDragHelper.EDGE_BOTTOM) 0 else width

            override fun getViewVerticalDragRange(child: View): Int =
                if (activeEdge == ViewDragHelper.EDGE_BOTTOM) height else 0

            override fun clampViewPositionHorizontal(child: View, left: Int, dx: Int): Int = when (activeEdge) {
                ViewDragHelper.EDGE_LEFT -> left.coerceIn(0, width)
                ViewDragHelper.EDGE_RIGHT -> left.coerceIn(-width, 0)
                else -> 0
            }

            override fun clampViewPositionVertical(child: View, top: Int, dy: Int): Int = when (activeEdge) {
                ViewDragHelper.EDGE_BOTTOM -> top.coerceIn(-height, 0)
                else -> 0
            }

            override fun onViewPositionChanged(changedView: View, left: Int, top: Int, dx: Int, dy: Int) {
                contentLeft = left
                contentTop = top
                scrollPercent = when (activeEdge) {
                    ViewDragHelper.EDGE_BOTTOM -> if (height > 0) (abs(top).toFloat() / height).coerceIn(0f, 1f) else 0f
                    else -> if (width > 0) (abs(left).toFloat() / width).coerceIn(0f, 1f) else 0f
                }
                invalidate()
                if (scrollPercent >= 1f && !finishing) {
                    finishing = true
                    onSwipeBackFinish()
                }
            }

            override fun onViewReleased(releasedChild: View, xvel: Float, yvel: Float) {
                val velocityThreshold = 400f * density
                val shouldFinish = when (activeEdge) {
                    ViewDragHelper.EDGE_LEFT -> xvel > velocityThreshold || (xvel >= 0f && scrollPercent > 0.3f)
                    ViewDragHelper.EDGE_RIGHT -> xvel < -velocityThreshold || (xvel <= 0f && scrollPercent > 0.3f)
                    ViewDragHelper.EDGE_BOTTOM -> yvel < -velocityThreshold || (yvel <= 0f && scrollPercent > 0.3f)
                    else -> false
                }
                val targetLeft = when {
                    !shouldFinish || activeEdge == ViewDragHelper.EDGE_BOTTOM -> 0
                    activeEdge == ViewDragHelper.EDGE_LEFT -> width + shadowWidthPx
                    else -> -(width + shadowWidthPx)
                }
                val targetTop = when {
                    !shouldFinish || activeEdge != ViewDragHelper.EDGE_BOTTOM -> 0
                    else -> -(height + shadowWidthPx)
                }
                dragHelper.settleCapturedViewAt(targetLeft, targetTop)
                invalidate()
            }

            override fun onViewDragStateChanged(state: Int) {
                if (state == ViewDragHelper.STATE_IDLE && contentLeft == 0 && contentTop == 0 && !finishing) {
                    activeEdge = 0
                    onDragSettledCancelled()
                }
            }
        },
    ).apply {
        setEdgeTrackingEnabled(
            ViewDragHelper.EDGE_LEFT or ViewDragHelper.EDGE_RIGHT or ViewDragHelper.EDGE_BOTTOM,
        )
        minVelocity = 400f * density
        // ViewDragHelper defaults edge size to 20dp; narrow to 10dp to match legacy SwipeBackHelper.
        runCatching {
            val field = ViewDragHelper::class.java.getDeclaredField("mEdgeSize")
            field.isAccessible = true
            field.setInt(this, edgeSizePx)
        }
    }

    fun attachToActivity(activity: Activity, contentBackgroundColor: Int) {
        val decor = activity.window.decorView as? ViewGroup ?: return
        if (decor.childCount == 0) return
        val decorChild = decor.getChildAt(0)
        if (decorChild === this) return
        decorChild.setBackgroundColor(contentBackgroundColor)
        decor.removeView(decorChild)
        addView(decorChild, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        contentView = decorChild
        decor.addView(this, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        activity.window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        decor.background = null
    }

    fun setContentBackgroundColor(color: Int) {
        contentView?.setBackgroundColor(color)
    }

    fun resetToRest() {
        finishing = false
        activeEdge = 0
        contentLeft = 0
        contentTop = 0
        scrollPercent = 0f
        contentView?.let { child ->
            if (child.left != 0) child.offsetLeftAndRight(-child.left)
            if (child.top != 0) child.offsetTopAndBottom(-child.top)
        }
        invalidate()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = try {
        dragHelper.shouldInterceptTouchEvent(ev)
    } catch (_: ArrayIndexOutOfBoundsException) {
        false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return try {
            dragHelper.processTouchEvent(event)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    override fun computeScroll() {
        if (dragHelper.continueSettling(true)) {
            ViewCompat.postInvalidateOnAnimation(this)
        }
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val result = super.drawChild(canvas, child, drawingTime)
        if (child === contentView && scrollPercent > 0f && scrollPercent < 1f) {
            val scrimAlpha = ((1f - scrollPercent) * 0x99).toInt().coerceIn(0, 0x99)
            val scrimColor = scrimAlpha shl 24
            if (contentLeft > 0) {
                canvas.save()
                canvas.clipRect(0, 0, contentLeft, height)
                canvas.drawColor(scrimColor)
                canvas.restore()
                leftShadow.setBounds(contentLeft - shadowWidthPx, child.top, contentLeft, child.bottom)
                leftShadow.alpha = ((1f - scrollPercent) * 255).toInt().coerceIn(0, 255)
                leftShadow.draw(canvas)
            } else if (contentLeft < 0) {
                val right = child.right
                canvas.save()
                canvas.clipRect(right, 0, width, height)
                canvas.drawColor(scrimColor)
                canvas.restore()
                rightShadow.setBounds(right, child.top, right + shadowWidthPx, child.bottom)
                rightShadow.alpha = ((1f - scrollPercent) * 255).toInt().coerceIn(0, 255)
                rightShadow.draw(canvas)
            } else if (contentTop < 0) {
                val bottom = child.bottom
                canvas.save()
                canvas.clipRect(0, bottom, width, height)
                canvas.drawColor(scrimColor)
                canvas.restore()
                bottomShadow.setBounds(child.left, bottom, child.right, bottom + shadowWidthPx)
                bottomShadow.alpha = ((1f - scrollPercent) * 255).toInt().coerceIn(0, 255)
                bottomShadow.draw(canvas)
            }
        }
        return result
    }
}

/**
 * Activity lifecycle glue for [EdgeSwipeBackLayout].
 */
class EdgeSwipeBackHelper(private val activity: Activity) {

    private var layout: EdgeSwipeBackLayout? = null
    private var translucentActive = false

    fun onPostCreate(contentBackgroundColor: Int) {
        if (layout != null) return
        val swipeLayout = EdgeSwipeBackLayout(
            context = activity,
            onEdgeDragStart = { setWindowTranslucent(true) },
            onSwipeBackFinish = {
                if (activity is ComponentActivity) {
                    activity.onBackPressedDispatcher.onBackPressed()
                    if (activity.isFinishing) {
                        @Suppress("DEPRECATION")
                        activity.overridePendingTransition(0, 0)
                    } else {
                        layout?.resetToRest()
                        setWindowTranslucent(false)
                    }
                } else {
                    activity.finish()
                    @Suppress("DEPRECATION")
                    activity.overridePendingTransition(0, 0)
                }
            },
            onDragSettledCancelled = { setWindowTranslucent(false) },
        )
        swipeLayout.attachToActivity(activity, contentBackgroundColor)
        layout = swipeLayout
    }

    fun setContentBackgroundColor(color: Int) {
        layout?.setContentBackgroundColor(color)
    }

    private fun setWindowTranslucent(translucent: Boolean) {
        if (translucentActive == translucent) return
        translucentActive = translucent
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.setTranslucent(translucent)
        }
    }

    companion object {
        fun createIfEnabled(
            activity: Activity,
            isMiuixStyle: Boolean,
            nativeSplitTransition: Boolean = false,
            swipeBackEnabled: Boolean = true,
            isRootActivity: Boolean = false,
        ): EdgeSwipeBackHelper? {
            val enabled = EdgeSwipeBackPolicy.shouldEnable(
                isMiuixStyle = isMiuixStyle,
                nativeSplitTransition = nativeSplitTransition,
                swipeBackEnabled = swipeBackEnabled,
                isRootActivity = isRootActivity,
                hasNavigationButtons = DeviceUtils.hasNavigationButtons(activity),
            )
            return if (enabled) EdgeSwipeBackHelper(activity) else null
        }
    }
}
