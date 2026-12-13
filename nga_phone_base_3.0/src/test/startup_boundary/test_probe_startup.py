import json
import subprocess
import unittest
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]


class StartupTimingSuiteTest(unittest.TestCase):
    def test_timing_suite_executes_real_boundary_probe(self):
        label = "timing-regression-" + uuid.uuid4().hex
        result = subprocess.run(
            ["python3", str(ROOT / "scripts/probe-startup.py"), "--label", label, "--suite", "timing"],
            cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=120,
        )
        self.assertEqual(result.returncode, 0, result.stdout)
        evidence = ROOT / "build/w16-startup" / label / "result.json"
        data = json.loads(evidence.read_text())
        names = [record["name"] for record in data["records"]]
        self.assertIn("first-database-open", names, result.stdout)
        self.assertIn("account-read", names, result.stdout)
        self.assertIn("timing-boundaries", names, result.stdout)
        self.assertTrue(data.get("timing_suite_executed"), "timing suite must identify real boundary execution")

    def test_application_and_main_activity_wire_real_startup_markers(self):
        app = (ROOT / "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/NgaClientApp.java").read_text()
        main = (ROOT / "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/MainActivity.java").read_text()
        self.assertIn("AccountStartupObserver.begin(BuildConfig.DEBUG)", app)
        self.assertIn("StartupTiming.observeFirstMainDraw(this)", main)
        self.assertIn("StartupTiming.observeMainInteractiveReady(this", main)
        self.assertIn("hasBlockingDialog(getSupportFragmentManager())", main)
        timing = (ROOT / "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/StartupTiming.java").read_text()
        self.assertIn("mainInteractionEligibleNs=", timing)
        self.assertNotIn("mainInteractiveReadyNs=", timing)
        self.assertIn("mainInteractiveReady=unmeasured", timing)
        view_stub = (ROOT / "nga_phone_base_3.0/src/test/startup_boundary/framework/android/view/View.java").read_text()
        self.assertNotIn("getChildCount", view_stub, "View must not invent ViewGroup APIs")


if __name__ == "__main__":
    unittest.main()
