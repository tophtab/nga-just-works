package com.justwen.androidnga.core.data

import gov.anzong.androidnga.common.base.JavaBean

class MessageListInfo : JavaBean {

    private var rowsPerPage: Int = 0
    private var nextPage: Int = 0
    private var currentPage: Int = 0
    var messageEntryList: List<MessageThreadPageInfo> = emptyList()
        private set

    fun setMessageEntryList(messageEntryList: List<MessageThreadPageInfo>?) {
        this.messageEntryList = messageEntryList ?: emptyList()
    }

    fun get__rowsPerPage(): Int = rowsPerPage

    fun set__rowsPerPage(rowsPerPage: Int) {
        this.rowsPerPage = rowsPerPage
    }

    fun get__nextPage(): Int = nextPage

    fun set__nextPage(nextPage: Int) {
        this.nextPage = nextPage
    }

    fun get__currentPage(): Int = currentPage

    fun set__currentPage(currentPage: Int) {
        this.currentPage = currentPage
    }

    override fun toString(): String {
        return "MessageListInfo{" +
            "rowsPerPage=$rowsPerPage" +
            ", nextPage=$nextPage" +
            ", currentPage=$currentPage" +
            ", messageEntryList=$messageEntryList" +
            '}'
    }
}
