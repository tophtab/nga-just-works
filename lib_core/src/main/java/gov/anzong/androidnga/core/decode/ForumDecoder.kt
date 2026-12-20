package gov.anzong.androidnga.core.decode

import gov.anzong.androidnga.core.data.HtmlData

/**
 * Created by Justwen on 2018/8/25.
 */
class ForumDecoder {

    companion object {
        private val sDecoderPool: MutableList<IForumDecoder> = ArrayList<IForumDecoder>().apply {
            add(ForumBasicDecoder())
            add(ForumVoteDecoder())
            add(ForumAlbumDecoder())
            add(ForumEmoticonDecoder())
            add(ForumImageDecoder())
            add(ForumDiceDecoder())
        }

        @JvmStatic
        fun decode(rawData: String?, htmlData: HtmlData?, urls: MutableList<String>?): String? {
            var content = rawData
            for (decoder in sDecoderPool) {
                content = decoder.decode(content, htmlData)
                val imageUrls = decoder.getImageUrls()
                if (urls != null && imageUrls != null && imageUrls.isNotEmpty()) {
                    urls.addAll(imageUrls)
                }
            }
            return content
        }

        @JvmStatic
        fun decode(rawData: String?, htmlData: HtmlData?): String? {
            return decode(rawData, htmlData, null)
        }

        @JvmName("decodeNonNull")
        fun decode(rawData: String, htmlData: HtmlData?): String {
            return decode(rawData, htmlData, null).orEmpty()
        }

        @JvmStatic
        fun decodeBasic(rawData: String?): String {
            return ForumBasicDecoder().decode(rawData)
        }
    }
}
