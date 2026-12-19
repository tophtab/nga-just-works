"""Source-wiring regressions for shared Miuix confirmation dialogs.

Run with: python3 -m unittest discover -s nga_phone_base_3.0/src/test/muiix_confirmations
No Gradle, ADB or dependency stubs are required.
"""
from pathlib import Path
import os
import subprocess
import unittest

APP = Path(__file__).resolve().parents[3]
REPO = APP.parent
MAIN = APP / "src/main/java"
COMPOSE = REPO / "lib_base_ui_compose/src/main/java"


def source(root: Path, relative: str) -> str:
    return (root / relative).read_text(encoding="utf-8")


class MiuixConfirmationContractTest(unittest.TestCase):
    def test_decision_guard_runs_actual_java_production_code(self):
        java_home_value = os.environ.get("JAVA_HOME")
        if not java_home_value or not (Path(java_home_value) / "bin/javac").is_file():
            self.skipTest("Set JAVA_HOME to JDK 17 to run the Java decision unit test")
        java_home = Path(java_home_value)
        cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1"
        junit = next((cache / "junit/junit/4.13.2").glob("*/junit-4.13.2.jar"))
        hamcrest = next((cache / "org.hamcrest/hamcrest-core/1.3").glob("*/hamcrest-core-1.3.jar"))
        classes = REPO / "build/w16-confirmations/classes"
        classes.mkdir(parents=True, exist_ok=True)
        production = COMPOSE / "com/justwen/androidnga/ui/compose/miuix/ConfirmationDecision.java"
        tests = REPO / "lib_base_ui_compose/src/test/java/com/justwen/androidnga/ui/compose/miuix/ConfirmationDecisionTest.java"
        classpath = os.pathsep.join(map(str, (junit, hamcrest)))
        compiled = subprocess.run([str(java_home / "bin/javac"), "--release", "17", "-cp", classpath,
                                   "-d", str(classes), str(production), str(tests)], capture_output=True, text=True)
        self.assertEqual(0, compiled.returncode, compiled.stdout + compiled.stderr)
        run = subprocess.run([str(java_home / "bin/java"), "-cp", os.pathsep.join((str(classes), classpath)),
                              "org.junit.runner.JUnitCore", "com.justwen.androidnga.ui.compose.miuix.ConfirmationDecisionTest"],
                             capture_output=True, text=True)
        self.assertEqual(0, run.returncode, run.stdout + run.stderr)
        print(run.stdout.strip())

    def test_shared_surface_is_bottom_floating_in_pinned_miuix_window(self):
        ui = source(COMPOSE, "com/justwen/androidnga/ui/compose/miuix/MiuixConfirmationDialog.kt")
        self.assertIn("WindowDialog(", ui)
        self.assertIn("outsideMargin = DialogDefaults.outsideMargin", ui)
        self.assertIn("defaultWindowInsetsPadding = true", ui)
        self.assertIn("largeScreen = false", ui)
        self.assertIn("MiuixDialogButtons(", ui)
        self.assertIn("rememberScrollState()", ui)
        self.assertIn("verticalScroll", ui)

    def test_miuix_surface_cancel_is_never_the_positive_action(self):
        ui = source(COMPOSE, "com/justwen/androidnga/ui/compose/miuix/MiuixConfirmationDialog.kt")
        self.assertIn("onDismissRequest = onCancel", ui)
        self.assertIn("onCancel = { if (cancelable) state.cancel() }", ui)
        self.assertIn("state::confirm", ui)
        self.assertIn("onDismissFinished", ui)
        self.assertIn("ConfirmationDecision", ui)
        self.assertIn("owner.lifecycle.addObserver", ui)

    def test_transparent_dialog_shell_installs_all_compose_tree_owners(self):
        ui = source(COMPOSE, "com/justwen/androidnga/ui/compose/miuix/MiuixConfirmationDialog.kt")
        for owner in ("setViewTreeLifecycleOwner(owner)", "setViewTreeViewModelStoreOwner(",
                      "setViewTreeSavedStateRegistryOwner(", "setViewTreeNavigationEventDispatcherOwner(activity)"):
            with self.subTest(owner=owner):
                self.assertIn(owner, ui)
        self.assertIn("DisposeOnViewTreeLifecycleDestroyed", ui)
        self.assertIn("view.disposeComposition()", ui)

    def test_legacy_confirm_dialog_keeps_public_entry_and_classic_builder(self):
        common = source(REPO / "lib_base_common/src/main/java", "gov/anzong/androidnga/common/ui/dialog/ConfirmDialog.kt")
        self.assertIn("fun showConfirmDialog(activity: FragmentActivity, message: CharSequence, action: Runnable)", common)
        self.assertIn("dialogFactory?.create", common)
        self.assertIn("installDialogFactory", common)
        self.assertNotIn("Class.forName", common)
        self.assertNotIn("ConcurrentHashMap", common)
        self.assertNotIn("import androidx.compose", common)
        self.assertIn("AlertDialog.Builder", common)
        self.assertIn("setPositiveButton(android.R.string.ok", common)
        self.assertIn("setNegativeButton(android.R.string.cancel", common)

    def test_alert_dialog_fragment_keeps_arguments_and_listener_api_in_both_modes(self):
        dialog = source(MAIN, "sp/phone/ui/fragment/dialog/AlertDialogFragment.java")
        for contract in ("putString(\"title\"", "putString(\"message\"", "setPositiveClickListener(",
                         "setNegativeClickListener(", "MiuixConfirmationDialogs.createDialog", "AlertDialog.Builder"):
            with self.subTest(contract=contract):
                self.assertIn(contract, dialog)
        self.assertIn("mPositiveClickListener", dialog)
        self.assertIn("mNegativeClickListener", dialog)

    def test_target_fragments_route_only_miuix_confirmations_through_shared_surface(self):
        pages = (
            "sp/phone/ui/fragment/TopicCacheFragment.java",
            "sp/phone/ui/fragment/TopicFavoriteFragment.java",
        )
        for page in pages:
            with self.subTest(page=page):
                text = source(MAIN, page)
                self.assertIn("MiuixConfirmationDialogs.show", text)
                self.assertIn("AlertDialog.Builder", text)
                self.assertIn("getViewLifecycleOwner()", text)
        cache = source(MAIN, pages[0])
        favorite = source(MAIN, pages[1])
        self.assertIn("onMiuixDelete(info)", cache)
        self.assertIn("onMiuixDelete(info)", favorite)

    def test_compose_notification_screens_use_shared_miuix_and_m3_confirmations(self):
        miuix = source(MAIN, "gov/anzong/androidnga/ui/notification/MiuixRecentNotificationScreen.kt")
        classic = source(MAIN, "gov/anzong/androidnga/ui/notification/RecentNotificationScreen.kt")
        vm = source(MAIN, "gov/anzong/androidnga/ui/notification/NotificationViewModel.kt")
        self.assertIn("MiuixConfirmationDialog(", miuix)
        self.assertIn("R.string.delete_recentreply_confirm_text", miuix)
        self.assertIn("AlertDialog(", classic)
        self.assertIn("R.string.delete_recentreply_confirm_text", classic)
        self.assertIn("clearAllNotifications()", vm)


if __name__ == "__main__":
    unittest.main()
