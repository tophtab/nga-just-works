package gov.anzong.androidnga.common.util

import gov.anzong.androidnga.base.util.PreferenceUtils
import gov.anzong.androidnga.common.PreferenceKey
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * NGA 图床地址的唯一权威来源。
 *
 * 历史上图床迁过两次（`img*.ngacn.cc` → `img*.nga.178.com` → `img*.nga.cn`），
 * 每次都因为域名散落在各解码器里而全线崩掉。所有附件地址一律从这里取，不要再各自持有域名字符串。
 *
 * **图床按路径族分主机**——这是本类两条归一化规则的由来：
 * - `/attachments/`（附件、正文图）只有 `img.nga.cn` 与 `img9.nga.cn` 提供；
 * - `/ngabbs/post/smile/`（表情）只有 `img4.nga.cn` 提供，`img.nga.cn` 对该路径 404。
 *
 * 所以不能把旧域名一刀切重写成附件主机，否则表情路径会从「域名已死」变成「404」。
 *
 * **协议与主机绑定**：`img9.nga.cn` 的 https 稳定返回 NGA 自己的 404 页，只有 http 可用。
 * 不要为了整齐把 [IMG9_BASE_URL] 的协议改成 https。
 */
object NgaImageHost {

    const val MODE_AUTO = 0

    const val MODE_DEFAULT = 1

    const val MODE_IMG9 = 2

    const val MODE_CUSTOM = 3

    /** 附件默认地址；实测唯一 http + https 双通的附件源。 */
    const val DEFAULT_BASE_URL = "https://img.nga.cn"

    /** img9 的附件地址只支持明文 HTTP，勿改为 HTTPS。 */
    const val IMG9_BASE_URL = "http://img9.nga.cn"

    const val DEFAULT_ATTACHMENTS_PREFIX = "$DEFAULT_BASE_URL/attachments"

    private const val ATTACHMENTS_PATH = "/attachments"

    /** 遗留图床的域名后缀，附带 `img` 前缀锚定，避免误伤主站 nga.178.com / bbs.ngacn.cc。 */
    private const val LEGACY_HOST = "img(\\d*)\\.(?:nga\\.178\\.com|ngacn\\.cc)"

    /** 已知退役图床作为页面级附件主机时，必须回退到当前附件主机。 */
    private val RETIRED_ATTACHMENT_PREFIX: Pattern = Pattern.compile(
        "https?://$LEGACY_HOST(?::\\d+)?/attachments$",
        Pattern.CASE_INSENSITIVE
    )

    /** 规则 1：附件族。消费完整附件前缀，方便直接替换为页面级前缀。 */
    private val LEGACY_ATTACHMENT: Pattern = Pattern.compile(
        "https?://$LEGACY_HOST/attachments(?=/|[?#]|$)",
        Pattern.CASE_INSENSITIVE
    )

    /** 规则 2：其余族（表情等）。保留原编号，只换域名后缀。 */
    private val LEGACY_OTHER: Pattern = Pattern.compile(
        "https?://$LEGACY_HOST(?=[/:?#\\s\"'<>]|$)",
        Pattern.CASE_INSENSITIVE
    )

    private val VALID_HOST: Pattern = Pattern.compile("[A-Za-z0-9.\\-]+(:\\d+)?")

    @Volatile
    private var sCachedPreferenceSelection: PreferenceSelection? = null

    /**
     * 生效的附件 base url，如 `https://img.nga.cn`（不带尾斜杠）。
     *
     * 任何异常都回退到 [DEFAULT_BASE_URL]：本方法会被 `lib_core` 的解码器调用，
     * 而那些解码器在纯 JVM 单测里跑得到，彼时没有 Android 环境。
     */
    @JvmStatic
    fun attachmentBaseUrl(): String {
        val prefix = attachmentsPrefix()
        return prefix.substring(0, prefix.length - ATTACHMENTS_PATH.length)
    }

    /**
     * 解析当前页面的附件目录前缀，如 `https://img.nga.cn/attachments`（不带尾斜杠）。
     *
     * 只有自动模式会读取 [serverAttachmentBaseView]；手动模式始终以用户选择为准。
     * 服务端值只参与本次调用，不会写入缓存或偏好设置。
     */
    @JvmStatic
    @JvmOverloads
    fun attachmentsPrefix(serverAttachmentBaseView: String? = null): String {
        val selection = getPreferenceSelection()
        return resolveAttachmentsPrefix(
            selection.mode,
            selection.customBaseUrl,
            serverAttachmentBaseView
        )
    }

    /** 「图片域名」相关设置变更后调用，让下次取值重新解析。 */
    @JvmStatic
    fun invalidate() {
        sCachedPreferenceSelection = null
    }

    /** 不依赖 Android 的模式解析入口，供契约测试锁定完整决策矩阵。 */
    @JvmStatic
    fun resolveAttachmentsPrefix(
        mode: Int,
        customBaseUrl: String?,
        serverAttachmentBaseView: String?
    ): String {
        return when (normalizeMode(mode)) {
            MODE_DEFAULT -> DEFAULT_ATTACHMENTS_PREFIX
            MODE_IMG9 -> IMG9_BASE_URL + ATTACHMENTS_PATH
            MODE_CUSTOM -> {
                val custom = sanitizeBaseUrlInput(customBaseUrl)
                if (custom == null) DEFAULT_ATTACHMENTS_PREFIX else custom + ATTACHMENTS_PATH
            }
            MODE_AUTO -> {
                val serverPrefix = sanitizeServerAttachmentBaseView(serverAttachmentBaseView)
                if (serverPrefix == null || isRetiredImageHost(serverPrefix)) {
                    DEFAULT_ATTACHMENTS_PREFIX
                } else {
                    serverPrefix
                }
            }
            else -> {
                val serverPrefix = sanitizeServerAttachmentBaseView(serverAttachmentBaseView)
                if (serverPrefix == null || isRetiredImageHost(serverPrefix)) {
                    DEFAULT_ATTACHMENTS_PREFIX
                } else {
                    serverPrefix
                }
            }
        }
    }

    /**
     * 页面字段是附件路径族的基址；历史退役图床即使语法合法，也不能继续向下游传播。
     * 只检查 sanitize 后的完整前缀，避免把用户手动选择或正文里的其他路径误判为页面值。
     */
    private fun isRetiredImageHost(attachmentsPrefix: String): Boolean {
        return RETIRED_ATTACHMENT_PREFIX.matcher(attachmentsPrefix).matches()
    }

    private fun normalizeMode(mode: Int): Int {
        return if (mode in MODE_AUTO..MODE_CUSTOM) mode else MODE_AUTO
    }

    private fun getPreferenceSelection(): PreferenceSelection {
        val cached = sCachedPreferenceSelection
        if (cached != null) {
            return cached
        }

        var mode = MODE_AUTO
        var customBaseUrl = ""
        try {
            mode = normalizeMode(
                PreferenceUtils.getData(PreferenceKey.KEY_IMAGE_DOMAIN, "0").toInt()
            )
            if (mode == MODE_CUSTOM) {
                customBaseUrl = PreferenceUtils.getData(
                    PreferenceKey.KEY_IMAGE_DOMAIN_CUSTOM,
                    ""
                )
            }
        } catch (_: Throwable) {
            // 无 Android context（JVM 单测里 PreferenceUtils 的静态初始化会抛 Error）、
            // 偏好读取失败或值损坏时按自动模式处理；有页面值就使用，没有则固定安全兜底。
            mode = MODE_AUTO
            customBaseUrl = ""
        }

        val resolved = PreferenceSelection(mode, customBaseUrl)
        sCachedPreferenceSelection = resolved
        return resolved
    }

    /**
     * 把用户填写的自定义域名归一成完整 base url。
     *
     * 接受 `img.nga.cn`、`https://img.nga.cn`、`http://img9.nga.cn/`、
     * ` img.nga.cn/attachments ` 等写法；未写协议时默认 https，写了则尊重用户选择。
     *
     * @return 形如 `https://img.nga.cn` 的 base url；输入空白或非法时返回 `null`
     */
    @JvmStatic
    fun sanitizeBaseUrlInput(raw: String?): String? {
        if (raw == null) {
            return null
        }
        var value = raw.trim()
        if (value.isEmpty()) {
            return null
        }

        var scheme = "https"
        val schemeEnd = value.indexOf("://")
        if (schemeEnd != -1) {
            val declared = value.substring(0, schemeEnd).lowercase(Locale.ROOT)
            if (declared != "http" && declared != "https") {
                return null
            }
            scheme = declared
            value = value.substring(schemeEnd + "://".length)
        }

        var cut = value.length
        for (i in value.indices) {
            val c = value[i]
            if (c == '/' || c == '?' || c == '#') {
                cut = i
                break
            }
        }
        val host = value.substring(0, cut).trim()
        if (host.isEmpty()
            || isPlaceholderHost(host)
            || !VALID_HOST.matcher(host).matches()
        ) {
            return null
        }
        return "$scheme://$host"
    }

    /**
     * 把服务端 `_ATTACH_BASE_VIEW` 规范成完整附件前缀。
     *
     * 与自定义输入不同，服务端字段只接受空路径、根路径或 `/attachments`，并拒绝
     * query/fragment，避免把其他资源基址误解释成附件主机。
     */
    @JvmStatic
    fun sanitizeServerAttachmentBaseView(raw: String?): String? {
        if (raw == null) {
            return null
        }
        var value = raw.trim()
        if (value.isEmpty() || value.indexOf('?') >= 0 || value.indexOf('#') >= 0) {
            return null
        }

        var scheme = "https"
        if (value.startsWith("//")) {
            value = value.substring(2)
        } else {
            val schemeEnd = value.indexOf("://")
            if (schemeEnd != -1) {
                val declared = value.substring(0, schemeEnd).lowercase(Locale.ROOT)
                if (declared != "http" && declared != "https") {
                    return null
                }
                scheme = declared
                value = value.substring(schemeEnd + "://".length)
            }
        }

        val pathStart = value.indexOf('/')
        val host = if (pathStart == -1) value else value.substring(0, pathStart)
        val path = if (pathStart == -1) "" else value.substring(pathStart)
        if (host.isEmpty()
            || isPlaceholderHost(host)
            || !VALID_HOST.matcher(host).matches()
        ) {
            return null
        }
        if (path.isNotEmpty()
            && path != "/"
            && path != ATTACHMENTS_PATH
            && path != "$ATTACHMENTS_PATH/"
        ) {
            return null
        }
        return "$scheme://$host$ATTACHMENTS_PATH"
    }

    /**
     * 上游在字段缺失时曾把 JavaScript 的占位值直接拼进 URL，形成
     * `http://null/...` 或 `http://undefined/...`。这些不是可用主机，
     * 即使语法上符合主机字符约束也必须走固定安全兜底。
     */
    private fun isPlaceholderHost(host: String): Boolean {
        val portSeparator = host.indexOf(':')
        val hostName = if (portSeparator < 0) host else host.substring(0, portSeparator)
        return hostName.equals("null", ignoreCase = true)
            || hostName.equals("undefined", ignoreCase = true)
    }

    /**
     * 把内容里遗留的图床主机重写为当前可用地址，让写死了旧域名的历史帖子恢复可见。
     *
     * 只改协议与主机名，路径、查询串、`.thumb.jpg` 等画质后缀原样保留。
     * 附件路径走当前所选图片域名，其余路径保留原编号只换域名后缀（见类注释）。
     */
    @JvmStatic
    fun normalizeLegacyHosts(content: String?): String? {
        return normalizeLegacyHosts(content, attachmentsPrefix())
    }

    /**
     * 使用调用方提供的页面级附件前缀归一化历史图床地址。
     * 非附件路径仍保留原 `img` 编号，只迁移到 `.nga.cn`。
     */
    @JvmStatic
    fun normalizeLegacyHosts(content: String?, attachmentsPrefix: String?): String? {
        if (content.isNullOrEmpty()) {
            return content
        }
        val safePrefix = sanitizeServerAttachmentBaseView(attachmentsPrefix)
            ?: DEFAULT_ATTACHMENTS_PREFIX
        val result = LEGACY_ATTACHMENT.matcher(content)
            .replaceAll(Matcher.quoteReplacement(safePrefix))
        return LEGACY_OTHER.matcher(result).replaceAll("https://img\$1.nga.cn")
    }

    private class PreferenceSelection(
        val mode: Int,
        val customBaseUrl: String
    )
}
