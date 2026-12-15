package gov.anzong.androidnga.activity.compose.drawer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import com.justwent.androidnga.bu.UserManager
import androidx.fragment.app.FragmentActivity
import gov.anzong.androidnga.R
import gov.anzong.androidnga.activity.AvatarChangeFlow
import gov.anzong.androidnga.activity.TopicListActivity
import java.lang.ref.WeakReference
import sp.phone.common.PhoneConfiguration
import sp.phone.common.UserManagerImpl
import sp.phone.param.ParamKey
import sp.phone.ui.profile.ProfileActionOrder
import sp.phone.ui.fragment.dialog.AiSummaryDialog
import sp.phone.util.FunctionUtils
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Link
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.MindMap
import top.yukonga.miuix.kmp.icon.extended.Reply
import gov.anzong.androidnga.activity.compose.drawer.MiuixMyProfileActionFence.Action

/** Android routes only. Neither the pure state nor a saved menu closure owns an Activity. */
internal class MiuixMyProfileActions(
    activity: Activity?,
    private val fence: MiuixMyProfileActionFence,
    private val session: MiuixMyProfileSession,
    private var onEntriesChanged: (List<MiuixDrawerEntry>) -> Unit,
    private var onFeedback: (String?) -> Unit,
    private var launchSignature: (MiuixMyProfileActionFence.EditTicket, Intent) -> Unit,
) {
    private val activity = WeakReference(activity)
    private var dialog: AiSummaryDialog? = null
    private var publishedState: MiuixMyProfileState? = null
    private var publishedOwnerKey: Any? = null
    private var publishedLease: MiuixMyProfileActionFence.Lease? = null
    private var publishedBan: Boolean? = null

    fun dismissAi() {
        dialog?.dismiss()
        dialog = null
    }

    fun revoke() {
        // Presentation survives lease rotation. Every retained closure has already become stale
        // through the fence generation; publish() replaces it when the same owner is active.
        dismissAi()
        publishedLease = null
    }

    private fun clearPublishedEntries() {
        publishedState = null
        publishedOwnerKey = null
        publishedLease = null
        publishedBan = null
        onEntriesChanged(emptyList())
    }

    fun dispose() {
        revoke()
        clearPublishedEntries()
        activity.clear()
        launchSignature = { _, _ -> }
        onEntriesChanged = {}
        onFeedback = {}
    }

    private fun host(): Activity? = activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    fun publish() {
        val state = fence.stateSnapshot()
        val ownerKey = state.ownerKey
        if (publishedOwnerKey != null && publishedOwnerKey !== ownerKey) clearPublishedEntries()
        if (state.owner == null || state.target == null && !fence.matchesCurrentOwner(state.owner)) {
            if (publishedOwnerKey != null) clearPublishedEntries()
            return
        }
        val lease = fence.capture() ?: return
        val current = fence.current(lease) ?: return
        val actionUid = if (current.target != null) current.details?.uid.orEmpty() else lease.owner.uid
        val banned = actionUid.isNotEmpty() && UserManagerImpl.getInstance().checkBlackList(actionUid)
        if (publishedState === current && publishedLease?.let(fence::current) != null && publishedBan == banned) return
        publishedState = current
        publishedOwnerKey = current.ownerKey
        publishedLease = lease
        publishedBan = banned
        val context = host() ?: return
        val available = MiuixMyProfileActionFence.selection(current, banned).filterNot { it == Action.SIGNATURE }
        val entries = ProfileActionOrder.ordered(available, current.target == null) { it.name }.map { action ->
            val title = when (action) {
                Action.AI -> context.getString(R.string.ai_summary_profile_title)
                Action.MESSAGE -> context.getString(R.string.menu_send_msg)
                Action.BLACKLIST -> context.getString(if (banned) R.string.cancel_ban_thisone else R.string.ban_thisone)
                Action.TOPICS -> context.getString(R.string.menu_search_post)
                Action.REPLIES -> context.getString(R.string.menu_search_reply)
                Action.AVATAR -> "修改头像"
                Action.BROWSER -> context.getString(R.string.menu_open_by_browser)
                Action.COPY -> context.getString(R.string.menu_copy_url)
                Action.REFRESH -> "刷新个人资料"
                Action.SIGNATURE -> "更改签名"
            }
            val icon = when (action) {
                Action.AI -> MiuixIcons.MindMap
                Action.MESSAGE -> MiuixIcons.Contacts
                Action.REFRESH -> MiuixIcons.Refresh
                Action.TOPICS -> MiuixIcons.Community
                Action.REPLIES -> MiuixIcons.Reply
                Action.AVATAR -> MiuixIcons.Contacts
                Action.BROWSER -> MiuixIcons.Link
                Action.COPY -> MiuixIcons.Copy
                else -> MiuixIcons.Info
            }
            MiuixDrawerEntry(title = title, icon = icon, onClick = fence.guard(lease, action, banned) {
                dispatch(lease, action, it)
            })
        }
        onEntriesChanged(entries)
    }

    fun signatureAction(): (() -> Unit)? {
        val lease = fence.capture() ?: return null
        val state = fence.current(lease) ?: return null
        if (Action.SIGNATURE !in MiuixMyProfileActionFence.selection(state)) return null
        return fence.guard(lease, Action.SIGNATURE) { dispatch(lease, Action.SIGNATURE, it) }
    }

    fun adminAction(fid: String): () -> Unit {
        val lease = fence.capture() ?: return {}
        return fence.guard(lease, Action.TOPICS) { state ->
            if (state.details?.adminForums?.any { it.fid == fid } == true) withHost {
                // Same handler and data URI as WebViewClientEx's existing thread.php branch.
                startActivity(Intent(this, TopicListActivity::class.java).setData(
                    Uri.parse("http://nga.178.com/thread.php?fid=$fid")))
            }
        }
    }

    fun retry(): () -> Unit {
        val lease = fence.capture() ?: return {}
        return fence.guard(lease, Action.REFRESH) { refresh() }
    }

    private fun withHost(block: Activity.() -> Unit) {
        val host = host() ?: return
        try { host.block() } catch (_: android.content.ActivityNotFoundException) {
            onFeedback("无法打开目标页面，可重试或复制地址后打开。")
        } catch (_: SecurityException) {
            onFeedback("系统未允许打开目标页面。")
        }
    }

    private fun refresh() {
        fence.revoke()
        onFeedback(null)
        session.refresh()
    }

    private fun dispatch(lease: MiuixMyProfileActionFence.Lease, action: Action, state: MiuixMyProfileState) {
        if (action == Action.REFRESH) {
            refresh()
            return
        }
        val details = state.details
        val uid = if (state.target != null) details?.uid ?: return else lease.owner.uid
        val url = "http://bbs.ngacn.cc/nuke.php?func=ucp&uid=$uid"
        when (action) {
            Action.REFRESH -> Unit // Handled before requiring a resolved target UID.
            Action.MESSAGE -> if (details != null) withHost {
                com.alibaba.android.arouter.launcher.ARouter.getInstance()
                    .build(gov.anzong.androidnga.arouter.ARouterConstants.ACTIVITY_MESSAGE_POST)
                    .withString("to", details.name).withString(ParamKey.KEY_ACTION, "new")
                    .withString("messagemode", "yes").navigation(this)
            }
            Action.COPY -> withHost { FunctionUtils.copyToClipboard(this, url) }
            Action.BROWSER -> withHost { FunctionUtils.openUrlByDefaultBrowser(this, url) }
            Action.TOPICS, Action.REPLIES -> if (details != null) withHost {
                startActivity(Intent(this, PhoneConfiguration.getInstance().topicActivityClass).apply {
                    putExtra(ParamKey.KEY_AUTHOR_ID, uid.toInt())
                    putExtra(ParamKey.KEY_AUTHOR, details.name)
                    if (action == Action.REPLIES) putExtra(ParamKey.KEY_SEARCH_POST, 1)
                })
            }
            Action.BLACKLIST -> if (details != null) {
                if (host() == null || publishedLease !== lease || publishedState !== state) return
                val manager = UserManagerImpl.getInstance()
                // A changed record invalidates the displayed action. Never toggle in the opposite direction.
                val banned = manager.checkBlackList(uid)
                if (banned == publishedBan) {
                    if (banned) manager.removeFromBlackList(uid) else manager.addToBlackList(details.name, uid)
                    if (manager.checkBlackList(uid) != banned) {
                        onFeedback(if (banned) "已取消屏蔽此人" else "已屏蔽此人")
                    }
                }
                fence.revoke()
                publish() // Dynamic title must change without a second profile request.
            }
            Action.AI -> if (details != null) withHost {
                dialog?.dismiss()
                dialog = AiSummaryDialog.showProfile(this, uid, details.name) {
                    if (host() != null && fence.current(lease)?.details?.uid == uid) "profile:$uid" else null
                }
            }
            Action.SIGNATURE -> if (details != null) withHost {
                val ticket = fence.beginEdit(lease, action) ?: return@withHost
                val intent = Intent().apply {
                    putExtra("prefix", details.signature)
                    setClass(this@withHost, PhoneConfiguration.getInstance().signPostActivityClass)
                }
                launchSignature(ticket, intent)
            }
            Action.AVATAR -> if (details != null) withHost {
                val hostActivity = this as? FragmentActivity ?: return@withHost
                val ticket = fence.beginEdit(lease, action) ?: return@withHost
                AvatarChangeFlow.start(hostActivity) {
                    (host() as? FragmentActivity)?.runOnUiThread {
                        if (host() != null && fence.acceptsAvatarCompletion(ticket)) {
                            fence.revoke()
                            session.refreshAfterEdit()
                        }
                    }
                }
            }
        }
    }

    fun cacheAvatar() {
        if (fence.stateSnapshot().target != null) return
        val lease = fence.capture() ?: return
        val state = fence.current(lease)?.takeUnless { it.loading } ?: return
        val url = FunctionUtils.parseAvatarUrl(state.details?.avatarUrl)?.takeIf(String::isNotBlank) ?: return
        val users = UserManager.getUserListLiveData().value.orEmpty()
        val user = MiuixMyProfileOwner.selected(users, UserManager.getActiveIndexLiveData().value) ?: return
        if (!lease.owner.sameSession(user.toMiuixProfileOwner()) || user.avatarUrl == url) return
        UserManager.setAvatarUrl(lease.owner.uid, url)
        UserManager.getUserListLiveData().value = UserManager.getUserList().toList()
    }
}

internal fun Context.miuixProfileActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.miuixProfileActivity()
    else -> null
}
