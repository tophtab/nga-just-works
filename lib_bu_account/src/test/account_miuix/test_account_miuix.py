from pathlib import Path
import re
import unittest


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
ACCOUNT = ROOT / "lib_bu_account/src/main/java/com/justwent/androidnga/bu/user"


def source(path: Path) -> str:
    text = path.read_text(encoding="utf-8")
    text = re.sub(r"/\*.*?\*/|//[^\r\n]*", "", text, flags=re.S)
    return "".join(text.split())


class AccountMiuixRegressionTest(unittest.TestCase):
    def test_real_settings_entry_reaches_miuix_account_page_and_keeps_classic_path(self):
        settings = source(ROOT / "nga_phone_base_3.0/src/main/res/xml/settings.xml")
        fragment = source(ACCOUNT / "UserManagerFragment.kt")
        host = source(ROOT / "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/BaseComposeFragment.kt")
        page_host = source(ROOT / "lib_base_ui_compose/src/main/java/com/justwen/androidnga/ui/compose/BaseComposeActivity.kt")
        self.assertIn('android:fragment="com.justwent.androidnga.bu.user.UserManagerFragment"', settings)
        self.assertIn("overridefunMiuixContentView(page:MiuixPageContent){MiuixUserManagerPage(", fragment)
        self.assertIn("overridefunContentView()", fragment)
        self.assertIn("NgaComposePage(", host)
        self.assertIn("NgaMiuixTheme{", page_host)

    def test_account_choices_are_round_single_select_and_never_open_a_profile(self):
        page = source(ACCOUNT / "MiuixUserManagerPage.kt")
        fragment = source(ACCOUNT / "UserManagerFragment.kt")
        self.assertNotIn("ACTIVITY_PROFILE", fragment)
        self.assertNotIn("onShowProfile", page + fragment)
        self.assertNotIn("查看资料", page)
        self.assertIn("ACTIVITY_LOGIN", fragment)
        self.assertIn(".selectableGroup()", page)
        self.assertIn("Role.RadioButton", page)
        self.assertIn("Checkbox(", page)
        self.assertIn("ToggleableState(", page)
        self.assertIn("onClick=null", page)
        self.assertNotIn("RadioButtonPreference(", page)
        self.assertIn("UserManager.setActiveIndex(", page)
        self.assertNotIn("UserAvatar(", page)
        self.assertNotIn("rememberAsyncImagePainter", page)
        self.assertNotIn("startAction=", page)
        self.assertIn("user.mNickName", page)
        self.assertIn("user.userId", page)

    def test_account_removal_uses_a_bottom_floating_miuix_confirmation(self):
        page = source(ACCOUNT / "MiuixUserManagerPage.kt")
        self.assertIn("varpendingRemovalbyremember{mutableStateOf<AccountRemovalSession?>(null)}", page)
        self.assertIn("varshowRemovalDialogbyremember{mutableStateOf(false)}", page)
        self.assertIn("pendingRemoval=AccountRemovalSession(user.userId,user.cid,user.mNickName.orEmpty())", page)
        self.assertIn("showRemovalDialog=true", page)
        self.assertIn("WindowDialog(", page)
        self.assertIn("largeScreen=false", page)
        self.assertIn("cornerRadius=32.dp", page)
        self.assertIn("backgroundColor=MiuixTheme.colorScheme.surface", page)
        self.assertIn("defaultWindowInsetsPadding=true", page)
        self.assertIn("heightIn(max=maxHeight)", page)
        self.assertIn("verticalScroll(rememberScrollState())", page)
        self.assertIn("MiuixDialogButtons(", page)
        self.assertIn("onDismissFinished={if(!showRemovalDialog)pendingRemoval=null}", page)
        self.assertIn("outsideMargin=DialogDefaults.outsideMargin", page)
        self.assertIn("overridefunonStop", page)
        self.assertIn("pendingRemoval?.cancel()", page)

    def test_delete_is_not_immediate_and_dialog_names_the_account(self):
        page = source(ACCOUNT / "MiuixUserManagerPage.kt")
        self.assertNotIn("onClick={UserManager.removeUser(index)}", page)
        self.assertIn("stringResource(R.string.miuix_account_delete_title)", page)
        self.assertIn("confirmText=stringResource(R.string.miuix_account_delete_action)", page)
        self.assertIn("dismissText=stringResource(android.R.string.cancel)", page)
        self.assertIn("R.string.miuix_account_delete_message,request.nickname.ifBlank{accountFallback},request.userId", page)
        self.assertIn("request.confirm(currentUsers.map{it.userId},currentUsers.map{it.cid})", page)
        self.assertIn("if(currentIndex>=0)UserManager.removeUser(currentIndex)", page)

    def test_miuix_login_web_confirm_is_not_the_platform_centered_dialog(self):
        login = source(ROOT / "lib_bu_account/src/main/java/com/justwent/androidnga/bu/login/LoginActivity.kt")
        self.assertIn("LoginConfirmationSession(message.orEmpty(),result::confirm,result::cancel)", login)
        self.assertIn("WindowDialog(", login)
        self.assertIn("largeScreen=false", login)
        self.assertIn("cornerRadius=32.dp", login)
        self.assertIn("backgroundColor=MiuixTheme.colorScheme.surface", login)
        self.assertIn("stringResource(R.string.miuix_login_confirmation_title)", login)
        self.assertIn("MiuixDialogButtons(", login)
        self.assertIn("pendingConfirmation?.confirm()", login)
        self.assertIn("pendingConfirmation?.cancel()", login)
        self.assertIn("overridefunonStop", login)
        self.assertIn("onDispose{request?.cancel()}", login)
        self.assertIn("returnsuper.onJsConfirm", login)

    def test_opening_or_closing_login_dialog_does_not_reload_the_login_form(self):
        login = source(ROOT / "lib_bu_account/src/main/java/com/justwent/androidnga/bu/login/LoginActivity.kt")
        self.assertNotRegex(login, r"update=\{[^}]*loadUrl\(")
        self.assertIn("rememberUpdatedState(onLoginCallback)", login)
        self.assertIn("rememberUpdatedState(onJsConfirmation)", login)
        self.assertIn("onRelease={it.destroy()}", login)


if __name__ == "__main__":
    unittest.main()
