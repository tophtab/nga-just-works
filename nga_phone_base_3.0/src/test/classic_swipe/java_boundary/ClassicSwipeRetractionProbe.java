import android.view.MotionEvent;
import java.util.ArrayList;
import java.util.List;
import sp.phone.view.ClassicBoardSwipePolicy.Direction;

/** Runs the production container's owned touch path against the existing Android boundary. */
public class ClassicSwipeRetractionProbe {
    private static int cases;
    private static final List<String> failures = new ArrayList<>();

    private static void scenario(String name, Runnable body) {
        cases++;
        try {
            body.run();
        } catch (AssertionError error) {
            failures.add(name + ": " + error.getMessage());
        }
    }

    private static ClassicSwipeBoundaryProbe.Fixture capture(float sign) {
        ClassicSwipeBoundaryProbe.Fixture fixture = new ClassicSwipeBoundaryProbe.Fixture();
        ClassicSwipeBoundaryProbe.check(!fixture.down(), "DOWN must stay native");
        ClassicSwipeBoundaryProbe.check(fixture.move(200 + sign * 50, 100),
                "initial horizontal MOVE must capture");
        ClassicSwipeBoundaryProbe.check(fixture.calls.isEmpty(), "MOVE must not switch");
        return fixture;
    }

    private static void assertReleased(ClassicSwipeBoundaryProbe.Fixture fixture,
            float sign, boolean commits) {
        Direction expected = sign < 0 ? Direction.NEXT : Direction.PREVIOUS;
        ClassicSwipeBoundaryProbe.check(fixture.calls.size() == (commits ? 1 : 0),
                "release callback count=" + fixture.calls.size() + ", directions=" + fixture.calls);
        ClassicSwipeBoundaryProbe.check(fixture.selected == (commits ? (sign < 0 ? 2 : 0) : 1),
                "release selected=" + fixture.selected);
        if (commits) ClassicSwipeBoundaryProbe.check(fixture.calls.get(0) == expected,
                "release must keep the captured direction");
    }

    private static void release(float sign, float dx, float dy, boolean commits) {
        ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
        // No MOVE at the release position: UP itself must use the final coordinates.
        fixture.up(200 + dx, 100 + dy);
        assertReleased(fixture, sign, commits);
        fixture.up(200 + dx, 100 + dy);
        assertReleased(fixture, sign, commits); // duplicate terminal delivery cannot repeat a switch
        if (!commits) {
            fixture.swipe(200 + sign * 50);
            assertReleased(fixture, sign, true); // cancellation leaves the next gesture usable
        }
    }

    public static void main(String[] args) {
        for (float sign : new float[]{-1, 1}) {
            String direction = sign < 0 ? "NEXT" : "PREVIOUS";
            scenario(direction + " retracts to origin", () -> release(sign, 0, 0, false));
            scenario(direction + " retracts within slop", () -> release(sign, sign * 7, 0, false));
            scenario(direction + " retracts exactly to slop", () -> release(sign, sign * 8, 0, false));
            scenario(direction + " crosses origin beyond opposite slop", () -> release(sign, -sign * 60, 0, false));
            scenario(direction + " crosses origin within opposite slop", () -> release(sign, -sign * 7, 0, false));
            scenario(direction + " ends on diagonal tie", () -> release(sign, sign * 30, 30, false));
            scenario(direction + " ends vertically dominant", () -> release(sign, sign * 30, 31, false));
            scenario(direction + " ends just beyond slop", () -> release(sign, sign * 9, 0, true));
            scenario(direction + " partial retraction still qualifies", () -> release(sign, sign * 30, 2, true));
            scenario(direction + " continues in captured direction", () -> release(sign, sign * 60, 0, true));
            scenario(direction + " remains horizontally dominant", () -> release(sign, sign * 30, 29, true));
            scenario(direction + " owned MOVE retracts then UP cancels", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.onTouchEvent(ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_MOVE, 200, 100));
                fixture.up(200, 100);
                assertReleased(fixture, sign, false);
            });
            scenario(direction + " owned UP intercept preserves cancellation", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                ClassicSwipeBoundaryProbe.check(fixture.view.onInterceptTouchEvent(
                        ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_UP, 200, 100)), "owned UP stays intercepted");
                fixture.up(200, 100);
                assertReleased(fixture, sign, false);
            });
            scenario(direction + " owned UP intercept emits exactly once", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                float end = 200 + sign * 50;
                ClassicSwipeBoundaryProbe.check(fixture.view.onInterceptTouchEvent(
                        ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_UP, end, 100)), "owned UP stays intercepted");
                fixture.up(end, 100);
                fixture.up(end, 100);
                assertReleased(fixture, sign, true);
            });
            scenario(direction + " retracts midstream and resumes before release", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.onTouchEvent(ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_MOVE, 200 + sign * 7, 100));
                fixture.view.onTouchEvent(ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_MOVE, 200 + sign * 30, 100));
                fixture.up(200 + sign * 30, 100);
                assertReleased(fixture, sign, true);
            });
            for (String scope : new String[]{null, "other-owner|root|selected",
                    "owner|other-root|selected", "owner|root|other-selected"}) {
                scenario(direction + " rejects revoked/changed scope=" + scope, () -> {
                    ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                    fixture.scope = scope;
                    fixture.up(200 + sign * 50, 100);
                    assertReleased(fixture, sign, false);
                });
            }
            scenario(direction + " pointer-up cannot resume a cancelled stream", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.onTouchEvent(new MotionEvent(MotionEvent.ACTION_POINTER_UP,
                        200 + sign * 50, 100, 1));
                fixture.up(200 + sign * 50, 100);
                assertReleased(fixture, sign, false);
            });
            scenario(direction + " multi-pointer release cannot commit", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP,
                        200 + sign * 50, 100, 2));
                assertReleased(fixture, sign, false);
            });
            for (String scope : new String[]{null, "other-owner|root|selected",
                    "owner|other-root|selected", "owner|root|other-selected"}) {
                scenario(direction + " changed owned-stream scope cannot revive=" + scope, () -> {
                    ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                    String original = fixture.scope;
                    fixture.scope = scope;
                    // Once captured, Android can route MOVE straight to onTouchEvent.
                    fixture.view.onTouchEvent(ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_MOVE,
                            200 + sign * 50, 100));
                    fixture.scope = original;
                    fixture.up(200 + sign * 50, 100);
                    assertReleased(fixture, sign, false);
                });
            }
            scenario(direction + " disabling an owned container rejects UP", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.setEnabled(false);
                fixture.up(200 + sign * 50, 100);
                assertReleased(fixture, sign, false);
            });
            scenario(direction + " disabled owned stream cannot revive", () -> {
                ClassicSwipeBoundaryProbe.Fixture fixture = capture(sign);
                fixture.view.setEnabled(false);
                fixture.view.onTouchEvent(ClassicSwipeBoundaryProbe.e(MotionEvent.ACTION_MOVE,
                        200 + sign * 50, 100));
                fixture.view.setEnabled(true);
                fixture.up(200 + sign * 50, 100);
                assertReleased(fixture, sign, false);
                fixture.swipe(200 + sign * 50);
                assertReleased(fixture, sign, true);
            });
        }
        for (String failure : failures) System.out.println("FAIL: " + failure);
        System.out.println("ClassicSwipeRetractionProbe: cases=" + cases + ", passed="
                + (cases - failures.size()) + ", failed=" + failures.size()
                + " (real production methods; Android boundary stubs, not device dispatch)");
        if (!failures.isEmpty()) throw new AssertionError("retracted/reversed releases must not switch: " + failures.size());
    }
}
