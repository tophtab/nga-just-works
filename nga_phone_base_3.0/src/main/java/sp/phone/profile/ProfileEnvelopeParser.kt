package sp.phone.profile

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject

/** The established JSON wrapper repairs for the manual USER.PROFILE reader. */
object ProfileEnvelopeParser {

    private val CONTENT_PLUS_REGEX = Regex("\"content\":\\+(\\d+),")
    private val SUBJECT_PLUS_REGEX = Regex("\"subject\":\\+(\\d+),")

    class NonProfileResponseException internal constructor() :
        IllegalArgumentException("Expected USER.PROFILE envelope")

    @JvmStatic
    fun parse(source: String?): JSONObject? {
        if (source == null) {
            return null
        }
        var json = source.replace("window.script_muti_get_var_store=", "")
        if (json.contains("/*error fill content")) {
            json = json.substring(0, json.indexOf("/*error fill content"))
                .replace(CONTENT_PLUS_REGEX, "\"content\":\"+$1\",")
        }
        json = json.replace(SUBJECT_PLUS_REGEX, "\"subject\":\"+$1\",")
            .replace("/*\$js\$*/", "")
        if (!json.trim().startsWith("{")) {
            throw NonProfileResponseException()
        }
        return JSON.parseObject(json)
    }
}
