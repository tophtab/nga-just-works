package gov.anzong.androidnga.service

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.alibaba.android.arouter.facade.annotation.Route
import com.justwen.androidnga.base.service.api.IUserManagerService
import gov.anzong.androidnga.R
import gov.anzong.androidnga.base.util.ToastUtils
import java.util.function.IntConsumer
import sp.phone.common.UserManagerImpl
import sp.phone.ui.fragment.dialog.LegacyMiuixDialog

@Route(path = IUserManagerService.ROUTER_PATH)
class UserManagerService : IUserManagerService {

    override fun showUserSwitchDialog(context: Context, callback: (() -> Unit)?) {
        val manager = UserManagerImpl.getInstance()
        val users = manager.userList?.toList()
        if (users.isNullOrEmpty()) return
        val index = manager.activeUserIndex
        val items = Array<CharSequence>(users.size) { i -> users[i].nickName }
        val userIds = users.map { it.userId }

        fun activate(which: Int): Boolean {
            // A retained click must not apply its old index to reordered/replaced accounts.
            if (which !in items.indices || manager.userList?.map { it.userId } != userIds) return false
            manager.setActiveUser(which)
            // Preserve the classic toast's existing current-account label behavior.
            val currentName = items.getOrNull(index)?.toString().orEmpty()
            ToastUtils.info(context.getString(R.string.miuix_remaining_account_switched, currentName))
            return true
        }

        // Reached by the private-message menu; the profile card already has its own Miuix popup.
        if (LegacyMiuixDialog.showChoice(context, context.getString(R.string.miuix_remaining_account_switch_title),
                items, index, IntConsumer { which -> if (activate(which)) callback?.invoke() }) != null) return

        AlertDialog.Builder(context).setSingleChoiceItems(items, index) { dialog, which ->
            val changed = activate(which)
            dialog.dismiss()
            if (changed) callback?.invoke()
        }.setTitle("切换账号").show()
    }

    override fun addUser(uid: String, cid: String, name: String) {
        UserManagerImpl.getInstance().addUser(uid, cid, name)
    }

    override fun init(context: Context?) {
    }
}
