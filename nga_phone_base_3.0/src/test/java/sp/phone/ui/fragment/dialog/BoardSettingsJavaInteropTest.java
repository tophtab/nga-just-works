package sp.phone.ui.fragment.dialog;

import static org.junit.Assert.*;
import org.junit.Test;

/** Compile and exercise the real Kotlin static/getter API used by the Java dialog owners. */
public class BoardSettingsJavaInteropTest {
    @Test public void addFormExportsTypedIdsToJava() {
        BoardSettingsInput.Value value = BoardSettingsInput.parse(" 个人版 ", "-7", "");
        assertNotNull(value);
        assertEquals("个人版", value.getName());
        assertEquals(-7, value.getFid());
        assertEquals(0, value.getStid());
        assertNull(BoardSettingsInput.parse("版面", "NaN", ""));
    }

    @Test public void urlFormExportsTheExistingRouteAndCanonicalPathToJava() {
        BoardUrlInput.Target value = BoardUrlInput.parse("https://bbs.nga.cn/read.php?tid=11&pid=22");
        assertNotNull(value);
        assertEquals(BoardUrlInput.Destination.TOPIC, value.getDestination());
        assertEquals("read.php?pid=22&tid=11", value.getPath());
        assertNull(BoardUrlInput.parse("read.php?tid=0"));
    }
}
