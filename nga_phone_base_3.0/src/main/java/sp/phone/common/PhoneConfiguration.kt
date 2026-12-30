package sp.phone.common

import android.content.Context
import android.content.SharedPreferences
import gov.anzong.androidnga.activity.ArticleListActivity
import gov.anzong.androidnga.activity.PostActivity
import gov.anzong.androidnga.activity.ProfileActivity
import gov.anzong.androidnga.activity.SignPostActivity
import gov.anzong.androidnga.activity.TopicListActivity
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.base.util.DeviceUtils
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey

class PhoneConfiguration private constructor() :
    SharedPreferences.OnSharedPreferenceChangeListener {

    var topicActivityClass: Class<*> = TopicListActivity::class.java

    var articleActivityClass: Class<*> = ArticleListActivity::class.java

    var postActivityClass: Class<*> = PostActivity::class.java

    var signPostActivityClass: Class<*> = SignPostActivity::class.java

    var profileActivityClass: Class<*> = ProfileActivity::class.java

    private var mNotificationEnabled: Boolean = false

    private var mNotificationSoundEnabled: Boolean = false

    private var mShowSignature: Boolean = false

    private var mShowColorText: Boolean = false

    private var mUpdateAfterPost: Boolean = false

    private var mShowClassicIcon: Boolean = false

    private var mFilterSubBoard: Boolean = false

    private var mSortByPostOrder: Boolean = false

    private var mAvatarLoadStrategy: String = PreferenceKey.IMAGE_LOAD_ALWAYS

    private var mImageLoadStrategy: String = PreferenceKey.IMAGE_LOAD_ALWAYS

    init {
        initialize()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?) {
        when (key) {
            PreferenceKey.NOTIFIACTION_SOUND ->
                mNotificationSoundEnabled = sp.getBoolean(key, Constants.NOTIFICATION_SOUND_DEFAULT)
            PreferenceKey.ENABLE_NOTIFIACTION ->
                mNotificationEnabled = sp.getBoolean(key, true)
            PreferenceKey.SHOW_SIGNATURE ->
                mShowSignature = sp.getBoolean(key, false)
            PreferenceKey.SHOW_COLORTXT ->
                mShowColorText = sp.getBoolean(key, false)
            PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE ->
                mUpdateAfterPost = sp.getBoolean(key, true)
            PreferenceKey.SHOW_ICON_MODE ->
                mShowClassicIcon = sp.getBoolean(key, false)
            PreferenceKey.FILTER_SUB_BOARD ->
                mFilterSubBoard = sp.getBoolean(key, false)
            PreferenceKey.SORT_BY_POST ->
                mSortByPostOrder = sp.getBoolean(key, false)
            PreferenceKey.KEY_LOAD_AVATAR_STRATEGY ->
                mAvatarLoadStrategy = sp.getString(key, mAvatarLoadStrategy) ?: mAvatarLoadStrategy
            PreferenceKey.KEY_LOAD_IMAGE_STRATEGY ->
                mImageLoadStrategy = sp.getString(key, mImageLoadStrategy) ?: mImageLoadStrategy
        }
    }

    private fun initialize() {
        val sp = ContextUtils.getContext()
            .getSharedPreferences(PreferenceKey.PERFERENCE, Context.MODE_PRIVATE)
        sp.registerOnSharedPreferenceChangeListener(this)
        mNotificationSoundEnabled =
            sp.getBoolean(PreferenceKey.NOTIFIACTION_SOUND, Constants.NOTIFICATION_SOUND_DEFAULT)
        mNotificationEnabled = sp.getBoolean(PreferenceKey.ENABLE_NOTIFIACTION, true)
        mShowSignature = sp.getBoolean(PreferenceKey.SHOW_SIGNATURE, false)
        mShowColorText = sp.getBoolean(PreferenceKey.SHOW_COLORTXT, false)
        mUpdateAfterPost = sp.getBoolean(PreferenceKey.REFRESH_AFTERPOST_SETTING_MODE, true)
        mShowClassicIcon = sp.getBoolean(PreferenceKey.SHOW_ICON_MODE, false)
        mFilterSubBoard = sp.getBoolean(PreferenceKey.FILTER_SUB_BOARD, false)
        mSortByPostOrder = sp.getBoolean(PreferenceKey.SORT_BY_POST, false)

        mImageLoadStrategy =
            sp.getString(PreferenceKey.KEY_LOAD_IMAGE_STRATEGY, mImageLoadStrategy)
                ?: mImageLoadStrategy
        mAvatarLoadStrategy =
            sp.getString(PreferenceKey.KEY_LOAD_AVATAR_STRATEGY, mAvatarLoadStrategy)
                ?: mAvatarLoadStrategy
    }

    fun needSortByPostOrder(): Boolean = mSortByPostOrder

    fun needFilterSubBoard(): Boolean = mFilterSubBoard

    fun needUpdateAfterPost(): Boolean = mUpdateAfterPost

    fun isShowClassicIcon(): Boolean = mShowClassicIcon

    val avatarSize: Int
        get() = try {
            PreferenceUtils.getData(PreferenceKey.KEY_AVATAR_SIZE, Constants.AVATAR_SIZE_DEFAULT)
        } catch (_: Exception) {
            setAvatarSize(Constants.AVATAR_SIZE_DEFAULT)
            Constants.AVATAR_SIZE_DEFAULT
        }

    fun setAvatarSize(value: Int) {
        PreferenceUtils.putData(PreferenceKey.KEY_AVATAR_SIZE, value)
    }

    val emoticonSize: Int
        get() = PreferenceUtils.getData(
            PreferenceKey.KEY_EMOTICON_SIZE,
            Constants.EMOTICON_SIZE_DEFAULT,
        )

    fun setEmoticonSize(value: Int) {
        PreferenceUtils.putData(PreferenceKey.KEY_EMOTICON_SIZE, value)
    }

    val topicTitleSize: Float
        get() = PreferenceUtils.getData(
            PreferenceKey.KEY_TOPIC_TITLE_SIZE,
            Constants.TOPIC_TITLE_SIZE_DEFAULT,
        ).toFloat()

    fun setTopicTitleSize(size: Int) {
        PreferenceUtils.putData(PreferenceKey.KEY_TOPIC_TITLE_SIZE, size)
    }

    val topicContentSize: Int
        get() = PreferenceUtils.getData(
            PreferenceKey.KEY_TOPIC_CONTENT_SIZE,
            Constants.TOPIC_CONTENT_SIZE_DEFAULT,
        )

    fun setTopicContentSize(size: Int) {
        PreferenceUtils.putData(PreferenceKey.KEY_TOPIC_CONTENT_SIZE, size)
    }

    val webViewTextZoom: Int
        get() = PreferenceUtils.getData(
            PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM,
            Constants.WEBVIEW_DEFAULT_TEXT_ZOOM,
        )

    fun setWebViewTextZoom(textRoom: Int) {
        PreferenceUtils.putData(PreferenceKey.KEY_WEBVIEW_TEXT_ZOOM, textRoom)
    }

    fun useSolidColorBackground(): Boolean =
        ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
            .getBoolean(PreferenceKey.KEY_USE_SOLID_COLOR_BG, true)

    var showPostAttachments: Boolean
        get() = PreferenceUtils.getData(PreferenceKey.SHOW_POST_ATTACHMENTS, true)
        set(value) = PreferenceUtils.putData(PreferenceKey.SHOW_POST_ATTACHMENTS, value)

    var postEditorWysiwyg: Boolean
        get() = PreferenceUtils.getData(PreferenceKey.KEY_POST_EDITOR_WYSIWYG, true)
        set(value) = PreferenceUtils.putData(PreferenceKey.KEY_POST_EDITOR_WYSIWYG, value)

    fun isShowSignature(): Boolean = mShowSignature

    fun isShowColorText(): Boolean = mShowColorText

    fun isNotificationEnabled(): Boolean = mNotificationEnabled

    fun isNotificationSoundEnabled(): Boolean = mNotificationSoundEnabled

    fun isAvatarLoadEnabled(defValue: Boolean): Boolean = when (mAvatarLoadStrategy) {
        PreferenceKey.IMAGE_LOAD_ALWAYS -> true
        PreferenceKey.IMAGE_LOAD_NEVER -> false
        else -> defValue
    }

    fun isImageLoadEnabled(): Boolean = when (mImageLoadStrategy) {
        PreferenceKey.IMAGE_LOAD_ALWAYS -> true
        PreferenceKey.IMAGE_LOAD_NEVER -> false
        else -> DeviceUtils.isWifiConnected(ContextUtils.getContext())
    }

    @Deprecated("Use topicContentSize instead")
    fun getWebSize(): Int = topicContentSize

    /** This optional presentation preference is read live, never cached across settings. */
    fun isHidePostReplyOnScroll(): Boolean =
        ContextUtils.getSharedPreferences(PreferenceKey.PERFERENCE)
            .getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false)

    /** This optional presentation preference is read live, never cached across settings. */
    fun isFloatingPostSendButton(): Boolean =
        PreferenceUtils.getData(PreferenceKey.KEY_FLOATING_POST_SEND_BUTTON, true)

    val cookie: String
        get() = UserManagerImpl.getInstance().cookie

    private object PhoneConfigurationHolder {
        val sInstance: PhoneConfiguration = PhoneConfiguration()
    }

    companion object {
        fun getInstance(): PhoneConfiguration = PhoneConfigurationHolder.sInstance
    }
}
