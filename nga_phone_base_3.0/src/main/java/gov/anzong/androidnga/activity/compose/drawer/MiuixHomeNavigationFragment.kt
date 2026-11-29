package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.justwen.androidnga.ui.compose.BaseComposeFragment
import com.justwen.androidnga.ui.compose.widget.TopAppBarData

/** Upgrade compatibility only: the previous category editor is no longer an active settings route. */
class MiuixHomeNavigationFragment : BaseComposeFragment() {
    override fun getTopAppBarData() = TopAppBarData("设置")

    @Composable
    override fun ContentView() {
        LaunchedEffect(Unit) { activity?.finish() }
    }
}
