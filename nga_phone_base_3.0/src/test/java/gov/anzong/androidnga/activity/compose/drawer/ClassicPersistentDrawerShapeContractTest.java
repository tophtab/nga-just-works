package gov.anzong.androidnga.activity.compose.drawer;

import static org.junit.Assert.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Source ownership guards, not a rendered frame or device pixel test. */
public class ClassicPersistentDrawerShapeContractTest {
    private static File root() {
        File current = new File(System.getProperty("user.dir"));
        while (current != null && !new File(current, "nga_phone_base_3.0/src/main").isDirectory()) current = current.getParentFile();
        if (current == null) throw new AssertionError("Repository unavailable");
        return current;
    }
    private static String source(String file) throws Exception {
        return new String(Files.readAllBytes(new File(root(),
            "nga_phone_base_3.0/src/main/java/gov/anzong/androidnga/activity/compose/drawer/" + file).toPath()), StandardCharsets.UTF_8);
    }

    @Test public void persistentDrawerIsSquareWhileModalKeepsTheMaterialDefaultShape() throws Exception {
        String source = source("NavigationDrawerFragment.kt");
        int sheet = source.indexOf("ModalDrawerSheet(");
        assertTrue(sheet >= 0);
        String arguments = source.substring(sheet, source.indexOf("Column(", sheet));
        assertTrue("Only the permanent tablet sheet must stop clipping its top/end corner",
            arguments.replaceAll("\\s+", "").contains(
                "drawerShape=if(isPersistent)RectangleShapeelseDrawerDefaults.shape"));
        assertTrue(source.contains("import androidx.compose.ui.graphics.RectangleShape"));
        assertFalse("Shape must follow current layout mode, not a remembered first mode",
            arguments.contains("remember"));
    }

    @Test public void shapeChangeDoesNotChangeInsetsHeaderOrPersistentLayoutThresholds() throws Exception {
        String source = source("NavigationDrawerFragment.kt").replaceAll("\\s+", "");
        assertTrue(source.contains("DrawerDefaults.windowInsets.exclude(WindowInsets.statusBars)"));
        assertTrue(source.contains("else{DrawerDefaults.windowInsets}"));
        assertTrue(source.contains(".background(MaterialTheme.colorScheme.primary).then(if(isPersistent)Modifier.statusBarsPadding()elseModifier).height(160.dp)"));
        assertTrue(source.contains(".clip(shape=CircleShape)"));
        String layout = source("HomeDrawerLayout.kt");
        assertTrue(layout.contains("availableWidthDp >= maxOf(600f, drawerWidthDp + 360f)"));
    }
}
