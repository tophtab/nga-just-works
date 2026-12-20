package gov.anzong.androidnga.activity.compose.drawer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.app.ActivityCompat.startActivityForResult
import androidx.core.content.ContextCompat.startActivity
import androidx.fragment.app.Fragment

import androidx.lifecycle.ViewModel
import com.justwen.androidnga.base.router.AppRouter
import com.justwent.androidnga.bu.UserManager
import com.justwen.androidnga.ui.compose.miuix.isMiuixHost

import gov.anzong.androidnga.activity.SettingsActivity
import gov.anzong.androidnga.activity.TopicCacheActivity

import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sp.phone.common.User
import sp.phone.param.ParamKey

import sp.phone.ui.fragment.dialog.BoardSettingsActions
import sp.phone.util.ARouterUtils
import sp.phone.util.ActivityUtils

class NavigationDrawerViewModel : ViewModel() {

    /** Preserve classic drawer behavior while routing through the shared, appearance-aware owner. */
    fun showAddBoardDialog(fragment: Fragment) =
        showClassicBoardTool(fragment, BoardSettingsActions.ADD_BY_ID)

    fun forwardWithUrl(fragment: Fragment) =
        showClassicBoardTool(fragment, BoardSettingsActions.READ_URL)

    fun showClearFavoriteBoards(fragment: Fragment) =
        showClassicBoardTool(fragment, BoardSettingsActions.CLEAR_FAVORITES)

    private fun showClassicBoardTool(fragment: Fragment, key: String) {
        if (!isMiuixHost(fragment.activity)) {
            BoardSettingsActions.show(fragment, key)
        }
    }

    private val _replyCount = MutableStateFlow(PreferenceUtils.getData(PreferenceKey.KEY_REPLY_COUNT, 0))
    val replyCount: StateFlow<Int> = _replyCount.asStateFlow()

    private val preferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
            if (key == PreferenceKey.KEY_REPLY_COUNT) {
                _replyCount.value = sharedPreferences.getInt(key, 0)
            }
        }

    init {
        PreferenceUtils.getDefaultPreferences()
            .registerOnSharedPreferenceChangeListener(preferenceListener)
    }

    override fun onCleared() {
        PreferenceUtils.getDefaultPreferences()
            .unregisterOnSharedPreferenceChangeListener(preferenceListener)
        super.onCleared()
    }

    fun startLoginPage(activity: Activity) {
        ARouterUtils.build(ARouterConstants.ACTIVITY_LOGIN)
            .navigation(
                activity, 1
            )
    }

    fun startProfilePage(activity: Activity, user: User) {
        ARouterUtils
            .build(ARouterConstants.ACTIVITY_PROFILE)
            .withString("mode", "uid")
            .withString("uid", user.userId)
            .navigation()
    }


    fun startNotificationActivity(activity: Activity) {
        ARouterUtils
            .build(ARouterConstants.ACTIVITY_NOTIFICATION)
            .navigation(activity)
    }

    fun startSearchActivity(activity: Activity) {
        AppRouter
            .build(ARouterConstants.ACTIVITY_SEARCH)
            .navigation(activity)
    }

    fun startPostPage(context: Context, isReply: Boolean) {
        val user = UserManager.getActiveUser()
        val userName = user?.nickName ?: ""
        val uid = user?.userId?.toInt() ?: 0
        val postcard = ARouterUtils
            .build(ARouterConstants.ACTIVITY_TOPIC_LIST)
            .withInt(ParamKey.KEY_AUTHOR_ID, uid)
            .withString(ParamKey.KEY_AUTHOR, userName)
        if (isReply) {
            postcard.withInt(ParamKey.KEY_SEARCH_POST, 1)
        }
        postcard.navigation(context)
    }

    fun startCacheTopicPage(context: Context) {
        startActivity(context, Intent(context, TopicCacheActivity::class.java), null)
    }

    fun startMessagePage(context: Context) {
        ARouterUtils
            .build(ARouterConstants.ACTIVITY_MESSAGE_LIST)
            .navigation(context)
    }

    fun startFavoriteTopicPage(context: Context) {
        ARouterUtils
            .build(ARouterConstants.ACTIVITY_TOPIC_LIST)
            .withInt(ParamKey.KEY_FAVOR, 1)
            .navigation(context)
    }

    fun startSettingsPage(activity: Activity) {
        val intent = Intent()
        intent.setClass(activity, SettingsActivity::class.java)
        startActivityForResult(activity, intent, ActivityUtils.REQUEST_CODE_SETTING, null)
    }
}
