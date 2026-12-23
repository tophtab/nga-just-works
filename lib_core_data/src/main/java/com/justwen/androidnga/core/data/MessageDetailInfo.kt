package com.justwen.androidnga.core.data

import gov.anzong.androidnga.common.base.JavaBean

class MessageDetailInfo : JavaBean {

    private var nextPage: Int = 0
    private var currentPage: Int = 0
    private var alluser: String? = null
    private var title: String? = null
    var messageEntryList: List<MessageArticlePageInfo> = emptyList()
        private set

    fun setMessageEntryList(messageEntryList: List<MessageArticlePageInfo>?) {
        this.messageEntryList = messageEntryList ?: emptyList()
    }

    fun get__nextPage(): Int = nextPage

    fun set__nextPage(nextPage: Int) {
        this.nextPage = nextPage
    }

    fun get_Alluser(): String? = alluser

    fun set_Alluser(alluser: String?) {
        this.alluser = alluser
    }

    fun get_Title(): String? = title

    fun set_Title(title: String?) {
        this.title = title
    }

    fun get__currentPage(): Int = currentPage

    fun set__currentPage(currentPage: Int) {
        this.currentPage = currentPage
    }
}
