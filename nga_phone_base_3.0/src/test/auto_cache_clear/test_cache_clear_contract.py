from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

MODULE = Path(__file__).resolve().parents[3]
MAIN = MODULE / "src/main/java"
AUTO = MAIN / "gov/anzong/androidnga/util/AutoClearCache.java"
SETTINGS = MAIN / "sp/phone/ui/fragment/SettingsFragment.java"
COORDINATOR = MAIN / "gov/anzong/androidnga/util/AppCacheCoordinator.java"
STRINGS = MODULE / "src/main/res/values/settings_page_strings.xml"


def method(source, name):
    declaration = re.search(r"(?m)^\s*(?:public|private|protected)\s+(?:static\s+)?[\w.<>]+\s+"
                            + re.escape(name) + r"\(", source)
    if declaration is None:
        raise AssertionError("missing method " + name)
    opening = source.index("{", declaration.end())
    depth = 1
    for pos in range(opening + 1, len(source)):
        depth += (source[pos] == "{") - (source[pos] == "}")
        if depth == 0:
            return source[opening + 1:pos]
    raise AssertionError("unclosed method " + name)


class CacheClearContractTest(unittest.TestCase):
    def test_manual_completion_is_reported_by_shared_background_entry(self):
        clear = method(SETTINGS.read_text(), "clearCache")
        self.assertIn("AutoClearCache.clearManually(", clear)
        self.assertIn("result ->", clear)
        self.assertIn("AppCacheCoordinator.Result.CLEARED", clear)
        self.assertIn("ToastUtils.error", clear)
        self.assertNotIn("deleteDirectory", clear)
        self.assertNotIn("Glide.get", clear)

    def test_automatic_and_manual_call_the_same_owner_coordinator(self):
        source = AUTO.read_text()
        self.assertIn("clearOnWorker(", method(source, "checkOnWorker"))
        self.assertIn("clearOnWorker(", method(source, "clearManually"))
        worker = method(source, "clearOnWorker")
        self.assertIn("AppCacheCoordinator.clear(", worker)
        self.assertIn("ProfileCacheStore.clearAll(", worker)
        self.assertIn("clearDiskCache()", worker)
        self.assertIn("clearAvatarUrl()", worker)
        self.assertNotIn("deleteDirectory", source)
        self.assertNotIn('getDir("awp"', source)
        self.assertNotIn('getDir("sogou_webview"', source)

    def test_coordinator_revalidates_and_verifies_not_just_counts(self):
        self.assertTrue(COORDINATOR.is_file(), "shared cache owner coordinator is missing")
        source = COORDINATOR.read_text()
        self.assertIn("owners.clearProfiles()", source)
        self.assertIn("owners.clearImages()", source)
        self.assertIn("AutoClearCachePolicy.areOwnedCachesCleared(", source)
        self.assertGreaterEqual(source.count("AutoClearCachePolicy.safeAppCacheBytes("), 2)

    def test_avatar_preferences_must_commit_and_read_back_before_reporting_success(self):
        interface = (MAIN / "sp/phone/common/UserManager.java").read_text()
        implementation = (MAIN / "sp/phone/common/UserManagerImpl.java").read_text()
        source = COORDINATOR.read_text()
        self.assertIn("boolean clearAvatarUrl()", interface)
        self.assertIn("boolean clearAvatarUrl()", implementation)
        self.assertIn("commit()", method(implementation, "clearAvatarUrl"))
        self.assertIn("mAvatarPreferences.getAll().isEmpty()", method(implementation, "clearAvatarUrl"))
        self.assertIn("boolean clearAvatarUrls()", source)
        self.assertIn("if (!owners.clearAvatarUrls())", method(source, "clear"))

    def test_exact_title_values_and_combined_cache_meaning(self):
        # Only the repository's own checked-in settings resource is parsed, never remote XML.
        strings = ET.parse(STRINGS).getroot()
        self.assertEqual("自动清除缓存", strings.findtext("string[@name='settings_auto_cache_cleanup_title']"))
        entries = [item.text or "" for item in strings.findall("string-array[@name='auto_cache_cleanup_entries']/item")]
        values = [item.text or "" for item in strings.findall("string-array[@name='auto_cache_cleanup_values']/item")]
        self.assertEqual(["0", "50", "100", "200"], values)
        self.assertEqual(["不清除", "50 MB", "100 MB", "200 MB"], entries)


if __name__ == "__main__":
    unittest.main()
