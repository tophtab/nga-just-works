"""No Gradle/ADB: source wiring and real Java touch methods on current source.
Run: python3 nga_phone_base_3.0/src/test/classic_swipe/test_classic_swipe.py
"""
import pathlib
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[3]
MAIN = ROOT / "src/main"
JAVA = "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin"
CONTAINER = MAIN / "java/sp/phone/view/ClassicBoardSwipeContainer.java"
WORK = ROOT / "build/classic-swipe-javac"

class ClassicSwipeContract(unittest.TestCase):
    def test_board_parent_owns_header_and_list(self):
        tree = ET.parse(MAIN / "res/layout/fragment_topic_list_board.xml")
        parents = list(tree.iter("sp.phone.view.ClassicBoardSwipeContainer"))
        self.assertEqual(1, len(parents), "classic board requires ONE parent gesture owner over header AND list")
        android_id = "{http://schemas.android.com/apk/res/android}id"
        self.assertIn("@+id/board_sub_tabs", [node.get(android_id) for node in parents[0].iter()])
        refresh = list(tree.iter("androidx.swiperefreshlayout.widget.SwipeRefreshLayout"))
        self.assertEqual(1, len(refresh), "keep native refresh owner")
        self.assertIn(refresh[0], parents[0].iter())
        self.assertEqual(1, len(refresh[0]), "refresh must wrap a single content view")
        content = refresh[0][0]
        if content.tag == "include":
            # Only allow local, build-owned resource names under res/layout.
            resource = content.attrib["layout"]
            self.assertRegex(resource, r"^@layout/[a-z0-9_]+$")
            content = ET.parse(MAIN / "res/layout" / (resource.split("/")[1] + ".xml")).getroot()
        lists = [node for node in content.iter() if node.get(android_id) == "@+id/list"]
        self.assertEqual(["sp.phone.view.RecyclerViewEx"], [node.tag for node in lists])
        if lists[0] is not content:
            renderer = (MAIN / "java/sp/phone/ui/fragment/TopicListLoadUi.java").read_text()
            self.assertIn("setOnChildScrollUpCallback((parent, child) -> list.canScrollVertically(-1))", renderer)

    def test_fragment_scope_and_projected_order_are_wired(self):
        fragment = (MAIN / "java/sp/phone/ui/fragment/TopicListFragment.java").read_text()
        self.assertIn("bindBoardSwipe(this::classicBoardSwipeScope, this::selectAdjacentBoardTab)", fragment)
        self.assertIn("classicBoardSwipeScope()", fragment)
        self.assertIn("gestureScope.equals(classicBoardSwipeScope())", fragment)
        self.assertIn("SubBoardOrderStore.getInstance().project(orderScope(), mBoardHomeSubs)", fragment)
        destroy = fragment.split("public void onDestroyView()", 1)[1].split("super.onDestroyView()", 1)[0]
        self.assertIn("detachBoardSwipe()", destroy)

    def run_java_boundary(self, probe):
        if not CONTAINER.exists():
            self.skipTest("HEAD has no gesture container; wiring test is the behavioral RED gate")
        fixture = pathlib.Path(__file__).parent / "java_boundary"
        WORK.mkdir(parents=True, exist_ok=True)
        sources = sorted(str(p) for p in fixture.rglob("*.java"))
        sources += [str(CONTAINER), str(MAIN / "java/sp/phone/view/ClassicBoardSwipePolicy.java")]
        with tempfile.TemporaryDirectory(prefix=probe + "-", dir=WORK) as classes:
            subprocess.run([JAVA+"/javac", "-d", classes] + sources, check=True, timeout=30)
            result = subprocess.run([JAVA+"/java", "-cp", classes, probe], capture_output=True, text=True, timeout=15)
        self.assertEqual(0, result.returncode, result.stdout+result.stderr)
        print(result.stdout.strip())

    def test_real_touch_methods(self):
        self.run_java_boundary("ClassicSwipeBoundaryProbe")

    def test_retracted_or_reversed_release_does_not_commit(self):
        self.run_java_boundary("ClassicSwipeRetractionProbe")

if __name__ == "__main__":
    unittest.main(verbosity=2)