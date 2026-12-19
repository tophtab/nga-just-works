package sp.phone.ai

/** One profile-prompt choice. Custom text is kept verbatim even while a preset is selected. */
class AiProfilePrompt(style: Style?, customText: String?) {
    enum class Style(val id: String) {
        FORUM_ROAST("forum_roast"),
        DETAILED("detailed"),
        CUSTOM("custom");

        companion object {
            @JvmStatic
            fun fromId(id: String?): Style {
                for (style in entries) {
                    if (style.id == id) {
                        return style
                    }
                }
                throw IllegalArgumentException("请选择有效的查成分提示词风格")
            }
        }
    }

    val style: Style
    val customText: String

    init {
        if (style == null) {
            throw IllegalArgumentException("请选择有效的查成分提示词风格")
        }
        if (customText == null) {
            throw IllegalArgumentException("请输入自定义提示词")
        }
        if (customText.length > MAX_CUSTOM_PROMPT_CHARS) {
            throw IllegalArgumentException("自定义提示词不能超过 8192 个字符")
        }
        if (style == Style.CUSTOM && isBlank(customText)) {
            throw IllegalArgumentException("请输入自定义提示词")
        }
        this.style = style
        this.customText = customText
    }

    /** Style/format only; ProfileSummaryInput owns the shared evidence and data boundary. */
    val instructions: String
        get() = when (style) {
            Style.FORUM_ROAST -> FORUM_ROAST_INSTRUCTIONS
            Style.DETAILED -> DETAILED_INSTRUCTIONS
            Style.CUSTOM -> customText
        }

    override fun equals(other: Any?): Boolean {
        if (other !is AiProfilePrompt) {
            return false
        }
        return style == other.style && customText == other.customText
    }

    override fun hashCode(): Int {
        return 31 * style.hashCode() + customText.hashCode()
    }

    override fun toString(): String {
        return "AiProfilePrompt{$style}"
    }

    companion object {
        const val MAX_CUSTOM_PROMPT_CHARS: Int = 8192

        @JvmField
        val DEFAULT: AiProfilePrompt = AiProfilePrompt(Style.FORUM_ROAST, "")

        private const val FORUM_ROAST_INSTRUCTIONS =
            "采用论坛锐评风格，按画像、标签、一句锐评三个短标签输出。" +
                "画像用 1 至 2 句点明样本支持的兴趣和发言习惯；标签给 2 至 3 个有依据的兴趣或表达标签，证据少可更少。" +
                "最后用一句辛辣锐评收尾，槽点须落在样本中的措辞或论证上。" +
                "口吻像看完帖子的论坛老哥：直白、利落、带梗，可以用反问、短比喻和反差制造笑点。" +
                "没有有据可查的槽点就直说，不硬凑笑话。" +
                "只输出简洁中文纯文本，尽量控制在 200 至 350 字，回复正文在1000字以内。" +
                "不用 BBCode、Markdown 表格或代码块，不加冗长开场。"

        private const val DETAILED_INSTRUCTIONS =
            "采用中性、清晰的详细分析风格，客观归纳，不使用嘲讽或毒舌口吻。" +
                "只输出简洁中文纯文本，依次用兴趣关注、主要观点、发言风格、成分总结、标签五个短标签分段。" +
                "前三项各最多两条短观察，分别说明关注的话题、明确表达的观点和可观察的表达习惯。" +
                "成分总结用 1 至 2 句概括前述有据观察；标签给 3 至 5 个有依据的兴趣或表达标签，证据少可更少，不凑数。" +
                "回复正文在1000字以内。不用 BBCode、Markdown 表格或代码块，不加冗长开场。"

        private fun isBlank(text: String): Boolean {
            var offset = 0
            while (offset < text.length) {
                val codePoint = text.codePointAt(offset)
                if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) {
                    return false
                }
                offset += Character.charCount(codePoint)
            }
            return true
        }
    }
}
