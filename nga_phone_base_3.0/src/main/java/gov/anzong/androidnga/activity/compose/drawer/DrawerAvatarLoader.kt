package gov.anzong.androidnga.activity.compose.drawer

import com.justwent.androidnga.bu.UserManager
import kotlinx.coroutines.launch
import sp.phone.task.JsonProfileLoadTask
import sp.phone.task.TaskCoroutineBridge
import sp.phone.util.FunctionUtils

/**
 * Fills in the avatar of logged-in accounts that have none stored.
 *
 * Login stores only uid, cid and nickname; the avatar URL used to be written only when the
 * user opened their own profile page (ProfileActivity.handleAvatar), so a freshly logged-in
 * account showed the default picture in the drawer indefinitely. This runs the same profile
 * request once per account and process, and stores the result through the same
 * UserManager.setAvatarUrl path, which updates the drawer through its StateFlow.
 */
object DrawerAvatarLoader {

    private val requested = HashSet<String>()

    fun loadMissing(excludeUid: String? = null) {
        val users = UserManager.getUserList()
        users.filter { it.userId.isNotEmpty() && it.userId != excludeUid && it.avatarUrl.isNullOrEmpty() }
            .forEach { user ->
                if (!requested.add(user.userId)) return@forEach
                TaskCoroutineBridge.sharedScope.launch {
                    JsonProfileLoadTask().load("uid=${user.userId}")
                        .onSuccess { data ->
                            val url = FunctionUtils.parseAvatarUrl(data.avatarUrl)
                            if (!url.isNullOrEmpty()) {
                                UserManager.setAvatarUrl(user.userId, url)
                            }
                        }
                        .onFailure {
                            // Allow a later retry (e.g. after network recovers) in this process.
                            requested.remove(user.userId)
                        }
                }
            }
    }
}
