package gov.anzong.androidnga.ui.settings

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import gov.anzong.androidnga.ui.miuix.performClickCompat

/**
 * Classic Material 3 Compose counterpart of [gov.anzong.androidnga.ui.miuix.MiuixPreferenceHost].
 * Keeps the fragment's [PreferenceGroupAdapter] hidden as the change source and renders every row
 * with Material 3 Compose components inside the host Activity's content container.
 */
class ClassicPreferenceHost(private val fragment: PreferenceFragmentCompat) {

    private var revision by mutableIntStateOf(0)
    private var attached = false
    private var observedAdapter: RecyclerView.Adapter<*>? = null

    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) = bump()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = bump()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = bump()
    }

    private fun bump() {
        revision++
    }

    fun wrap(classicView: View): View {
        val context = fragment.requireContext()
        classicView.visibility = View.GONE
        val compose = ComposeView(context).apply {
            isSaveEnabled = false
            isSaveFromParentEnabled = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppM3Theme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        ClassicPreferenceScreen(
                            screen = fragment.preferenceScreen,
                            revision = revision,
                            onClick = ::clickPreference,
                        )
                    }
                }
            }
        }
        return FrameLayout(context).apply {
            addView(classicView, ViewGroup.LayoutParams(0, 0))
            addView(
                compose,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    fun attach() {
        attached = true
        fragment.listView?.post {
            if (!attached) return@post
            val adapter = fragment.listView?.adapter ?: return@post
            if (adapter !== observedAdapter) {
                observedAdapter?.unregisterAdapterDataObserver(observer)
                adapter.registerAdapterDataObserver(observer)
                observedAdapter = adapter
            }
            bump()
        }
    }

    fun refresh() = bump()

    fun detach() {
        attached = false
        observedAdapter?.unregisterAdapterDataObserver(observer)
        observedAdapter = null
    }

    private fun clickPreference(preference: Preference) {
        if (!preference.isEnabled || !preference.isSelectable) return
        preference.performClickCompat()
    }
}
