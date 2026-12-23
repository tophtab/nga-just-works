package com.justwen.androidnga.base.service.api

import android.content.Context

interface IUserManagerService {

    companion object {
        const val ROUTER_PATH = "/service/user"
    }

    fun showUserSwitchDialog(context: Context, callback: (() -> Unit)? = null)

    fun addUser(uid: String, cid: String, name: String)
}