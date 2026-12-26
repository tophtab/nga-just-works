package sp.phone.mvp.model.thread

import com.alibaba.fastjson2.JSON
import com.alibaba.fastjson2.JSONObject

/** These are local outcomes, not guessed meanings for App API numeric codes. */
enum class ArticleFailureKind { FORMAT, CONTENT, EMPTY, AUTH, ACCESS, RATE_LIMIT, BUSINESS, NETWORK, PROTOCOL, CANCELLED, STALE, CACHE }

/** Display evidence is deliberately separate from recovery policy; no raw site body is retained. */
enum class ArticleFailureReason { HTML, VALIDATION, DELETED, MISSING, NO_PERMISSION, LOCKED, TIME_LIMIT, UNREADABLE_JSON }

class ArticleFailure(
    val kind: ArticleFailureKind,
    val httpStatus: Int? = null,
    val reason: ArticleFailureReason? = null,
    private val confirmedThread: Boolean = false,
) : RuntimeException(displayMessage(kind, httpStatus, reason)) {
    fun allowsAppFallback() = kind == ArticleFailureKind.FORMAT ||
        (kind == ArticleFailureKind.PROTOCOL && httpStatus == null && reason == ArticleFailureReason.UNREADABLE_JSON)
    fun allowsReadFallback() = kind == ArticleFailureKind.AUTH || kind == ArticleFailureKind.EMPTY ||
        kind == ArticleFailureKind.PROTOCOL || allowsAppFallback()
    fun allowsBrowser() = kind == ArticleFailureKind.FORMAT || kind == ArticleFailureKind.CONTENT || kind == ArticleFailureKind.PROTOCOL
    // Never rotate identities in response to a permission boundary, validation or throttling.
    fun allowsAccountRetry() = kind == ArticleFailureKind.AUTH || (confirmedThread && allowsAppFallback())
}

private fun displayMessage(kind: ArticleFailureKind, status: Int?, reason: ArticleFailureReason?): String {
    if (status != null) return when (status) {
        403 -> "无法访问帖子（HTTP 403）"
        in 300..399 -> "帖子请求发生重定向（HTTP $status）"
        401 -> "登录状态已失效，请重新登录（HTTP 401）"
        429 -> "请求过于频繁，请稍后重试（HTTP 429）"
        else -> "帖子请求失败（HTTP $status）"
    }
    if (reason != null) return when (reason) {
        ArticleFailureReason.UNREADABLE_JSON -> "帖子响应不完整或编码异常"
        ArticleFailureReason.HTML -> "站点返回了网页内容，暂无法读取帖子"
        ArticleFailureReason.VALIDATION -> "站点要求访问验证，请稍后手动重试"
        ArticleFailureReason.DELETED -> "帖子已被删除"
        ArticleFailureReason.MISSING -> "请求的帖子或页面不存在"
        ArticleFailureReason.NO_PERMISSION -> "没有权限访问帖子"
        ArticleFailureReason.LOCKED -> "帖子已被锁定"
        ArticleFailureReason.TIME_LIMIT -> "帖子发布或回复时间超过限制"
    }
    return when (kind) {
        ArticleFailureKind.FORMAT -> "帖子数据格式暂不兼容"
        ArticleFailureKind.CONTENT -> "返回内容与当前查询不一致，暂无法显示"
        ArticleFailureKind.EMPTY -> "未返回帖子内容"
        ArticleFailureKind.AUTH -> "登录状态已失效，请重新登录"
        ArticleFailureKind.ACCESS -> "暂时无法访问帖子"
        ArticleFailureKind.RATE_LIMIT -> "请求过于频繁，请稍后重试"
        ArticleFailureKind.BUSINESS -> "站点未能提供所请求的帖子"
        ArticleFailureKind.NETWORK -> "网络连接失败，请重试"
        ArticleFailureKind.PROTOCOL -> "帖子响应无法读取"
        ArticleFailureKind.CANCELLED, ArticleFailureKind.STALE -> "读取已结束"
        ArticleFailureKind.CACHE -> "读取缓存失败！"
    }
}

object ArticleErrors {
    fun classifyHttp(status: Int) {
        httpFailure(status)?.let { throw it }
    }

    private fun httpFailure(status: Int): ArticleFailure? {
        val kind = when (status) {
            401 -> ArticleFailureKind.AUTH
            403 -> ArticleFailureKind.ACCESS
            429 -> ArticleFailureKind.RATE_LIMIT
            in 300..399 -> ArticleFailureKind.ACCESS
            in 200..299 -> return null
            else -> ArticleFailureKind.PROTOCOL
        }
        return ArticleFailure(kind, httpStatus = status)
    }

    /** Strip only a leading Unicode BOM/outer whitespace; callers retain the original response. */
    fun bodyText(raw: String): String {
        val text = raw.trim().removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw ArticleFailure(ArticleFailureKind.EMPTY)
        // Unknown HTML is an access stop, never evidence for an alternate authenticated request.
        if (text.startsWith("<")) throw ArticleFailure(ArticleFailureKind.ACCESS, reason = ArticleFailureReason.HTML)
        return text
    }

    private fun objectOrNull(text: String) = try { JSON.parse(text) as? JSONObject }
        catch (_: RuntimeException) { null }

    fun json(raw: String): JSONObject {
        val root = objectOrNull(bodyText(raw)) ?: throw ArticleFailure(ArticleFailureKind.FORMAT)
        inspect(root)
        return root
    }

    /** Only an identifiable read.php thread can justify a different account. Never render or retain
     * the damaged input: only the ASCII envelope, request coordinates and row shape are evidence. */
    internal fun damagedPayload(raw: String, operation: ArticleOperation, failure: ArticleFailure): ArticleFailure {
        val text = raw.trimStart().removePrefix("\uFEFF").trimStart().removePrefix("/*\$js\$*/").trimStart()
        if (!text.startsWith('{')) return failure
        val root = objectOrNull(text) ?: return failure
        root.forEachNotice { _, _ -> return ArticleFailure(ArticleFailureKind.BUSINESS) }
        val query = operation.key.query
        if (operation.source != ArticleSource.READ_PHP || query.tid <= 0) return failure
        val data = root["data"] as? JSONObject ?: return failure
        val thread = data["__T"] as? JSONObject ?: return failure
        val row = (data["__R"] as? JSONObject)?.get("0") as? JSONObject ?: return failure
        val pid = row.integer("pid") ?: return failure
        if (thread.integer("tid") != query.tid || row.integer("tid") != query.tid || row["content"] !is String ||
            pid < 0 || (query.pid != 0 && pid != query.pid) ||
            (query.authorId != 0 && row.integer("authorid") != query.authorId)) return failure
        return ArticleFailure(failure.kind, reason = failure.reason, confirmedThread = true)
    }

    // Only envelope fields are notices. Never interpret a post quoting a site message as an error.
    private inline fun JSONObject.forEachNotice(visit: (String?, Boolean) -> Unit) {
        this["msg"]?.let { visit(it as? String, false) }
        this["__MESSAGE"]?.let { visit((it as? JSONObject)?.text("1") ?: it as? String, true) }
        (this["data"] as? JSONObject)?.get("__MESSAGE")?.let {
            visit((it as? JSONObject)?.text("1") ?: it as? String, true)
        }
        val error = this["error"]
        if (error != null && error != false && error != "") {
            visit((error as? JSONObject)?.text("0") ?: error as? String, true)
        }
    }

    fun inspect(root: JSONObject) {
        // A login hint must not win over an access stop in another field of the same response.
        var expired = false
        var unknownNotice = false
        root.forEachNotice { text, required ->
            val kind = knownMessage(text) ?: if (required) ArticleFailureKind.BUSINESS else {
                // An unrelated msg is harmless on a normal page, but cannot corroborate a login error.
                unknownNotice = true
                return@forEachNotice
            }
            if (kind != ArticleFailureKind.AUTH) throw ArticleFailure(kind, reason = knownReason(text))
            expired = true
        }
        if (expired) throw ArticleFailure(if (unknownNotice) ArticleFailureKind.BUSINESS else ArticleFailureKind.AUTH)
    }

    private fun knownMessage(message: String?): ArticleFailureKind? {
        if (message == null) return null
        return when {
            listOf("验证码", "访问验证", "访问受限", "访问限制", "验证访问", "安全验证", "人机验证").any(message::contains) -> ArticleFailureKind.ACCESS
            listOf("过于频繁", "频率限制", "请求频繁").any(message::contains) -> ArticleFailureKind.RATE_LIMIT
            listOf("无此页", "无此主题", "主题不存在", "帖子不存在", "找不到内容", "没有更多页了",
                "没有权限", "无权限", "权限不足", "主题已删除", "主题已被删除", "帖子已删除", "帖子已被删除",
                "此帖子被锁定", "时间超过限制").any(message::contains) -> ArticleFailureKind.BUSINESS
            message.trim().trimEnd('。', '.').trimEnd() in listOf(
                "未登录", "请先登录", "重新登录", "请重新登录", "登录失效", "登录已失效", "登录状态失效", "登录状态已失效",
                "登录失效，请重新登录", "登录已失效，请重新登录", "登录状态失效，请重新登录", "登录状态已失效，请重新登录",
            ) -> ArticleFailureKind.AUTH
            listOf("未登录", "请先登录", "重新登录", "登录失效", "登录已失效", "登录状态失效", "登录状态已失效").any(message::contains) -> ArticleFailureKind.BUSINESS
            else -> null
        }
    }

    // Only called on the existing structured error/message fields, never on post content or HTML.
    private fun knownReason(message: String?): ArticleFailureReason? {
        if (message == null) return null
        if (knownMessage(message) in listOf(ArticleFailureKind.AUTH, ArticleFailureKind.RATE_LIMIT)) return null
        return when {
            listOf("验证码", "访问验证", "验证访问", "安全验证", "人机验证").any(message::contains) -> ArticleFailureReason.VALIDATION
            listOf("主题已删除", "主题已被删除", "帖子已删除", "帖子已被删除").any(message::contains) -> ArticleFailureReason.DELETED
            listOf("没有权限", "无权限", "权限不足").any(message::contains) -> ArticleFailureReason.NO_PERMISSION
            listOf("此帖子被锁定").any(message::contains) -> ArticleFailureReason.LOCKED
            listOf("时间超过限制").any(message::contains) -> ArticleFailureReason.TIME_LIMIT
            listOf("无此页", "无此主题", "主题不存在", "帖子不存在", "找不到内容", "没有更多页了").any(message::contains) -> ArticleFailureReason.MISSING
            else -> null
        }
    }

    fun failure(error: Throwable): ArticleFailure = error as? ArticleFailure
        ?: ArticleFailure(if (error is java.io.IOException) ArticleFailureKind.NETWORK else ArticleFailureKind.PROTOCOL)
}
