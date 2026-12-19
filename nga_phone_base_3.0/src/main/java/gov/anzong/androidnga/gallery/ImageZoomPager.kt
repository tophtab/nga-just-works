package gov.anzong.androidnga.gallery

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.github.chrisbanes.photoview.PhotoView

/**
 * Hosts [HackyViewPager] + [PhotoView] + Glide inside Compose so multi-touch pinch zoom,
 * double-tap zoom, pan-at-edge page handoff, and animated GIF playback keep native behaviour.
 */
@Composable
fun ImageZoomPager(
    urls: List<String>,
    initialIndex: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnPageSelected by rememberUpdatedState(onPageSelected)

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            val requestManager = Glide.with(context)
            HackyViewPager(context).apply {
                adapter = PhotoPagerAdapter(urls = urls, requestManager = requestManager)
                if (initialIndex in urls.indices) {
                    setCurrentItem(initialIndex, false)
                }
                addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
                    override fun onPageSelected(position: Int) {
                        currentOnPageSelected(position)
                    }
                })
            }
        },
        onRelease = { pager ->
            pager.clearOnPageChangeListeners()
            pager.adapter = null
        },
    )
}

private class PhotoPagerAdapter(
    private val urls: List<String>,
    private val requestManager: RequestManager,
) : PagerAdapter() {

    override fun getCount(): Int = urls.size

    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        val context = container.context
        val frame = FrameLayout(context)
        val photoView = PhotoView(context).apply { maximumScale = 10.0f }
        val progress = ProgressBar(context)
        val errorView = TextView(context).apply {
            text = "图片加载失败"
            setTextColor(Color.LTGRAY)
            visibility = View.GONE
        }

        frame.addView(photoView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(progress, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        frame.addView(errorView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        frame.tag = photoView

        requestManager
            .load(urls[position])
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean,
                ): Boolean {
                    progress.visibility = View.GONE
                    errorView.visibility = View.VISIBLE
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>?,
                    dataSource: DataSource,
                    isFirstResource: Boolean,
                ): Boolean {
                    progress.visibility = View.GONE
                    errorView.visibility = View.GONE
                    return false
                }
            })
            .into(photoView)

        container.addView(frame, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        return frame
    }

    override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
        val frame = obj as View
        val photoView = frame.tag as? View
        val activity = container.context.findActivity()
        if (photoView != null && (activity == null || !activity.isDestroyed)) {
            requestManager.clear(photoView)
        }
        container.removeView(frame)
    }

    override fun isViewFromObject(view: View, obj: Any): Boolean = view === obj
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
