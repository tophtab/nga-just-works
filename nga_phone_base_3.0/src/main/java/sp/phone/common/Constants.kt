package sp.phone.common

/**
 * Created by Justwen on 2018/9/6.
 */
object Constants {

    const val DEFAULT_TEXT_SIZE: Int = 19

    const val TOPIC_TITLE_SIZE_DEFAULT: Int = 20
    const val TOPIC_TITLE_SIZE_MIN: Int = 1
    const val TOPIC_TITLE_SIZE_MAX: Int = 25

    const val AVATAR_SIZE_DEFAULT: Int = 100
    const val AVATAR_SIZE_MIN: Int = 1
    const val AVATAR_SIZE_MAX: Int = 140

    const val EMOTICON_SIZE_DEFAULT: Int = 60
    const val EMOTICON_SIZE_MIN: Int = 1
    const val EMOTICON_SIZE_MAX: Int = 200

    const val TOPIC_CONTENT_SIZE_DEFAULT: Int = 24
    const val TOPIC_CONTENT_SIZE_MIN: Int = 1
    const val TOPIC_CONTENT_SIZE_MAX: Int = 34

    const val WEBVIEW_DEFAULT_TEXT_ZOOM: Int = 80

    const val NOTIFICATION_SOUND_DEFAULT: Boolean = false
    const val MATERIAL_THEME_DEFAULT: String = "2"
    const val NIGHT_MODE_FOLLOW_SYSTEM_DEFAULT: Boolean = true
    const val UI_STYLE_CLASSIC: String = "classic"
    const val UI_STYLE_MIUIX: String = "miuix"
    const val UI_STYLE_EXPRESSIVE: String = "expressive"
    const val UI_STYLE_DEFAULT: String = UI_STYLE_CLASSIC
    const val EXPRESSIVE_DYNAMIC_COLOR_DEFAULT: Boolean = false
    const val EXPRESSIVE_COLOR_SCHEME_DEFAULT: String = "violet"

    fun normalizeUiStyle(raw: String?): String = when (raw) {
        UI_STYLE_MIUIX -> UI_STYLE_MIUIX
        UI_STYLE_EXPRESSIVE -> UI_STYLE_EXPRESSIVE
        else -> UI_STYLE_CLASSIC
    }
}
