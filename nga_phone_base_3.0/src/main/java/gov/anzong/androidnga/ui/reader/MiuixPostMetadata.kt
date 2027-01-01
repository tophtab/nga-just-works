package gov.anzong.androidnga.ui.reader

import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation

internal data class MiuixPostMetadata(val text: String, val clientIconRes: Int?)

internal fun miuixPostMetadata(row: ThreadRowInfo, authorLocation: String?): MiuixPostMetadata {
    val hasUser = ArticleRowPresentation.hasUser(row)
    val date = row.postdate?.takeIf(String::isNotBlank).orEmpty()
    val count = row.postCount?.takeIf { hasUser && it.isNotBlank() }
    val location = authorLocation?.takeIf { hasUser && it.isNotBlank() }
    val text = if (count == null && location == null) date else buildString {
        append(date)
        if (count != null) {
            if (isNotEmpty()) append(" · ")
            append(count).append(" 帖")
        }
        if (location != null) {
            if (isNotEmpty()) append(" · ")
            append(location)
        }
    }
    return MiuixPostMetadata(text, resolveClientIconRes(row.fromClientModel))
}
