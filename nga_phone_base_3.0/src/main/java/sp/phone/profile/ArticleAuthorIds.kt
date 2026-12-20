package sp.phone.profile

import sp.phone.http.bean.ThreadData
import sp.phone.http.bean.ThreadRowInfo
import java.util.Collections

/** Copies all eligible delivered authors, including floors that have never had a ViewHolder. */
object ArticleAuthorIds {

    @JvmStatic
    fun fromPage(page: ThreadData?): Set<Int> {
        val authors = LinkedHashSet<Int>()
        val rows: List<ThreadRowInfo?>? = page?.rowList
        if (rows != null) {
            for (row in rows) {
                if (row != null && !row.isanonymous && row.authorid > 0) {
                    authors.add(row.authorid)
                }
            }
        }
        return Collections.unmodifiableSet(authors)
    }
}
