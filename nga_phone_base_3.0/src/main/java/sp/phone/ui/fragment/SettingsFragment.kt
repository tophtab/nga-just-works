package sp.phone.ui.fragment

import android.Manifest
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.view.View
import android.webkit.WebSettings
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.justwen.androidnga.base.network.retrofit.RetrofitHelper
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialogs
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import com.justwen.androidnga.ui.compose.miuix.MiuixPagerGesture
import com.justwen.androidnga.ui.compose.miuix.MiuixUiScale
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixIcons
import com.justwen.androidnga.ui.compose.miuix.NgaUiStyle
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost
import com.justwent.androidnga.bu.UserManager
import com.justwent.androidnga.bu.user.UserManagerFragment
import gov.anzong.androidnga.BuildConfig
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AboutActivity
import gov.anzong.androidnga.activity.BaseActivity
import gov.anzong.androidnga.activity.LauncherSubActivity
import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.updatePreferences
import gov.anzong.androidnga.activity.compose.TemplateComposeActivity
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository
import gov.anzong.androidnga.activity.compose.drawer.MiuixProfileStyle
import gov.anzong.androidnga.activity.compose.filter.FilterWordFragment
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.PermissionUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.base.util.ThreadUtils
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.common.util.EmoticonOrderStore
import gov.anzong.androidnga.ui.TabletSplit
import gov.anzong.androidnga.ui.fragment.BasePreferenceFragment
import gov.anzong.androidnga.ui.miuix.MiuixSettingsDialogSpec
import gov.anzong.androidnga.ui.miuix.SettingsDialogSession
import gov.anzong.androidnga.ui.miuix.aiSettingsPreview
import gov.anzong.androidnga.ui.miuix.dismissSettingsDialog
import gov.anzong.androidnga.ui.miuix.showSettingsDialog
import gov.anzong.androidnga.ui.settings.DarkModeControl
import gov.anzong.androidnga.ui.settings.DarkModeOption
import gov.anzong.androidnga.ui.settings.SettingsCategory
import gov.anzong.androidnga.ui.settings.SettingsItem
import gov.anzong.androidnga.ui.settings.SettingsSearchBarState
import gov.anzong.androidnga.ui.settings.SettingsSection
import gov.anzong.androidnga.ui.settings.buildHubSections
import gov.anzong.androidnga.ui.settings.buildSettingsSearchIndex
import gov.anzong.androidnga.ui.settings.findSettingInCategories
import gov.anzong.androidnga.ui.settings.searchSettingsCategories
import gov.anzong.androidnga.util.AppCacheCoordinator
import gov.anzong.androidnga.util.AutoClearCache
import gov.anzong.androidnga.util.AutoClearCachePolicy
import sp.phone.ai.AiConfigStore
import sp.phone.common.PhoneConfiguration
import sp.phone.task.CheckInTask
import sp.phone.theme.ThemeManager
import sp.phone.ui.fragment.dialog.AlertDialogFragment
import sp.phone.ui.fragment.dialog.BoardSettingsActions
import sp.phone.ui.fragment.dialog.ImageDomainDialogFragment

class SettingsFragment : BasePreferenceFragment(),
    ImageDomainDialogFragment.OnImageDomainSavedListener {

    override val enlargeMiuixMainTitle: Boolean = true

    private var activeCategoryId: String? = null
    private var searchQuery: String = ""
    private var clearFocusTrigger: Int = 0
    private var cachedAiModel: String? = AiConfigStore.summary.value.model?.takeIf(String::isNotBlank)
    private var miuixUserAgentDialog: MiuixSettingsDialogSpec? = null

    private var searchSession: SearchSession? = null
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (searchSession != null) refreshRows()
    }

    // These can change without a default-preference write, including while the query stays nonblank.
    private data class SearchInputs(
        val accountVersion: Long,
        val canNotify: Boolean,
        val locales: LocaleList,
        val miuix: Boolean,
        val expressive: Boolean,
        val night: Boolean,
        val aiModel: String?,
    )

    private class SearchSession(
        val inputs: SearchInputs,
        categories: List<SettingsCategory>,
        private var resolve: ((String) -> SettingsItem?)?,
    ) {
        var index = buildSettingsSearchIndex(categories) { key -> resolve?.invoke(key) }
            private set

        fun close() {
            // A row can outlive its page during the slide. Release both its host and the rest of the tree.
            resolve = null
            index = emptyList()
        }
    }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                activeCategoryId != null -> {
                    activeCategoryId = null
                    syncNavigationUi()
                    refreshRows()
                }

                searchQuery.isNotEmpty() -> {
                    searchQuery = ""
                    clearFocusTrigger++
                    syncNavigationUi()
                    refreshRows()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeCategoryId = savedInstanceState?.getString(STATE_ACTIVE_CATEGORY_ID)
        searchQuery = savedInstanceState?.getString(STATE_SEARCH_QUERY).orEmpty()
        cachedAiModel = AiConfigStore.summary.value.model?.takeIf(String::isNotBlank)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)
        syncNavigationUi()
        viewLifecycleOwner.lifecycleScope.launch {
            AiConfigStore.summary.collect { summary ->
                if (!summary.loaded) return@collect
                val nextModel = summary.model?.takeIf(String::isNotBlank)
                if (cachedAiModel != nextModel) {
                    cachedAiModel = nextModel
                    refreshRows()
                }
            }
        }
        if (!AiConfigStore.summary.value.loaded) {
            val store = AiConfigStore(requireContext())
            viewLifecycleOwner.lifecycleScope.launch {
                store.ensureSummaryLoaded()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_ACTIVE_CATEGORY_ID, activeCategoryId)
        outState.putString(STATE_SEARCH_QUERY, searchQuery)
    }

    fun activeCategoryId(): String? = activeCategoryId

    fun openCategory(categoryId: String) {
        activeCategoryId = categoryId
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
            clearFocusTrigger++
        }
        syncNavigationUi()
        refreshRows()
    }

    fun currentCategories(): List<SettingsCategory> = buildCategories()

    fun findCategorySections(categoryId: String): List<SettingsSection> =
        buildCategories().firstOrNull { it.id == categoryId }?.sections.orEmpty()

    override fun findSettingItem(key: String): SettingsItem? =
        findSettingInCategories(buildCategories(), key)

    override fun currentPageKey(): String = activeCategoryId ?: HUB_PAGE_KEY

    override fun buildSearchBar(): SettingsSearchBarState? {
        if (activeCategoryId != null) return null
        return SettingsSearchBarState(
            query = searchQuery,
            clearFocusTrigger = clearFocusTrigger,
            onQueryChange = ::onSearchQueryChanged,
        )
    }

    private fun searchInputs(): SearchInputs {
        val theme = ThemeManager.getInstance()
        return SearchInputs(
            accountVersion = UserManager.accountState.value.version,
            canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                PermissionUtils.hasPermission(context, Manifest.permission.POST_NOTIFICATIONS),
            locales = resources.configuration.locales,
            miuix = theme.isMiuixStyle,
            expressive = theme.isExpressiveStyle(),
            night = theme.isNightMode(),
            aiModel = cachedAiModel,
        )
    }

    private fun hasActiveSearchHost() = isResumed && !isStateSaved && activity?.isFinishing == false

    private fun searchIndex(): List<SettingsCategory> {
        if (!hasActiveSearchHost()) {
            endSearchSession()
            // Keep the outgoing page readable without letting it dispatch into the next host.
            return buildSettingsSearchIndex(buildCategories()) { null }
        }
        val inputs = searchInputs()
        searchSession?.takeIf { it.inputs == inputs }?.let { return it.index }
        endSearchSession()
        val session = SearchSession(inputs, buildCategories(), ::resolveSearchItem)
        searchSession = session
        return session.index
    }

    private fun resolveSearchItem(key: String): SettingsItem? {
        if (!hasActiveSearchHost()) return null
        if (searchSession?.inputs != searchInputs()) {
            refreshRows()
            return null
        }
        // A tap may arrive from a departing row. Only dispatch a current, enabled match.
        return searchSettingsCategories(buildCategories(), searchQuery)
            .firstNotNullOfOrNull { section -> section.items.firstOrNull { it.key == key && it.enabled } }
    }

    private fun endSearchSession() {
        searchSession?.close()
        searchSession = null
    }

    override fun refreshRows() {
        endSearchSession()
        super.refreshRows()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (searchSession != null) refreshRows()
    }

    override fun buildSections(): List<SettingsSection> {
        val activeId = activeCategoryId
        if (activeId == null && searchQuery.isNotBlank()) {
            return searchSettingsCategories(searchIndex(), searchQuery)
        }
        val categories = buildCategories()
        if (activeId != null) {
            return categories.firstOrNull { it.id == activeId }?.sections
                ?: buildHubSections(categories, ::openCategory)
        }
        return buildHubSections(categories, ::openCategory)
    }

    private fun onSearchQueryChanged(query: String) {
        if (!hasActiveSearchHost() || activeCategoryId != null || searchQuery == query) return
        searchQuery = query
        syncNavigationUi()
        // Only typing into an active search can reuse the index; all other refreshes invalidate it.
        if (query.isBlank()) refreshRows() else super.refreshRows()
    }

    private fun syncNavigationUi() {
        val title = activeCategoryId?.let(::categoryTitleForId)
        if (title != null) {
            setTitle(title)
        } else {
            activeCategoryId = null
            setTitle(getString(R.string.menu_setting))
        }
        backCallback.isEnabled = activeCategoryId != null || searchQuery.isNotEmpty()
    }

    private fun categoryTitleForId(categoryId: String): String? = when (categoryId) {
        CATEGORY_ACCOUNT -> "账号与提醒"
        CATEGORY_APPEARANCE -> "外观与显示"
        CATEGORY_BOARD -> "版面与屏蔽"
        CATEGORY_READING -> "看帖与回帖"
        CATEGORY_NETWORK -> "网络与存储"
        CATEGORY_ABOUT -> if (isMiuixHost(activity)) getString(R.string.about) else "关于与更新"
        else -> null
    }

    private fun prefSwitch(
        key: String,
        title: String,
        default: Boolean = false,
        summary: String? = null,
        enabled: Boolean = true,
        keywords: List<String> = emptyList(),
        afterChange: ((Boolean) -> Unit)? = null,
    ) = SettingsItem.Switch(
        key = key,
        title = title,
        summary = summary,
        checked = PreferenceUtils.getData(key, default),
        enabled = enabled,
        keywords = keywords,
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
        keywords: List<String> = emptyList(),
        onSelected: ((String) -> Unit)? = null,
    ) = SettingsItem.Choice(
        key = key,
        title = title,
        dialogTitle = dialogTitle,
        entries = entries,
        values = values,
        selectedValue = PreferenceUtils.getData(key, default),
        enabled = enabled,
        keywords = keywords,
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
        keywords: List<String> = emptyList(),
        onSelected: ((String) -> Unit)? = null,
    ) = prefChoice(
        key = key,
        title = getString(titleRes),
        entries = resources.getStringArray(entriesRes).toList(),
        values = resources.getStringArray(valuesRes).toList(),
        default = default,
        enabled = enabled,
        keywords = keywords,
        onSelected = onSelected,
    )

    private fun arrayLabel(entriesRes: Int, valuesRes: Int, currentValue: String): String {
        val entries = resources.getStringArray(entriesRes)
        val values = resources.getStringArray(valuesRes)
        val index = values.indexOf(currentValue)
        return entries.getOrNull(index) ?: entries.firstOrNull().orEmpty()
    }

    private fun scheduleTabletSplitApply() {
        ThreadUtils.postOnMainThreadDelay({ TabletSplit.apply(ContextUtils.getContext()) }, 50)
    }

    private fun recreateForThemeChange() {
        SettingsActivity.sRecreated = true
        scheduleTabletSplitApply()
        ThreadUtils.postOnMainThreadDelay(
            { activity?.takeIf { !NgaUiStyle.appearanceExitInProgress }?.recreate() },
            200,
        )
    }

    private fun buildCategories(): List<SettingsCategory> {
        val themeManager = ThemeManager.getInstance()
        val config = PhoneConfiguration.getInstance()
        val nightModeFollowSystem = PreferenceUtils.getData(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, true)
        val nightMode = PreferenceUtils.getData(PreferenceKey.NIGHT_MODE, false)
        val darkModeOption = DarkModeOption.fromPreferences(nightModeFollowSystem, nightMode)
        val notificationEnabled = PreferenceUtils.getData(PreferenceKey.ENABLE_NOTIFIACTION, true)
        val checkInKey = getString(gov.anzong.androidnga.common.R.string.pref_check_in)
        val autoCheckInKey = getString(gov.anzong.androidnga.common.R.string.pref_auto_check_in)
        val autoCheckIn = PreferenceUtils.getData(autoCheckInKey, false)
        val webviewKey = getString(gov.anzong.androidnga.common.R.string.pref_show_with_webview)
        val loadPicKey = getString(gov.anzong.androidnga.common.R.string.pref_load_pic_strategy)
        val loadAvatarKey = getString(gov.anzong.androidnga.common.R.string.pref_load_avatar_strategy)

        val activeUser = UserManager.getActiveUser()
        val activeUserLabel = activeUser?.nickName?.takeIf(String::isNotBlank)
            ?: activeUser?.userId?.takeIf(String::isNotBlank)?.let { "UID $it" }
            ?: "未登录"
        val accountStatus = when {
            autoCheckIn -> "自动签到已开"
            notificationEnabled -> "消息提醒已开"
            else -> "消息提醒已关"
        }
        val accountSummary = "$activeUserLabel · $accountStatus"
        val uiStyleLabel = arrayLabel(R.array.ui_style, R.array.ui_style_value, themeManager.getUiStyle())
        val appearanceSummary = "$uiStyleLabel · ${darkModeLabelFor(darkModeOption)}"
        val sortByPost = PreferenceUtils.getData(PreferenceKey.SORT_BY_POST, false)
        val boardSubTabs = PreferenceUtils.getData(PreferenceKey.KEY_BOARD_SUB_TABS, true)
        val boardSummary = "${if (sortByPost) "按发帖排序" else "按回复排序"} · ${if (boardSubTabs) "板块栏已开" else "板块栏已关"}"
        val showSignature = PreferenceUtils.getData(PreferenceKey.SHOW_SIGNATURE, false)
        val floatingSend = PreferenceUtils.getData(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true)
        val readingSummary = "${if (showSignature) "显示签名" else "隐藏签名"} · ${if (floatingSend) "发送按钮悬浮" else "顶栏发送"}"
        val ngaDomainLabel = arrayLabel(
            gov.anzong.androidnga.common.R.array.nga_domain,
            gov.anzong.androidnga.common.R.array.nga_domain_value,
            PreferenceUtils.getData(PreferenceKey.KEY_NGA_DOMAIN, "1"),
        )
        val autoClearValue = PreferenceUtils.getData(AutoClearCachePolicy.PREFERENCE_KEY, "0")
        val autoClearLabel = arrayLabel(R.array.auto_cache_cleanup_entries, R.array.auto_cache_cleanup_values, autoClearValue)
        val networkSummary = if (autoClearValue == "0") "$ngaDomainLabel · 手动清理缓存" else "$ngaDomainLabel · 自动清理 $autoClearLabel"
        val autoCheckUpdates = PreferenceUtils.getData(PreferenceKey.KEY_GITHUB_AUTO_CHECK_UPDATES, true)
        val aboutSummary = "v${BuildConfig.VERSION_NAME} · ${if (autoCheckUpdates) "自动检查更新" else "手动检查更新"}"

        return listOf(
            SettingsCategory(
                id = CATEGORY_ACCOUNT,
                title = "账号与提醒",
                summary = accountSummary,
                icon = NgaMiuixIcons.Person,
                groupIndex = 0,
                keywords = listOf("账号", "登录", "签到", "通知", "提醒"),
                sections = listOf(
                    SettingsSection(
                        title = "账号与签到",
                        items = listOf(
                            SettingsItem.Action("pref_user_compose", getString(R.string.setting_title_user), showChevron = true, keywords = listOf("登录", "切换账号", "多账号", "Cookie")) {
                                openFragment(TemplateComposeActivity::class.java, UserManagerFragment::class.java.name)
                            },
                            SettingsItem.Action(checkInKey, "每日签到", keywords = listOf("签到", "打卡", "铜币")) {
                                CheckInTask.checkIn(false)
                            },
                            prefSwitch(autoCheckInKey, "自动签到", keywords = listOf("签到", "打卡", "自动")),
                        ),
                    ),
                    SettingsSection(
                        title = "消息提醒",
                        items = listOf(
                            prefSwitch(PreferenceKey.ENABLE_NOTIFIACTION, getString(R.string.notification_on), true, keywords = listOf("通知", "提醒", "回复", "消息")),
                            prefSwitch(PreferenceKey.NOTIFIACTION_SOUND, getString(R.string.notification_sound), enabled = notificationEnabled, keywords = listOf("通知", "提醒", "铃声", "音效", "提示音")),
                        ),
                    ),
                ),
            ),
            SettingsCategory(
                id = CATEGORY_APPEARANCE,
                title = "外观与显示",
                summary = appearanceSummary,
                icon = NgaMiuixIcons.Appearance,
                groupIndex = 0,
                keywords = listOf("外观", "主题", "样式", "夜间", "深色", "暗黑", "字体", "平板"),
                sections = listOf(
                    SettingsSection(
                        title = "主题与风格",
                        items = buildList {
                            if (themeManager.isMiuixStyle) {
                                add(SettingsItem.Choice(
                                    key = PreferenceKey.KEY_DARK_MODE_OPTION,
                                    title = getString(R.string.settings_appearance_dark_mode),
                                    entries = resources.getStringArray(R.array.settings_appearance_dark_modes).toList(),
                                    values = DarkModeOption.values,
                                    selectedValue = darkModeOption,
                                    inlineDarkMode = DarkModeControl(
                                        followSystemTitle = resources.getStringArray(R.array.settings_appearance_dark_modes)[0],
                                        effectiveValue = if (themeManager.isNightMode()) DarkModeOption.DARK else DarkModeOption.LIGHT,
                                        followSystem = darkModeOption == DarkModeOption.SYSTEM,
                                        onFollowSystemChange = { enabled ->
                                            val effective = if (themeManager.isNightMode()) DarkModeOption.DARK else DarkModeOption.LIGHT
                                            applyDarkModeOption(DarkModeOption.afterFollowSystemChange(enabled, darkModeOption, effective))
                                        },
                                    ),
                                    keywords = listOf("夜间", "暗色", "暗黑", "黑夜", "护眼", "跟随系统", "浅色", "日间"),
                                    onValueSelected = ::applyDarkModeOption,
                                ))
                            }
                            add(prefChoiceRes(PreferenceKey.KEY_UI_STYLE, R.string.setting_title_ui_style, R.array.ui_style, R.array.ui_style_value, "classic", keywords = listOf("风格", "界面", "经典", "Miuix", "Expressive", "Material")))
                            if (themeManager.isMiuixStyle) {
                                add(prefChoice(
                                    PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE,
                                    "底栏样式",
                                    resources.getStringArray(R.array.miuix_bottom_bar_style_entries).toList(),
                                    resources.getStringArray(R.array.miuix_bottom_bar_style_values).toList(),
                                    MiuixHomeNavigationRepository.initialStyle(),
                                    keywords = listOf("导航栏", "底部", "悬浮", "OS4", "Miuix", "液态玻璃", "Liquid Glass"),
                                ) { value ->
                                    MiuixHomeNavigationRepository.selectStyle(value)
                                    refreshRows()
                                })
                                add(SettingsItem.Choice(
                                    key = PreferenceKey.KEY_MIUIX_PROFILE_STYLE,
                                    title = "个人资料样式",
                                    entries = MiuixProfileStyle.entries.map { it.title },
                                    values = MiuixProfileStyle.entries.map { it.value },
                                    selectedValue = MiuixHomeNavigationRepository.profileStyle().value,
                                    keywords = listOf("个人资料", "经典", "分组"),
                                    onValueSelected = { value ->
                                        MiuixHomeNavigationRepository.selectProfileStyle(value)
                                        refreshRows()
                                    },
                                ))
                                add(SettingsItem.Switch(
                                    key = PreferenceKey.KEY_MIUIX_CONTROL_STYLE,
                                    title = getString(R.string.setting_miuix_controls),
                                    summary = getString(R.string.setting_miuix_controls_summary),
                                    checked = MiuixControls.isGlassEnabled(),
                                    keywords = listOf("按钮", "菜单", "样式", "弹窗", "悬浮", "玻璃", "Glass"),
                                    onCheckedChange = { enabled ->
                                        MiuixControls.setGlassEnabled(enabled)
                                        refreshRows()
                                    },
                                ))
                            } else if (themeManager.isExpressiveStyle()) {
                                val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                val dynamicColorEnabled = PreferenceUtils.getData(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, false)
                                add(prefChoiceRes(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, R.string.setting_title_expressive_color_scheme, R.array.expressive_color_scheme, R.array.expressive_color_scheme_value, "violet", enabled = !(supportsDynamicColor && dynamicColorEnabled), keywords = listOf("颜色", "主题色", "色板", "Expressive")) { value ->
                                    if (value == PreferenceUtils.getData(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, "violet")) return@prefChoiceRes
                                    PreferenceUtils.putData(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, value)
                                    recreateForThemeChange()
                                    refreshRows()
                                })
                                if (supportsDynamicColor) {
                                    add(prefSwitch(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, getString(R.string.setting_title_expressive_dynamic_color), false, getString(R.string.setting_summary_expressive_dynamic_color), keywords = listOf("壁纸", "Material You", "莫奈", "取色")) { recreateForThemeChange() })
                                }
                            } else {
                                add(prefChoiceRes(PreferenceKey.MATERIAL_THEME, R.string.setting_title_material_theme, R.array.material_theme, R.array.material_theme_value, "2", enabled = !themeManager.isNightMode(), keywords = listOf("颜色", "主题色", "皮肤")) { value ->
                                    if (value == PreferenceUtils.getData(PreferenceKey.MATERIAL_THEME, "2")) return@prefChoiceRes
                                    PreferenceUtils.putData(PreferenceKey.MATERIAL_THEME, value)
                                    recreateForThemeChange()
                                    refreshRows()
                                })
                            }
                            if (!themeManager.isMiuixStyle) {
                                add(SettingsItem.Choice(PreferenceKey.KEY_DARK_MODE_OPTION, getString(R.string.settings_appearance_dark_mode), entries = resources.getStringArray(R.array.settings_appearance_dark_modes).toList(), values = DarkModeOption.values, selectedValue = darkModeOption, keywords = listOf("夜间", "暗色", "暗黑", "黑夜", "护眼", "跟随系统", "浅色", "日间"), onValueSelected = ::applyDarkModeOption))
                                add(prefSwitch(PreferenceKey.KEY_USE_SOLID_COLOR_BG, getString(R.string.setting_solid_color_bg_title), true, getString(R.string.setting_solid_color_bg_summary), keywords = listOf("背景", "纯色", "护眼")))
                            }
                        },
                    ),
                    SettingsSection(
                        title = "排版与手势",
                        items = buildList {
                            if (themeManager.isMiuixStyle) {
                                add(SettingsItem.Choice(
                                    key = PreferenceKey.KEY_MIUIX_UI_SCALE,
                                    title = getString(R.string.setting_miuix_ui_scale),
                                    values = MiuixUiScale.values,
                                    entries = MiuixUiScale.labels,
                                    selectedValue = MiuixUiScale.read().toString(),
                                    keywords = listOf("界面", "大小", "缩放", "比例", "密度", "DPI", "scale"),
                                    onValueSelected = { value ->
                                        MiuixUiScale.save(value.toInt())
                                        refreshRows()
                                    },
                                ))
                            }
                            add(SettingsItem.Action(PreferenceKey.ADJUST_SIZE, getString(R.string.setting_title_size), showChevron = true, keywords = listOf("字号", "字体", "头像", "表情", "大小", "缩放")) {
                                openFragment(LauncherSubActivity::class.java, SettingsSizeFragment::class.java.name)
                            })
                            if (TabletSplit.isTabletDevice(requireContext())) {
                                add(prefSwitch(PreferenceKey.KEY_TABLET_SPLIT, getString(R.string.setting_title_tablet_split), true, keywords = listOf("双栏", "分屏", "横屏", "平板")) { scheduleTabletSplitApply() })
                                add(prefChoiceRes(PreferenceKey.KEY_HOME_LAYOUT, R.string.setting_title_home_layout, R.array.home_layout, R.array.home_layout_value, "fill", keywords = listOf("宫格", "紧凑", "平铺", "平板")))
                            }
                            if (themeManager.isMiuixStyle) {
                                add(prefChoice(
                                    PreferenceKey.KEY_MIUIX_PAGER_GESTURE,
                                    getString(R.string.setting_miuix_pager_gesture),
                                    listOf(getString(R.string.miuix_pager_gesture_default), getString(R.string.miuix_pager_gesture_cross_axis)),
                                    listOf(MiuixPagerGesture.Default.value, MiuixPagerGesture.CrossAxis.value),
                                    MiuixPagerGesture.Default.value,
                                    keywords = listOf("分页", "横滑", "侧滑", "跨轴", "Pager", "Cross-Axis"),
                                ))
                            }
                            add(prefSwitch(PreferenceKey.KEY_PREDICTIVE_BACK, getString(R.string.setting_title_predictive_back), keywords = listOf("返回", "手势", "侧滑", "动画")))
                        },
                    ),
                ),
            ),
            SettingsCategory(
                id = CATEGORY_BOARD,
                title = "版面与屏蔽",
                summary = boardSummary,
                icon = NgaMiuixIcons.Filters,
                groupIndex = 0,
                keywords = listOf("版面", "板块", "黑名单", "屏蔽", "过滤", "关键词"),
                sections = buildList {
                    add(
                        SettingsSection(
                            title = "版面列表",
                            items = listOf(
                                prefSwitch(PreferenceKey.SORT_BY_POST, getString(R.string.setting_title_sort_by_post), keywords = listOf("排序", "发帖", "最新", "时间")),
                                prefSwitch(PreferenceKey.KEY_BOARD_SUB_TABS, getString(R.string.setting_title_board_sub_tabs), true, keywords = listOf("子板块", "合集", "标签")),
                            ),
                        ),
                    )
                    add(
                        SettingsSection(
                            title = "内容过滤",
                            items = listOf(
                                prefSwitch(PreferenceKey.FILTER_SUB_BOARD, getString(R.string.setting_title_filter_sub_board), keywords = listOf("置顶", "子板块", "过滤", "屏蔽")),
                                SettingsItem.Action("pref_black_list_new", "屏蔽规则", showChevron = true, keywords = listOf("黑名单", "屏蔽词", "关键词", "拉黑", "过滤")) {
                                    openFragment(TemplateComposeActivity::class.java, FilterWordFragment::class.java.name)
                                },
                            ),
                        ),
                    )
                    if (isMiuixHost(activity)) {
                        add(
                            SettingsSection(
                                title = "版块工具",
                                items = listOf(
                                    Triple(BoardSettingsActions.ADD_BY_ID, R.string.settings_board_add_by_id, listOf("fid", "版块", "添加")),
                                    Triple(BoardSettingsActions.READ_URL, R.string.settings_board_read_url, listOf("链接", "网址", "导入")),
                                    Triple(BoardSettingsActions.CLEAR_FAVORITES, R.string.settings_board_clear_favorites, listOf("收藏", "清空")),
                                ).map { (actionKey, titleRes, keywords) ->
                                    SettingsItem.Action(actionKey, getString(titleRes), keywords = keywords) {
                                        BoardSettingsActions.show(this@SettingsFragment, actionKey)
                                    }
                                },
                            ),
                        )
                    }
                },
            ),
            SettingsCategory(
                id = CATEGORY_READING,
                title = "看帖与回帖",
                summary = readingSummary,
                icon = NgaMiuixIcons.Reply,
                groupIndex = 0,
                keywords = listOf("看帖", "阅读", "回帖", "发帖", "签名", "附件", "表情", "浏览器"),
                sections = listOf(
                    SettingsSection(
                        title = "看帖",
                        items = listOf(
                            prefSwitch(PreferenceKey.SHOW_SIGNATURE, getString(R.string.showSignature), keywords = listOf("签名档", "尾巴")),
                            SettingsItem.Switch(PreferenceKey.SHOW_POST_ATTACHMENTS, getString(R.string.title_show_post_attachments), getString(R.string.summary_show_post_attachments), config.showPostAttachments, keywords = listOf("附件", "图片", "底部")) { checked ->
                                config.showPostAttachments = checked
                                refreshRows()
                            },
                            prefSwitch(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, getString(R.string.setting_title_hide_post_reply_on_scroll), keywords = listOf("FAB", "悬浮", "回复", "按钮", "隐藏")),
                            prefSwitch(webviewKey, getString(R.string.title_show_with_webview), true, getString(R.string.summary_show_with_webview), keywords = listOf("WebView", "浏览器", "网页", "外链")),
                            prefSwitch(
                                PreferenceKey.KEY_CLIPBOARD_NGA_LINK,
                                getString(R.string.setting_clipboard_nga_link_title),
                                default = PreferenceKey.DEFAULT_CLIPBOARD_NGA_LINK,
                                keywords = listOf("剪贴板", "复制链接", "NGA", "打开帖子"),
                            ),
                        ),
                    ),
                    SettingsSection(
                        title = "回帖",
                        items = listOf(
                            prefSwitch(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, getString(R.string.setting_title_floating_post_send_button), true, keywords = listOf("发帖", "回复", "悬浮", "发送")),
                            prefSwitch(PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE, getString(R.string.refresh_after_post_setting_mode), true, keywords = listOf("回复", "刷新")),
                            prefSwitch(PreferenceKey.SHOW_COLORTXT, getString(R.string.setting_post_color_text_title), summary = getString(R.string.setting_post_color_text_summary), keywords = listOf("彩虹", "彩色", "文字", "发帖")),
                            SettingsItem.Action(PreferenceKey.KEY_RESET_EMOTICON_ORDER, getString(R.string.settings_reset_emoticon_order_title), keywords = listOf("表情", "贴纸", "AC娘", "默认", "排序"), onClick = ::showResetEmoticonOrderDialog),
                        ),
                    ),
                ),
            ),
            SettingsCategory(
                id = CATEGORY_NETWORK,
                title = "网络与存储",
                summary = networkSummary,
                icon = NgaMiuixIcons.Network,
                groupIndex = 1,
                keywords = listOf("网络", "域名", "缓存", "存储", "图片", "流量", "UA", "兼容"),
                sections = listOf(
                    SettingsSection(
                        title = "连接与接口",
                        items = listOf(
                            prefChoiceRes(PreferenceKey.KEY_NGA_DOMAIN, R.string.setting_nga_domain, gov.anzong.androidnga.common.R.array.nga_domain, gov.anzong.androidnga.common.R.array.nga_domain_value, "1", keywords = listOf("服务器", "线路", "网址", "bbs", "nga.cn", "178")),
                            SettingsItem.Choice(
                                key = PreferenceKey.KEY_IMAGE_DOMAIN,
                                title = getString(R.string.setting_image_domain),
                                dialogTitle = getString(R.string.setting_image_domain),
                                entries = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain).toList(),
                                values = resources.getStringArray(gov.anzong.androidnga.common.R.array.image_domain_value).toList(),
                                selectedValue = runCatching { PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0") }.getOrDefault("0"),
                                keywords = listOf("图床", "图片", "img", "自定义"),
                                useCustomDialog = true,
                                onClick = { ImageDomainDialogFragment().show(childFragmentManager) },
                            ),
                            SettingsItem.TextInput(PreferenceKey.USER_AGENT, "USER AGENT", dialogTitle = "USER AGENT", currentValue = PreferenceUtils.getData(PreferenceKey.USER_AGENT, ""), keywords = listOf("UA", "User-Agent", "标识", "浏览器"), useCustomDialog = isMiuixHost(activity), onValueCommitted = ::applyUserAgent, onClick = ::showMiuixUserAgentDialog),
                        ),
                    ),
                    SettingsSection(
                        title = "流量与缓存",
                        items = listOf(
                            prefChoiceRes(loadPicKey, R.string.setting_image_network_title, R.array.load_pic_strategy, R.array.load_pic_strategy_value, "0", keywords = listOf("省流", "流量", "WiFi", "图片", "无图")),
                            prefChoiceRes(loadAvatarKey, R.string.setting_avatar_network_title, R.array.load_pic_strategy, R.array.load_pic_strategy_value, "0", keywords = listOf("省流", "流量", "WiFi", "头像")),
                            SettingsItem.Action(PreferenceKey.KEY_CLEAR_CACHE, "清除缓存", keywords = listOf("清理", "空间", "存储", "垃圾"), onClick = ::showClearCacheDialog),
                            prefChoiceRes(AutoClearCachePolicy.PREFERENCE_KEY, R.string.settings_auto_cache_cleanup_title, R.array.auto_cache_cleanup_entries, R.array.auto_cache_cleanup_values, "0", keywords = listOf("清理", "上限", "空间", "存储")),
                        ),
                    ),
                ),
            ),
            SettingsCategory(
                id = AI_SETTINGS_KEY,
                title = getString(R.string.ai_settings_title),
                summary = cachedAiModel?.let { if (isMiuixHost(activity)) aiSettingsPreview(it) else it } ?: "未配置",
                icon = NgaMiuixIcons.Sparkles,
                groupIndex = 1,
                // A shortened Miuix preview must not hide matches in the middle of a model ID.
                keywords = listOf("AI", "模型", "接口", "提示词", "API", "Key", "Endpoint", "总结", "画像", "摘要") +
                    listOfNotNull(cachedAiModel?.takeIf { isMiuixHost(activity) }),
                onOpen = { openFragment(LauncherSubActivity::class.java, AI_SETTINGS_FRAGMENT_CLASS) },
            ),
            SettingsCategory(
                id = CATEGORY_ABOUT,
                title = requireNotNull(categoryTitleForId(CATEGORY_ABOUT)),
                summary = aboutSummary,
                icon = NgaMiuixIcons.Info,
                groupIndex = 2,
                keywords = listOf("关于", "更新", "版本", "升级", "GitHub", "日志", "开源"),
                sections = listOf(
                    SettingsSection(
                        title = null,
                        items = buildList {
                            addAll(requireActivity().updatePreferences(::refreshRows))
                            // In Miuix the category itself is About. Search can still jump to it.
                            if (!isMiuixHost(activity) || searchQuery.isNotBlank()) {
                                add(SettingsItem.Action(
                                    PreferenceKey.KEY_ABOUT, getString(R.string.about), showChevron = true,
                                    keywords = listOf("版本", "更新日志", "开源", "许可", "调试", "项目声明", "问题反馈", "源代码"),
                                ) {
                                    if (isMiuixHost(activity)) openCategory(CATEGORY_ABOUT)
                                    else startActivity(Intent(requireContext(), AboutActivity::class.java))
                                })
                            }
                        },
                    ),
                ),
            ),
        )
    }

    private fun applyDarkModeOption(option: String) {
        val current = DarkModeOption.fromPreferences(
            PreferenceUtils.getData(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, true),
            PreferenceUtils.getData(PreferenceKey.NIGHT_MODE, false),
        )
        if (option == current) return
        val prefs = DarkModeOption.toPreferences(option)
        PreferenceUtils.edit()
            .putBoolean(PreferenceKey.NIGHT_MODE, prefs.nightMode)
            .putBoolean(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, prefs.followSystem)
            .apply()
        SettingsActivity.sRecreated = true
        scheduleTabletSplitApply()
        refreshRows()
    }

    private fun darkModeLabelFor(option: String): String {
        val entries = resources.getStringArray(R.array.settings_appearance_dark_modes)
        return entries.getOrNull(DarkModeOption.values.indexOf(option)) ?: entries.firstOrNull().orEmpty()
    }

    private fun applyUserAgent(raw: String) {
        val ua = raw.ifEmpty {
            WebSettings.getDefaultUserAgent(context ?: ContextUtils.getContext())
        }
        RetrofitHelper.getInstance().userAgent = ua
        PreferenceUtils.putData(PreferenceKey.USER_AGENT, ua)
        refreshRows()
    }

    private fun showMiuixUserAgentDialog() {
        val hostActivity = activity ?: return
        if (!isMiuixHost(hostActivity)) return
        if (miuixUserAgentDialog?.show == true) return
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
                miuixUserAgentDialog = null
                true
            },
            onCancel = Runnable { miuixUserAgentDialog = null },
        )
        miuixUserAgentDialog = request
        if (!showSettingsDialog(this, request)) {
            request.dismiss()
            miuixUserAgentDialog = null
        }
    }

    override fun onImageDomainSaved() = refreshRows()

    override fun onResume() {
        syncNavigationUi()
        super.onResume()
        PreferenceUtils.getDefaultPreferences().registerOnSharedPreferenceChangeListener(preferenceListener)
        refreshRows()
    }

    override fun onPause() {
        PreferenceUtils.getDefaultPreferences().unregisterOnSharedPreferenceChangeListener(preferenceListener)
        endSearchSession()
        miuixUserAgentDialog?.let { request ->
            miuixUserAgentDialog = null
            dismissSettingsDialog(this, request)
        }
        super.onPause()
    }

    private fun openFragment(activityClass: Class<*>, fragmentName: String) {
        startActivity(Intent(requireContext(), activityClass).putExtra("fragment", fragmentName))
    }

    private fun showResetEmoticonOrderDialog() {
        val host = activity as? BaseActivity ?: return
        AlertDialogFragment.create(
            getString(R.string.settings_reset_emoticon_order_title),
            getString(R.string.settings_reset_emoticon_order_message),
        ).apply {
            setPositiveClickListener { _, _ ->
                EmoticonOrderStore.resetAll()
                ToastUtils.success(getString(R.string.settings_reset_emoticon_order_success))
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
                emphasizeMessage = true,
                destructive = true,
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
            { result ->
                when (result) {
                    AppCacheCoordinator.Result.CLEARED -> ToastUtils.success("缓存清除成功")
                    AppCacheCoordinator.Result.BUSY -> ToastUtils.info("缓存正在清除，请稍后重试")
                    else -> ToastUtils.error("缓存未完全清除，请稍后重试")
                }
            },
        )
    }

    companion object {
        private const val HUB_PAGE_KEY = "hub"
        private const val STATE_ACTIVE_CATEGORY_ID = "state_active_category_id"
        private const val STATE_SEARCH_QUERY = "state_search_query"

        const val CATEGORY_ACCOUNT = "cat_account"
        const val CATEGORY_APPEARANCE = "cat_appearance"
        const val CATEGORY_BOARD = "cat_board"
        const val CATEGORY_READING = "cat_reading"
        const val CATEGORY_NETWORK = "cat_network"
        const val CATEGORY_ABOUT = "cat_about"
        const val AI_SETTINGS_KEY = "pref_ai_settings"
        const val AI_SETTINGS_FRAGMENT_CLASS = "sp.phone.ui.fragment.SettingsAiFragment"
    }
}
