package sp.phone.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.justwen.androidnga.ui.compose.miuix.MiuixFragment
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeItem
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.miuix.miuixSizeSettingsView
import gov.anzong.androidnga.ui.settings.classicSizeSettingsView
import sp.phone.common.Constants
import sp.phone.common.PhoneConfiguration

class SettingsSizeFragment : BaseFragment(), MiuixFragment {

    private val configuration: PhoneConfiguration = PhoneConfiguration.getInstance()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val items = buildSizeItems()
        return if (isMiuixHost(activity)) {
            miuixSizeSettingsView(requireActivity(), items)
        } else {
            classicSizeSettingsView(requireActivity(), items)
        }
    }

    override fun onResume() {
        activity?.setTitle(R.string.setting_title_size)
        super.onResume()
    }

    private fun buildSizeItems() = requireContext().sizeSettingsItems(configuration) { option, value ->
        when (option) {
            MiuixSizeOption.TOPIC -> configuration.setTopicTitleSize(value)
            MiuixSizeOption.AVATAR -> configuration.setAvatarSize(value)
            MiuixSizeOption.EMOTICON -> configuration.setEmoticonSize(value)
            MiuixSizeOption.BODY -> configuration.setWebViewTextZoom(value)
        }
    }
}

/** The welcome flow stages changes; the standalone settings page commits them immediately. */
internal fun Context.sizeSettingsItems(
    configuration: PhoneConfiguration,
    draft: Map<MiuixSizeOption, Int> = emptyMap(),
    commit: (MiuixSizeOption, Int) -> Unit,
): List<MiuixSizeItem> = listOf(
    MiuixSizeItem(
        option = MiuixSizeOption.TOPIC,
        title = getString(R.string.text_size),
        min = Constants.TOPIC_TITLE_SIZE_MIN,
        max = Constants.TOPIC_TITLE_SIZE_MAX,
        initial = draft[MiuixSizeOption.TOPIC] ?: configuration.topicTitleSize.toInt(),
        default = Constants.TOPIC_TITLE_SIZE_DEFAULT,
        onCommit = { commit(MiuixSizeOption.TOPIC, it) },
    ),
    MiuixSizeItem(
        option = MiuixSizeOption.AVATAR,
        title = getString(R.string.avatar_size),
        min = Constants.AVATAR_SIZE_MIN,
        max = Constants.AVATAR_SIZE_MAX,
        initial = draft[MiuixSizeOption.AVATAR] ?: configuration.avatarSize,
        default = Constants.AVATAR_SIZE_DEFAULT,
        onCommit = { commit(MiuixSizeOption.AVATAR, it) },
    ),
    MiuixSizeItem(
        option = MiuixSizeOption.EMOTICON,
        title = getString(R.string.emotion_size),
        min = Constants.EMOTICON_SIZE_MIN,
        max = Constants.EMOTICON_SIZE_MAX,
        initial = draft[MiuixSizeOption.EMOTICON] ?: configuration.emoticonSize,
        default = Constants.EMOTICON_SIZE_DEFAULT,
        onCommit = { commit(MiuixSizeOption.EMOTICON, it) },
    ),
    MiuixSizeItem(
        option = MiuixSizeOption.BODY,
        title = getString(R.string.miuix_size_body),
        min = 1,
        max = 100,
        initial = draft[MiuixSizeOption.BODY] ?: configuration.webViewTextZoom,
        default = Constants.WEBVIEW_DEFAULT_TEXT_ZOOM,
        onCommit = { commit(MiuixSizeOption.BODY, it) },
    ),
)
