package gov.anzong.androidnga.activity

import android.content.Intent
import android.os.Bundle
import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject
import sp.phone.common.UserManagerImpl

/** Compatibility only. Neither URL entry nor an upload chain remains owned by this Activity. */
@Deprecated("Compatibility only")
class AvatarPostActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        if (savedInstanceState != null) {
            finish()
            return
        }
        AvatarChangeFlow.start(
            this,
            Runnable {
                val user = UserManagerImpl.getInstance().activeUser
                if (user != null) {
                    setResult(123, Intent().putExtra("avatar", user.avatarUrl))
                }
            },
            Runnable { finish() },
        )
    }

    companion object {
        // Preserve these decoder seams for the existing regression tests only.
        @JvmStatic
        fun decodeResultData(payload: String, field: String): JSONObject? =
            JSON.parseObject(payload).get(field) as JSONObject?

        @JvmStatic
        fun selectReplyResult(selected: JSONObject?): String? =
            if (selected == null) "发送失败" else selected.getString("0")
    }
}
