package gov.anzong.androidnga.common;

import android.preference.PreferenceManager;

import gov.anzong.androidnga.base.util.ContextUtils;

public class PreferenceKey {

    public static final String KEY_GITHUB_AUTO_CHECK_UPDATES = "github_auto_check_updates";

    public static final String KEY_GITHUB_CHECK_UPDATES = "github_check_updates";

    public static final String KEY_ABOUT = "about";

    public static final String HIDE_POST_REPLY_ON_SCROLL = "key_hide_post_reply_on_scroll";

    public static final String PREFERENCE_AVATAR = "avatar";

    public static final String PREFERENCE_SETTINGS = "perference";

    @Deprecated
    public static final String PERFERENCE = PreferenceManager.getDefaultSharedPreferencesName(ContextUtils.getContext());

    String DOWNLOAD_IMG_QUALITY_NO_WIFI = "download_img_quality_without_wifi";
    public static final String ENABLE_NOTIFIACTION = "enableNotification";
    public static final String NOTIFIACTION_SOUND = "notificationSound";
    public static final String NIGHT_MODE = "nightmode";
    String VERSION = "version";
    public static final String REFRESH_AFTERPOST_SETTING_MODE = "refresh_after_post_setting_mode";
    public static final String SHOW_SIGNATURE = "showSignature";
    String SHOW_STATIC = "showStatic";
    public static final String SHOW_COLORTXT = "showColortxt";
    String SHOW_NEWWEIBA = "showNewweiba";
    String SHOW_LAJIBANKUAI = "showLajibankuai";
    public static final String USER_LIST = "userList";
    public static final String SHOW_ICON_MODE = "showiconmode";

    public static final String ADJUST_SIZE = "adjust_size";

    public static final String MATERIAL_THEME = "material_theme";

    public static final String BOARD_ICON_URL = "board_icon_url";

    public static final String BOOKMARK_BOARD = "bookmark_board";

    public static final String KEY_HOME_BOARD_ORDER = "key_home_board_order";

    public static final String KEY_MIUIX_HOME_NAV = "key_miuix_home_nav";
    public static final String KEY_MIUIX_BOTTOM_BAR_STYLE = "key_miuix_bottom_bar_style";

    public static final String CHECK_IN_LAST_TIME = "check_in_last_time";

    public static final String USER_ACTIVE_INDEX = "user_active_index";

    public static final String SORT_BY_POST = "sort_by_post";

    public static final String PREF_USER = "pref_user";

    public static final String FILTER_SUB_BOARD = "filter_sub_board";

    /** 板块顶部「主页 + 已启用子板块」切换栏；关闭时保持原先仅从菜单进入子板块的形式。 */
    public static final String KEY_BOARD_SUB_TABS = "key_board_sub_tabs";

    public static final String KEY_TOPIC_HISTORY = "topic_history";

    public static final String KEY_REPLY_COUNT = "reply_count";

    public static final String KEY_NGA_DOMAIN = "nga_domain";

    /** 「图片域名」模式，与 {@code R.array.image_domain_value} 对应，默认 "0"（自动）。 */
    public static final String KEY_IMAGE_DOMAIN = "pref_image_domain";

    /** 「图片域名」选「自定义」时填写的域名，仅在该项被选中时生效。 */
    public static final String KEY_IMAGE_DOMAIN_CUSTOM = "pref_image_domain_custom";

    /** 图片域名模式从旧 0/1/2 编号迁移到新 0/1/2/3 编号的一次性完成标记。 */
    public static final String KEY_IMAGE_DOMAIN_MODE_MIGRATED = "pref_image_domain_mode_v2_migrated";

    public static final String KEY_SEARCH_HISTORY_TOPIC = "search_history_topic";

    public static final String KEY_SEARCH_HISTORY_BOARD = "search_history_board";

    public static final String KEY_SEARCH_HISTORY_USER = "search_history_user";

    public static final String KEY_TOPIC_TITLE_SIZE = "topic_title_size";

    public static final String KEY_TOPIC_CONTENT_SIZE = "topic_content_size";

    public static final String KEY_AVATAR_SIZE = "avatar_size";

    public static final String KEY_EMOTICON_SIZE = "emoticon_size";

    public static final String KEY_RESET_EMOTICON_ORDER = "key_reset_emoticon_order";

    public static final String KEY_USE_SOLID_COLOR_BG = "use_solid_color_bg";

    public static final String KEY_CHECK_UPGRADE_STATE = "key_check_upgrade_state";

    public static final String KEY_CHECK_UPGRADE_TIME = "key_check_upgrade_time";

    public static final String KEY_NIGHT_MODE_FOLLOW_SYSTEM = "key_night_mode_follow_system";

    /** 外观："classic" 为原有界面，"miuix" 为 HyperOS 风格界面。 */
    public static final String KEY_UI_STYLE = "key_ui_style";

    /** Predictive back gesture; off by default (see PredictiveBack in lib_base_ui_compose). */
    public static final String KEY_PREDICTIVE_BACK = "key_predictive_back";

    /** Tablet two-pane layout (Activity Embedding, landscape tablets only); on by default. */
    public static final String KEY_TABLET_SPLIT = "key_tablet_split";

    /** 首页布局："fill" 平铺（默认，宫格随宽度加列），"compact" 紧凑（首页全屏时宫格保持手机宽度居中）。 */
    public static final String KEY_HOME_LAYOUT = "key_home_layout";

    public static final String VERSION_MAJOR_CODE = "version_major_code";

    public static final String VERSION_MIRROR_CODE = "version_mirror_code";

    public static final String VERSION_CODE = "version_code";

    public static final String PREVIOUS_VERSION_CODE = "previous_version_code";

    public static final String KEY_WEBVIEW_DATA_INDEX = "webview_data_index";

    public static final String KEY_CLEAR_CACHE = "key_clear_cache";

    public static final String KEY_WEBVIEW_TEXT_ZOOM = "key_webview_zoom_size";

    public static final String KEY_PRELOAD_BOARD_VERSION = "key_preload_board_version";

    public static final String KEY_LOAD_AVATAR_STRATEGY = "pref_load_avatar_strategy";

    public static final String KEY_LOAD_IMAGE_STRATEGY = "pref_load_pic_strategy";

    public static final String IMAGE_LOAD_ALWAYS = "0";

    public static final String IMAGE_LOAD_NEVER = "1";

    public static final String IMAGE_LOAD_ONLY_WIFI = "2";

    @Deprecated
    public static final String DOWNLOAD_AVATAR_NO_WIFI = "download_avatar_nowifi";

    @Deprecated
    public static final String DOWNLOAD_IMG_NO_WIFI = "down_load_without_wifi";

    public static final String USER_AGENT = "preference_key_ua";

}
