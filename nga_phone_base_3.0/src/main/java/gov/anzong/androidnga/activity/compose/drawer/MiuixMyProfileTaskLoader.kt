package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.common.User
import sp.phone.http.bean.ProfileData
import sp.phone.task.JsonProfileLoadTask

/** Read-only adapter: retain the established endpoint, parser, cookies and ProfileData DTO. */
internal class MiuixMyProfileTaskLoader(
    private val cache: MiuixMyProfileCache? = null,
    private val readOwner: () -> MiuixMyProfileOwner? = MiuixMyProfileAccountCache::currentOwner,
    private val startTask: (String, OnHttpCallBack<ProfileData>) -> MiuixMyProfileCancel = { query, callback ->
        val task = JsonProfileLoadTask(callback, true)
        task.execute(query)
        MiuixMyProfileCancel(task::cancel)
    },
) : MiuixMyProfileLoader {
    // Preserve the existing Java and Kotlin injected-task constructor.
    constructor(startTask: (String, OnHttpCallBack<ProfileData>) -> MiuixMyProfileCancel) :
        this(null, MiuixMyProfileAccountCache::currentOwner, startTask)

    // The controller opts in only for target == null; public/other-profile query loads never cache.
    override fun selfProfileCache(): MiuixMyProfileCache = cache ?: MiuixMyProfileAccountCache.shared()

    override fun memoryOwned(owner: MiuixMyProfileOwner): MiuixMyProfileDetails? =
        if (cache == null) MiuixMyProfileAccountCache.memoryOwned(owner)?.let(::map) else null

    override fun loadOwned(
        owner: MiuixMyProfileOwner,
        onNetworkStart: () -> Boolean,
        callback: (MiuixMyProfileDetails?) -> Unit,
    ): MiuixMyProfileCancel {
        if (!owner.authenticated || !owner.sameSession(readOwner())) {
            callback(null)
            return MiuixMyProfileCancel {}
        }
        if (cache != null) {
            if (!onNetworkStart()) return MiuixMyProfileCancel {}
            return load(owner.uid) { details ->
                callback(details?.takeIf { it.uid == owner.uid && owner.sameSession(readOwner()) })
            }
        }
        var cancelled = false
        var pending: MiuixMyProfileCancel? = null
        val request = MiuixMyProfileAccountCache.persistRequest()
        val restore = MiuixMyProfileAccountCache.restorePersistent(owner) { cached ->
            if (!cancelled && owner.sameSession(readOwner())) {
                if (cached != null) {
                    callback(map(cached))
                } else if (request != null && sp.phone.profile.ProfileDataCache.getInstance().isCurrent(request)) {
                    if (!onNetworkStart() || cancelled) return@restorePersistent
                    if (!owner.sameSession(readOwner()) || !sp.phone.profile.ProfileDataCache.getInstance().isCurrent(request)) {
                        callback(null)
                        return@restorePersistent
                    }
                    pending = startTask("uid=${owner.uid}", object : OnHttpCallBack<ProfileData> {
                        override fun onSuccess(data: ProfileData) {
                            if (!cancelled && data.uid == owner.uid && owner.sameSession(readOwner())) {
                                val accepted = MiuixMyProfileAccountCache.persist(request, data)
                                callback(if (accepted) map(data) else null)
                            }
                        }
                        override fun onError(text: String?) { if (!cancelled) callback(null) }
                        override fun onError(msg: String?, t: Throwable?) { if (!cancelled) callback(null) }
                    })
                } else {
                    callback(null)
                }
            } else if (!cancelled) {
                callback(null)
            }
        }
        return MiuixMyProfileCancel { cancelled = true; restore.cancel(); pending?.cancel() }
    }

    override fun load(uid: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel =
        loadQuery("uid=$uid", callback)

    /** Reuses the legacy task's caller-supplied uid= or username= query verbatim. */
    override fun loadQuery(query: String, callback: (MiuixMyProfileDetails?) -> Unit): MiuixMyProfileCancel =
        startTask(query, object : OnHttpCallBack<ProfileData> {
            override fun onSuccess(data: ProfileData) = callback(map(data))
            override fun onError(text: String?) = callback(null)
            override fun onError(msg: String?, t: Throwable?) = callback(null)
        })

    companion object {
        fun map(data: ProfileData): MiuixMyProfileDetails {
            fun String?.readable(fallback: String = "暂无资料") =
                this?.takeIf { it.isNotBlank() && it != "N/A" } ?: fallback
            val fame = data.frame?.toBigDecimalOrNull()?.movePointLeft(1)?.stripTrailingZeros()?.toPlainString()
                ?: data.frame.readable()
            val mutedTime = data.mutedTime?.takeIf {
                data.isMuted && !data.isNuked && it.isNotBlank() && it != "N/A" &&
                    it.trimStart().firstOrNull() !in listOf('{', '[')
            }
            val status = when {
                data.isNuked -> "已封禁"
                data.isMuted && data.mutedTime?.trimStart()?.firstOrNull() in listOf('{', '[') -> "其他账号标记"
                data.isMuted -> listOfNotNull("已禁言", data.mutedTime?.takeIf(String::isNotBlank)).joinToString(" · ")
                else -> "正常"
            }
            return MiuixMyProfileDetails(
                uid = data.uid.orEmpty(), name = data.userName.readable("UID ${data.uid}"), avatarUrl = data.avatarUrl,
                group = data.memberGroup.readable(), postCount = data.postCount.readable(),
                registeredAt = data.registerDate.readable(), fame = fame,
                status = status, signature = data.sign.orEmpty(), ipLocation = data.ipLoc,
                email = data.emailAddress.readable(), phone = data.phoneNumber.readable(),
                money = data.money ?: "0", mutedTime = mutedTime,
                adminForums = java.util.Collections.unmodifiableList(data.adminForums.orEmpty().map {
                    MiuixMyProfileAdminForum(it.fid.orEmpty(), it.forumName.readable("未命名板块"))
                }),
                reputations = java.util.Collections.unmodifiableList(data.reputationEntryList.orEmpty().map {
                    MiuixMyProfileReputation(it.name.readable("声望"), it.data.readable())
                }),
            )
        }
    }
}

/** Copy mutable account fields on every notification, including in-place List/User re-emissions. */
internal fun User.toMiuixProfileOwner() = MiuixMyProfileOwner.create(userId, nickName, avatarUrl, cid)
