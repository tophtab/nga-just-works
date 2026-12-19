package gov.anzong.androidnga.gallery

import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.RequestOptions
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
    onImageSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnPageSelected by rememberUpdatedState(onPageSelected)
    val currentOnImageSettled by rememberUpdatedState(onImageSettled)

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            HackyViewPager(context).apply {
                adapter = PhotoPagerAdapter(
                    urls = urls,
                    onImageSettled = { currentOnImageSettled() },
                )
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
    private val onImageSettled: () -> Unit,
) : PagerAdapter() {

    private val requestListener = object : RequestListener<Drawable> {
        override fun onLoadFailed(
            e: GlideException?,
            model: Any?,
            target: Target<Drawable>,
            isFirstResource: Boolean,
        ): Boolean {
            onImageSettled()
            return false
        }

        override fun onResourceReady(
            resource: Drawable,
            model: Any,
            target: Target<Drawable>?,
            dataSource: DataSource,
            isFirstResource: Boolean,
        ): Boolean {
            onImageSettled()
            return false
        }
    }

    override fun getCount(): Int = urls.size

    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        val photoView = PhotoView(container.context).apply {
            maximumScale = 10.0f
        }
        Glide.with(container.context)
            .load(urls[position])
            .listener(requestListener)
            .apply(RequestOptions.fitCenterTransform())
            .into(photoView)
        container.addView(
            photoView,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        return photoView
    }

    override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
        val view = obj as View
        Glide.with(container.context).clear(view)
        container.removeView(view)
    }

    override fun isViewFromObject(view: View, obj: Any): Boolean = view === obj
}
