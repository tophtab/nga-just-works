package sp.phone.ui.fragment

import android.content.DialogInterface
import android.content.Intent
import android.os.Build
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwent.androidnga.bu.user.UserManagerFragment
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository
import gov.anzong.androidnga.activity.compose.filter.FilterWordFragment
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

    override val enlargeMiuixMainTitle: Boolean = true

    private fun prefSwitch(
        key: String,
        title: String,
        default: Boolean = false,
        summary: String? = null,
        enabled: Boolean = true,
        afterChange: ((Boolean) -> Unit)? = null,
    ) = SettingsItem.Switch(
        key = key,
        title = title,
        summary = summary,
        checked = PreferenceUtils.getData(key, default),
        enabled = enabled,
        onCheckedChange = { checked ->
            PreferenceUtils.putData(key, checked)
            afterChange?.invoke(checked)
            refreshRows()
        },
    )

    private fun prefChoice(
        key: String,
        title: String,
        entries: List<String>,
        values: List<String>,
        default: String,
        dialogTitle: String = title,
        enabled: Boolean = true,
        onSelected: ((String) -> Unit)? = null,
    ) = SettingsItem.Choice(
        key = key,
        title = title,
        dialogTitle = dialogTitle,
        entries = entries,
        values = values,
        selectedValue = PreferenceUtils.getData(key, default),
        enabled = enabled,
        onValueSelected = onSelected ?: { value ->
            PreferenceUtils.putData(key, value)
            refreshRows()
        },
    )

    private fun prefChoiceRes(
        key: String,
        titleRes: Int,
        entriesRes: Int,
        valuesRes: Int,
        default: String,
        enabled: Boolean = true,
        onSelected: ((String) -> Unit)? = null,
    ) = prefChoice(
        key = key,
        title = getString(titleRes),
        entries = resources.getStringArray(entriesRes).toList(),
        values = resources.getStringArray(valuesRes).toList(),
        default = default,
        enabled = enabled,
        onSelected = onSelected,
    )

    private fun scheduleTabletSplitApply() {
        ThreadUtils.postOnMainThreadDelay({ TabletSplit.apply(ContextUtils.getContext()) }, 50)
    }

    override fun buildSections(): List<SettingsSection> {
        val themeManager = ThemeManager.getInstance()
        val nightModeFollowSystem = PreferenceUtils.getData(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, true)
        val notificationEnabled = PreferenceUtils.getData(PreferenceKey.ENABLE_NOTIFIACTION, true)
        val loadPicKey = getString(gov.anzong.androidnga.common.R.string.pref_load_pic_strategy)
        val loadAvatarKey = getString(gov.anzong.androidnga.common.R.string.pref_load_avatar_strategy)

        return listOf(
            SettingsSection(
                title = "域名与账号",
                items = listOf(
                    prefChoiceRes(
                        PreferenceKey.KEY_NGA_DOMAIN,
                        R.string.setting_nga_domain,
                        gov.anzong.androidnga.common.R.array.nga_domain,
                        gov.anzong.androidnga.common.R.array.nga_domain_value,
                        "1",
                    ),
                    // 「图片域名」用自绘的选择页，带自定义域名输入框，Miuix 外观下也沿用它。
                    SettingsItem.Choice(
                        key = PreferenceKey.KEY_IMAGE_DOMAIN,
                        title = getString(R.string.setting_image_domain),
                        dialogTitle = getString(R.string.setting_image_domain),
                        entries = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain).toList(),
                        values = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain_value).toList(),
                        selectedValue = runCatching { PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0") }.getOrDefault("0"),
                        useCustomDialog = true,
                        onClick = { ImageDomainDialogFragment().show(childFragmentManager) },
                    ),
                    SettingsItem.Action("pref_user_compose", getString(R.string.setting_title_user), showChevron = true) {
                        openFragment(TemplateComposeActivity::class.java, UserManagerFragment::class.java.name)
                    },
                ),
            ),
            SettingsSection(
                title = "外观设置",
                items = buildList {
                    add(prefChoiceRes(PreferenceKey.KEY_UI_STYLE, R.string.setting_title_ui_style, R.array.ui_style, R.array.ui_style_value, "classic"))
                    if (themeManager.isMiuixStyle) {
                        add(
                            prefChoice(
                                PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE,
                                "底栏样式",
                                resources.getStringArray(R.array.miuix_bottom_bar_style_entries).toList(),
                                resources.getStringArray(R.array.miuix_bottom_bar_style_values).toList(),
                                MiuixHomeNavigationRepository.initialStyle(),
                            ),
                        )
                    } else if (themeManager.isExpressiveStyle()) {
                        val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        val dynamicColorEnabled = PreferenceUtils.getData(
                            PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR,
                            false,
                        )
                        add(
                            prefChoiceRes(
                                PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME,
                                R.string.setting_title_expressive_color_scheme,
                                R.array.expressive_color_scheme,
                                R.array.expressive_color_scheme_value,
                                "violet",
                                enabled = !(supportsDynamicColor && dynamicColorEnabled),
                            ) { value ->
                                if (value == PreferenceUtils.getData(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, "violet")) return@prefChoiceRes
                                PreferenceUtils.putData(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, value)
                                SettingsActivity.sRecreated = true
                                scheduleTabletSplitApply()
                                ThreadUtils.postOnMainThreadDelay(
                                    { activity?.takeIf { !NgaUiStyle.appearanceExitInProgress }?.recreate() },
                                    200,
                                )
                                refreshRows()
                            },
                        )
                        if (supportsDynamicColor) {
                            add(
                                prefSwitch(
                                    key = PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR,
                                    title = getString(R.string.setting_title_expressive_dynamic_color),
                                    default = false,
                                    summary = getString(R.string.setting_summary_expressive_dynamic_color),
                                ) {
                                    SettingsActivity.sRecreated = true
                                    scheduleTabletSplitApply()
                                    ThreadUtils.postOnMainThreadDelay(
                                        { activity?.takeIf { !NgaUiStyle.appearanceExitInProgress }?.recreate() },
                                        200,
                                    )
                                },
                            )
                        }
                    } else {
                        add(
                            prefChoiceRes(
                                PreferenceKey.MATERIAL_THEME,
                                R.string.setting_title_material_theme,
                                R.array.material_theme,
                                R.array.material_theme_value,
                                "2",
                                enabled = !themeManager.isNightMode(),
                            ) { value ->
                                if (value == PreferenceUtils.getData(PreferenceKey.MATERIAL_THEME, "2")) return@prefChoiceRes
                                PreferenceUtils.putData(PreferenceKey.MATERIAL_THEME, value)
                                SettingsActivity.sRecreated = true
                                scheduleTabletSplitApply()
                                ThreadUtils.postOnMainThreadDelay(
                                    { activity?.takeIf { !NgaUiStyle.appearanceExitInProgress }?.recreate() },
                                    200,
                                )
                                refreshRows()
                            },
                        )
                    }
                    add(prefSwitch(PreferenceKey.KEY_USE_SOLID_COLOR_BG, getString(R.string.setting_solid_color_bg_title), true, getString(R.string.setting_solid_color_bg_summary)))
                    add(prefSwitch(PreferenceKey.KEY_PREDICTIVE_BACK, getString(R.string.setting_title_predictive_back)))
                    if (TabletSplit.isTabletDevice(requireContext())) {
                        add(prefSwitch(PreferenceKey.KEY_TABLET_SPLIT, getString(R.string.setting_title_tablet_split), true) { scheduleTabletSplitApply() })
                        add(prefChoiceRes(PreferenceKey.KEY_HOME_LAYOUT, R.string.setting_title_home_layout, R.array.home_layout, R.array.home_layout_value, "fill"))
                    }
                    add(prefSwitch(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, "夜间模式跟随系统", true) {
                        SettingsActivity.sRecreated = true
                        scheduleTabletSplitApply()
                    })
                    add(prefSwitch(PreferenceKey.NIGHT_MODE, getString(R.string.nightmode), enabled = !nightModeFollowSystem) {
                        SettingsActivity.sRecreated = true
                        scheduleTabletSplitApply()
                    })
                    add(SettingsItem.Action(PreferenceKey.ADJUST_SIZE, getString(R.string.setting_title_size), showChevron = true) {
                        openFragment(LauncherSubActivity::class.java, SettingsSizeFragment::class.java.name)
                    })
                    add(prefSwitch(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, getString(R.string.setting_title_hide_post_reply_on_scroll)))
                    add(prefSwitch(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, getString(R.string.setting_title_floating_post_send_button), true))
                },
            ),
            SettingsSection(
                title = "通知设置",
                items = listOf(
                    prefSwitch(PreferenceKey.ENABLE_NOTIFIACTION, getString(R.string.notification_on), true),
                    prefSwitch(PreferenceKey.NOTIFIACTION_SOUND, getString(R.string.notification_sound), enabled = notificationEnabled),
                ),
            ),
            SettingsSection(
                title = "其他设置",
                items = listOf(
                    SettingsItem.Action("pref_black_list_new", "屏蔽规则", showChevron = true) {
                        openFragment(TemplateComposeActivity::class.java, FilterWordFragment::class.java.name)
                    },
                    SettingsItem.Action(PreferenceKey.KEY_CLEAR_CACHE, "清除缓存", onClick = ::showClearCacheDialog),
                    prefChoiceRes(AutoClearCachePolicy.PREFERENCE_KEY, R.string.settings_auto_cache_cleanup_title, R.array.auto_cache_cleanup_entries, R.array.auto_cache_cleanup_values, "0"),
                    SettingsItem.Action(PreferenceKey.KEY_RESET_EMOTICON_ORDER, "重置表情顺序", onClick = ::showResetEmoticonOrderDialog),
                    SettingsItem.Action("pref_lab_settings", "实验室", showChevron = true) {
                        openFragment(LauncherSubActivity::class.java, SettingsLabFragment::class.java.name)
                    },
                    SettingsItem.Action(AI_SETTINGS_KEY, getString(R.string.ai_settings_title), showChevron = true) {
                        openFragment(LauncherSubActivity::class.java, AI_SETTINGS_FRAGMENT_CLASS)
                    },
                ),
            ),
            SettingsSection(
                title = "主题列表设置",
                items = buildList {
                    if (isMiuixHost(activity)) {
                        listOf(
                            BoardSettingsActions.ADD_BY_ID to R.string.settings_board_add_by_id,
                            BoardSettingsActions.READ_URL to R.string.settings_board_read_url,
                            BoardSettingsActions.CLEAR_FAVORITES to R.string.settings_board_clear_favorites,
                        ).forEach { (actionKey, titleRes) ->
                            add(SettingsItem.Action(actionKey, getString(titleRes)) {
                                BoardSettingsActions.show(this@SettingsFragment, actionKey)
                            })
                        }
                    }
                    add(prefSwitch(PreferenceKey.SORT_BY_POST, getString(R.string.setting_title_sort_by_post)))
                    add(prefSwitch(PreferenceKey.FILTER_SUB_BOARD, getString(R.string.setting_title_filter_sub_board)))
                    add(prefSwitch(PreferenceKey.KEY_BOARD_SUB_TABS, getString(R.string.setting_title_board_sub_tabs), true))
                },
            ),
            SettingsSection(
                title = "主题详情设置",
                items = listOf(
                    prefChoiceRes(loadPicKey, R.string.setting_image_network_title, R.array.load_pic_strategy, R.array.load_pic_strategy_value, "0"),
                    prefChoiceRes(loadAvatarKey, R.string.setting_avatar_network_title, R.array.load_pic_strategy, R.array.load_pic_strategy_value, "0"),
                    prefSwitch(PreferenceKey.SHOW_SIGNATURE, getString(R.string.showSignature)),
                ),
            ),
            SettingsSection(
                title = "发帖设置",
                items = listOf(
                    prefSwitch(PreferenceKey.SHOW_COLORTXT, getString(R.string.setting_post_color_text_title), summary = getString(R.string.setting_post_color_text_summary)),
                    prefSwitch(PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE, getString(R.string.refresh_after_post_setting_mode), true),
                ),
            ),
            SettingsSection(
                title = null,
                items = listOf(
                    prefSwitch(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, getString(R.string.github_updater_auto_check), true, getString(R.string.github_updater_auto_check_summary)),
                    SettingsItem.Action(PreferenceKey.KEY_GITHUB_CHECK_UPDATES, getString(R.string.github_updater_check)) {
                        GithubUpdateDialog.checkManually(requireActivity())
                    },
                    SettingsItem.Action(PreferenceKey.KEY_ABOUT, getString(R.string.about)) {
                        startActivity(Intent(requireContext(), AboutActivity::class.java))
                    },
                ),
            ),
        )
    }

    override fun onImageDomainSaved() = refreshRows()

    override fun onResume() {
        activity?.setTitle(R.string.menu_setting)
        super.onResume()
        refreshRows()
    }

    private fun openFragment(activityClass: Class<*>, fragmentName: String) {
        startActivity(Intent(requireContext(), activityClass).putExtra("fragment", fragmentName))
    }

    private fun showResetEmoticonOrderDialog() {
        val host = activity as? BaseActivity ?: return
        AlertDialogFragment.create("确认要重置所有表情的自定义顺序吗？").apply {
            setPositiveClickListener { _, _ ->
                EmoticonOrderStore.resetAll()
                ToastUtils.success("表情顺序已重置")
            }
            show(host.supportFragmentManager, "reset_emoticon_order")
        }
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
        AlertDialogFragment.create("确认要清除缓存吗？").apply {
            setPositiveClickListener { _, _ -> clearCache() }
            show(host.supportFragmentManager, "clear_cache")
        }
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
