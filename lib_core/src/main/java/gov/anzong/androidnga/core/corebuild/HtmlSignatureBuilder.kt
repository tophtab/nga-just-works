package gov.anzong.androidnga.core.corebuild

import android.text.TextUtils
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.core.decode.ForumDecoder

/**
 *
 * @author Justwen
 * @date 2018/8/28
 */
open class HtmlSignatureBuilder : IHtmlBuild {

    override fun build(htmlData: HtmlData): CharSequence {
        return if (TextUtils.isEmpty(htmlData.signature)) {
            ""
        } else {
            String.format(HTML_VOTE, ForumDecoder.decode(htmlData.signature, htmlData))
        }
    }

    companion object {
        private const val HTML_VOTE = "<br/></br>签名<hr/><br/>%s"
    }
}
