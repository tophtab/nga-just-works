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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.justwen.androidnga.base.router.AppRouter
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.miuix.MiuixNavIcon
import com.justwen.androidnga.ui.compose.miuix.MiuixPage
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import com.justwen.androidnga.ui.compose.widget.OptionMenuData
import com.justwen.androidnga.ui.compose.widget.TopAppBarData
import com.justwen.androidnga.ui.compose.widget.TopAppBarNavigationIcon
import com.justwent.androidnga.bu.UserManager as AccountUserManager
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.activity.compose.drawer.LocalMiuixHomeContentTopPadding
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileCancel
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileScreen
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTarget
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileTaskLoader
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

class ProfileActivity : BaseActivity() {

    private var profileData: ProfileData? = null
    private val profileCache = ProfileDataCache.getInstance()
    private val profileHandler = Handler(Looper.getMainLooper())
    private val accountChangedListener = Runnable { onProfileAccountChanged() }
    private val reloadRunnable = Runnable { refresh(false) }

    private var profileAccounts: ProfileDataCacheAccounts? = null
    private var activeRequest: ProfileDataCache.Request? = null
    private var dataGeneration = -1L
    private var renderedProfileVersion = 0L
    private var signatureEditGeneration = -1L
    private var hostBound = false
    private var hostActive = false
    private var forceRefresh = false

    private var aiSummaryDialog: AiSummaryDialog? = null
    private var params: String? = null
    private var profileOwner: ProfileActionOwner? = null
    private var blacklistTarget: String? = null
    private var blacklistWasBlocked = false

    private var loadTask: JsonProfileLoadTask? = null
    private var ownedTask: ProfileOwnedTask? = null
    private var uiState by mutableStateOf(ClassicProfileUiState())

    private val isAlive: Boolean get() = !isFinishing && !isDestroyed

    override fun onCreate(savedInstanceState: Bundle?) {
        setToolbarEnabled(true)
        setComposeEnabled(true)
        super.onCreate(savedInstanceState)
        profileAccounts = ProfileDataCacheAccounts.getInstance()
        if (savedInstanceState != null && profileCache.processInstanceId == savedInstanceState.getString(STATE_CACHE_INSTANCE)) {
            signatureEditGeneration = savedInstanceState.getLong(STATE_SIGNATURE_EDIT, -1L)
        }

        params = resolveQuery(intent)

        if (isMiuixPage()) {
            val query = params
            val accounts = profileAccounts
            val activeUid = UserManagerImpl.getInstance().activeUser?.userId
            val ownedUid = if (!query.isNullOrEmpty()) accounts?.getOwnedUid(query) else null
            val isActiveSelf = query.isNullOrEmpty() ||
                accounts?.isSelfTarget(query) == true ||
                (!activeUid.isNullOrBlank() && ownedUid == activeUid)
            val isSecondaryOwned = !isActiveSelf && accounts?.isSelfTargetForRouting(query) == true && ownedUid != null
            val secondaryLoader = if (isSecondaryOwned && ownedUid != null) {
                createSecondaryOwnedMiuixLoader(ownedUid)
            } else {
                null
            }
            setContent {
                NgaMiuixTheme {
                    if (!isActiveSelf) {
                        MiuixMyProfileScreen(
                            onLogin = {},
                            profileTarget = MiuixMyProfileTarget(query, intent.getStringExtra("uid"), intent.getStringExtra("username")),
                            customLoader = secondaryLoader,
                        )
                    } else {
                        MiuixSelfProfilePage(
                            onBack = { onBackPressedDispatcher.onBackPressed() },
                            onLogin = { AppRouter.build(ARouterConstants.ACTIVITY_LOGIN).navigation(this) },
                        )
                    }
                }
            }
            return
        }

        setContent {
            ClassicTheme {
                val state = uiState
                ClassicProfileScreen(
                    uiState = state,
                    topAppBarData = buildTopAppBarData(state),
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

        hostBound = true
        hostActive = true
        profileAccounts?.addListener(accountChangedListener)
        refresh(false)
    }

    private fun buildTopAppBarData(state: ClassicProfileUiState): TopAppBarData {
        val barTitle = state.profile?.userName?.takeIf(String::isNotBlank)
            ?: intent?.getStringExtra("username")?.takeIf(String::isNotBlank)
            ?: "个人资料"
        val options = buildList {
            if (state.canSendMessage) add(OptionMenuData(getString(R.string.menu_send_msg), icon = R.drawable.btn_ic_mail, type = OptionMenuData.OPTION_MENU_TYPE_ALWAYS_SHOW, action = ::sendShortMessage))
            if (state.isLoaded) add(OptionMenuData(getString(R.string.ai_summary_profile_title), action = ::showAiSummary))
            if (state.canToggleBlacklist) add(OptionMenuData(getString(if (state.isBlacklisted) R.string.cancel_ban_thisone else R.string.ban_thisone), action = ::banThisSB))
            if (state.isLoaded) {
                add(OptionMenuData(getString(R.string.menu_search_post), action = { searchAuthorTopics(false) }))
                add(OptionMenuData(getString(R.string.menu_search_reply), action = { searchAuthorTopics(true) }))
            }
            if (state.canModifyAvatar) add(OptionMenuData("修改头像", action = ::startModifyAvatar))
            add(OptionMenuData(getString(R.string.menu_open_by_browser), action = { FunctionUtils.openUrlByDefaultBrowser(this@ProfileActivity, getUrl()) }))
            add(OptionMenuData(getString(R.string.menu_copy_url), action = { FunctionUtils.copyToClipboard(this@ProfileActivity, getUrl()) }))
            add(OptionMenuData(getString(R.string.refresh), action = { refresh() }))
        }
        return TopAppBarData(title = barTitle).apply {
            navigationIcon = TopAppBarNavigationIcon.Back
            showNavigationIcon = true
            navigationIconAction = { onBackPressedDispatcher.onBackPressed() }
            optionMenuData = options
        }
    }

    private fun refresh(force: Boolean = true) {
        if (!hostBound || !isAlive) return
        profileHandler.removeCallbacks(reloadRunnable)
        forceRefresh = forceRefresh || force
        if (!hostActive) return
        val accounts = profileAccounts ?: return
        if (!forceRefresh && renderedProfileVersion != 0L && hasCurrentProfile()) {
            val uid = accounts.getOwnedUid(params)
            if (uid != null && uid == profileData?.uid && renderedProfileVersion == profileCache.ownedVersion(uid, accounts.getOwnedIdentity(uid))) {
                syncProfileMenuState()
                return
            }
        }
        dismissAiSummary()
        retireProfileRequest()
        clearProfileData()
        if (!accounts.isReady) return

        val owner = profileCache.login
        val self = accounts.isSelfTarget(params)
        val refreshRequested = forceRefresh
        if (refreshRequested && self) profileCache.invalidate(owner)
        forceRefresh = false
        profileOwner = ProfileActionOwner.capture(accounts.currentUser)
        dataGeneration = profileCache.generation()

        val ownedUid = accounts.getOwnedUid(params)
        val ownedIdentity = accounts.getOwnedIdentity(ownedUid)
        if (ownedUid != null) {
            if (refreshRequested && !self) profileCache.invalidateOwned(ownedUid, ownedIdentity)
            val cached = if (self && owner != null) profileCache.get(owner, owner.uid) else profileCache.getOwned(ownedUid, ownedIdentity)
            if (cached != null) { applyProfileData(cached); return }
        }
        if (params.isNullOrEmpty()) return
        val request = if (ownedUid != null && !self) profileCache.beginOwnedRequest(params, ownedUid, ownedIdentity) else profileCache.beginRequest(params, self)
        activeRequest = request
        if (ownedUid != null && !refreshRequested) {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            accounts.restorePersistent(ownedUid, ownedIdentity) { _ ->
                if (!isCurrentProfileRequest(request)) return@restorePersistent
                val latest = profileCache.getOwned(ownedUid, ownedIdentity)
                if (latest != null) { finishProfileRequest(request); applyProfileData(latest) }
                else startProfileNetworkRequest(request)
            }
        } else {
            startProfileNetworkRequest(request)
        }
    }

    private fun startProfileNetworkRequest(request: ProfileDataCache.Request) {
        if (!isCurrentProfileRequest(request)) return
        uiState = uiState.copy(isLoading = true, errorMessage = null)
        val callback = object : OnHttpCallBack<ProfileData> {
            override fun onSuccess(data: ProfileData) = onProfileLoaded(request, data)
            override fun onError(text: String?) = onProfileLoadError(request, text)
            override fun onError(msg: String?, t: Throwable?) = onProfileLoadError(request, msg)
        }
        if (request.isSelfRequest && request.login == null) {
            val held = profileAccounts?.getHeldUser(request.targetUid)
            if (held == null) { onProfileLoadError(request, getString(R.string.network_error)); return }
            ownedTask = ProfileOwnedTask(callback).also { it.execute(Utils.getNGAHost(), held.userId, held.cid) }
        } else {
            loadTask = JsonProfileLoadTask(callback, true).also { it.execute(params) }
        }
    }

    private fun retireProfileRequest() {
        val request = activeRequest
        activeRequest = null
        profileCache.retire(request)
        loadTask?.also { loadTask = null; it.cancel() }
        ownedTask?.also { ownedTask = null; it.cancel() }
        if (uiState.isLoading) uiState = uiState.copy(isLoading = false)
    }

    private fun clearProfileData() {
        profileData = null; profileOwner = null; dataGeneration = -1L; renderedProfileVersion = 0L; blacklistTarget = null
        uiState = ClassicProfileUiState()
        syncProfileMenuState()
    }

    private fun syncProfileMenuState() {
        val loaded = hasCurrentProfile()
        val self = isCurrentProfile()
        blacklistTarget = null
        var banVisible = false
        var isBanned = false
        val profile = profileData
        if (loaded && profile != null) {
            val um = UserManagerImpl.getInstance()
            val ban = um.checkBlackList(profile.uid)
            val visible = BlacklistPolicy.canToggle(profile.uid, um.userId, ban)
            if (visible) { blacklistTarget = profile.uid; blacklistWasBlocked = ban }
            banVisible = visible
            isBanned = ban
        }
        uiState = uiState.copy(
            isLoaded = loaded,
            isSelf = self,
            canSendMessage = loaded && !self,
            canModifyAvatar = self,
            canToggleBlacklist = banVisible,
            isBlacklisted = isBanned,
        )
    }

    private fun onProfileAccountChanged() {
        if (!hostBound || isDestroyed) return
        profileHandler.removeCallbacks(reloadRunnable)
        dismissAiSummary()
        retireProfileRequest()
        clearProfileData()
        if (hostActive) profileHandler.post(reloadRunnable)
    }

    override fun onStart() {
        super.onStart()
        if (hostBound && !hostActive) { hostActive = true; refresh(false) }
    }

    override fun onResume() { super.onResume(); if (hostBound) syncProfileMenuState() }
    override fun onPause() { dismissAiSummary(); super.onPause() }

    override fun onStop() {
        hostActive = false
        profileHandler.removeCallbacks(reloadRunnable)
        retireProfileRequest()
        super.onStop()
    }

    override fun onDestroy() {
        dismissAiSummary()
        hostActive = false
        profileHandler.removeCallbacks(reloadRunnable)
        retireProfileRequest()
        profileAccounts?.removeListener(accountChangedListener)
        hostBound = false
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_CACHE_INSTANCE, profileCache.processInstanceId)
        outState.putLong(STATE_SIGNATURE_EDIT, signatureEditGeneration)
        super.onSaveInstanceState(outState)
    }

    protected fun getUrl(): String =
        "http://bbs.ngacn.cc/nuke.php?func=ucp&${params ?: profileData?.uid?.let { "uid=$it" }.orEmpty()}"

    fun startChangeSignActivity() {
        if (!isCurrentProfile()) return
        val profile = profileData ?: return
        val intent = Intent(this, PhoneConfiguration.getInstance().signPostActivityClass).putExtra("prefix", profile.sign)
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_CODE_CHANGE_SIGN)
    }

    private fun openAvatarDialog() {
        val profile = currentProfileOrNull() ?: return
        val bundle = Bundle().apply {
            putString("name", profile.userName)
            putString("url", FunctionUtils.parseAvatarUrl(profile.avatarUrl))
        }
        BaseDialogFragment.show(supportFragmentManager, bundle, AvatarDialogFragment::class.java)
    }

    private fun openAdminForum(fid: String) {
        if (hasCurrentProfile() && fid.isNotBlank()) {
            startActivity(Intent(this, TopicListActivity::class.java).setData(Uri.parse("http://nga.178.com/thread.php?fid=$fid")))
        }
    }

    fun banThisSB() {
        val profile = currentProfileOrNull() ?: return
        val um = UserManagerImpl.getInstance()
        val uid = blacklistTarget
        blacklistTarget = null
        if (uid == null || uid != profile.uid || um.checkBlackList(uid) != blacklistWasBlocked) {
            syncProfileMenuState()
            return
        }
        if (blacklistWasBlocked) {
            um.removeFromBlackList(uid)
            if (!um.checkBlackList(uid)) ToastUtils.success(R.string.remove_from_blacklist_success)
        } else if (BlacklistPolicy.canAdd(uid, um.userId)) {
            um.addToBlackList(profile.userName, uid)
            if (um.checkBlackList(uid)) ToastUtils.success(R.string.add_to_blacklist_success)
        }
        syncProfileMenuState()
    }

    private fun currentProfileOrNull(): ProfileData? = profileData?.takeIf { hasCurrentProfile() }

    private fun hasCurrentProfile(): Boolean {
        val accounts = profileAccounts ?: return false
        return profileData != null && profileOwner != null && isAlive && accounts.isReady &&
            dataGeneration == profileCache.generation() && profileOwner!!.sameSession(accounts.currentUser)
    }

    private fun isCurrentProfile(): Boolean =
        hasCurrentProfile() && BlacklistPolicy.isSelf(profileData?.uid, UserManagerImpl.getInstance().userId)

    private fun startModifyAvatar() {
        if (isCurrentProfile()) AvatarChangeFlow.start(this, profileDataRefreshAfterEdit())
    }

    private fun sendShortMessage() {
        if (isCurrentProfile()) return
        val profile = currentProfileOrNull() ?: return
        AppRouter.build(ARouterConstants.ACTIVITY_MESSAGE_POST)
            .withString("to", profile.userName)
            .withString(ParamKey.KEY_ACTION, "new")
            .withString("messagemode", "yes")
            .navigation(this)
    }

    private fun searchAuthorTopics(searchReply: Boolean) {
        val profile = currentProfileOrNull() ?: return
        val authorId = profile.uid?.toIntOrNull() ?: return
        startActivity(Intent(this, PhoneConfiguration.getInstance().topicActivityClass).apply {
            putExtra(ParamKey.KEY_AUTHOR_ID, authorId)
            putExtra(ParamKey.KEY_AUTHOR, profile.userName)
            if (searchReply) putExtra(ParamKey.KEY_SEARCH_POST, 1)
        })
    }

    private fun showAiSummary() {
        val profile = profileData ?: return
        if (!isAlive) return
        dismissAiSummary()
        aiSummaryDialog = AiSummaryDialog.showProfile(this, profile.uid, profile.userName) {
            if (profileData == null || !isAlive) null else "profile:${profileData?.uid}"
        }
    }

    private fun dismissAiSummary() { aiSummaryDialog?.dismiss(); aiSummaryDialog = null }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int) {
        if (requestCode == REQUEST_CODE_CHANGE_SIGN) {
            signatureEditGeneration = if (isCurrentProfile()) dataGeneration else -1L
        }
        super.startActivityForResult(intent, requestCode)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CODE_CHANGE_SIGN) {
            val editGeneration = signatureEditGeneration
            signatureEditGeneration = -1L
            if (resultCode == Activity.RESULT_OK && isSameLoginGeneration(editGeneration)) {
                invalidateProfileDataAndRefresh()
            }
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun isSameLoginGeneration(generation: Long): Boolean {
        val accounts = profileAccounts ?: return false
        return accounts.isReady && profileCache.isSameLoginGeneration(generation) && accounts.isSelfTarget(params)
    }

    internal fun profileDataRefreshAfterEdit(): Runnable {
        val generation = if (isCurrentProfile()) dataGeneration else -1L
        val owner = profileOwner
        var completed = false
        return Runnable {
            if (completed) return@Runnable
            completed = true
            val accounts = profileAccounts
            if (owner != null && accounts != null && isSameLoginGeneration(generation) && owner.sameSession(accounts.currentUser)) {
                invalidateProfileDataAndRefresh()
            }
        }
    }

    fun invalidateProfileDataAndRefresh() {
        val accounts = profileAccounts ?: return
        if (!hostBound || !isAlive || !accounts.isSelfTarget(params)) return
        profileCache.invalidate(profileCache.login)
        retireProfileRequest()
        clearProfileData()
        refresh(false)
    }

    private fun isCurrentProfileRequest(request: ProfileDataCache.Request?): Boolean {
        val accounts = profileAccounts ?: return false
        return request != null && request === activeRequest && hostActive && isAlive &&
            accounts.isReady && profileCache.isCurrent(request)
    }

    private fun onProfileLoaded(request: ProfileDataCache.Request?, data: ProfileData?) {
        if (!isCurrentProfileRequest(request) || request == null) return
        if (data == null || !profileCache.accepts(request, data.uid) || data.userName.isNullOrBlank()) {
            onProfileLoadError(request, getString(R.string.network_error))
            return
        }
        if (request.isSelfRequest && !profileCache.put(request, data)) {
            val newest = profileCache.getOwned(request.targetUid, request.identity)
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
        val message = text?.takeIf(String::isNotBlank) ?: getString(R.string.network_error)
        uiState = uiState.copy(isLoading = false, errorMessage = message)
        ActivityUtils.showToast(message)
    }

    private fun finishProfileRequest(request: ProfileDataCache.Request?) {
        if (request !== activeRequest) return
        activeRequest = null; loadTask = null; ownedTask = null
        profileCache.retire(request)
        if (uiState.isLoading) uiState = uiState.copy(isLoading = false)
    }

    private fun applyProfileData(data: ProfileData?) {
        val accounts = profileAccounts ?: return
        if (data == null || !hostBound || !hostActive || !isAlive || !accounts.isReady || dataGeneration != profileCache.generation()) return
        if (profileData == null || data.uid != profileData?.uid) dismissAiSummary()
        val uid = accounts.getOwnedUid(params)
        renderedProfileVersion = if (uid != null && uid == data.uid) profileCache.ownedVersion(uid, accounts.getOwnedIdentity(uid)) else 0L
        val copied = ProfileDataCache.copy(data) ?: return
        profileData = copied
        val avatarUrl = FunctionUtils.parseAvatarUrl(copied.avatarUrl)
        val copiedUid = copied.uid
        if (!copiedUid.isNullOrEmpty() && !avatarUrl.isNullOrEmpty()) AccountUserManager.setAvatarUrl(copiedUid, avatarUrl)
        uiState = uiState.copy(
            profile = copied,
            avatarUrl = avatarUrl,
            isLoading = false,
            errorMessage = null,
            contentVersion = uiState.contentVersion + 1L,
        )
        syncProfileMenuState()
    }

    private fun createSecondaryOwnedMiuixLoader(ownedUid: String): MiuixMyProfileTaskLoader =
        MiuixMyProfileTaskLoader { _, callback ->
            val accounts = profileAccounts
            val identity = accounts?.getOwnedIdentity(ownedUid)
            val cached = if (identity != null) profileCache.getOwned(ownedUid, identity) else null
            if (cached != null) {
                callback.onSuccess(cached)
                return@MiuixMyProfileTaskLoader MiuixMyProfileCancel {}
            }
            var cancelled = false
            var task: ProfileOwnedTask? = null
            var activeReq: ProfileDataCache.Request? = null
            val startNetwork: () -> Unit = {
                if (!cancelled) {
                    val held = accounts?.getHeldUser(ownedUid)
                    if (held == null) {
                        callback.onError(getString(R.string.network_error))
                    } else {
                        val req = profileCache.beginOwnedRequest("uid=$ownedUid", ownedUid, accounts.getOwnedIdentity(ownedUid))
                        activeReq = req
                        task = ProfileOwnedTask(object : OnHttpCallBack<ProfileData> {
                            override fun onSuccess(data: ProfileData) {
                                if (cancelled) return
                                profileCache.put(req, data)
                                profileCache.retire(req)
                                callback.onSuccess(data)
                            }
                            override fun onError(text: String?) {
                                profileCache.retire(req)
                                if (!cancelled) callback.onError(text)
                            }
                            override fun onError(msg: String?, t: Throwable?) {
                                profileCache.retire(req)
                                if (!cancelled) callback.onError(msg, t)
                            }
                        }).also { it.execute(Utils.getNGAHost(), held.userId, held.cid) }
                    }
                }
            }
            if (accounts != null && identity != null) {
                accounts.restorePersistent(ownedUid, identity) { _ ->
                    if (cancelled) return@restorePersistent
                    val latest = profileCache.getOwned(ownedUid, identity)
                    if (latest != null) callback.onSuccess(latest) else startNetwork()
                }
            } else {
                startNetwork()
            }
            MiuixMyProfileCancel {
                cancelled = true
                task?.cancel()
                profileCache.retire(activeReq)
            }
        }

    override fun isMiuixPage(): Boolean = isMiuixStyle

    companion object {
        private const val STATE_CACHE_INSTANCE = "profile.data.cache.instance"
        private const val STATE_SIGNATURE_EDIT = "profile.data.signature.edit"
        private const val REQUEST_CODE_CHANGE_SIGN = 321

        private fun resolveQuery(intent: Intent?): String? {
            if (intent == null) return null
            if (intent.hasExtra("uid")) return "uid=${intent.getStringExtra("uid")}"
            val userName = intent.getStringExtra("username") ?: return null
            return if (userName.startsWith("UID")) "uid=${userName.substring(3)}" else "username=${StringUtils.encodeUrl(userName, "gbk")}"
        }
    }
}

@Composable
private fun MiuixSelfProfilePage(onBack: () -> Unit, onLogin: () -> Unit) {
    val accountState by AccountUserManager.accountState.collectAsState()
    val pageTitle = accountState.activeUser?.nickName?.takeIf(String::isNotBlank) ?: "个人资料"
    MiuixPage(title = pageTitle, navIcon = MiuixNavIcon.Back, onNavigationClick = onBack, captureContentForBlur = false) { page ->
        val bottomPadding = maxOf(page.padding.calculateBottomPadding(), WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        CompositionLocalProvider(LocalMiuixHomeContentTopPadding provides page.padding.calculateTopPadding()) {
            MiuixMyProfileScreen(
                modifier = page.scrollModifier,
                onLogin = onLogin,
                active = true,
                contentBottomPadding = bottomPadding,
                profileTarget = null,
                showAccountMenu = false,
            )
        }
    }
}
