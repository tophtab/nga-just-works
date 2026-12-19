package com.justwen.androidnga.core.data

import android.util.Pair
import gov.anzong.androidnga.common.base.JavaBean

class MessageArticlePageInfo : JavaBean {

    // Preserve Java platform-type nullability for Kotlin callers in other modules
    // that assign nullable JSON values while reading non-null defaults.
    var subject = java.lang.String.valueOf("subject")
        get() = field ?: "subject"
    var time = java.lang.String.valueOf("22 13")
        get() = field ?: "22 13"
    var content = java.lang.String.valueOf("content")
        get() = field ?: "content"
    var from: String? = null
    var lou: Int = 0
    var js_escap_avatar: String? = null // avatar url
    var author = java.lang.String.valueOf("") // user name
    var yz: String? = null // negative integer if user is nuked
    var mute_time: String? = null
    var signature: String? = null
    var formated_html_data: String? = null

    var contentSections: MutableList<Pair<String, Boolean>> = ArrayList()
}
