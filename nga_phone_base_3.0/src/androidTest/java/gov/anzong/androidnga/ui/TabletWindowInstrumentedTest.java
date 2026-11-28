package gov.anzong.androidnga.ui;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.window.WindowSdkExtensions;
import androidx.window.embedding.SplitController;
import androidx.window.layout.WindowMetrics;
import androidx.window.layout.WindowMetricsCalculator;

import org.junit.Test;
import org.junit.runner.RunWith;

import gov.anzong.androidnga.activity.SettingsActivity;

/** Device execution is opt-in; reports capability rather than assuming OEM embedding support. */
@RunWith(AndroidJUnit4.class)
public class TabletWindowInstrumentedTest {
    @Test
    public void tabletIdentitySurvivesNarrowPaneResources() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(activity -> {
                WindowMetrics maximum = WindowMetricsCalculator.getOrCreate()
                        .computeMaximumWindowMetrics(activity);
                float density = activity.getResources().getDisplayMetrics().density;
                int shortSideDp = Math.round(Math.min(maximum.getBounds().width(), maximum.getBounds().height()) / density);
                org.junit.Assume.assumeTrue("This regression requires a tablet-sized display", shortSideDp >= 600);
                Configuration pane = new Configuration(activity.getResources().getConfiguration());
                pane.screenWidthDp = 400;
                pane.screenHeightDp = 800;
                pane.smallestScreenWidthDp = 400;
                Resources paneResources = activity.createConfigurationContext(pane).getResources();
                Context narrowPane = new ContextWrapper(activity) {
                    @Override
                    public Context getApplicationContext() {
                        return this;
                    }

                    @Override
                    public Resources getResources() {
                        return paneResources;
                    }
                };
                assertTrue("A narrow pane must not hide tablet settings", TabletSplit.isTabletDevice(narrowPane));
            });
        }
    }

    @Test
    public void tabletIdentityIsNotCachedAcrossFoldOrPhoneRotation() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(activity -> {
                WindowMetrics original = WindowMetricsCalculator.getOrCreate().computeMaximumWindowMetrics(activity);
                try {
                    assertIdentityForMaximum(activity, 1280, 800, true);
                    assertIdentityForMaximum(activity, 393, 852, false);
                    assertIdentityForMaximum(activity, 852, 393, false);
                    assertIdentityForMaximum(activity, 800, 1280, true);
                    assertIdentityForMaximum(activity, 393, 852, false);
                } finally {
                    WindowMetricsCalculator.reset();
                }
                org.junit.Assert.assertEquals(original.getBounds(), WindowMetricsCalculator.getOrCreate()
                        .computeMaximumWindowMetrics(activity).getBounds());
            });
        }
    }

    private static void assertIdentityForMaximum(SettingsActivity activity, int widthDp, int heightDp, boolean expected) {
        WindowMetricsCalculator.overrideDecorator(original -> new WindowMetricsCalculator() {
            @Override
            public WindowMetrics computeCurrentWindowMetrics(android.app.Activity host) {
                return original.computeCurrentWindowMetrics(host);
            }

            @Override
            public WindowMetrics computeMaximumWindowMetrics(android.app.Activity host) {
                return new WindowMetrics(new android.graphics.Rect(0, 0, widthDp, heightDp), 1f);
            }
        });
        org.junit.Assert.assertEquals("Device identity must follow the current maximum window", expected,
                TabletSplit.isTabletDevice(activity));
        WindowMetricsCalculator.reset();
    }

    @Test
    public void reportsActualEmbeddingAndWindowCapability() {
        try (ActivityScenario<SettingsActivity> scenario = ActivityScenario.launch(SettingsActivity.class)) {
            scenario.onActivity(activity -> {
                WindowMetricsCalculator calculator = WindowMetricsCalculator.getOrCreate();
                WindowMetrics maximum = calculator.computeMaximumWindowMetrics(activity);
                WindowMetrics current = calculator.computeCurrentWindowMetrics(activity);
                Bundle report = new Bundle();
                report.putString("stream", "\nNGA_TABLET_CAPABILITY: embedding="
                        + SplitController.getInstance(activity).getSplitSupportStatus()
                        + ", extension=" + WindowSdkExtensions.getInstance().getExtensionVersion()
                        + ", maximum=" + maximum.getBounds().toShortString()
                        + ", current=" + current.getBounds().toShortString()
                        + ", density=" + activity.getResources().getDisplayMetrics().density
                        + ", tablet=" + TabletSplit.isTabletDevice(activity) + "\n");
                InstrumentationRegistry.getInstrumentation().sendStatus(0, report);
                assertTrue(maximum.getBounds().width() > 0);
                assertTrue(maximum.getBounds().height() > 0);
            });
        }
    }
}
