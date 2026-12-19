package com.justwen.androidnga.ui.compose

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.material3.Surface as M3Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixScaffoldApp
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import com.justwen.androidnga.ui.compose.theme.AppTheme
import com.justwen.androidnga.ui.compose.widget.M3ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.TopAppBarData

open class BaseComposeFragment : Fragment(), MiuixFragment {

    /** Opt-in flag for newly migrated Classic screens using Material 3 instead of legacy Material 2. */
    open val useMaterial3Classic: Boolean
        get() = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        if (isMiuixHost(activity)) {
            return ComposeView(inflater.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    NgaMiuixTheme {
                        MiuixScaffoldApp(topAppBarData = getTopAppBarData()) { page ->
                            MiuixContentView(page)
                        }
                    }
                }
            }
        }
        if (useMaterial3Classic) {
            return ComposeView(inflater.context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AppM3Theme {
                        M3ScaffoldApp(topAppBarData = getTopAppBarData()) {
                            M3Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = M3MaterialTheme.colorScheme.background,
                            ) {
                                ContentView()
                            }
                        }
                    }
                }
            }
        }
        return ComposeView(inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme {
                    ScaffoldApp(
                        topAppBarData = getTopAppBarData()
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colors.background
                        ) {
                            ContentView()
                        }
                    }
                }
            }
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