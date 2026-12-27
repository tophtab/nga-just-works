package gov.anzong.androidnga.ui.reader

import sp.phone.http.bean.ThreadRowInfo
import sp.phone.mvp.model.thread.ArticleRowPresentation

internal data class MiuixPostMetadata(val text: String, val clientIconRes: Int?)

internal fun miuixPostMetadata(row: ThreadRowInfo, authorLocation: String?): MiuixPostMetadata {
    val hasUser = ArticleRowPresentation.hasUser(row)
    val text = listOfNotNull(
        row.postdate?.takeIf(String::isNotBlank),
        row.postCount?.takeIf { hasUser && it.isNotBlank() }?.let { "$it 帖" },
        authorLocation?.takeIf { hasUser && it.isNotBlank() },
    ).joinToString(" · ")
    return MiuixPostMetadata(text, resolveClientIconRes(row.fromClientModel))
}
