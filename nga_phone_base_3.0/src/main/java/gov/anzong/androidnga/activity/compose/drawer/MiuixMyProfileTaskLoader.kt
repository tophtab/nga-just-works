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
        startTask("uid=$uid", object : OnHttpCallBack<ProfileData> {
            override fun onSuccess(data: ProfileData) {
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
                    // The legacy parser also reports structured profile flags here (for
                    // example a client skin). Do not label arbitrary flags as a mute or
                    // expose their raw JSON in this new summary page.
                    data.isMuted && data.mutedTime?.trimStart()?.firstOrNull() in listOf('{', '[') ->
                        "其他账号标记"
                    data.isMuted -> listOfNotNull("已禁言", data.mutedTime?.takeIf(String::isNotBlank)).joinToString(" · ")
                    else -> "正常"
                }
                callback(MiuixMyProfileDetails(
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
                ))
            }
            override fun onError(text: String?) = callback(null)
            override fun onError(msg: String?, t: Throwable?) = callback(null)
        })
}

/** Copy mutable account fields on every notification, including in-place List/User re-emissions. */
internal fun User.toMiuixProfileOwner() = MiuixMyProfileOwner.create(userId, nickName, avatarUrl, cid)
