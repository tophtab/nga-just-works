package sp.phone.mvp.model.convert

import com.alibaba.fastjson2.JSONFactory
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.JSONReader
import com.alibaba.fastjson2.reader.FieldReader
import com.alibaba.fastjson2.reader.ObjectReader
import com.alibaba.fastjson2.util.Fnv
import sp.phone.http.bean.ThreadRowInfo

/** App-only compatibility state accepted by the original display bean, outside protocol DTOs. */
internal class ReadThreadBeanFallbacks private constructor(
    private val rows: Map<String, ThreadRowInfo>,
    val invalidRows: Set<String>,
) {
    fun row(path: String): ThreadRowInfo = rows[path] ?: ThreadRowInfo()

    internal fun hasRow(path: String): Boolean = path in rows

    companion object {
        // Finite inventory of fields omitted from protocol data. Client/presentation are later
        // overwritten, but their original conversion still runs. Nested bean comments remain
        // unprocessed display fallbacks; literal protocol `comment` is decoded by core instead.
        private val fields = setOf("comments", "hotReplies", "isInBlackList", "_IsInBlackList", "_isInBlackList",
            "formattedHtmlData", "mFormattedHtmlData", "imageUrls", "mImageUrlList", "presentation",
            "fromClientModel", "from_client_model")

        private val threadRowReader: ObjectReader<*> by lazy {
            JSONFactory.getDefaultObjectReaderProvider().getObjectReader(ThreadRowInfo::class.java)
        }

        private val minFieldKeyLength: Int = fields.minOf { name -> name.count { it != '_' && it != '-' } }

        private val fieldHashes: LongArray = fields.mapTo(linkedSetOf()) { Fnv.hashCode64LCase(it) }.toLongArray()

        private fun matchesFieldHash(hash: Long): Boolean {
            for (candidate in fieldHashes) {
                if (candidate == hash) return true
            }
            return false
        }

        private fun resolveFallbackField(reader: ObjectReader<*>, name: String): FieldReader<*>? {
            if (name.length < minFieldKeyLength) return null
            val hash = Fnv.hashCode64LCase(name)
            if (!matchesFieldHash(hash)) return null
            val field = reader.getFieldReader(name) ?: reader.getFieldReaderLCase(hash)
            return field?.takeIf { it.fieldName in fields }
        }

        private fun aliasGroupBit(fieldName: String): Int = when (fieldName) {
            "comments" -> 1 shl 0
            "hotReplies" -> 1 shl 1
            "isInBlackList", "_IsInBlackList", "_isInBlackList" -> 1 shl 2
            "formattedHtmlData", "mFormattedHtmlData" -> 1 shl 3
            "imageUrls", "mImageUrlList" -> 1 shl 4
            "presentation" -> 1 shl 5
            "fromClientModel", "from_client_model" -> 1 shl 6
            else -> 0
        }

        private fun decodeStrictConflict(reader: ObjectReader<*>, source: JSONObject): ThreadRowInfo {
            val ordered = JSONObject(HashMap(source))
            val selected = JSONObject()
            for (name in ordered.keys) {
                val field = resolveFallbackField(reader, name) ?: continue
                if (selected.containsKey(field.fieldName)) {
                    // Preserve earlier alias validation before last-write-wins overwrite.
                    selected.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
                }
                selected[field.fieldName] = ordered[name]
            }
            return selected.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
        }

        fun decode(data: JSONObject, strict: Boolean): ReadThreadBeanFallbacks {
            val rows = linkedMapOf<String, ThreadRowInfo>()
            val invalid = linkedSetOf<String>()
            val reader = threadRowReader
            fun visit(table: JSONObject, count: Int, parent: String) {
                // Project only existing numeric slots. Core still owns count/gap validation;
                // an invalid huge scoped count must not cause work before that validation.
                val indices = table.keys.mapNotNull { key ->
                    key.toIntOrNull()?.takeIf { it >= 0 && it < count && it.toString() == key }
                }.sorted()
                for (index in indices) {
                    val source = table[index.toString()] as? JSONObject ?: continue
                    val path = "$parent[$index]"
                    try {
                        var selected: JSONObject? = null
                        var matchedGroups = 0
                        var strictConflict = false
                        for (name in source.keys) {
                            val field = resolveFallbackField(reader, name) ?: continue
                            if (strict) {
                                val groupBit = aliasGroupBit(field.fieldName)
                                if ((matchedGroups and groupBit) != 0) {
                                    strictConflict = true
                                    break
                                }
                                matchedGroups = matchedGroups or groupBit
                                val target = selected ?: JSONObject().also { selected = it }
                                target[field.fieldName] = source[name]
                            } else {
                                val target = selected ?: JSONObject().also { selected = it }
                                if (target.containsKey(field.fieldName)) {
                                    // Preserve earlier alias validation before last-write-wins overwrite.
                                    target.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
                                }
                                target[field.fieldName] = source[name]
                            }
                        }
                        if (strictConflict) {
                            rows[path] = decodeStrictConflict(reader, source)
                        } else if (selected != null) {
                            rows[path] = selected.toJavaObject(ThreadRowInfo::class.java, JSONReader.Feature.SupportSmartMatch)
                        }
                    } catch (_: RuntimeException) {
                        invalid.add(path)
                    }
                    val comments = source["comment"] as? JSONObject
                    if (comments != null) visit(comments, comments.size, "$path.comment")
                }
            }
            val table = data["__R"] as? JSONObject
            // Match the original getter, but leave failure classification to core.
            val count = try { data.getInteger("__R__ROWS") } catch (_: RuntimeException) { null }
            if (table != null && count != null) visit(table, count, "__R")
            return ReadThreadBeanFallbacks(rows, invalid)
        }
    }
}
