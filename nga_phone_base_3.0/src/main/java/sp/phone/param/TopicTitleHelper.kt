package sp.phone.param

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.Base64
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ContextUtils
import sp.phone.common.ApiConstants
import sp.phone.mvp.model.entity.ThreadPageInfo
import sp.phone.util.StringUtils
import java.math.BigInteger
import java.util.Locale

object TopicTitleHelper {

    private fun handleOldFormat(builder: SpannableStringBuilder, misc: String, titleLength: Int) {
        if (misc == "~1~~" || misc == "~~~1") {
            builder.setSpan(StyleSpan(Typeface.BOLD_ITALIC), 0, titleLength, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else {
            val miscArray = misc.lowercase(Locale.US).split("~")
            for (token in miscArray) {
                when (token) {
                    "green" -> builder.setSpan(
                        ForegroundColorSpan(ContextUtils.getColor(R.color.title_green)),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "blue" -> builder.setSpan(
                        ForegroundColorSpan(ContextUtils.getColor(R.color.title_blue)),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "red" -> builder.setSpan(
                        ForegroundColorSpan(ContextUtils.getColor(R.color.title_red)),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "orange" -> builder.setSpan(
                        ForegroundColorSpan(ContextUtils.getColor(R.color.title_orange)),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "sliver" -> builder.setSpan(
                        ForegroundColorSpan(ContextUtils.getColor(R.color.silver)),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "b" -> builder.setSpan(
                        StyleSpan(Typeface.BOLD),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "i" -> builder.setSpan(
                        StyleSpan(Typeface.ITALIC),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    "u" -> builder.setSpan(
                        UnderlineSpan(),
                        0,
                        titleLength,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
        }
    }

    private fun handleNewFormat(builder: SpannableStringBuilder, misc: String, titleLength: Int) {
        val bytes = Base64.decode(misc, Base64.DEFAULT) ?: return
        var pos = 0
        while (pos < bytes.size) {
            // 1 表示主题bit数据
            if (bytes[pos] == 1.toByte()) {
                val miscStr = StringUtils.toBinaryArray(bytes).orEmpty().substring(8)
                val miscValue = BigInteger(miscStr, 2).toInt()
                when {
                    (miscValue and ApiConstants.MASK_FONT_GREEN) == ApiConstants.MASK_FONT_GREEN ->
                        builder.setSpan(
                            ForegroundColorSpan(ContextUtils.getColor(R.color.title_green)),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_BLUE) == ApiConstants.MASK_FONT_BLUE ->
                        builder.setSpan(
                            ForegroundColorSpan(ContextUtils.getColor(R.color.title_blue)),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_RED) == ApiConstants.MASK_FONT_RED ->
                        builder.setSpan(
                            ForegroundColorSpan(ContextUtils.getColor(R.color.title_red)),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_ORANGE) == ApiConstants.MASK_FONT_ORANGE ->
                        builder.setSpan(
                            ForegroundColorSpan(ContextUtils.getColor(R.color.title_orange)),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_SILVER) == ApiConstants.MASK_FONT_SILVER ->
                        builder.setSpan(
                            ForegroundColorSpan(ContextUtils.getColor(R.color.silver)),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                }
                when {
                    (miscValue and ApiConstants.MASK_FONT_BOLD) == ApiConstants.MASK_FONT_BOLD &&
                        (miscValue and ApiConstants.MASK_FONT_ITALIC) == ApiConstants.MASK_FONT_ITALIC ->
                        builder.setSpan(
                            StyleSpan(Typeface.BOLD_ITALIC),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_ITALIC) == ApiConstants.MASK_FONT_ITALIC ->
                        builder.setSpan(
                            StyleSpan(Typeface.ITALIC),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    (miscValue and ApiConstants.MASK_FONT_BOLD) == ApiConstants.MASK_FONT_BOLD ->
                        builder.setSpan(
                            StyleSpan(Typeface.BOLD),
                            0,
                            titleLength,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                }
                if ((miscValue and ApiConstants.MASK_FONT_UNDERLINE) == ApiConstants.MASK_FONT_UNDERLINE) {
                    builder.setSpan(UnderlineSpan(), 0, titleLength, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            pos += 4
        }
    }

    fun handleTitleFormat(entry: ThreadPageInfo): CharSequence {
        val title = StringUtils.removeBrTag(StringUtils.unEscapeHtml(entry.subject.orEmpty()).orEmpty()).orEmpty()
        val type = entry.type
        val suffixes = ApiConstants.MASK_TYPE_ATTACHMENT or ApiConstants.MASK_TYPE_LOCK or ApiConstants.MASK_TYPE_ASSEMBLE
        if (type and suffixes == 0 && entry.topicMisc.isNullOrEmpty() && entry.board.isNullOrEmpty()) return title

        val builder = SpannableStringBuilder(title)
        val titleLength = title.length

        if ((type and ApiConstants.MASK_TYPE_ATTACHMENT) == ApiConstants.MASK_TYPE_ATTACHMENT) {
            val typeStr = " +"
            builder.append(typeStr)
            builder.setSpan(
                ForegroundColorSpan(ContextUtils.getColor(R.color.title_orange)),
                builder.length - typeStr.length,
                builder.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        if ((type and ApiConstants.MASK_TYPE_LOCK) == ApiConstants.MASK_TYPE_LOCK) {
            val typeStr = " [锁定]"
            builder.append(typeStr)
            builder.setSpan(
                ForegroundColorSpan(ContextUtils.getColor(R.color.title_red)),
                builder.length - typeStr.length,
                builder.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        if ((type and ApiConstants.MASK_TYPE_ASSEMBLE) == ApiConstants.MASK_TYPE_ASSEMBLE) {
            val typeStr = " [合集]"
            builder.append(typeStr)
            builder.setSpan(
                ForegroundColorSpan(ContextUtils.getColor(R.color.title_blue)),
                builder.length - typeStr.length,
                builder.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        val misc = entry.topicMisc
        if (!misc.isNullOrEmpty()) {
            // ~ 开头的为旧格式
            if (misc.startsWith("~")) {
                handleOldFormat(builder, misc, titleLength)
            } else {
                handleNewFormat(builder, misc, titleLength)
            }
        }

        val board = entry.board
        if (!board.isNullOrEmpty()) {
            val boardBuilder = SpannableStringBuilder()
            boardBuilder.append("  [").append(board).append("]")
            boardBuilder.setSpan(
                ForegroundColorSpan(ContextUtils.getColor(R.color.text_color_disabled)),
                0,
                boardBuilder.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            builder.append(boardBuilder)
        }
        return builder
    }
}
