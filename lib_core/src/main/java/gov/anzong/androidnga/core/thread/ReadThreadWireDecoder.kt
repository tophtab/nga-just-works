package gov.anzong.androidnga.core.thread

import com.alibaba.fastjson2.JSONArray
import com.alibaba.fastjson2.JSONObject
import com.alibaba.fastjson2.util.Fnv
import com.justwen.androidnga.core.data.thread.*

/** Decode policy only. Neither mode chooses a network source or retries a request. */
enum class ReadDecodeMode { SCOPED, LEGACY }

/** The app maps these to its existing FORMAT, CONTENT, and outer-null branches respectively. */
enum class ReadShapeProblem { ROW_MAP_OR_COUNT, INDEXED_ROW, UNREADABLE_VALUE }

sealed class ReadThreadDecodeResult {
    data class Success(val thread: ReadThreadWire) : ReadThreadDecodeResult()
    data class Failure(val problem: ReadShapeProblem, val field: String) : ReadThreadDecodeResult()
}

/**
 * Decodes an already-parsed normal-read `data` object. No raw parsing, wrapper repair,
 * display models, rendering, host selection, account state or cross-call user cache.
 */
object ReadThreadWireDecoder {
    fun decode(data: JSONObject, mode: ReadDecodeMode, invalidBeanRows: Set<String> = emptySet()): ReadThreadDecodeResult = try {
        ReadThreadDecodeResult.Success(Decode(data, mode, invalidBeanRows).thread())
    } catch (failure: ShapeFailure) {
        ReadThreadDecodeResult.Failure(failure.problem, failure.field)
    }

    private class ShapeFailure(val problem: ReadShapeProblem, val field: String) : RuntimeException()

    private class Decode(private val data: JSONObject, private val mode: ReadDecodeMode, private val invalidBeanRows: Set<String>) {
        private val users = objectField(data, "__U")
        private val groups = users.value?.let { objectGetter(it, "__GROUPS") } ?: missing()
        private val userCache = linkedMapOf<String, ReadField<ReadUserWire>>()
        private val owner = objectField(data, "__T").value?.let { integer(it, "authorid") } ?: missing()

        fun thread(): ReadThreadWire {
            val rows = objectField(data, "__R")
            val count = integer(data, "__R__ROWS")
            val rowMap = rows.value
            val rowCount = count.value
            if (mode == ReadDecodeMode.SCOPED) {
                // The original getter executes before the shape condition and may throw.
                requireValid(count, "__R__ROWS")
                if (rowMap == null || !rows.valid || !count.valid || rowCount == null ||
                    rowCount < 0 || rowCount > rowMap.size) {
                    fail(ReadShapeProblem.ROW_MAP_OR_COUNT, "__R/__R__ROWS")
                }
                // Validate declared slots before other fields, as the scoped facade does.
                for (index in 0 until rowCount) if (rowMap[index.toString()] !is JSONObject) {
                    fail(ReadShapeProblem.INDEXED_ROW, "__R[$index]")
                }
            }
            // These old outer casts are deliberately distinct from the scoped shape check.
            val total = exactInt(data, "__ROWS")
            requireValue(total, "__ROWS")
            val exactCount = exactInt(data, "__R__ROWS")
            requireValue(exactCount, "__R__ROWS")
            requireValid(rows, "__R")
            requireValid(users, "__U")
            // The __T cast is outside the original optional bean-conversion catch.
            requireValid(objectField(data, "__T"), "__T")
            val topic = topic(data)
            val decodedRows = rows.value?.let { posts(it, exactCount.value!!, "__R") }
            // Retain typed table entries, but do not reject unreferenced malformed users.
            users.value?.keys?.filter { it != "__GROUPS" }?.forEach { user(it) }
            val decodedGroups = groups.value?.let { table ->
                table.keys.associateWithTo(linkedMapOf()) { groupLabel(table, it) }
            }
            val global = objectField(data, "__GLOBAL")
            val prefix = global.value?.let { stringOnly(it, "_ATTACH_BASE_VIEW") } ?: missing()
            return ReadThreadWire(
                topic = topic,
                topicAuthorId = owner,
                users = users.map(userCache.toMap()),
                groups = groups.map(decodedGroups),
                rows = rows.map(decodedRows),
                currentRowCount = exactCount,
                totalRowCount = total,
                global = global.map(if (global.value != null) Unit else null),
                attachmentBaseView = prefix,
                page = integer(data, "__PAGE"),
                rowsPerPage = integer(data, "__R__ROWS_PAGE"),
            )
        }

        private fun posts(map: JSONObject, count: Int, path: String): List<ReadPostWire> {
            val result = ArrayList<ReadPostWire>()
            for (index in 0 until count) {
                val value = map[index.toString()]
                if (value !is JSONObject) {
                    if (mode == ReadDecodeMode.SCOPED) fail(ReadShapeProblem.INDEXED_ROW, "$path[$index]")
                    continue
                }
                result.add(post(value, "$path[$index]"))
            }
            return result
        }

        private fun post(row: JSONObject, path: String): ReadPostWire {
            val rowIndex = KeyIndex.of(row)
            // Preserve SCOPED HashMap(row) key order only when duplicate-hash aliases exist.
            val projectedIndex = if (mode == ReadDecodeMode.SCOPED && rowIndex.hasDuplicateHash) {
                KeyIndex.of(row, HashMap(row).keys)
            } else {
                rowIndex
            }
            val tid = beanInteger(projectedIndex, HASH_TID).checked("$path.tid")
            val fid = beanInteger(projectedIndex, HASH_FID).checked("$path.fid")
            val authorId = beanInteger(projectedIndex, HASH_AUTHOR_ID).checked("$path.authorid")
            val pid = beanInteger(projectedIndex, HASH_PID).checked("$path.pid")
            val lou = beanInteger(projectedIndex, HASH_LOU).checked("$path.lou")
            // Bean conversions precede nested comment validation in the existing facade.
            val score = beanInteger(projectedIndex, HASH_SCORE).checked("$path.score")
            val anonymous = beanBoolean(projectedIndex, HASH_IS_ANONYMOUS).checked("$path.isanonymous")
            val aurvrc = beanInteger(projectedIndex, HASH_AURVRC).checked("$path.aurvrc")
            val muted = beanBoolean(projectedIndex, HASH_MUTED, HASH_M_MUTED).checked("$path.muted")
            val reputation = beanFloat(projectedIndex, HASH_REPUTATION, HASH_M_REPUTATION).checked("$path.reputation")
            val attachments = beanField(projectedIndex, HASH_ATTACHS) {
                val value = row[it]
                if (value is String && value.isBlank()) null else value as JSONObject
            }.checked("$path.attachs")
            val decodedAttachments = attachments.value?.mapValuesTo(linkedMapOf()) { (_, value) ->
                if (value == null) NULL_FIELD
                else if (value is JSONObject || value is JSONArray) {
                    val decoded = attachment(if (value is JSONObject) value else arrayBean(value as JSONArray, ATTACHMENT_ARRAY_NAMES))
                    ReadField(ReadValueKind.OBJECT, decoded, decoded.size.valid && decoded.subid.valid)
                }
                else ReadField(kind(value), null, false)
            }
            if (path in invalidBeanRows) fail(ReadShapeProblem.UNREADABLE_VALUE, path)
            val comments = objectField(row, "comment").checked("$path.comment")
            val decodedComments = comments.value?.let { posts(it, it.size, "$path.comment") }
            val associatedUser = if ((authorId.value ?: 0) != 0 && users.value != null) {
                // Group-container conversion happens even when this user's entry is absent.
                requireValid(groups, "__U.__GROUPS")
                user(authorId.value.toString()).also {
                    requireValid(it, "__U[user]")
                    it.value?.let { info -> requireValid(info.buffIds, "__U[user].buffs") }
                }
            } else missing()
            requireValid(owner, "__T.authorid")
            val subject = sourceText(rowIndex, "subject", HASH_SUBJECT)
            val content = sourceText(rowIndex, "content", HASH_CONTENT)
            val alterInfo = sourceText(rowIndex, "alterinfo", HASH_ALTER_INFO)
            return ReadPostWire(
                tid, fid, authorId, pid, lou,
                subject, content, alterInfo,
                text(row, "vote").takeIf { !it.value.isNullOrEmpty() } ?: beanText(projectedIndex, HASH_VOTE),
                beanText(projectedIndex, HASH_POST_DATE), beanText(projectedIndex, HASH_LEVEL),
                // The original explicit client step overwrites the bean's fromClient alias.
                text(row, "from_client"), score,
                beanText(projectedIndex, HASH_AUTHOR), anonymous,
                beanText(projectedIndex, HASH_YZ), beanText(projectedIndex, HASH_JS_ESCAP_AVATAR), beanText(projectedIndex, HASH_MUTE_TIME),
                aurvrc, beanText(projectedIndex, HASH_SIGNATURE),
                muted,
                beanText(projectedIndex, HASH_POST_COUNT, HASH_M_POST_COUNT),
                reputation,
                beanText(projectedIndex, HASH_MEMBER_GROUP, HASH_M_MEMBER_GROUP),
                attachments.map(decodedAttachments), comments.map(decodedComments),
                text(row, "17"), associatedUser,
                ReadScopedSourceWire(
                    scopedSourceText(projectedIndex, "content", HASH_CONTENT, content),
                    scopedSourceText(projectedIndex, "subject", HASH_SUBJECT, subject),
                    scopedSourceText(projectedIndex, "alterinfo", HASH_ALTER_INFO, alterInfo),
                ),
                row["lou"] != null, path,
            )
        }

        private fun user(id: String): ReadField<ReadUserWire> = userCache.getOrPut(id) {
            val table = users.value ?: return@getOrPut missing()
            val entry = objectField(table, id)
            val obj = entry.value ?: return@getOrPut entry.map(null)
            val member = text(obj, "memberid")
            val groupMap = groups.value
            val memberId = member.value
            val group = if (groupMap != null && memberId != null) {
                if (groupMap.containsKey(memberId)) groupLabel(groupMap, memberId) else missing()
            } else missing()
            val resolvedGroup = groupMap != null && memberId != null && objectGetter(groupMap, memberId).value != null
            val buffs = objectGetter(obj, "buffs")
            entry.map(ReadUserWire(
                text(obj, "username"), text(obj, "avatar"), text(obj, "yz"), text(obj, "mute_time"),
                text(obj, "rvrc"), text(obj, "signature"), text(obj, "postnum"), member,
                buffs.map(buffs.value?.keys?.toList()), group, resolvedGroup,
            ))
        }

        private fun groupLabel(table: JSONObject, id: String): ReadField<String> {
            val group = objectGetter(table, id)
            val label = group.value?.let { text(it, "0") }
            return ReadField(group.kind, label?.value, group.valid && (label?.valid ?: true))
        }

        private fun attachment(obj: JSONObject): ReadAttachmentWire {
            val index = KeyIndex.of(obj)
            return ReadAttachmentWire(
                beanText(index, HASH_AID), beanText(index, HASH_URL_UTF8_ORG_NAME), beanText(index, HASH_DSCP),
                beanInteger(index, HASH_SIZE), beanText(index, HASH_EXT), beanText(index, HASH_NAME),
                beanText(index, HASH_THUMB), beanText(index, HASH_ATTACH_URL), beanText(index, HASH_TYPE),
                beanInteger(index, HASH_SUBID),
            )
        }

        private fun topic(data: JSONObject): ReadField<ReadTopicWire> {
            val field = objectField(data, "__T")
            val obj = field.value ?: return field.map(null)
            val index = KeyIndex.of(obj)
            val topic = ReadTopicWire(
                beanInteger(index, HASH_TID), beanInteger(index, HASH_FID), beanText(index, HASH_AUTHOR),
                beanInteger(index, HASH_AUTHOR_ID), beanText(index, HASH_LAST_POSTER),
                beanInteger(index, HASH_REPLIES), beanText(index, HASH_SUBJECT), beanText(index, HASH_TITLE_FONT),
                beanInteger(index, HASH_TYPE), beanText(index, HASH_TOPIC_MISC),
                beanInteger(index, HASH_POST_DATE), beanInteger(index, HASH_PAGE), beanInteger(index, HASH_PID),
                beanInteger(index, HASH_POSITION), beanBoolean(index, HASH_ANONYMITY), topicReply(index), beanText(index, HASH_BOARD),
            )
            val valid = topic.tid.valid && topic.fid.valid && topic.authorId.valid && topic.replies.valid &&
                topic.type.valid && topic.postDate.valid && topic.page.valid && topic.pid.valid &&
                topic.position.valid && topic.anonymity.valid && topic.replyInfo.valid
            return if (valid) field.map(topic) else ReadField(field.kind, null, false)
        }

        private fun topicReply(topicIndex: KeyIndex): ReadField<ReadTopicReplyWire> {
            val obj = topicIndex.obj
            val reply = beanField(topicIndex, HASH_REPLY_INFO) { name ->
                when (val value = obj[name]) {
                    is JSONArray -> arrayBean(value, TOPIC_REPLY_ARRAY_NAMES)
                    else -> value as JSONObject
                }
            }
            return reply.map(reply.value?.let {
                val replyIndex = KeyIndex.of(it)
                ReadTopicReplyWire(
                    beanText(replyIndex, HASH_PID_STR), beanText(replyIndex, HASH_TID_STR),
                    beanText(replyIndex, HASH_AUTHOR_ID), beanText(replyIndex, HASH_CONTENT),
                    beanText(replyIndex, HASH_SUBJECT), beanText(replyIndex, HASH_POST_DATE),
                )
            })
        }
    }

    /** Single-pass open-addressed FNV-64 key index preserving key iteration order. */
    private class KeyIndex private constructor(
        val obj: JSONObject,
        private val hashes: LongArray,
        private val keys: Array<String?>,
        private val orders: IntArray,
        private val mask: Int,
        val hasDuplicateHash: Boolean,
    ) {
        fun firstSlot(hash: Long): Int = if (mask < 0) -1 else findNext(slotFor(hash), hash)
        fun nextSlot(prevSlot: Int, hash: Long): Int = findNext((prevSlot + 1) and mask, hash)
        fun keyAt(slot: Int): String = keys[slot]!!
        fun orderAt(slot: Int): Int = orders[slot]

        private fun slotFor(hash: Long): Int = (hash xor (hash ushr 32)).toInt() and mask
        private fun findNext(start: Int, hash: Long): Int {
            var slot = start
            while (true) {
                if (keys[slot] == null) return -1
                if (hashes[slot] == hash) return slot
                slot = (slot + 1) and mask
            }
        }

        companion object {
            private val EMPTY_LONGS = LongArray(0)
            private val EMPTY_STRINGS = emptyArray<String?>()
            private val EMPTY_INTS = IntArray(0)

            fun of(obj: JSONObject, keySource: Collection<String> = obj.keys): KeyIndex {
                val size = keySource.size
                if (size == 0) return KeyIndex(obj, EMPTY_LONGS, EMPTY_STRINGS, EMPTY_INTS, -1, false)
                val cap = Integer.highestOneBit(maxOf(size * 2, 4) - 1) shl 1
                val mask = cap - 1
                val hashes = LongArray(cap)
                val keys = arrayOfNulls<String>(cap)
                val orders = IntArray(cap)
                var order = 0
                var hasDuplicateHash = false
                for (key in keySource) {
                    val hash = Fnv.hashCode64LCase(key)
                    var slot = (hash xor (hash ushr 32)).toInt() and mask
                    while (keys[slot] != null) {
                        if (hashes[slot] == hash) hasDuplicateHash = true
                        slot = (slot + 1) and mask
                    }
                    hashes[slot] = hash
                    keys[slot] = key
                    orders[slot] = order++
                }
                return KeyIndex(obj, hashes, keys, orders, mask, hasDuplicateHash)
            }
        }
    }

    private val HASH_TID = Fnv.hashCode64LCase("tid")
    private val HASH_FID = Fnv.hashCode64LCase("fid")
    private val HASH_AUTHOR_ID = Fnv.hashCode64LCase("authorid")
    private val HASH_PID = Fnv.hashCode64LCase("pid")
    private val HASH_LOU = Fnv.hashCode64LCase("lou")
    private val HASH_SCORE = Fnv.hashCode64LCase("score")
    private val HASH_IS_ANONYMOUS = Fnv.hashCode64LCase("isanonymous")
    private val HASH_AURVRC = Fnv.hashCode64LCase("aurvrc")
    private val HASH_MUTED = Fnv.hashCode64LCase("muted")
    private val HASH_M_MUTED = Fnv.hashCode64LCase("mMuted")
    private val HASH_REPUTATION = Fnv.hashCode64LCase("reputation")
    private val HASH_M_REPUTATION = Fnv.hashCode64LCase("mReputation")
    private val HASH_ATTACHS = Fnv.hashCode64LCase("attachs")
    private val HASH_SUBJECT = Fnv.hashCode64LCase("subject")
    private val HASH_CONTENT = Fnv.hashCode64LCase("content")
    private val HASH_ALTER_INFO = Fnv.hashCode64LCase("alterinfo")
    private val HASH_VOTE = Fnv.hashCode64LCase("vote")
    private val HASH_POST_DATE = Fnv.hashCode64LCase("postdate")
    private val HASH_LEVEL = Fnv.hashCode64LCase("level")
    private val HASH_AUTHOR = Fnv.hashCode64LCase("author")
    private val HASH_YZ = Fnv.hashCode64LCase("yz")
    private val HASH_JS_ESCAP_AVATAR = Fnv.hashCode64LCase("js_escap_avatar")
    private val HASH_MUTE_TIME = Fnv.hashCode64LCase("muteTime")
    private val HASH_SIGNATURE = Fnv.hashCode64LCase("signature")
    private val HASH_POST_COUNT = Fnv.hashCode64LCase("postCount")
    private val HASH_M_POST_COUNT = Fnv.hashCode64LCase("mPostCount")
    private val HASH_MEMBER_GROUP = Fnv.hashCode64LCase("memberGroup")
    private val HASH_M_MEMBER_GROUP = Fnv.hashCode64LCase("mMemberGroup")
    private val HASH_AID = Fnv.hashCode64LCase("aid")
    private val HASH_URL_UTF8_ORG_NAME = Fnv.hashCode64LCase("url_utf8_org_name")
    private val HASH_DSCP = Fnv.hashCode64LCase("dscp")
    private val HASH_SIZE = Fnv.hashCode64LCase("size")
    private val HASH_EXT = Fnv.hashCode64LCase("ext")
    private val HASH_NAME = Fnv.hashCode64LCase("name")
    private val HASH_THUMB = Fnv.hashCode64LCase("thumb")
    private val HASH_ATTACH_URL = Fnv.hashCode64LCase("attachurl")
    private val HASH_TYPE = Fnv.hashCode64LCase("type")
    private val HASH_SUBID = Fnv.hashCode64LCase("subid")
    private val HASH_LAST_POSTER = Fnv.hashCode64LCase("lastPoster")
    private val HASH_REPLIES = Fnv.hashCode64LCase("replies")
    private val HASH_TITLE_FONT = Fnv.hashCode64LCase("titleFont")
    private val HASH_TOPIC_MISC = Fnv.hashCode64LCase("topicMisc")
    private val HASH_PAGE = Fnv.hashCode64LCase("page")
    private val HASH_POSITION = Fnv.hashCode64LCase("position")
    private val HASH_ANONYMITY = Fnv.hashCode64LCase("anonymity")
    private val HASH_REPLY_INFO = Fnv.hashCode64LCase("replyInfo")
    private val HASH_BOARD = Fnv.hashCode64LCase("board")
    private val HASH_PID_STR = Fnv.hashCode64LCase("pidStr")
    private val HASH_TID_STR = Fnv.hashCode64LCase("tidStr")

    private val ATTACHMENT_ARRAY_NAMES = arrayOf(
        "aid", "attachurl", "dscp", "ext", "name", "size", "subid", "thumb", "type", "url_utf8_org_name",
    )
    private val TOPIC_REPLY_ARRAY_NAMES = arrayOf(
        "authorId", "content", "pidStr", "postDate", "subject", "tidStr",
    )
    private val MISSING_FIELD = ReadField<Nothing>(ReadValueKind.MISSING, null)
    private val NULL_FIELD = ReadField<Nothing>(ReadValueKind.NULL, null)

    // Existing JSON2 bean-array assignment order is alphabetical by bean property.
    private fun arrayBean(values: JSONArray, names: Array<String>): JSONObject = JSONObject().apply {
        for (index in names.indices) if (index < values.size) put(names[index], values[index])
    }

    private fun <T> missing(): ReadField<T> = MISSING_FIELD
    private fun kind(value: Any?): ReadValueKind = when (value) {
        null -> ReadValueKind.NULL
        is String -> ReadValueKind.STRING
        is Number -> ReadValueKind.NUMBER
        is Boolean -> ReadValueKind.BOOLEAN
        is JSONObject -> ReadValueKind.OBJECT
        is JSONArray -> ReadValueKind.ARRAY
        else -> ReadValueKind.OTHER
    }
    private inline fun <T> fieldPresent(obj: JSONObject, name: String, convert: (String) -> T?): ReadField<T> {
        val value = obj[name] ?: return NULL_FIELD
        return try { ReadField(kind(value), convert(name)) }
        catch (_: RuntimeException) { ReadField(kind(value), null, false) }
    }
    private inline fun <T> field(obj: JSONObject, name: String, convert: (String) -> T?): ReadField<T> {
        if (!obj.containsKey(name)) return MISSING_FIELD
        return fieldPresent(obj, name, convert)
    }
    /** JSON2's smart-name hash and actual map iteration preserve the old bean's last assignment. */
    private inline fun <T> beanField(index: KeyIndex, hash: Long, convert: (String) -> T?): ReadField<T> {
        var slot = index.firstSlot(hash)
        if (slot < 0) return MISSING_FIELD
        var result: ReadField<T> = MISSING_FIELD
        val obj = index.obj
        while (slot >= 0) {
            result = fieldPresent(obj, index.keyAt(slot), convert)
            // Every assignment is converted before a later alias may overwrite it.
            if (!result.valid) return result
            slot = index.nextSlot(slot, hash)
        }
        return result
    }
    private inline fun <T> beanField(index: KeyIndex, hash1: Long, hash2: Long, convert: (String) -> T?): ReadField<T> {
        var s1 = index.firstSlot(hash1)
        var s2 = index.firstSlot(hash2)
        if (s1 < 0) return if (s2 < 0) MISSING_FIELD else beanFieldFrom(index, s2, hash2, convert)
        if (s2 < 0) return beanFieldFrom(index, s1, hash1, convert)
        var result: ReadField<T> = MISSING_FIELD
        val obj = index.obj
        while (s1 >= 0 || s2 >= 0) {
            val key = if (s2 < 0 || (s1 >= 0 && index.orderAt(s1) < index.orderAt(s2))) {
                val k = index.keyAt(s1)
                s1 = index.nextSlot(s1, hash1)
                k
            } else {
                val k = index.keyAt(s2)
                s2 = index.nextSlot(s2, hash2)
                k
            }
            result = fieldPresent(obj, key, convert)
            if (!result.valid) return result
        }
        return result
    }
    private inline fun <T> beanFieldFrom(index: KeyIndex, firstSlot: Int, hash: Long, convert: (String) -> T?): ReadField<T> {
        var slot = firstSlot
        var result: ReadField<T> = MISSING_FIELD
        val obj = index.obj
        while (slot >= 0) {
            result = fieldPresent(obj, index.keyAt(slot), convert)
            if (!result.valid) return result
            slot = index.nextSlot(slot, hash)
        }
        return result
    }
    private fun beanText(index: KeyIndex, hash: Long) = beanField(index, hash) { index.obj.getString(it) }
    private fun beanText(index: KeyIndex, hash1: Long, hash2: Long) = beanField(index, hash1, hash2) { index.obj.getString(it) }
    private fun beanInteger(index: KeyIndex, hash: Long) = beanField(index, hash) { index.obj.getInteger(it) }
    private fun beanBoolean(index: KeyIndex, hash: Long) = beanField(index, hash) { index.obj.getBoolean(it) }
    private fun beanBoolean(index: KeyIndex, hash1: Long, hash2: Long) = beanField(index, hash1, hash2) { index.obj.getBoolean(it) }
    private fun beanFloat(index: KeyIndex, hash1: Long, hash2: Long) = beanField(index, hash1, hash2) { index.obj.getFloat(it) }
    private fun sourceText(index: KeyIndex, name: String, hash: Long): ReadField<String> {
        val raw = text(index.obj, name)
        return raw.copy(value = beanText(index, hash).value)
    }
    private fun scopedSourceText(index: KeyIndex, exactName: String, hash: Long, decoded: ReadField<String>): String? {
        if (decoded.isSourceScalar) return decoded.value
        var slot = index.firstSlot(hash)
        var result: ReadField<String> = MISSING_FIELD
        val obj = index.obj
        while (slot >= 0) {
            val key = index.keyAt(slot)
            if (key != exactName) {
                result = fieldPresent(obj, key) { obj.getString(it) }
                if (!result.valid) return result.value
            }
            slot = index.nextSlot(slot, hash)
        }
        return result.value
    }
    private fun text(obj: JSONObject, name: String): ReadField<String> = field(obj, name) { obj.getString(it) }
    private fun integer(obj: JSONObject, name: String): ReadField<Int> = field(obj, name) { obj.getInteger(it) }
    private fun exactInt(obj: JSONObject, name: String): ReadField<Int> = field(obj, name) { obj[it] as Int }
    private fun objectField(obj: JSONObject, name: String): ReadField<JSONObject> = field(obj, name) { obj[it] as JSONObject }
    // Preserve operation-local getJSONObject coercion, distinct from direct container casts.
    private fun objectGetter(obj: JSONObject, name: String): ReadField<JSONObject> = field(obj, name) { obj.getJSONObject(it) }
    private fun stringOnly(obj: JSONObject, name: String): ReadField<String> = field(obj, name) { obj[it] as String }
    private fun <T, R> ReadField<T>.map(value: R?) = ReadField(kind, value, valid)
    private fun fail(problem: ReadShapeProblem, field: String): Nothing = throw ShapeFailure(problem, field)
    private fun requireValid(field: ReadField<*>, name: String) {
        if (!field.valid) fail(ReadShapeProblem.UNREADABLE_VALUE, name)
    }
    private fun requireValue(field: ReadField<*>, name: String) {
        if (!field.valid || field.value == null) fail(ReadShapeProblem.UNREADABLE_VALUE, name)
    }
    private fun <T> ReadField<T>.checked(name: String): ReadField<T> { requireValid(this, name); return this }
}
