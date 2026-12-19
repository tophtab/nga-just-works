package sp.phone.task

import com.alibaba.fastjson2.JSONObject
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.base.util.ContextUtils
import gov.anzong.androidnga.common.PreferenceKey
import gov.anzong.androidnga.http.OnHttpCallBack
import sp.phone.http.bean.AdminForumsData
import sp.phone.http.bean.ProfileData
import sp.phone.http.bean.ReputationData
import sp.phone.profile.ProfileEnvelopeParser
import sp.phone.util.ActivityUtils
import sp.phone.util.StringUtils

open class JsonProfileLoadTask(
    private val mCallback: OnHttpCallBack<ProfileData>,
    private val mQuiet: Boolean,
    private val mTransport: Transport,
) {
    fun interface CancelHandle {
        fun cancel()
    }

    fun interface Transport {
        fun get(
            url: String,
            headers: Map<String, String>,
            onSuccess: TaskCoroutineBridge.StringCallback,
            onError: TaskCoroutineBridge.ErrorCallback,
        ): CancelHandle?
    }

    private var mErrorMsg: String? = null
    private var mActiveRequest: CancelHandle? = null
    private var mCancelled = false

    @JvmOverloads
    constructor(callback: OnHttpCallBack<ProfileData>, quiet: Boolean = false) : this(
        callback,
        quiet,
        Transport { url, headers, onSuccess, onError ->
            val job = TaskCoroutineBridge.getStringWithHeaders(url, headers, onSuccess, onError)
            CancelHandle { job.cancel(null) }
        },
    )

    @JvmOverloads
    fun execute(url: String?, host: String? = Utils.getNGAHost()) {
        mCancelled = false
        val headers = HashMap<String, String>()
        headers["Referer"] = "${host}nuke.php?func=ucp&lite=jsx&$url"
        val requestUrl = "${host}nuke.php?__lib=ucp&__act=get&lite=js&noprefix&$url"
        mActiveRequest = mTransport.get(
            requestUrl,
            headers,
            TaskCoroutineBridge.StringCallback { raw ->
                if (mCancelled) return@StringCallback
                try {
                    val data = parseJsonPage(raw)
                    if (mCancelled) return@StringCallback
                    if (!mQuiet) ActivityUtils.getInstance().dismiss()
                    mActiveRequest = null
                    mCallback.onSuccess(data)
                } catch (throwable: Throwable) {
                    if (mCancelled) return@StringCallback
                    if (!mQuiet) ActivityUtils.getInstance().dismiss()
                    mActiveRequest = null
                    mCallback.onError(if (StringUtils.isEmpty(mErrorMsg)) throwable.message else mErrorMsg)
                }
            },
            TaskCoroutineBridge.ErrorCallback { throwable ->
                if (mCancelled) return@ErrorCallback
                if (!mQuiet) ActivityUtils.getInstance().dismiss()
                mActiveRequest = null
                mCallback.onError(if (StringUtils.isEmpty(mErrorMsg)) throwable.message else mErrorMsg)
            },
        )
    }

    fun cancel() {
        mCancelled = true
        val handle = mActiveRequest
        if (handle != null) {
            mActiveRequest = null
            handle.cancel()
        }
    }

    private fun parseJsonPage(js: String?): ProfileData {
        if (StringUtils.isEmpty(js)) {
            mErrorMsg = ContextUtils.getString(R.string.network_error)
            throw IllegalStateException()
        }
        var obj = ProfileEnvelopeParser.parse(js)
        if (obj != null && obj.containsKey("data")) {
            var dataObj = obj.getJSONObject("data")
            try {
                val ret = ProfileData()
                dataObj = dataObj.getJSONObject("0")
                buildBasicInfo(ret, dataObj)
                buildReputation(ret, dataObj.getJSONObject("reputation"))
                buildAdminForums(ret, dataObj.getJSONObject("adminForums"))
                return ret
            } catch (_: Exception) {
                // A failed profile parse must not expose the raw profile in logs.
            }
        }
        obj = obj?.getJSONObject("error")
        mErrorMsg = if (obj == null) "二哥玩坏了或者你需要重新登录" else obj.getString("0")
        throw IllegalStateException()
    }

    private fun buildAdminForums(ret: ProfileData, obj: JSONObject?) {
        if (obj != null) {
            val entryList = ArrayList<AdminForumsData>()
            for (key in obj.keys) {
                entryList.add(AdminForumsData(key, obj.getString(key)))
            }
            ret.adminForums = entryList
        }
    }

    private fun buildReputation(ret: ProfileData, obj: JSONObject?) {
        if (obj != null) {
            val entryList = ArrayList<ReputationData>()
            for (i in 0 until obj.size) {
                val subObj = obj.getJSONObject(i.toString())
                if (subObj != null) {
                    entryList.add(ReputationData(subObj.getString("0"), subObj.getString("1")))
                }
            }
            ret.reputationEntryList = entryList
        }
    }

    private fun buildBasicInfo(ret: ProfileData, obj: JSONObject) {
        val defaultValue = "N/A"

        val money = obj.getString("money")
        ret.money = if (StringUtils.isEmpty(money)) "0" else money

        val frame = obj.getString("fame")
        ret.frame = if (StringUtils.isEmpty(frame)) defaultValue else frame

        val posts = obj.getString("posts")
        ret.postCount = if (StringUtils.isEmpty(posts)) defaultValue else posts

        val email = obj.getString("email")
        ret.emailAddress = if (StringUtils.isEmpty(email)) defaultValue else email

        val phone = obj.getString("phone")
        ret.phoneNumber = if (StringUtils.isEmpty(phone)) defaultValue else phone

        val userName = obj.getString("username")
        ret.userName = if (StringUtils.isEmpty(userName)) defaultValue else userName

        val uid = obj.getString("uid")
        ret.uid = if (StringUtils.isEmpty(uid)) defaultValue else uid

        val group = obj.getString("group")
        ret.memberGroup = if (StringUtils.isEmpty(group)) defaultValue else group

        ret.ipLoc = obj.getString("ipLoc")

        val verified = obj.getString("verified")
        if (!StringUtils.isEmpty(verified)) {
            val state = verified.toInt()
            if (state == -1) {
                ret.isNuked = true
            } else if (state < -1) {
                ret.isMuted = true
            }
        }
        if (!ret.isNuked) {
            val buffObj = obj.getJSONObject("buffs")
            val muteTime = obj.getString("muteTime")
            if (buffObj != null && buffObj.containsKey("0")) {
                ret.mutedTime = buffObj.getString("0")
                ret.isMuted = true
            } else if (!StringUtils.isEmpty(muteTime) && "0" != muteTime) {
                ret.isMuted = true
                ret.mutedTime = "禁言至: " + StringUtils.timeStamp2Date1(muteTime)
            }
        }
        val regdate = obj.getString("regdate")
        ret.registerDate = if (StringUtils.isEmpty(regdate)) defaultValue else StringUtils.timeStamp2Date1(regdate)

        val sign = obj.getString("sign")
        ret.sign = if (StringUtils.isEmpty(sign)) "无签名" else sign

        ret.avatarUrl = obj.getString(PreferenceKey.PREFERENCE_AVATAR)
    }
}
