package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.core.data.HtmlData

/**
 * Created by Justwen on 2018/8/25.
 */
interface IForumDecoder {

    fun decode(content: String?): String = ""

    fun decode(content: String?, htmlData: HtmlData?): String = decode(content)

    fun getImageUrls(): List<String>? = null

    companion object {
        const val ignoreCaseTag = "(?i)"

        const val IGNORE_CASE_TAG = "(?i)"
    }
}
