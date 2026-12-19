package com.justwen.androidnga.ui.compose

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwen.androidnga.ui.compose.widget.TopAppBarData

open class BaseComposeFragment : Fragment(), MiuixFragment {

    /** Opt-in flag for newly migrated Classic screens using Material 3 instead of legacy Material 2. */
    open val useMaterial3Classic: Boolean
        get() = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = ComposeView(inflater.context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val miuix = isMiuixHost(activity)
        setContent {
            NgaComposePage(
                isMiuixStyle = miuix,
                useMaterial3Classic = useMaterial3Classic,
                topAppBarData = getTopAppBarData(),
                miuixContent = { MiuixContentView(it) },
                classicContent = { ContentView() },
            )
        }
    }

    open fun getTopAppBarData(): TopAppBarData {
        val topAppBarData = TopAppBarData(requireActivity().title.toString())
        topAppBarData.navigationIconAction = { requireActivity().finish() }
        return topAppBarData
    }

    @Composable
    open fun ContentView() {
    }

    /** Content of the Miuix appearance; see BaseComposeActivity.MiuixContentView. */
    @Composable
    open fun MiuixContentView(page: MiuixPageContent) {
        MiuixPageBox(page.padding) {
            ContentView()
        }
    }
}
