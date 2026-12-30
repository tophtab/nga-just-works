package gov.anzong.androidnga.common

import android.preference.PreferenceManager
import gov.anzong.androidnga.base.util.ContextUtils

object PreferenceKey {

    const val KEY_GITHUB_AUTO_CHECK_UPDATES = "github_auto_check_updates"

    const val KEY_GITHUB_CHECK_UPDATES = "github_check_updates"

    const val KEY_ABOUT = "about"

    const val HIDE_POST_REPLY_ON_SCROLL = "key_hide_post_reply_on_scroll"

    const val KEY_FLOATING_POST_SEND_BUTTON = "key_floating_post_send_button"

    const val KEY_POST_EDITOR_WYSIWYG = "key_post_editor_wysiwyg"

    const val PREFERENCE_AVATAR = "avatar"

    const val PREFERENCE_SETTINGS = "perference"

    @Deprecated("")
    @Suppress("DEPRECATION")
    val PERFERENCE: String = PreferenceManager.getDefaultSharedPreferencesName(ContextUtils.getContext())

    const val DOWNLOAD_IMG_QUALITY_NO_WIFI = "download_img_quality_without_wifi"
    const val ENABLE_NOTIFIACTION = "enableNotification"
    const val NOTIFIACTION_SOUND = "notificationSound"
    const val NIGHT_MODE = "nightmode"
    const val VERSION = "version"
    const val REFRESH_AFTERPOST_SETTING_MODE = "refresh_after_post_setting_mode"
    const val SHOW_SIGNATURE = "showSignature"
    const val SHOW_POST_ATTACHMENTS = "key_show_post_attachments"
    const val SHOW_STATIC = "showStatic"
    const val SHOW_COLORTXT = "showColortxt"
    const val SHOW_NEWWEIBA = "showNewweiba"
    const val SHOW_LAJIBANKUAI = "showLajibankuai"
    const val USER_LIST = "userList"
    const val SHOW_ICON_MODE = "showiconmode"

    const val ADJUST_SIZE = "adjust_size"

    const val MATERIAL_THEME = "material_theme"

    const val BOARD_ICON_URL = "board_icon_url"

    const val BOOKMARK_BOARD = "bookmark_board"

    const val KEY_HOME_BOARD_ORDER = "key_home_board_order"

    const val KEY_MIUIX_HOME_NAV = "key_miuix_home_nav"
    const val KEY_MIUIX_CONTROL_STYLE = "key_miuix_control_style"
    const val KEY_MIUIX_UI_SCALE = "key_miuix_ui_scale"
    const val KEY_MIUIX_PAGER_GESTURE = "key_miuix_pager_gesture"
    const val KEY_MIUIX_BOTTOM_BAR_STYLE = "key_miuix_bottom_bar_style"

    const val CHECK_IN_LAST_TIME = "check_in_last_time"

    const val USER_ACTIVE_INDEX = "user_active_index"

    const val SORT_BY_POST = "sort_by_post"

    const val PREF_USER = "pref_user"

    const val FILTER_SUB_BOARD = "filter_sub_board"

    /** 板块顶部「主页 + 已启用子板块」切换栏；关闭时保持原先仅从菜单进入子板块的形式。 */
    const val KEY_BOARD_SUB_TABS = "key_board_sub_tabs"

    const val KEY_TOPIC_HISTORY = "topic_history"

    const val KEY_REPLY_COUNT = "reply_count"

    const val KEY_NGA_DOMAIN = "nga_domain"

    /** 「图片域名」模式，与 `R.array.image_domain_value` 对应，默认 "0"（自动）。 */
    const val KEY_IMAGE_DOMAIN = "pref_image_domain"

    /** 「图片域名」选「自定义」时填写的域名，仅在该项被选中时生效。 */
    const val KEY_IMAGE_DOMAIN_CUSTOM = "pref_image_domain_custom"

    /** 图片域名模式从旧 0/1/2 编号迁移到新 0/1/2/3 编号的一次性完成标记。 */
    const val KEY_IMAGE_DOMAIN_MODE_MIGRATED = "pref_image_domain_mode_v2_migrated"

    const val KEY_SEARCH_HISTORY_TOPIC = "search_history_topic"

    const val KEY_SEARCH_HISTORY_BOARD = "search_history_board"

    const val KEY_SEARCH_HISTORY_USER = "search_history_user"

    const val KEY_TOPIC_TITLE_SIZE = "topic_title_size"

    const val KEY_TOPIC_CONTENT_SIZE = "topic_content_size"

    const val KEY_AVATAR_SIZE = "avatar_size"

    const val KEY_EMOTICON_SIZE = "emoticon_size"

    const val KEY_RESET_EMOTICON_ORDER = "key_reset_emoticon_order"

    const val KEY_USE_SOLID_COLOR_BG = "use_solid_color_bg"

    const val KEY_CHECK_UPGRADE_STATE = "key_check_upgrade_state"

    const val KEY_CHECK_UPGRADE_TIME = "key_check_upgrade_time"

    const val KEY_NIGHT_MODE_FOLLOW_SYSTEM = "key_night_mode_follow_system"

    /** 深色模式三选一（system / light / dark），底层仍读写 KEY_NIGHT_MODE_FOLLOW_SYSTEM 与 NIGHT_MODE。 */
    const val KEY_DARK_MODE_OPTION = "key_dark_mode_option"

    /** 外观："classic" 为原有界面，"miuix" 为 HyperOS 风格界面，"expressive" 为 Material 3 Expressive 风格界面。 */
    const val KEY_UI_STYLE = "key_ui_style"

    /** Material 3 Expressive 动态取色（Android 12+ 跟随壁纸 Material You），默认关闭以突出专属色板。 */
    const val KEY_EXPRESSIVE_DYNAMIC_COLOR = "key_expressive_dynamic_color"

    /** Material 3 Expressive 配色方案标识（violet / terracotta / emerald / rose / ocean / citrus）。 */
    const val KEY_EXPRESSIVE_COLOR_SCHEME = "key_expressive_color_scheme"

    /** Predictive back gesture; off by default (see PredictiveBack in lib_base_ui_compose). */
    const val KEY_PREDICTIVE_BACK = "key_predictive_back"

    /** Tablet two-pane layout (Activity Embedding, landscape tablets only); on by default. */
    const val KEY_TABLET_SPLIT = "key_tablet_split"

    /** 首页布局："fill" 平铺（默认，宫格随宽度加列），"compact" 紧凑（首页全屏时宫格保持手机宽度居中）。 */
    const val KEY_HOME_LAYOUT = "key_home_layout"

    const val VERSION_MAJOR_CODE = "version_major_code"

    const val VERSION_MIRROR_CODE = "version_mirror_code"

    const val VERSION_CODE = "version_code"

    const val PREVIOUS_VERSION_CODE = "previous_version_code"

    const val KEY_CLEAR_CACHE = "key_clear_cache"

    const val KEY_WEBVIEW_TEXT_ZOOM = "key_webview_zoom_size"

    /** Ask once on each foreground app entry before opening a plain-text NGA clipboard link. */
    const val KEY_CLIPBOARD_NGA_LINK = "key_clipboard_nga_link"
    const val DEFAULT_CLIPBOARD_NGA_LINK = true

    const val KEY_PRELOAD_BOARD_VERSION = "key_preload_board_version"

    const val KEY_LOAD_AVATAR_STRATEGY = "pref_load_avatar_strategy"

    const val KEY_LOAD_IMAGE_STRATEGY = "pref_load_pic_strategy"

    const val IMAGE_LOAD_ALWAYS = "0"

    const val IMAGE_LOAD_NEVER = "1"

    const val IMAGE_LOAD_ONLY_WIFI = "2"

    @Deprecated("")
    const val DOWNLOAD_AVATAR_NO_WIFI = "download_avatar_nowifi"

    @Deprecated("")
    const val DOWNLOAD_IMG_NO_WIFI = "down_load_without_wifi"

    const val USER_AGENT = "preference_key_ua"
}
