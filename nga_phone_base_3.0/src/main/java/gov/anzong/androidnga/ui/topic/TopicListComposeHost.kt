package gov.anzong.androidnga.ui.topic

import android.app.Activity
import android.view.View
import androidx.lifecycle.LifecycleOwner
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import kotlinx.coroutines.flow.StateFlow

fun topicListComposeView(
    activity: Activity,
    lifecycleOwner: LifecycleOwner,
    uiStateFlow: StateFlow<TopicListUiState>,
    configFlow: StateFlow<TopicListChromeConfig>,
    fabVisibleFlow: StateFlow<Boolean>,
    callbacks: TopicListScreenCallbacks,
): View = if (isMiuixHost(activity)) {
    miuixTopicListFromState(
        activity = activity,
        lifecycleOwner = lifecycleOwner,
        uiStateFlow = uiStateFlow,
        configFlow = configFlow,
        fabVisibleFlow = fabVisibleFlow,
        callbacks = callbacks,
    )
} else {
    classicTopicListView(
        activity = activity,
        uiStateFlow = uiStateFlow,
        configFlow = configFlow,
        fabVisibleFlow = fabVisibleFlow,
        callbacks = callbacks,
    )
}
