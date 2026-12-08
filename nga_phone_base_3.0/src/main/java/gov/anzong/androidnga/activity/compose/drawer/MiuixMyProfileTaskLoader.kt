package gov.anzong.androidnga.activity.compose.drawer

import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.common.User
import sp.phone.http.bean.ProfileData
import sp.phone.task.JsonProfileLoadTask

/** Read-only adapter: retain the established endpoint, parser, cookies and ProfileData DTO. */
internal class MiuixMyProfileTaskLoader(
    private val startTask: (String, OnHttpCallBack<ProfileData>) -> MiuixMyProfileCancel = { query, callback ->
        val task = JsonProfileLoadTask(callback, true)
        task.execute(query)
        MiuixMyProfileCancel(task::cancel)
    },
) : MiuixMyProfileLoader {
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
