package gov.anzong.androidnga.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.window.WindowSdkExtensions;
import androidx.window.embedding.DividerAttributes;
import androidx.window.embedding.EmbeddingAnimationBackground;
import androidx.window.embedding.EmbeddingAnimationParams;
import androidx.window.embedding.SplitAttributes;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;

/** Verifies configuration gates, not actual OEM split animations on unsupported devices. */
@RunWith(AndroidJUnit4.class)
public class TabletSplitAttributesInstrumentedTest {
    @Test
    public void opaqueTransitionBackgroundAndAllAnimationsRespectExtensionGates() throws Exception {
        Method create = TabletSplit.class.getDeclaredMethod("splitAttributes", int.class);
        create.setAccessible(true);
        int actualVersion = WindowSdkExtensions.getInstance().getExtensionVersion();
        try {
            for (int extension : new int[] {0, 4, 5, 6, 7, 8}) {
                final int testedVersion = extension;
                WindowSdkExtensions.Companion.overrideDecorator(original -> new WindowSdkExtensions() {
                    @Override
                    public int getExtensionVersion() {
                        return testedVersion;
                    }
                });
                for (int color : new int[] {Color.rgb(245, 245, 245), Color.rgb(24, 24, 24)}) {
                    SplitAttributes attributes = (SplitAttributes) create.invoke(TabletSplit.INSTANCE, color);
                    assertEquals(SplitAttributes.SplitType.ratio(0.5f), attributes.getSplitType());
                    EmbeddingAnimationParams animation = attributes.getAnimationParams();
                    if (extension >= 5) {
                        assertTrue(animation.getAnimationBackground() instanceof EmbeddingAnimationBackground.ColorBackground);
                        assertEquals(color, ((EmbeddingAnimationBackground.ColorBackground) animation.getAnimationBackground()).getColor());
                    } else {
                        assertEquals(EmbeddingAnimationBackground.DEFAULT, animation.getAnimationBackground());
                    }
                    EmbeddingAnimationParams.AnimationSpec expectedAnimation = EmbeddingAnimationParams.AnimationSpec.DEFAULT;
                    assertEquals("open animation at extension " + extension, expectedAnimation, animation.getOpenAnimation());
                    assertEquals("close animation at extension " + extension, expectedAnimation, animation.getCloseAnimation());
                    assertEquals("change animation at extension " + extension, expectedAnimation, animation.getChangeAnimation());
                    assertEquals("Fixed 1:1 has no divider or drag affordance", DividerAttributes.NO_DIVIDER, attributes.getDividerAttributes());
                    assertTrue(!(attributes.getDividerAttributes() instanceof DividerAttributes.DraggableDividerAttributes));
                }
                WindowSdkExtensions.Companion.reset();
            }
        } finally {
            WindowSdkExtensions.Companion.reset();
        }
        assertEquals(actualVersion, WindowSdkExtensions.getInstance().getExtensionVersion());
    }
}
