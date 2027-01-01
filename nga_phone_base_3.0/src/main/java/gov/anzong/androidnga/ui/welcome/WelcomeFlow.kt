package gov.anzong.androidnga.ui.welcome

import android.app.Application
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.justwen.androidnga.ui.compose.miuix.MiuixControls
import gov.anzong.androidnga.activity.compose.drawer.MiuixHomeNavigationRepository
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.ui.miuix.MiuixSizeOption
import gov.anzong.androidnga.ui.settings.DarkModeOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sp.phone.ai.AiConfig
import sp.phone.ai.AiConfigStore
import sp.phone.ai.AiProfilePrompt
import sp.phone.common.Constants
import sp.phone.theme.ThemeManager

/** Stable across upgrades, login and launcher aliases. Controls automatic entry only. */
internal const val WELCOME_SHOWN = "welcome_guide_shown"

internal enum class WelcomeToggle(val key: String, val initial: Boolean) {
    ORDER(PreferenceKey.SORT_BY_POST, false),
    TABS(PreferenceKey.KEY_BOARD_SUB_TABS, true),
    ATTACHMENTS(PreferenceKey.SHOW_POST_ATTACHMENTS, true),
    SIGNATURE(PreferenceKey.SHOW_SIGNATURE, false),
    CLIPBOARD(PreferenceKey.KEY_CLIPBOARD_NGA_LINK, PreferenceKey.DEFAULT_CLIPBOARD_NGA_LINK),
}

internal class WelcomeDraft(private val prefs: SharedPreferences, val signKey: String) {
    private val suggestion = if (prefs.getInt(PreferenceKey.PREVIOUS_VERSION_CODE, 0) == 0) {
        Constants.UI_STYLE_MIUIX
    } else Constants.UI_STYLE_DEFAULT
    private var selection by mutableStateOf(
        prefs.getString(PreferenceKey.KEY_UI_STYLE, null)?.let(Constants::normalizeUiStyle),
    )
    val style get() = selection ?: suggestion
    val motionStyle get() = selection ?: Constants.UI_STYLE_MIUIX
    fun selectStyle(value: String = style) { selection = value }

    var mode by mutableStateOf(DarkModeOption.fromPreferences(
        prefs.getBoolean(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, true),
        prefs.getBoolean(PreferenceKey.NIGHT_MODE, false),
    ))
    var color by mutableIntStateOf(prefs.getString(PreferenceKey.MATERIAL_THEME, "2")?.toIntOrNull()?.takeIf { it in 0..2 } ?: 2)
    var preset by mutableStateOf(prefs.getString(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, null) ?: Constants.EXPRESSIVE_COLOR_SCHEME_DEFAULT)
    var dynamic by mutableStateOf(prefs.getBoolean(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, false))
    var bar by mutableStateOf(MiuixHomeNavigationRepository.initialStyle())
    var glass by mutableStateOf(MiuixControls.isGlassEnabled(prefs))
    val sizes = mutableMapOf<MiuixSizeOption, Int>()
    private val choices = WelcomeToggle.entries.associateWith { mutableStateOf(prefs.getBoolean(it.key, it.initial)) }
    var signIn by mutableStateOf(prefs.getBoolean(signKey, false))
    fun checked(item: WelcomeToggle) = choices.getValue(item).value
    fun set(item: WelcomeToggle, enabled: Boolean) { choices.getValue(item).value = enabled }

    fun save() {
        val night = DarkModeOption.toPreferences(mode)
        val changes = prefs.edit()
            .putBoolean(PreferenceKey.KEY_NIGHT_MODE_FOLLOW_SYSTEM, night.followSystem)
            .putBoolean(PreferenceKey.NIGHT_MODE, night.nightMode)
            .putBoolean(signKey, signIn)
        when (style) {
            Constants.UI_STYLE_MIUIX -> changes
                .putString(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, bar)
                .putString(PreferenceKey.KEY_MIUIX_CONTROL_STYLE, if (glass) MiuixControls.GLASS else MiuixControls.STANDARD)
            Constants.UI_STYLE_CLASSIC -> changes.putString(PreferenceKey.MATERIAL_THEME, color.toString())
            Constants.UI_STYLE_EXPRESSIVE -> changes
                .putString(PreferenceKey.KEY_EXPRESSIVE_COLOR_SCHEME, preset)
                .putBoolean(PreferenceKey.KEY_EXPRESSIVE_DYNAMIC_COLOR, dynamic)
        }
        choices.forEach { (item, selection) -> changes.putBoolean(item.key, selection.value) }
        sizes.forEach { (size, value) ->
            val key = when (size) {
                MiuixSizeOption.TOPIC -> PreferenceKey.KEY_TOPIC_TITLE_SIZE
                MiuixSizeOption.AVATAR -> PreferenceKey.KEY_AVATAR_SIZE
                MiuixSizeOption.EMOTICON -> PreferenceKey.KEY_EMOTICON_SIZE
                MiuixSizeOption.BODY -> PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM
            }
            changes.putInt(key, value)
        }
        ThemeManager.getInstance().applyWelcomePreferences(style, changes)
    }
}

/** Only the activity's retained owner holds a draft. No credential is saved to a Bundle. */
internal class WelcomeFlow(app: Application) : AndroidViewModel(app) {
    private val prefs = PreferenceUtils.getDefaultPreferences()
    private val firstVisit = !prefs.getBoolean(WELCOME_SHOWN, false)
    var replaying by mutableStateOf(false)
        private set
    val visible get() = !entered && (firstVisit || replaying)
    var entered by mutableStateOf(false)
        private set
    var page by mutableIntStateOf(0)
        private set
    val draft by lazy {
        WelcomeDraft(prefs, app.getString(gov.anzong.androidnga.common.R.string.pref_auto_check_in))
    }
    var saving by mutableStateOf(false)
        private set
    var editAi by mutableStateOf(false)
    var endpoint by mutableStateOf("")
    var model by mutableStateOf("")
    var secret by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    // Manual entry belongs to this activity only. Never re-arm automatic onboarding.
    fun replay() { replaying = true }

    fun markShown() {
        if (!prefs.getBoolean(WELCOME_SHOWN, false)) prefs.edit { putBoolean(WELCOME_SHOWN, true) }
    }

    fun next() {
        if (saving || entered || page >= 3) return
        if (page == 1) draft.selectStyle() // Continue accepts the suggestion in this draft only.
        page++
    }
    fun back() { if (!saving && page > 0) page-- }
    fun omitAi() {
        editAi = false
        endpoint = ""
        model = ""
        secret = ""
        error = null
    }

    fun enter(skip: Boolean) {
        if (!visible || saving) return
        markShown()
        if (skip) return finish()
        val noAi = endpoint.isBlank() && model.isBlank() && secret.isEmpty()
        if (noAi) {
            draft.save()
            return finish()
        }
        saving = true
        viewModelScope.launch {
            try {
                val candidate = AiConfig(endpoint, secret, model)
                withContext(Dispatchers.IO) {
                    val store = AiConfigStore(getApplication<Application>())
                    val prompt = store.load()?.profilePrompt ?: AiProfilePrompt.DEFAULT
                    store.save(AiConfig(candidate.endpoint, candidate.apiKey, candidate.model, prompt))
                }
                draft.save()
                finish()
            } catch (invalid: IllegalArgumentException) {
                error = invalid.message
                editAi = true
            } catch (failure: AiConfigStore.StorageException) {
                error = failure.message
                editAi = true
            } finally {
                saving = false
            }
        }
    }

    private fun finish() {
        omitAi()
        entered = true
    }
}
