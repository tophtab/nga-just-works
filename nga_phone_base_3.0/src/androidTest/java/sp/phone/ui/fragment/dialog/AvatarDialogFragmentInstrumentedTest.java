package sp.phone.ui.fragment.dialog;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.Before;
import org.junit.After;
import org.junit.runner.RunWith;

import gov.anzong.androidnga.activity.SettingsActivity;
import gov.anzong.androidnga.base.util.PreferenceUtils;
import gov.anzong.androidnga.common.PreferenceKey;
import sp.phone.common.Constants;

/** Exercises the real DialogFragment lifecycle, including BaseDialogFragment.onResume. */
@RunWith(AndroidJUnit4.class)
public class AvatarDialogFragmentInstrumentedTest {
    private String previousUiStyle;

    @Before
    public void selectClassicForTheseNativeDialogRegressions() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SharedPreferences preferences = PreferenceUtils.getDefaultPreferences();
            previousUiStyle = preferences.getString(PreferenceKey.KEY_UI_STYLE, null);
            preferences.edit().putString(PreferenceKey.KEY_UI_STYLE, Constants.UI_STYLE_CLASSIC).commit();
        });
    }

    @After
    public void restoreAppearance() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SharedPreferences.Editor editor = PreferenceUtils.getDefaultPreferences().edit();
            if (previousUiStyle == null) editor.remove(PreferenceKey.KEY_UI_STYLE);
            else editor.putString(PreferenceKey.KEY_UI_STYLE, previousUiStyle);
            editor.commit();
        });
    }

    @Test
    public void restoredAvatarStillClosesAfterItsListenerIsRebound() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(activity -> {
                Bundle arguments = new Bundle();
                arguments.putString("name", "Restored avatar regression");
                AvatarDialogFragment fragment = new AvatarDialogFragment();
                fragment.setArguments(arguments);
                fragment.showNow(activity.getSupportFragmentManager(), "restored-avatar");
            });
            scenario.recreate();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                AvatarDialogFragment fragment = (AvatarDialogFragment) activity.getSupportFragmentManager()
                        .findFragmentByTag("restored-avatar");
                assertNotNull(fragment);
                AlertDialog dialog = (AlertDialog) fragment.requireDialog();
                assertTrue(dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                org.junit.Assert.assertNull(activity.getSupportFragmentManager().findFragmentByTag("restored-avatar"));
                assertFalse(activity.isFinishing());
            });
        }
    }

    @Test
    public void closeButtonDismissesAvatarWithoutFinishingItsHost() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            AvatarDialogFragment[] fragment = new AvatarDialogFragment[1];
            scenario.onActivity(activity -> {
                Bundle arguments = new Bundle();
                arguments.putString("name", "Avatar close regression");
                arguments.putString("url", "");
                fragment[0] = new AvatarDialogFragment();
                fragment[0].setArguments(arguments);
                fragment[0].showNow(activity.getSupportFragmentManager(), "avatar-close-regression");
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                AlertDialog dialog = (AlertDialog) fragment[0].requireDialog();
                assertTrue(dialog.isShowing());
                assertNotNull(dialog.getButton(DialogInterface.BUTTON_POSITIVE));
                assertTrue(dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                assertFalse("Closing an avatar must not finish the thread/home activity", activity.isFinishing());
                assertFalse("The positive button must dismiss the real avatar dialog", fragment[0].isAdded());
            });
        }
    }
}
