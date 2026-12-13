package gov.anzong.androidnga.activity.compose.drawer;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.Test;

/** Source-wiring checks only; Android layout and popup execution need the main-agent gate. */
public class ProfileActionsUxContractTest {
    private static final Path MAIN = root().resolve("nga_phone_base_3.0/src/main");
    private static final String DRAWER = "java/gov/anzong/androidnga/activity/compose/drawer/";

    @Test public void publisherOrdersAvailableActionsWithoutReplacingTheActionFence() throws Exception {
        String actions = compact(read(DRAWER + "MiuixMyProfileActions.kt"));
        assertTrue("Common actions must use the goal-based presentation order before creating grid entries",
                actions.contains("ProfileActionOrder.ordered("));
        assertTrue("Availability and guarded execution still belong to the existing fence",
                actions.contains("MiuixMyProfileActionFence.selection(current,banned)"));
        assertTrue(actions.contains("filterNot{it==Action.SIGNATURE}"));
        assertTrue(actions.contains("onClick=fence.guard(lease,action,banned)"));
    }

    private static String read(String relative) throws Exception {
        return Files.readString(MAIN.resolve(relative), StandardCharsets.UTF_8);
    }

    private static String compact(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//.*$", "").replaceAll("\\s+", "");
    }

    private static Path root() {
        for (Path path = Path.of(System.getProperty("user.dir")).toAbsolutePath(); path != null; path = path.getParent()) {
            if (Files.isDirectory(path.resolve("nga_phone_base_3.0/src/main"))) return path;
        }
        throw new AssertionError("Run from the repository or one of its modules");
    }
}
