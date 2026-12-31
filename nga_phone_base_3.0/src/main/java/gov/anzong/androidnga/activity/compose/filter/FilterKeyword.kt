package gov.anzong.androidnga.activity.compose.filter

import com.alibaba.fastjson2.annotation.JSONField
import gov.anzong.androidnga.common.base.JavaBean
import java.util.regex.Pattern

class FilterKeyword() : JavaBean {

    var keyword: String? = null

    @Transient
    @Volatile
    @field:JSONField(serialize = false, deserialize = false)
    private var mPattern: Pattern? = null

    @field:JSONField(name = "enabled")
    @get:JSONField(name = "enabled")
    @set:JSONField(name = "enabled")
    var isEnabled: Boolean = false

    override fun equals(other: Any?): Boolean {
        return other is FilterKeyword && other.keyword == keyword
    }

    override fun hashCode(): Int {
        return keyword?.hashCode() ?: 0
    }

    fun match(content: String): Boolean {
        val kw = keyword ?: return false
        val pattern = mPattern ?: Pattern.compile(kw).also { mPattern = it }
        return pattern.matcher(content).find()
    }

    override fun toString(): String {
        return keyword.orEmpty()
    }

    companion object {
        // Keep a single no-arg JVM constructor so legacy FastJSON 1 deserializers
        // resolve FilterKeyword() without requiring kotlin-reflect.
        operator fun invoke(keyword: String?): FilterKeyword = FilterKeyword().apply {
            this.keyword = keyword
        }
    }
}
