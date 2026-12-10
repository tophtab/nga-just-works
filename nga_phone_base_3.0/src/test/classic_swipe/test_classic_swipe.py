"""No Gradle: wiring RED on HEAD; real Java touch methods on current source.
Run: python3 nga_phone_base_3.0/src/test/classic_swipe/test_classic_swipe.py
"""
import pathlib
import subprocess
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[3]
MAIN = ROOT / "src/main"
JAVA = "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin"
CONTAINER = MAIN / "java/sp/phone/view/ClassicBoardSwipeContainer.java"
WORK = pathlib.Path("/Users/crystal/.hermes/cache/scratch/classic-swipe-javac")

class ClassicSwipeContract(unittest.TestCase):
    def test_board_parent_owns_header_and_list(self):
        tree = ET.parse(MAIN / "res/layout/fragment_topic_list_board.xml")
        parents = list(tree.iter("sp.phone.view.ClassicBoardSwipeContainer"))
        self.assertEqual(1, len(parents), "classic board requires ONE parent gesture owner over header AND list")
        ids = {node.attrib.get("{http://schemas.android.com/apk/res/android}id") for node in parents[0].iter()}
        self.assertIn("@+id/board_sub_tabs", ids)
        self.assertIn("@+id/list", ids)
        self.assertEqual(1, len(list(tree.iter("androidx.swiperefreshlayout.widget.SwipeRefreshLayout"))), "keep native refresh owner")

    def test_fragment_scope_and_projected_order_are_wired(self):
        fragment = (MAIN / "java/sp/phone/ui/fragment/TopicListFragment.java").read_text()
        self.assertIn("bindBoardSwipe(this::classicBoardSwipeScope, this::selectAdjacentBoardTab)", fragment)
        self.assertIn("classicBoardSwipeScope()", fragment)
        self.assertIn("gestureScope.equals(classicBoardSwipeScope())", fragment)
        self.assertIn("SubBoardOrderStore.getInstance().project(orderScope(), mBoardHomeSubs)", fragment)
        destroy = fragment.split("public void onDestroyView()", 1)[1].split("super.onDestroyView()", 1)[0]
        self.assertIn("detachBoardSwipe()", destroy)

    def test_real_touch_methods(self):
        if not CONTAINER.exists():
            self.skipTest("HEAD has no gesture container; wiring test is the behavioral RED gate")
        fixture = pathlib.Path(__file__).parent / "java_boundary"
        WORK.mkdir(parents=True, exist_ok=True)
        subprocess.run(["/bin/rm", "-rf", str(WORK / "classes")], check=True)
        classes = WORK / "classes"
        classes.mkdir()
        sources = sorted(str(p) for p in fixture.rglob("*.java"))
        sources += [str(CONTAINER), str(MAIN / "java/sp/phone/view/ClassicBoardSwipePolicy.java")]
        subprocess.run([JAVA+"/javac", "-d", str(classes)] + sources, check=True)
        result = subprocess.run([JAVA+"/java", "-cp", str(classes), "ClassicSwipeBoundaryProbe"], capture_output=True, text=True)
        self.assertEqual(0, result.returncode, result.stdout+result.stderr)
        print(result.stdout.strip())

if __name__ == "__main__":
    unittest.main(verbosity=2)