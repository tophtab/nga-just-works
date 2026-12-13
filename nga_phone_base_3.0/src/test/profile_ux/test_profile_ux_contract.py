from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java/gov/anzong/androidnga/activity/compose/drawer"


def source(name: str) -> str:
    return (JAVA / name).read_text(encoding="utf-8")


def compact(text: str) -> str:
    return "".join(text.split())


class ProfileUxContractTest(unittest.TestCase):
    def test_guest_profile_exposes_direct_labeled_login(self):
        menu = compact(source("MiuixProfileAccountMenu.kt"))
        self.assertIn("if(users.isEmpty())", menu)
        branch = menu.split("if(users.isEmpty())", 1)[1].split("else{", 1)[0]
        self.assertIn("Button(", branch)
        self.assertIn("stringResource(R.string.menu_login)", branch)
        self.assertIn("currentEnabled&&currentUsers.isEmpty()", branch)
        self.assertIn("login()", branch)
        self.assertIn("show=open&&enabled&&users.isNotEmpty()", menu)
        strings = (ROOT / "src/main/res/values/strings.xml").read_text(encoding="utf-8")
        self.assertIn('<string name="menu_login">登录</string>', strings)

    def test_empty_admin_section_is_omitted_in_self_and_other_profiles(self):
        for filename in ("MiuixMyProfileScreen.kt", "MiuixOtherProfileView.kt"):
            screen = compact(source(filename))
            self.assertIn("if(details.adminForums.isNotEmpty())", screen, filename)
            self.assertIn('item(key="admin-forums")', screen, filename)
        activity = (ROOT / "src/main/java/gov/anzong/androidnga/activity/ProfileActivity.java").read_text(encoding="utf-8")
        activity = compact(activity)
        self.assertIn("adminCard.setVisibility(adminForums!=null&&!adminForums.isEmpty()?View.VISIBLE:View.GONE)", activity)

    def test_neighboring_profile_actions_have_distinct_icons(self):
        actions = compact(source("MiuixMyProfileActions.kt"))
        mapping = actions.split("valicon=when(action){", 1)[1].split("MiuixDrawerEntry(", 1)[0]
        self.assertIn("Action.TOPICS->MiuixIcons.Community", mapping)
        self.assertIn("Action.REPLIES->MiuixIcons.Reply", mapping)
        self.assertIn("Action.BROWSER->MiuixIcons.Link", mapping)
        self.assertIn("Action.COPY->MiuixIcons.Copy", mapping)

    def test_existing_self_and_other_profile_action_order_stays_wired(self):
        actions = compact(source("MiuixMyProfileActions.kt"))
        self.assertIn("ProfileActionOrder.ordered(available,current.target==null)", actions)
        for filename in ("MiuixMyProfileScreen.kt", "MiuixOtherProfileView.kt"):
            self.assertIn("MiuixMyProfileActionGrid(inlineEntries)", compact(source(filename)))
        order_file = ROOT / "src/main/java/sp/phone/ui/profile/ProfileActionOrder.java"
        order = compact(order_file.read_text(encoding="utf-8"))
        self.assertIn('SELF=Arrays.asList("TOPICS","REPLIES","AVATAR","REFRESH","BROWSER","COPY","AI","BLACKLIST")', order)
        self.assertIn('OTHER=Arrays.asList("TOPICS","REPLIES","MESSAGE","AI","BROWSER","COPY","REFRESH","BLACKLIST")', order)


if __name__ == "__main__":
    unittest.main()
