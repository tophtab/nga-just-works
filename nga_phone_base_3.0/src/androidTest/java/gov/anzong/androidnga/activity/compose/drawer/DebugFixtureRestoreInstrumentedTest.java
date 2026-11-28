package gov.anzong.androidnga.activity.compose.drawer;

import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Explicit opt-in teardown utility, never part of ordinary tests or production startup. */
@RunWith(AndroidJUnit4.class)
public class DebugFixtureRestoreInstrumentedTest {
    @Test public void restoreOnlyExplicitlySuppliedFixturePreferences() {
        var arguments = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("Manual fixture cleanup only", "true".equals(arguments.getString("restoreFixturePreferences")));
        String hide = arguments.getString("originalHidePostReply");
        String style = arguments.getString("originalBottomBarStyle");
        String layout = arguments.getString("originalHomeLayout");
        assertTrue(hide == null || hide.equals("true") || hide.equals("false"));
        assertTrue(style == null || style.equals("classic") || style.equals("floating") || style.equals("os4"));
        assertTrue(layout == null || layout.equals("fill") || layout.equals("compact"));
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SharedPreferences preferences = PreferenceUtils.getDefaultPreferences();
            SharedPreferences.Editor editor = preferences.edit();
            if (hide != null) editor.putBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, Boolean.parseBoolean(hide));
            if (style != null) editor.putString(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, style);
            if (layout != null) editor.putString(PreferenceKey.KEY_HOME_LAYOUT, layout);
            assertTrue(editor.commit());
            if (hide != null) assertEquals(Boolean.parseBoolean(hide), preferences.getBoolean(PreferenceKey.HIDE_POST_REPLY_ON_SCROLL, false));
            if (style != null) assertEquals(style, preferences.getString(PreferenceKey.KEY_MIUIX_BOTTOM_BAR_STYLE, null));
            if (layout != null) assertEquals(layout, preferences.getString(PreferenceKey.KEY_HOME_LAYOUT, null));
        });
    }
}
