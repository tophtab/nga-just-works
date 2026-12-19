from pathlib import Path
import hashlib
import os
import re
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java"
TEST = Path(__file__).resolve().parent


def source(relative: str) -> str:
    return (JAVA / relative).read_text(encoding="utf-8")


def compact(text: str) -> str:
    return "".join(text.split())


class ReachableMiuixDialogsTest(unittest.TestCase):
    def test_official_legacy_surface_is_a_single_bottom_window(self):
        ui = compact(source("sp/phone/ui/fragment/dialog/MiuixLegacyDialogUi.kt"))
        for expected in ("WindowDialog(", "outsideMargin=DialogDefaults.outsideMargin",
                         "largeScreen=false", "defaultWindowInsetsPadding=true", "NgaMiuixTheme{",
                         "verticalScroll(rememberScrollState())", "finishDismiss()",
                         "DisposeOnViewTreeLifecycleDestroyed", "setViewTreeNavigationEventDispatcherOwner(activity)"):
            self.assertIn(expected, ui)
        self.assertEqual(ui.count("WindowDialog("), 1)
        self.assertNotIn("AlertDialog.Builder(", ui)
        self.assertNotIn("androidx.appcompat.app.AlertDialog", ui)
        self.assertIn("Modifier.weight(1f,fill=false)", ui)
        self.assertGreater(ui.index("MiuixLegacyDialogButtons("), ui.index("verticalScroll(rememberScrollState())"))
        self.assertIn("minHeight=48.dp", ui)

    def test_gallery_confirmation_retains_download_owner(self):
        activity = compact(source("gov/anzong/androidnga/gallery/ImageZoomActivity.kt"))
        classic = compact(source("gov/anzong/androidnga/gallery/ImageZoomScreen.kt"))
        miuix = compact(source("gov/anzong/androidnga/gallery/MiuixImageZoomScreen.kt"))
        vm = compact(source("gov/anzong/androidnga/gallery/ImageZoomViewModel.kt"))
        self.assertIn("MiuixConfirmationDialog(", miuix)
        self.assertIn("R.string.miuix_remaining_download_all_question", miuix)
        self.assertIn("AlertDialog(", classic)
        self.assertIn("R.string.miuix_remaining_download_all_question", classic)
        self.assertIn("onConfirmDownloadAll=viewModel::confirmDownloadAll", activity)
        self.assertIn("downloadUrls(_uiState.value.urls,shareAfterDownload=false)", vm)
        self.assertNotIn("PermissionUtils", activity + vm)

    def test_reachable_vote_and_js_paths_are_migrated_without_changing_permissions(self):
        function = compact(source("sp/phone/util/FunctionUtils.java"))
        vote = function.split("publicstaticvoidcreateVoteDialog(", 1)[1].split("publicstaticvoidhandleNickName", 1)[0]
        for expected in ("LegacyMiuixDialog.showWebContent", "LegacyMiuixDialog.showJsResult",
                         "result::confirm", "result::cancel", "result.confirm()", "result.cancel()",
                         "ProxyBridge(context,toast)", "FunctionUtils.VoteToHtmlText(row"):
            self.assertIn(expected, vote)
        self.assertEqual(vote.count("LegacyMiuixDialog.showJsResult"), 2)
        self.assertIn("newAlertDialog.Builder(context)", vote)
        self.assertIn("b2.setCancelable(false)", vote)
        self.assertIn(".setOnCancelListener(", vote)
        self.assertIn("if(!miuix)", vote)

    def test_progress_keeps_existing_fragment_tags_and_restores_pending_values(self):
        activity = compact(source("sp/phone/util/ActivityUtils.java"))
        self.assertIn('dialogTag="saying"', activity)
        self.assertIn("extendsMiuixLegacyProgressFragment", activity)
        self.assertIn("newProgressDialog(getActivity())", activity)
        self.assertIn("setMiuixProgress(i)", activity)
        progress = compact(source("sp/phone/ui/fragment/dialog/MiuixLegacyProgressFragment.java"))
        for expected in ("setShowsDialog(false)", "onSaveInstanceState(", "getMiuixProgress()",
                         "MiuixLegacyDialogUi", "onDestroyView(", "disposeView("):
            self.assertIn(expected, progress)
        # Upload progress is now owned by the confirmed avatar-preview surface, not the upload task.
        picker = compact(source("gov/anzong/androidnga/activity/AvatarChangePickerFragment.java"))
        task = compact((ROOT / "src/main/java/sp/phone/task/AvatarFileUploadTask.java").read_text())
        self.assertIn("surface.setBusy(R.string.avatar_change_uploading)", picker)
        self.assertIn("surface.setBusy(R.string.avatar_change_applying)", picker)
        self.assertIn("upload=newAvatarFileUploadTask(this,selectedUri,prepared", picker)
        self.assertNotIn("noticeSayingWithProgressBar(context)", task)
        self.assertNotIn("ActivityUtils.getInstance().noticeSayingWithProgressBar", picker)

    def test_avatar_and_existing_version_tip_have_single_fragment_owned_host(self):
        avatar = compact(source("sp/phone/ui/fragment/dialog/AvatarDialogFragment.java"))
        version = compact(source("sp/phone/ui/fragment/dialog/VersionUpgradeDialogFragment.java"))
        for text in (avatar, version):
            for expected in ("setShowsDialog(false)", "MiuixLegacyDialogUi", "attachFragmentView()", "disposeView()"):
                self.assertIn(expected, text)
            self.assertIn("newAlertDialog.Builder(getContext())", text)
        self.assertIn("ImageZoomActivity.KEY_GALLERY_CUR_URL", avatar)
        self.assertIn("ImageUtils.loadAvatar", avatar)
        self.assertIn("NgaClientApp.setNewVersion(false)", version)
        self.assertIn("getUpgradeTip()", version)
        self.assertIn("mSkip", version)  # no fabricated/fallback release notes or empty native prompt
        self.assertNotIn("GithubUpdateDialog", version)

    def test_account_service_is_reachable_from_messages_not_a_second_profile_route(self):
        message = compact((ROOT.parent / "lib_bu_message/src/main/java/com/justwen/androidnga/module/message/list/MessageListActivity.kt").read_text())
        self.assertIn("userManager.showUserSwitchDialog(this)", message)
        service = compact(source("gov/anzong/androidnga/service/UserManagerService.kt"))
        self.assertIn("LegacyMiuixDialog.showChoice", service)
        self.assertIn("AlertDialog.Builder(context)", service)
        self.assertIn("callback?.invoke()", service)
        self.assertIn("items.getOrNull(index)", service)
        self.assertIn("users.map{it.userId}", service)
        self.assertNotIn("MiuixProfileAccountMenu", service)
        profile = compact(source("gov/anzong/androidnga/activity/compose/drawer/MiuixProfileAccountMenu.kt"))
        self.assertIn("WindowListPopup(", profile)
        self.assertIn("UserManager.setActiveIndex(option)", profile)

    def test_unreachable_signature_and_all_generators_are_byte_preserved(self):
        function = source("sp/phone/util/FunctionUtils.java")
        suffix = function[function.index("    public static void handleNickName"):]
        self.assertEqual(hashlib.sha256(suffix.encode()).hexdigest(), "9b89ba8cfb3ba371a2e8fb0726efc801a6922009e181ddfeeea354a3c86385fc")
        unused = function[function.index("    public static void Create_Signature_Dialog"):function.index('    @SuppressWarnings("unused")')]
        self.assertEqual(hashlib.sha256(unused.encode()).hexdigest(), "38f2c03b450d433790b51892abe85f750e4c6dd2177b4059c535a61e80ee5a97")

    def test_feature_resources_have_no_duplicate_ids(self):
        path = ROOT / "src/main/res/values/miuix_remaining_dialogs.xml"
        # Literal scan of a checked-in values resource; no XML input is parsed.
        names = re.findall(r'<string name="([^"]+)"', path.read_text(encoding="utf-8"))
        self.assertGreater(len(names), 0)
        self.assertEqual(len(names), len(set(names)))
        all_values = "\n".join(p.read_text(encoding="utf-8") for p in path.parent.glob("*.xml"))
        for name in names:
            self.assertTrue(name.startswith("miuix_remaining_"))
            self.assertEqual(all_values.count('name="' + name + '"'), 1)
        referenced = set(re.findall(r"R\.string\.(miuix_remaining_\w+)", source("sp/phone/ui/fragment/dialog/MiuixLegacyDialogUi.kt")))
        self.assertTrue(referenced <= set(names))

    def test_real_completion_gate_on_host_jvm(self):
        product = JAVA / "sp/phone/ui/fragment/dialog/LegacyDialogCompletion.java"
        self.assertTrue(product.is_file(), "missing real completion policy")
        java_home = os.environ.get("JAVA_HOME")
        if not java_home:
            self.fail("provide JAVA_HOME for offline JDK17")
        jdk = Path(java_home)
        java, javac = jdk / "bin/java", jdk / "bin/javac"
        if not java.is_file() or not javac.is_file():
            self.fail("provide JAVA_HOME for offline JDK17")
        build = ROOT.parent / "build/reachable-miuix-dialogs/gate"
        build.mkdir(parents=True, exist_ok=True)
        run = subprocess.run([str(javac), "--release", "17", "-d", str(build), str(product), str(TEST / "LegacyDialogCompletionProbe.java")], capture_output=True, text=True)
        self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
        run = subprocess.run([str(java), "-cp", str(build), "sp.phone.ui.fragment.dialog.LegacyDialogCompletionProbe"], capture_output=True, text=True)
        self.assertEqual(run.returncode, 0, run.stdout + run.stderr)
        self.assertIn("assertions passed", run.stdout)
        print(run.stdout.strip())

    def test_completion_probe_rejects_a_real_double_callback_mutation(self):
        java_home = os.environ.get("JAVA_HOME")
        if not java_home:
            self.fail("provide JAVA_HOME for offline JDK17")
        jdk = Path(java_home) / "bin"
        product = source("sp/phone/ui/fragment/dialog/LegacyDialogCompletion.java")
        guard = "if (!open.compareAndSet(true, false)) return false;"
        self.assertEqual(product.count(guard), 1)
        build = ROOT.parent / "build/reachable-miuix-dialogs/gate-mutant"
        mutant = build / "src/sp/phone/ui/fragment/dialog/LegacyDialogCompletion.java"
        mutant.parent.mkdir(parents=True, exist_ok=True)
        mutant.write_text(product.replace(guard, "open.set(false);"), encoding="utf-8")
        classes = build / "classes"
        classes.mkdir(parents=True, exist_ok=True)
        compile_run = subprocess.run([str(jdk / "javac"), "--release", "17", "-d", str(classes),
                                      str(mutant), str(TEST / "LegacyDialogCompletionProbe.java")], capture_output=True, text=True)
        self.assertEqual(compile_run.returncode, 0, compile_run.stdout + compile_run.stderr)
        probe_run = subprocess.run([str(jdk / "java"), "-cp", str(classes),
                                    "sp.phone.ui.fragment.dialog.LegacyDialogCompletionProbe"], capture_output=True, text=True)
        self.assertNotEqual(probe_run.returncode, 0, "a broken completion guard must fail")
        self.assertIn("reentrant cancellation ignored", probe_run.stderr)


if __name__ == "__main__":
    unittest.main()
