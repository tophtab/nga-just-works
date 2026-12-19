package sp.phone.ui.fragment

import android.content.DialogInterface
import android.content.Intent
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.EmoticonOrderStore
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSection
import gov.anzong.androidnga.update.GithubUpdateDialog
import gov.anzong.androidnga.util.AppCacheCoordinator
import gov.anzong.androidnga.util.AutoClearCache
import gov.anzong.androidnga.util.AutoClearCachePolicy
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AlertDialogFragment
import sp.phone.ui.fragment.dialog.BoardSettingsActions
import sp.phone.ui.fragment.dialog.ImageDomainDialogFragment
import java.util.function.Consumer

class SettingsFragment : BasePreferenceFragment(),
    ImageDomainDialogFragment.OnImageDomainSavedListener {

    override fun buildSections(): List<SettingsSection> {
        val themeManager = ThemeManager.getInstance()
        val nightModeFollowSystem =
            PreferenceUtils.getData(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, true)
        val notificationEnabled =
            PreferenceUtils.getData(PreferenceKey.ENABLE_NOTIFIACTION, true)
        val loadPicKey = getString(gov.anzong.androidnga.common.R.string.pref_load_pic_strategy)
        val loadAvatarKey = getString(gov.anzong.androidnga.common.R.string.pref_load_avatar_strategy)

        return listOf(
            SettingsSection(
                title = "域名与账号",
                items = listOf(
                    SettingsItem.Choice(
                        key = PreferenceKey.KEY_NGA_DOMAIN,
                        title = getString(R.string.setting_nga_domain),
                        dialogTitle = getString(R.string.setting_nga_domain),
                        entries = resources.getStringArray(gov.anzong.androidnga.common.R.array.nga_domain).toList(),
                        values = resources.getStringArray(gov.anzong.androidnga.common.R.array.nga_domain_value).toList(),
                        selectedValue = PreferenceUtils.getData(PreferenceKey.KEY_NGA_DOMAIN, "1"),
                        onValueSelected = { value ->
                            PreferenceUtils.putData(PreferenceKey.KEY_NGA_DOMAIN, value)
                            refreshRows()
                        },
                    ),
                    // 「图片域名」用自绘的选择页，带自定义域名输入框，Miuix 外观下也沿用它。
                    SettingsItem.Choice(
                        key = PreferenceKey.KEY_IMAGE_DOMAIN,
                        title = getString(R.string.setting_image_domain),
                        dialogTitle = getString(R.string.setting_image_domain),
                        entries = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain).toList(),
                        values = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain_value).toList(),
                        selectedValue = runCatching {
                            PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0")
                        }.getOrDefault("0"),
                        useCustomDialog = true,
                        onClick = {
                            // 用 childFragmentManager，好让对话框能通过 parentFragment 找回本 fragment 回调。
                            ImageDomainDialogFragment().show(childFragmentManager)
                        },
                    ),
                    SettingsItem.Action(
                        key = "pref_user_compose",
                        title = getString(R.string.setting_title_user),
                        showChevron = true,
                        onClick = {
                            openComposeFragment("com.justwent.androidnga.bu.user.UserManagerFragment")
                        },
                    ),
                ),
            ),
            SettingsSection(
                title = "外观设置",
                items = buildList {
                    add(
                        SettingsItem.Choice(
                            key = PreferenceKey.KEY_UI_STYLE,
                            title = getString(R.string.setting_title_ui_style),
                            dialogTitle = getString(R.string.setting_title_ui_style),
                            entries = resources.getStringArray(R.array.ui_style).toList(),
                            values = resources.getStringArray(R.array.ui_style_value).toList(),
                            selectedValue = PreferenceUtils.getData(PreferenceKey.KEY_UI_STYLE, "classic"),
                            onValueSelected = { value ->
                                // Persistence triggers the single animated task-exit owner, not recreation.
                                PreferenceUtils.putData(PreferenceKey.KEY_UI_STYLE, value)
                                refreshRows()
                            },
                        ),
                    )
                    if (ThemeManager.getInstance().isMiuixStyle) {
                        // Only the bar appearance is configurable; the three destinations are fixed.
                        add(
                            SettingsItem.Choice(
                                key = PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE,
                                title = "底栏样式",
                                entries = listOf("常规底栏", "悬浮底栏", "OS4 底栏"),
                                values = listOf("classic", "floating", "os4"),
                                selectedValue = PreferenceUtils.getData(
                                    PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE,
                                    MiuixHomeNavigationRepository.initialStyle(),
                                ),
                                onValueSelected = { value ->
                                    PreferenceUtils.putData(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, value)
                                    refreshRows()
                                },
                            ),
                        )
                    } else {
                        // 经典外观的配色方案在 Miuix 外观下不起作用。
                        add(
                            SettingsItem.Choice(
                                key = PreferenceKey.MATERIAL_THEME,
                                title = getString(R.string.setting_title_material_theme),
                                entries = resources.getStringArray(R.array.material_theme).toList(),
                                values = resources.getStringArray(R.array.material_theme_value).toList(),
                                selectedValue = PreferenceUtils.getData(PreferenceKey.MATERIAL_THEME, "2"),
                                enabled = !themeManager.isNightMode(),
                                onValueSelected = { value ->
                                    if (value == PreferenceUtils.getData(PreferenceKey.MATERIAL_THEME, "2")) {
                                        return@Choice
                                    }
                                    PreferenceUtils.putData(PreferenceKey.MATERIAL_THEME, value)
                                    SettingsActivity.sRecreated = true
                                    ThreadUtils.postOnMainThreadDelay(
                                        Runnable { TabletSplit.apply(ContextUtils.getContext()) },
                                        50,
                                    )
                                    ThreadUtils.postOnMainThreadDelay(
                                        Runnable {
                                            val hostActivity = activity
                                            if (hostActivity != null && !NgaUiStyle.appearanceExitInProgress) {
                                                hostActivity.recreate()
                                            }
                                        },
                                        200,
                                    )
                                    refreshRows()
                                },
                            ),
                        )
                    }
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.KEY_USE_SOLID_COLOR_BG,
                            title = getString(R.string.setting_solid_color_bg_title),
                            summary = getString(R.string.setting_solid_color_bg_summary),
                            checked = PreferenceUtils.getData(PreferenceKey.KEY_USE_SOLID_COLOR_BG, true),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.KEY_USE_SOLID_COLOR_BG, checked)
                                refreshRows()
                            },
                        ),
                    )
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.KEY_PREDICTIVE_BACK,
                            title = getString(R.string.setting_title_predictive_back),
                            checked = PreferenceUtils.getData(PreferenceKey.KEY_PREDICTIVE_BACK, false),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.KEY_PREDICTIVE_BACK, checked)
                                refreshRows()
                            },
                        ),
                    )
                    // 只在平板类设备上出现的设置项：「平板分栏」和「首页布局」。
                    if (TabletSplit.isTabletDevice(requireContext())) {
                        add(
                            SettingsItem.Switch(
                                key = PreferenceKey.KEY_TABLET_SPLIT,
                                title = getString(R.string.setting_title_tablet_split),
                                checked = PreferenceUtils.getData(PreferenceKey.KEY_TABLET_SPLIT, true),
                                onCheckedChange = { checked ->
                                    PreferenceUtils.putData(PreferenceKey.KEY_TABLET_SPLIT, checked)
                                    ThreadUtils.postOnMainThreadDelay(
                                        Runnable { TabletSplit.apply(ContextUtils.getContext()) },
                                        50,
                                    )
                                    refreshRows()
                                },
                            ),
                        )
                        add(
                            SettingsItem.Choice(
                                key = PreferenceKey.KEY_HOME_LAYOUT,
                                title = getString(R.string.setting_title_home_layout),
                                dialogTitle = getString(R.string.setting_title_home_layout),
                                entries = resources.getStringArray(R.array.home_layout).toList(),
                                values = resources.getStringArray(R.array.home_layout_value).toList(),
                                selectedValue = PreferenceUtils.getData(PreferenceKey.KEY_HOME_LAYOUT, "fill"),
                                onValueSelected = { value ->
                                    PreferenceUtils.putData(PreferenceKey.KEY_HOME_LAYOUT, value)
                                    refreshRows()
                                },
                            ),
                        )
                    }
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM,
                            title = "夜间模式跟随系统",
                            checked = nightModeFollowSystem,
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, checked)
                                SettingsActivity.sRecreated = true
                                ThreadUtils.postOnMainThreadDelay(
                                    Runnable { TabletSplit.apply(ContextUtils.getContext()) },
                                    50,
                                )
                                refreshRows()
                            },
                        ),
                    )
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.NIGHT_MODE,
                            title = getString(R.string.nightmode),
                            checked = PreferenceUtils.getData(PreferenceKey.NIGHT_MODE, false),
                            enabled = !nightModeFollowSystem,
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.NIGHT_MODE, checked)
                                SettingsActivity.sRecreated = true
                                // The split divider takes the page background; refresh it for the new mode.
                                ThreadUtils.postOnMainThreadDelay(
                                    Runnable { TabletSplit.apply(ContextUtils.getContext()) },
                                    50,
                                )
                                refreshRows()
                            },
                        ),
                    )
                    add(
                        SettingsItem.Action(
                            key = PreferenceKey.ADJUST_SIZE,
                            title = getString(R.string.setting_title_size),
                            showChevron = true,
                            onClick = { openSubFragment(SettingsSizeFragment::class.java.name) },
                        ),
                    )
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.HIDE_POST_REPLY_ON_SCROLL,
                            title = getString(R.string.setting_title_hide_post_reply_on_scroll),
                            checked = PreferenceUtils.getData(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, checked)
                                refreshRows()
                            },
                        ),
                    )
                },
            ),
            SettingsSection(
                title = "通知设置",
                items = listOf(
                    SettingsItem.Switch(
                        key = PreferenceKey.ENABLE_NOTIFIACTION,
                        title = getString(R.string.notification_on),
                        checked = notificationEnabled,
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.ENABLE_NOTIFIACTION, checked)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Switch(
                        key = PreferenceKey.NOTIFIACTION_SOUND,
                        title = getString(R.string.notification_sound),
                        checked = PreferenceUtils.getData(PreferenceKey.NOTIFIACTION_SOUND, false),
                        enabled = notificationEnabled,
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.NOTIFIACTION_SOUND, checked)
                            refreshRows()
                        },
                    ),
                ),
            ),
            SettingsSection(
                title = "其他设置",
                items = listOf(
                    SettingsItem.Action(
                        key = "pref_black_list_new",
                        title = "屏蔽规则",
                        showChevron = true,
                        onClick = {
                            openComposeFragment("gov.anzong.androidnga.activity.compose.filter.FilterWordFragment")
                        },
                    ),
                    SettingsItem.Action(
                        key = PreferenceKey.KEY_CLEAR_CACHE,
                        title = "清除缓存",
                        onClick = { showClearCacheDialog() },
                    ),
                    SettingsItem.Choice(
                        key = AutoClearCachePolicy.PREFERENCE_KEY,
                        title = getString(R.string.settings_auto_cache_cleanup_title),
                        entries = resources.getStringArray(R.array.auto_cache_cleanup_entries).toList(),
                        values = resources.getStringArray(R.array.auto_cache_cleanup_values).toList(),
                        selectedValue = PreferenceUtils.getData(AutoClearCachePolicy.PREFERENCE_KEY, "0"),
                        onValueSelected = { value ->
                            PreferenceUtils.putData(AutoClearCachePolicy.PREFERENCE_KEY, value)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Action(
                        key = PreferenceKey.KEY_RESET_EMOTICON_ORDER,
                        title = "重置表情顺序",
                        onClick = { showResetEmoticonOrderDialog() },
                    ),
                    SettingsItem.Action(
                        key = "pref_lab_settings",
                        title = "实验室",
                        showChevron = true,
                        onClick = { openSubFragment(SettingsLabFragment::class.java.name) },
                    ),
                    SettingsItem.Action(
                        key = AI_SETTINGS_KEY,
                        title = getString(R.string.ai_settings_title),
                        showChevron = true,
                        onClick = { openSubFragment(AI_SETTINGS_FRAGMENT_CLASS) },
                    ),
                ),
            ),
            SettingsSection(
                title = "主题列表设置",
                items = buildList {
                    if (isMiuixHost(activity)) {
                        add(
                            SettingsItem.Action(
                                key = BoardSettingsActions.ADD_BY_ID,
                                title = getString(R.string.settings_board_add_by_id),
                                onClick = {
                                    BoardSettingsActions.show(this@SettingsFragment, BoardSettingsActions.ADD_BY_ID)
                                },
                            ),
                        )
                        add(
                            SettingsItem.Action(
                                key = BoardSettingsActions.READ_URL,
                                title = getString(R.string.settings_board_read_url),
                                onClick = {
                                    BoardSettingsActions.show(this@SettingsFragment, BoardSettingsActions.READ_URL)
                                },
                            ),
                        )
                        add(
                            SettingsItem.Action(
                                key = BoardSettingsActions.CLEAR_FAVORITES,
                                title = getString(R.string.settings_board_clear_favorites),
                                onClick = {
                                    BoardSettingsActions.show(
                                        this@SettingsFragment,
                                        BoardSettingsActions.CLEAR_FAVORITES,
                                    )
                                },
                            ),
                        )
                    }
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.SORT_BY_POST,
                            title = getString(R.string.setting_title_sort_by_post),
                            checked = PreferenceUtils.getData(PreferenceKey.SORT_BY_POST, false),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.SORT_BY_POST, checked)
                                refreshRows()
                            },
                        ),
                    )
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.FILTER_SUB_BOARD,
                            title = getString(R.string.setting_title_filter_sub_board),
                            checked = PreferenceUtils.getData(PreferenceKey.FILTER_SUB_BOARD, false),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.FILTER_SUB_BOARD, checked)
                                refreshRows()
                            },
                        ),
                    )
                    add(
                        SettingsItem.Switch(
                            key = PreferenceKey.KEY_BOARD_SUB_TABS,
                            title = getString(R.string.setting_title_board_sub_tabs),
                            checked = PreferenceUtils.getData(PreferenceKey.KEY_BOARD_SUB_TABS, true),
                            onCheckedChange = { checked ->
                                PreferenceUtils.putData(PreferenceKey.KEY_BOARD_SUB_TABS, checked)
                                refreshRows()
                            },
                        ),
                    )
                },
            ),
            SettingsSection(
                title = "主题详情设置",
                items = listOf(
                    SettingsItem.Choice(
                        key = loadPicKey,
                        title = getString(R.string.setting_image_network_title),
                        entries = resources.getStringArray(R.array.load_pic_strategy).toList(),
                        values = resources.getStringArray(R.array.load_pic_strategy_value).toList(),
                        selectedValue = PreferenceUtils.getData(loadPicKey, "0"),
                        onValueSelected = { value ->
                            PreferenceUtils.putData(loadPicKey, value)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Choice(
                        key = loadAvatarKey,
                        title = getString(R.string.setting_avatar_network_title),
                        entries = resources.getStringArray(R.array.load_pic_strategy).toList(),
                        values = resources.getStringArray(R.array.load_pic_strategy_value).toList(),
                        selectedValue = PreferenceUtils.getData(loadAvatarKey, "0"),
                        onValueSelected = { value ->
                            PreferenceUtils.putData(loadAvatarKey, value)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Switch(
                        key = PreferenceKey.SHOW_SIGNATURE,
                        title = getString(R.string.showSignature),
                        checked = PreferenceUtils.getData(PreferenceKey.SHOW_SIGNATURE, false),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.SHOW_SIGNATURE, checked)
                            refreshRows()
                        },
                    ),
                ),
            ),
            SettingsSection(
                title = "发帖设置",
                items = listOf(
                    SettingsItem.Switch(
                        key = PreferenceKey.SHOW_COLORTXT,
                        title = getString(R.string.setting_post_color_text_title),
                        summary = getString(R.string.setting_post_color_text_summary),
                        checked = PreferenceUtils.getData(PreferenceKey.SHOW_COLORTXT, false),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.SHOW_COLORTXT, checked)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Switch(
                        key = PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE,
                        title = getString(R.string.refresh_after_post_setting_mode),
                        checked = PreferenceUtils.getData(PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE, true),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE, checked)
                            refreshRows()
                        },
                    ),
                ),
            ),
            SettingsSection(
                title = null,
                items = listOf(
                    SettingsItem.Switch(
                        key = PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES,
                        title = getString(R.string.github_updater_auto_check),
                        summary = getString(R.string.github_updater_auto_check_summary),
                        checked = PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true),
                        onCheckedChange = { checked ->
                            PreferenceUtils.putData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, checked)
                            refreshRows()
                        },
                    ),
                    SettingsItem.Action(
                        key = PreferenceKey.KEY_GITHUB_CHECK_UPDATES,
                        title = getString(R.string.github_updater_check),
                        onClick = { GithubUpdateDialog.checkManually(requireActivity()) },
                    ),
                    SettingsItem.Action(
                        key = PreferenceKey.KEY_ABOUT,
                        title = getString(R.string.about),
                        onClick = { startActivity(Intent(requireContext(), AboutActivity::class.java)) },
                    ),
                ),
            ),
        )
    }

    override fun onImageDomainSaved() {
        refreshRows()
    }

    override fun onResume() {
        activity?.setTitle(R.string.menu_setting)
        super.onResume()
        // 折叠屏开合会改变设备尺寸，回到设置页时重新决定「平板分栏」是否出现。
        refreshRows()
    }

    private fun openComposeFragment(fragmentName: String) {
        val intent = Intent(requireContext(), TemplateComposeActivity::class.java)
        intent.putExtra("fragment", fragmentName)
        startActivity(intent)
    }

    private fun openSubFragment(fragmentName: String) {
        val intent = Intent(requireContext(), LauncherSubActivity::class.java)
        intent.putExtra("fragment", fragmentName)
        startActivity(intent)
    }

    private fun showResetEmoticonOrderDialog() {
        val host = activity as? BaseActivity ?: return
        val dialogFragment = AlertDialogFragment.create("确认要重置所有表情的自定义顺序吗？")
        dialogFragment.setPositiveClickListener(
            DialogInterface.OnClickListener { _, _ -> resetEmoticonOrder() },
        )
        dialogFragment.show(host.supportFragmentManager, "reset_emoticon_order")
    }

    private fun resetEmoticonOrder() {
        EmoticonOrderStore.resetAll()
        ToastUtils.success("表情顺序已重置")
    }

    private fun showClearCacheDialog() {
        if (MiuixConfirmationDialogs.show(
                this,
                viewLifecycleOwner,
                getText(R.string.miuix_clear_cache_title),
                getText(R.string.miuix_clear_cache_scope),
                getText(R.string.miuix_clear_cache_confirm),
                getText(android.R.string.cancel),
                DialogInterface.OnClickListener { _, _ -> clearCache() },
                null,
                true,
            )
        ) {
            return
        }
        val host = activity as? BaseActivity ?: return
        val dialogFragment = AlertDialogFragment.create("确认要清除缓存吗？")
        dialogFragment.setPositiveClickListener(
            DialogInterface.OnClickListener { _, _ -> clearCache() },
        )
        dialogFragment.show(host.supportFragmentManager, "clear_cache")
    }

    private fun clearCache() {
        AutoClearCache.clearManually(
            ContextUtils.getContext(),
            Consumer { result ->
                when (result) {
                    AppCacheCoordinator.Result.CLEARED -> ToastUtils.success("缓存清除成功")
                    AppCacheCoordinator.Result.BUSY -> ToastUtils.info("缓存正在清除，请稍后重试")
                    else -> ToastUtils.error("缓存未完全清除，请稍后重试")
                }
            },
        )
    }

    companion object {
        const val AI_SETTINGS_KEY = "pref_ai_settings"
        const val AI_SETTINGS_FRAGMENT_CLASS = "sp.phone.ui.fragment.SettingsAiFragment"

        val BOTTOM_GROUP_KEYS = listOf(
            PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES,
            PreferenceKey.KEY_GITHUB_CHECK_UPDATES,
            PreferenceKey.KEY_ABOUT,
        )
    }
}
