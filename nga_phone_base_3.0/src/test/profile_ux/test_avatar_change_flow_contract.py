from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java/gov/anzong/androidnga/activity/compose/drawer"
ACTIVITY = ROOT / "src/main/java/gov/anzong/androidnga/activity/ProfileActivity.java"


def source(name: str) -> str:
    return (JAVA / name).read_text(encoding="utf-8")


def compact(text: str) -> str:
    return "".join(text.split())


class AvatarFlowContractTest(unittest.TestCase):
    def test_both_profile_appearances_start_shared_flow_and_refresh_only_success_for_same_uid(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        actions = compact(source("MiuixMyProfileActions.kt"))
        screen = compact(source("MiuixMyProfileScreen.kt"))
        self.assertIn("AvatarChangeFlow.start(this,profileDataRefreshAfterEdit());", activity)
        self.assertIn("finalProfileActionOwnerowner=mProfileOwner;", activity)
        self.assertIn("isSameLoginGeneration(generation)", activity)
        self.assertIn("owner.sameSession(mProfileAccounts.getCurrentUser())", activity)
        self.assertIn("if(!isCurrentProfile())return;", activity)
        self.assertIn("if(completed)return;completed=true;", activity)
        self.assertIn("mProfileAccounts.isSelfTarget(mParams)", activity)
        self.assertIn("AvatarChangeFlow.start(hostActivity)", actions)
        self.assertIn("if(host()!=null&&fence.acceptsAvatarCompletion(ticket)){fence.revoke()session.refreshAfterEdit()}", actions)
        self.assertNotIn("avatarLauncher", screen)
        self.assertNotIn("avatarTicket", screen)

    def test_no_avatar_entry_uses_avatar_post_activity_or_stale_activity_result_branch(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        actions = compact(source("MiuixMyProfileActions.kt"))
        self.assertNotIn("AvatarPostActivity", activity)
        self.assertNotIn("AvatarPostActivity", actions)
        self.assertNotIn("requestCode==123", activity)
        self.assertIn("requestCode==321", activity)
        self.assertIn('resultCode==Activity.RESULT_OK&&isSameLoginGeneration(editGeneration)', activity)
        self.assertIn('invalidateProfileDataAndRefresh();', activity)
        self.assertIn("signLauncher", compact(source("MiuixMyProfileScreen.kt")))

    def test_all_profile_avatar_entry_points_converge_and_no_other_production_route_launches_legacy(self):
        activity = compact(ACTIVITY.read_text(encoding="utf-8"))
        actions = compact(source("MiuixMyProfileActions.kt"))
        fence = compact(source("MiuixMyProfileActionFence.kt"))
        self.assertIn("caseR.id.menu_modify_avatar:startModifyAvatar();", activity)
        self.assertIn("menu.findItem(R.id.menu_modify_avatar).setVisible(self);", activity)
        self.assertIn("if(state.target==null)add(Action.AVATAR)", fence)
        self.assertIn("Action.AVATAR->if(details!=null)withHost", actions)
        self.assertNotIn("launchAvatar", compact(source("MiuixOtherProfileView.kt")))
        java = ROOT / "src/main/java"
        legacy = []
        for path in sorted(java.rglob("*")):
            if path.suffix not in (".java", ".kt") or path.name == "AvatarPostActivity.java":
                continue  # w11 owns the retired compatibility class, not this caller migration.
            if re.search(r"\bAvatarPostActivity\s*(?:\.class|::class)", path.read_text(encoding="utf-8")):
                legacy.append(str(path.relative_to(java)))
        self.assertEqual([], legacy)

    def test_miuix_avatar_completion_is_owner_bound_one_shot_and_survives_picker_stop(self):
        fence = compact(source("MiuixMyProfileActionFence.kt"))
        actions = compact(source("MiuixMyProfileActions.kt"))
        self.assertIn("funacceptsAvatarCompletion(ticket:EditTicket):Boolean", fence)
        self.assertIn("ticket.action==Action.AVATAR", fence)
        self.assertIn("ticket.editGeneration==editGeneration", fence)
        self.assertIn("lease.owner.sameSession(readOwner())", fence)
        self.assertIn("if(accepted)editGeneration++", fence)
        self.assertIn("Action.AVATAR->if(details!=null)withHost", actions)
        self.assertIn("AvatarChangeFlow.start(hostActivity)", actions)


if __name__ == "__main__":
    unittest.main()
