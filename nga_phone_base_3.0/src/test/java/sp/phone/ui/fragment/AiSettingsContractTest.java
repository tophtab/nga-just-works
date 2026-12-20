package sp.phone.ui.fragment;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Host-side security contracts for the Compose AI settings screen. */
public class AiSettingsContractTest {

    @Test
    public void apiKeyBypassesAutomaticPreferenceAndViewPersistence() throws Exception {
        assertFalse("Legacy preference XML must stay removed",
                Files.exists(Paths.get("src/main/res/xml/settings_ai.xml")));

        String source = readSource("sp/phone/ui/fragment/SettingsAiFragment.kt");
        assertTrue(source.contains("ai_settings_api_key"));
        assertFalse(source.contains("androidx.preference"));
        assertFalse(source.contains("SharedPreferences"));
        assertFalse(source.contains("PreferenceUtils"));
        assertFalse(source.contains("putString("));
        assertFalse(source.contains("rememberSaveable"));
        assertFalse(source.contains("mutableStateOf(mPendingApiKey"));
        assertFalse(source.contains("mutableStateOf(config.apiKey"));
        assertTrue(source.contains("mutableStateOf(if (secret) \"\" else mEndpoint)"));
        assertTrue(source.contains("PasswordVisualTransformation()"));
        assertTrue(source.contains("KeyboardType.Password"));
        assertTrue(source.contains("autoCorrectEnabled = false"));
        assertTrue(source.contains("WindowManager.LayoutParams.FLAG_SECURE"));
        assertTrue(source.contains("draft = \"\""));
        assertTrue(source.contains("if (value.trim().isNotEmpty())"));
        assertFalse(source.contains("AlertDialog.Builder"));
    }

    private static String readSource(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/java", path)), StandardCharsets.UTF_8);
    }
}
