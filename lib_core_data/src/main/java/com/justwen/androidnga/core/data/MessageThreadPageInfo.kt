package com.justwen.androidnga.core.data

import gov.anzong.androidnga.common.base.JavaBean

class MessageThreadPageInfo : JavaBean {

    var mid: Int = 0
    // Preserve Java platform-type nullability for Kotlin callers in other modules
    // that assign nullable JSON values while reading as String in Compose views.
    var subject = java.lang.String.valueOf("")
    var time = java.lang.String.valueOf("")
    private var lasttime: String? = null
    var posts: Int = 0
    var from_username = java.lang.String.valueOf("")
    var last_from_username: String? = null

    var lastTime: String?
        get() = lasttime
        set(value) {
            lasttime = value
        }
}
