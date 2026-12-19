package gov.anzong.androidnga.activity

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.theme.AppM3Theme
import com.justwen.androidnga.ui.compose.widget.M3ScaffoldApp
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileScreen
import gov.anzong.androidnga.activity.compose.drawer.MiuixOtherProfileView
import gov.anzong.androidnga.arouter.ARouterConstants
import gov.anzong.androidnga.base.util.ToastUtils
import gov.anzong.androidnga.http.OnHttpCallBack
import gov.anzong.androidnga.ui.profile.ClassicProfileCallbacks
import gov.anzong.androidnga.ui.profile.ClassicProfileScreen
import gov.anzong.androidnga.ui.profile.ClassicProfileUiState
import sp.phone.common.BlacklistPolicy
import sp.phone.common.PhoneConfiguration
import sp.phone.common.ProfileActionOwner
import sp.phone.common.UserManagerImpl
import sp.phone.http.bean.ProfileData
import sp.phone.param.ParamKey
import sp.phone.profile.ProfileDataCache
import sp.phone.profile.ProfileDataCacheAccounts
import sp.phone.profile.ProfileOwnedTask
import sp.phone.task.JsonProfileLoadTask
import sp.phone.ui.fragment.dialog.AiSummaryDialog
import sp.phone.ui.fragment.dialog.AvatarDialogFragment
import sp.phone.ui.fragment.dialog.BaseDialogFragment
import sp.phone.util.ActivityUtils
import sp.phone.util.FunctionUtils
import sp.phone.util.StringUtils

class ProfileActivity : BaseActivity(), OnHttpCallBack<ProfileData> {

    private var mProfileData: ProfileData? = null

    private val mProfileDataCache = ProfileDataCache.getInstance()
    private val mProfileHandler = Handler(Looper.getMainLooper())
    private val mProfileAccountChanged = Runnable { onProfileAccountChanged() }
    private val mProfileReload = Runnable { refresh(false) }
    private var mProfileAccounts: ProfileDataCacheAccounts? = null
    private var mProfileRequest: ProfileDataCache.Request? = null
    private var mProfileDataGeneration = -1L
    private var mRenderedProfileVersion = 0L
    private var mSignatureEditGeneration = -1L
    private var mProfileHostBound = false
    private var mProfileHostActive = false
    private var mForceProfileRefresh = false

    private var mAiSummaryDialog: AiSummaryDialog? = null

    private var mParams: String? = null

    private var mProfileOwner: ProfileActionOwner? = null
    private var mBlacklistTarget: String? = null
    private var mBlacklistWasBlocked = false

    private var mProfileLoadTask: JsonProfileLoadTask? = null
    private var mProfileOwnedTask: ProfileOwnedTask? = null

    private var mUiState by mutableStateOf(ClassicProfileUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)
        mProfileAccounts = ProfileDataCacheAccounts.getInstance()
        if (savedInstanceState != null &&
            mProfileDataCache.processInstanceId == savedInstanceState.getString(STATE_CACHE_INSTANCE)
        ) {
            mSignatureEditGeneration = savedInstanceState.getLong(STATE_SIGNATURE_EDIT, -1L)
        }

        val intent = intent
        if (intent.hasExtra("uid")) {
            val uid = intent.getStringExtra("uid")
            mParams = "uid=$uid"
        } else if (intent.hasExtra("username")) {
            val userName = intent.getStringExtra("username")
            if (userName != null && userName.startsWith("UID")) {
                mParams = "uid=${userName.substring(3)}"
            } else if (userName != null) {
                mParams = "username=${StringUtils.encodeUrl(userName, "gbk")}"
            }
        }

        if (isMiuixPage() && mParams != null && mParams!!.isNotEmpty() && !isCurrentUserTarget(intent)) {
            setContentView(MiuixOtherProfileView.create(this, mParams!!, intent))
            return
        }

        if (isMiuixPage()) {
            setContent {
                NgaMiuixTheme {
                    MiuixSelfProfilePage(
                        onBack = { onBackPressedDispatcher.onBackPressed() },
                        onLogin = {
                            AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(this)
                        },
                    )
                }
            }
            return
        }

        setContent {
            AppM3Theme {
                val state = mUiState
                M3ScaffoldApp(topAppBarData = buildTopAppBarData(state)) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        ClassicProfileScreen(
                            uiState = state,
                            callbacks = ClassicProfileCallbacks(
                                onAvatarClick = ::openAvatarDialog,
                                onModifySignature = ::startChangeSignActivity,
                                onOpenAdminForum = ::openAdminForum,
                                onRetry = { refresh(true) },
                                canNavigateSignature = ::hasCurrentProfile,
                            ),
                        )
                    }
                }
            }
        }

        mProfileHostBound = true
        mProfileHostActive = true
        mProfileAccounts?.addListener(mProfileAccountChanged)
        refresh(false)
    }

    private fun buildTopAppBarData(state: ClassicProfileUiState): TopAppBarData {
        val barTitle = state.profile?.userName?.takeIf { it.isNotBlank() }
            ?: intent?.getStringExtra("username")?.takeIf { it.isNotBlank() }
            ?: "个人资料"
        val options = buildList {
            if (state.canSendMessage) {
                add(
                    OptionMenuData(
                        title = getString(R.string.menu_send_msg),
                        icon = R.drawable.btn_ic_mail,
                        type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW,
                        action = ::sendShortMessage,
                    ),
                )
            }
            if (state.isLoaded) {
                add(
                    OptionMenuData(
                        title = getString(R.string.ai_summary_profile_title),
                        action = ::showAiSummary,
                    ),
                )
            }
            if (state.canToggleBlacklist) {
                add(
                    OptionMenuData(
                        title = getString(
                            if (state.isBlacklisted) R.string.cancel_ban_thisone else R.string.ban_thisone,
                        ),
                        action = ::banThisSB,
                    ),
                )
            }
            if (state.isLoaded) {
                add(
                    OptionMenuData(
                        title = getString(R.string.menu_search_post),
                        action = ::searchPost,
                    ),
                )
                add(
                    OptionMenuData(
                        title = getString(R.string.menu_search_reply),
                        action = ::searchReply,
                    ),
                )
            }
            if (state.canModifyAvatar) {
                add(
                    OptionMenuData(
                        title = "修改头像",
                        action = ::startModifyAvatar,
                    ),
                )
            }
            add(
                OptionMenuData(
                    title = getString(R.string.menu_open_by_browser),
                    action = { FunctionUtils.openUrlByDefaultBrowser(this@ProfileActivity, getUrl()) },
                ),
            )
            add(
                OptionMenuData(
                    title = getString(R.string.menu_copy_url),
                    action = { FunctionUtils.copyToClipboard(this@ProfileActivity, getUrl()) },
                ),
            )
            add(
                OptionMenuData(
                    title = getString(R.string.refresh),
                    action = { refresh() },
                ),
            )
        }
        return TopAppBarData(title = barTitle).apply {
            navigationIcon = TopAppBarNavigationIcon.Back
            showNavigationIcon = true
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
            optionMenuData = options
        }
    }

    private fun refresh(force: Boolean = true) {
        if (!mProfileHostBound || isFinishing || isDestroyed) return
        mProfileHandler.removeCallbacks(mProfileReload)
        mForceProfileRefresh = mForceProfileRefresh || force
        if (!mProfileHostActive) return
        val accounts = mProfileAccounts ?: return
        if (!mForceProfileRefresh && mRenderedProfileVersion != 0L && hasCurrentProfile()) {
            val uid = accounts.getOwnedUid(mParams)
            if (uid != null && uid == mProfileData?.uid &&
                mRenderedProfileVersion == mProfileDataCache.ownedVersion(uid, accounts.getOwnedIdentity(uid))
            ) {
                syncProfileMenuState()
                return
            }
        }
        dismissAiSummary()
        retireProfileRequest()
        clearProfileData()
        if (!accounts.isReady) return
        val owner = mProfileDataCache.login
        val self = accounts.isSelfTarget(mParams)
        val refreshRequested = mForceProfileRefresh
        if (refreshRequested && self) mProfileDataCache.invalidate(owner)
        mForceProfileRefresh = false
        mProfileOwner = ProfileActionOwner.capture(accounts.currentUser)
        mProfileDataGeneration = mProfileDataCache.generation()
        val ownedUid = accounts.getOwnedUid(mParams)
        val ownedIdentity = accounts.getOwnedIdentity(ownedUid)
        if (ownedUid != null) {
            if (refreshRequested && !self) mProfileDataCache.invalidateOwned(ownedUid, ownedIdentity)
            val cached = if (self && owner != null) {
                mProfileDataCache.get(owner, owner.uid)
            } else {
                mProfileDataCache.getOwned(ownedUid, ownedIdentity)
            }
            if (cached != null) {
                applyProfileData(cached)
                return
            }
        }
        if (mParams.isNullOrEmpty()) return
        val request = if (ownedUid != null && !self) {
            mProfileDataCache.beginOwnedRequest(mParams, ownedUid, ownedIdentity)
        } else {
            mProfileDataCache.beginRequest(mParams, self)
        }
        mProfileRequest = request
        if (ownedUid != null && !refreshRequested) {
            mUiState = mUiState.copy(isLoading = true, errorMessage = null)
            accounts.restorePersistent(ownedUid, ownedIdentity) { _ ->
                if (!isCurrentProfileRequest(request)) return@restorePersistent
                // A newer write can win between the disk callback and the main thread.
                val latest = mProfileDataCache.getOwned(ownedUid, ownedIdentity)
                if (latest != null) {
                    finishProfileRequest(request)
                    applyProfileData(latest)
                } else {
                    startProfileNetworkRequest(request)
                }
            }
        } else {
            startProfileNetworkRequest(request)
        }
    }

    private fun startProfileNetworkRequest(request: ProfileDataCache.Request) {
        if (!isCurrentProfileRequest(request)) return
        mUiState = mUiState.copy(isLoading = true, errorMessage = null)
        val callback = object : OnHttpCallBack<ProfileData> {
            override fun onSuccess(data: ProfileData) {
                onProfileLoaded(request, data)
            }

            override fun onError(text: String?) {
                onProfileLoadError(request, text)
            }

            override fun onError(msg: String?, t: Throwable?) {
                onProfileLoadError(request, msg)
            }
        }
        if (request.isSelfRequest && request.login == null) {
            val held = mProfileAccounts?.getHeldUser(request.targetUid)
            if (held == null) {
                onProfileLoadError(request, getString(R.string.network_error))
                return
            }
            mProfileOwnedTask = ProfileOwnedTask(callback).also {
                it.execute(Utils.getNGAHost(), held.userId, held.cid)
            }
        } else {
            mProfileLoadTask = JsonProfileLoadTask(callback, true).also {
                it.execute(mParams)
            }
        }
    }

    private fun retireProfileRequest() {
        val request = mProfileRequest
        mProfileRequest = null // Retire before cancel(), which may synchronously call back.
        mProfileDataCache.retire(request)
        if (mProfileLoadTask != null) {
            val task = mProfileLoadTask
            mProfileLoadTask = null
            task?.cancel()
        }
        if (mProfileOwnedTask != null) {
            val task = mProfileOwnedTask
            mProfileOwnedTask = null
            task?.cancel()
        }
        if (mUiState.isLoading) {
            mUiState = mUiState.copy(isLoading = false)
        }
    }

    private fun clearProfileData() {
        mProfileData = null
        mProfileOwner = null
        mProfileDataGeneration = -1L
        mRenderedProfileVersion = 0L
        mBlacklistTarget = null
        mUiState = ClassicProfileUiState()
        syncProfileMenuState()
    }

    private fun syncProfileMenuState() {
        val loaded = hasCurrentProfile()
        val self = isCurrentProfile()
        mBlacklistTarget = null
        var banVisible = false
        var isBanned = false
        val profile = mProfileData
        if (loaded && profile != null) {
            val um = UserManagerImpl.getInstance()
            val ban = um.checkBlackList(profile.uid)
            val visible = BlacklistPolicy.canToggle(profile.uid, um.userId, ban)
            if (visible) {
                mBlacklistTarget = profile.uid
                mBlacklistWasBlocked = ban
            }
            banVisible = visible
            isBanned = ban
        }
        mUiState = mUiState.copy(
            isLoaded = loaded,
            isSelf = self,
            canSendMessage = loaded && !self,
            canModifyAvatar = self,
            canToggleBlacklist = banVisible,
            isBlacklisted = isBanned,
        )
    }

    private fun onProfileAccountChanged() {
        if (!mProfileHostBound || isDestroyed) return
        mProfileHandler.removeCallbacks(mProfileReload)
        dismissAiSummary()
        retireProfileRequest()
        clearProfileData() // Do not leave an old account's private fields visible while settling.
        if (mProfileHostActive) mProfileHandler.post(mProfileReload)
    }

    override fun onStart() {
        super.onStart()
        if (mProfileHostBound && !mProfileHostActive) {
            mProfileHostActive = true
            refresh(false)
        }
    }

    override fun onResume() {
        super.onResume()
        if (mProfileHostBound) {
            syncProfileMenuState()
        }
    }

    override fun onPause() {
        dismissAiSummary()
        super.onPause()
    }

    override fun onStop() {
        mProfileHostActive = false
        mProfileHandler.removeCallbacks(mProfileReload)
        retireProfileRequest()
        super.onStop()
    }

    override fun onDestroy() {
        dismissAiSummary()
        mProfileHostActive = false
        mProfileHandler.removeCallbacks(mProfileReload)
        retireProfileRequest()
        mProfileAccounts?.removeListener(mProfileAccountChanged)
        mProfileHostBound = false
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // No profile DTO or credentials enter saved state. A process marker prevents generation
        // collisions if Android recreates the parent of an editor after process death.
        outState.putString(STATE_CACHE_INSTANCE, mProfileDataCache.processInstanceId)
        outState.putLong(STATE_SIGNATURE_EDIT, mSignatureEditGeneration)
        super.onSaveInstanceState(outState)
    }

    protected fun getUrl(): String {
        val query = mParams ?: mProfileData?.uid?.let { "uid=$it" }.orEmpty()
        return "http://bbs.ngacn.cc/nuke.php?func=ucp&$query"
    }

    fun startChangeSignActivity() {
        if (!isCurrentProfile()) return
        val profile = mProfileData ?: return
        val intent = Intent().apply {
            putExtra("prefix", profile.sign)
            setClass(this@ProfileActivity, PhoneConfiguration.getInstance().signPostActivityClass)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_CODE_CHANGE_SIGN)
    }

    private fun openAvatarDialog() {
        if (!hasCurrentProfile()) return
        val profile = mProfileData ?: return
        val bundle = Bundle().apply {
            putString("name", profile.userName)
            putString("url", FunctionUtils.parseAvatarUrl(profile.avatarUrl))
        }
        BaseDialogFragment.show(supportFragmentManager, bundle, AvatarDialogFragment::class.java)
    }

    private fun openAdminForum(fid: String) {
        if (!hasCurrentProfile() || fid.isBlank()) return
        val intent = Intent(this, TopicListActivity::class.java)
            .setData(Uri.parse("http://nga.178.com/thread.php?fid=$fid"))
        startActivity(intent)
    }

    fun banThisSB() {
        if (!hasCurrentProfile()) return
        val profile = mProfileData ?: return
        val um = UserManagerImpl.getInstance()
        val uid = mBlacklistTarget
        mBlacklistTarget = null
        if (uid == null || uid != profile.uid || um.checkBlackList(uid) != mBlacklistWasBlocked) {
            syncProfileMenuState()
            return
        }
        if (mBlacklistWasBlocked) {
            um.removeFromBlackList(uid)
            if (!um.checkBlackList(uid)) ToastUtils.success(R.string.remove_from_blacklist_success)
        } else if (BlacklistPolicy.canAdd(uid, um.userId)) {
            um.addToBlackList(profile.userName, uid)
            if (um.checkBlackList(uid)) ToastUtils.success(R.string.add_to_blacklist_success)
        }
        syncProfileMenuState()
    }

    private fun hasCurrentProfile(): Boolean {
        val accounts = mProfileAccounts
        return mProfileData != null && mProfileOwner != null && !isFinishing && !isDestroyed &&
            accounts != null && accounts.isReady &&
            mProfileDataGeneration == mProfileDataCache.generation() &&
            mProfileOwner!!.sameSession(accounts.currentUser)
    }

    private fun isCurrentProfile(): Boolean =
        hasCurrentProfile() && BlacklistPolicy.isSelf(
            mProfileData?.uid,
            UserManagerImpl.getInstance().userId,
        )

    private fun startModifyAvatar() {
        if (!isCurrentProfile()) return
        AvatarChangeFlow.start(this, profileDataRefreshAfterEdit())
    }

    private fun sendShortMessage() {
        if (!hasCurrentProfile() || isCurrentProfile()) return
        val profile = mProfileData ?: return
        AppRouter
            .build(ARouterConstants.ACTIVITY_MESSAGE_POST)
            .withString("to", profile.userName)
            .withString(ParamKey.KEY_ACTION, "new")
            .withString("messagemode", "yes")
            .navigation(this)
    }

    private fun searchPost() {
        if (!hasCurrentProfile()) return
        val profile = mProfileData ?: return
        val authorId = profile.uid?.toIntOrNull() ?: return
        val intent = Intent(this, PhoneConfiguration.getInstance().topicActivityClass).apply {
            putExtra(ParamKey.KEY_AUTHOR_ID, authorId)
            putExtra(ParamKey.KEY_AUTHOR, profile.userName)
        }
        startActivity(intent)
    }

    private fun searchReply() {
        if (!hasCurrentProfile()) return
        val profile = mProfileData ?: return
        val authorId = profile.uid?.toIntOrNull() ?: return
        val intent = Intent(this, PhoneConfiguration.getInstance().topicActivityClass).apply {
            putExtra(ParamKey.KEY_AUTHOR_ID, authorId)
            putExtra(ParamKey.KEY_SEARCH_POST, 1)
            putExtra(ParamKey.KEY_AUTHOR, profile.userName)
        }
        startActivity(intent)
    }

    private fun showAiSummary() {
        val profile = mProfileData
        if (profile == null || isFinishing || isDestroyed) return
        dismissAiSummary()
        val uid = profile.uid
        val userName = profile.userName
        mAiSummaryDialog = AiSummaryDialog.showProfile(this, uid, userName) {
            if (mProfileData == null || isFinishing || isDestroyed) null else "profile:${mProfileData?.uid}"
        }
    }

    private fun dismissAiSummary() {
        mAiSummaryDialog?.dismiss()
        mAiSummaryDialog = null
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int) {
        val generation = if (isCurrentProfile()) mProfileDataGeneration else -1L
        if (requestCode == REQUEST_CODE_CHANGE_SIGN) mSignatureEditGeneration = generation
        super.startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CODE_CHANGE_SIGN) {
            val editGeneration = mSignatureEditGeneration
            mSignatureEditGeneration = -1L
            if (resultCode == Activity.RESULT_OK && isSameLoginGeneration(editGeneration)) {
                invalidateProfileDataAndRefresh()
            }
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun isSameLoginGeneration(generation: Long): Boolean {
        val accounts = mProfileAccounts
        return accounts != null && accounts.isReady &&
            mProfileDataCache.isSameLoginGeneration(generation) &&
            accounts.isSelfTarget(mParams)
    }

    /** The system picker may stop and restart this Activity, replacing its request owner. */
    internal fun profileDataRefreshAfterEdit(): Runnable {
        val generation = if (isCurrentProfile()) mProfileDataGeneration else -1L
        val owner = mProfileOwner
        return object : Runnable {
            private var completed = false

            override fun run() {
                if (completed) return
                completed = true
                val accounts = mProfileAccounts
                if (owner != null && accounts != null && isSameLoginGeneration(generation) &&
                    owner.sameSession(accounts.currentUser)
                ) {
                    invalidateProfileDataAndRefresh()
                }
            }
        }
    }

    /** Success-only edit invalidation; a stopped parent fetches on its next START. */
    fun invalidateProfileDataAndRefresh() {
        val accounts = mProfileAccounts
        if (!mProfileHostBound || isFinishing || isDestroyed ||
            accounts == null || !accounts.isSelfTarget(mParams)
        ) {
            return
        }
        val owner = mProfileDataCache.login
        mProfileDataCache.invalidate(owner)
        retireProfileRequest()
        clearProfileData()
        refresh(false)
    }

    override fun onError(text: String?) {
        onProfileLoadError(mProfileRequest, text)
    }

    override fun onSuccess(data: ProfileData) {
        onProfileLoaded(mProfileRequest, data)
    }

    private fun isCurrentProfileRequest(request: ProfileDataCache.Request?): Boolean {
        val accounts = mProfileAccounts
        return request != null && request === mProfileRequest && mProfileHostActive &&
            !isFinishing && !isDestroyed && accounts != null &&
            accounts.isReady && mProfileDataCache.isCurrent(request)
    }

    private fun onProfileLoaded(request: ProfileDataCache.Request?, data: ProfileData?) {
        if (!isCurrentProfileRequest(request) || request == null) return
        if (data == null || !mProfileDataCache.accepts(request, data.uid) ||
            data.userName.isNullOrBlank()
        ) {
            onProfileLoadError(request, getString(R.string.network_error))
            return
        }
        if (request.isSelfRequest && !mProfileDataCache.put(request, data)) {
            val newest = mProfileDataCache.getOwned(request.targetUid, request.identity)
            finishProfileRequest(request)
            applyProfileData(newest ?: data)
            return
        }
        finishProfileRequest(request)
        applyProfileData(data)
    }

    private fun onProfileLoadError(request: ProfileDataCache.Request?, text: String?) {
        if (!isCurrentProfileRequest(request)) return
        finishProfileRequest(request)
        val message = text?.takeIf { it.isNotBlank() } ?: getString(R.string.network_error)
        mUiState = mUiState.copy(isLoading = false, errorMessage = message)
        ActivityUtils.showToast(message)
    }

    private fun finishProfileRequest(request: ProfileDataCache.Request?) {
        if (request !== mProfileRequest) return
        mProfileRequest = null
        mProfileLoadTask = null
        mProfileOwnedTask = null
        mProfileDataCache.retire(request)
        if (mUiState.isLoading) {
            mUiState = mUiState.copy(isLoading = false)
        }
    }

    private fun applyProfileData(data: ProfileData?) {
        val accounts = mProfileAccounts ?: return
        if (data == null || !mProfileHostBound || !mProfileHostActive || isFinishing || isDestroyed ||
            !accounts.isReady || mProfileDataGeneration != mProfileDataCache.generation()
        ) {
            return
        }
        if (mProfileData == null || data.uid != mProfileData?.uid) {
            dismissAiSummary()
        }
        val uid = accounts.getOwnedUid(mParams)
        mRenderedProfileVersion = if (uid != null && uid == data.uid) {
            mProfileDataCache.ownedVersion(uid, accounts.getOwnedIdentity(uid))
        } else {
            0L
        }
        val copied = ProfileDataCache.copy(data) ?: return
        mProfileData = copied
        val avatarUrl = FunctionUtils.parseAvatarUrl(copied.avatarUrl)
        val profileUid = copied.uid
        if (!profileUid.isNullOrEmpty() && !avatarUrl.isNullOrEmpty()) {
            AccountUserManager.setAvatarUrl(profileUid, avatarUrl)
        }
        mUiState = mUiState.copy(
            profile = copied,
            avatarUrl = avatarUrl,
            isLoading = false,
            errorMessage = null,
            contentVersion = mUiState.contentVersion + 1L,
        )
        syncProfileMenuState()
    }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    companion object {
        private const val TAG = "ProfileActivity"
        private const val STATE_CACHE_INSTANCE = "profile.data.cache.instance"
        private const val STATE_SIGNATURE_EDIT = "profile.data.signature.edit"
        private const val REQUEST_CODE_CHANGE_SIGN = 321

        private fun isCurrentUserTarget(intent: Intent?): Boolean {
            if (intent == null) return false
            if (intent.hasExtra("uid")) {
                val targetUid = intent.getStringExtra("uid")
                return targetUid != null && ProfileDataCacheAccounts.getInstance()
                    .isSelfTargetForRouting("uid=$targetUid")
            }
            val target = intent.getStringExtra("username")
            if (target.isNullOrEmpty()) return false
            val query = if (target.startsWith("UID")) {
                "uid=${target.substring(3)}"
            } else {
                "username=${StringUtils.encodeUrl(target, "gbk")}"
            }
            return ProfileDataCacheAccounts.getInstance().isSelfTargetForRouting(query)
        }
    }
}

@Composable
private fun MiuixSelfProfilePage(
    onBack: () -> Unit,
    onLogin: () -> Unit,
) {
    val users by AccountUserManager.getUserListLiveData().observeAsState(emptyList())
    val activeIndex by AccountUserManager.getActiveIndexLiveData().observeAsState(0)
    val activeUser = users.getOrNull(activeIndex)
    val pageTitle = activeUser?.nickName?.takeIf { it.isNotBlank() } ?: "个人资料"
    MiuixPage(
        title = pageTitle,
        navIcon = MiuixNavIcon.Back,
        onNavigationClick = onBack,
        captureContentForBlur = false,
    ) { page ->
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomPadding = maxOf(page.padding.calculateBottomPadding(), navBottom)
        CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides page.padding.calculateTopPadding()) {
            MiuixMyProfileScreen(
                modifier = page.scrollModifier,
                onLogin = onLogin,
                active = true,
                contentBottomPadding = bottomPadding,
                profileTarget = null,
            )
        }
    }
}
