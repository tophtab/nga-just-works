package sp.phone.ui.fragment

import android.webkit.WebSettings
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec
import gov.anzong.androidnga.ui.miuix.SettingsDialogSession
import gov.anzong.androidnga.ui.miuix.dismissSettingsDialog
import gov.anzong.androidnga.ui.miuix.showSettingsDialog
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import sp.phone.common.PhoneConfiguration
import sp.phone.task.CheckInTask

class SettingsLabFragment : BasePreferenceFragment() {

    private var mMiuixDialog: MiuixSettingsDialogSpec? = null

    override fun buildSections(): List<SettingsSection> {
        val config = PhoneConfiguration.getInstance()
        val appApiKey = getString(gov.anzong.androidnga.common.R.string.pref_show_with_app_api)
        val webviewKey = getString(gov.anzong.androidnga.common.R.string.pref_show_with_webview)
        val checkInKey = getString(gov.anzong.androidnga.common.R.string.pref_check_in)
        val autoCheckInKey = getString(gov.anzong.androidnga.common.R.string.pref_auto_check_in)

        return listOf(
            SettingsSection(
                title = null,
                items = listOf(
                    SettingsItem.Switch(
                        key = appApiKey,
                        title = getString(R.string.title_show_with_app_api),
                        summary = getString(R.string.summary_show_with_app_api),
                        checked = PreferenceUtils.getData(appApiKey, false),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(appApiKey, checked)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Switch(
                        key = webviewKey,
                        title = getString(R.string.title_show_with_webview),
                        summary = getString(R.string.summary_show_with_webview),
                        checked = PreferenceUtils.getData(webviewKey, true),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(webviewKey, checked)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Switch(
                        key = PreferenceKey.SHOW_POST_ATTACHMENTS,
                        title = getString(R.string.title_show_post_attachments),
                        summary = getString(R.string.summary_show_post_attachments),
                        checked = config.showPostAttachments,
                        onCheckedChange = { checked ->
                            config.showPostAttachments = checked
                            refreshRows()
                        },
                    ),
                    SettingsItem.TextInput(
                        key = PreferenceKey.USER_AGENT,
                        title = "USER AGENT",
                        dialogTitle = "USER AGENT",
                        currentValue = PreferenceUtils.getData(PreferenceKey.USER_AGENT, ""),
                        useCustomDialog = isMiuixHost(activity),
                        onValueCommitted = ::applyUserAgent,
                        onClick = { showMiuixUserAgentDialog() },
                    ),
                    SettingsItem.Action(
                        key = checkInKey,
                        title = "每日签到",
                        onClick = { CheckInTask.checkIn(false) },
                    ),
                    SettingsItem.Switch(
                        key = autoCheckInKey,
                        title = "自动签到",
                        checked = PreferenceUtils.getData(autoCheckInKey, false),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(autoCheckInKey, checked)
                            refreshRows()
                        },
                    ),
                ),
            ),
        )
    }

    private fun applyUserAgent(raw: String) {
        val ua = if (raw.isEmpty()) {
            WebSettings.getDefaultUserAgent(context ?: ContextUtils.getContext())
        } else {
            raw
        }
        RetrofitHelper.getInstance().userAgent = ua
        PreferenceUtils.putData(PreferenceKey.USER_AGENT, ua)
        refreshRows()
    }

    private fun showMiuixUserAgentDialog() {
        val hostActivity = activity ?: return
        if (!isMiuixHost(hostActivity)) return
        if (mMiuixDialog?.show == true) return
        val request = MiuixSettingsDialogSpec(
            title = "USER AGENT",
            initialText = PreferenceUtils.getData(PreferenceKey.USER_AGENT, ""),
            hint = "",
            multiline = true,
            secret = false,
            options = emptyList(),
            selectedOption = -1,
            inputOption = -1,
            inlineInput = false,
            confirmation = SettingsDialogSession.Confirmation { text, _ ->
                applyUserAgent(text.orEmpty())
                mMiuixDialog = null
                true
            },
            onCancel = Runnable { mMiuixDialog = null },
        )
        mMiuixDialog = request
        if (!showSettingsDialog(this, request)) {
            request.dismiss()
        }
    }

    override fun onPause() {
        val request = mMiuixDialog
        if (request != null) {
            mMiuixDialog = null
            dismissSettingsDialog(this, request)
        }
        super.onPause()
    }

    override fun onResume() {
        setTitle("实验室")
        super.onResume()
        refreshRows()
    }
}
