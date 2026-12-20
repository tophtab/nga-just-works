from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

MODULE = Path(__file__).resolve().parents[3]
MAIN = MODULE / "src/main/java"
APP = MAIN / "gov/anzong/androidnga/NgaClientApp.kt"
AUTO = MAIN / "gov/anzong/androidnga/util/AutoClearCache.kt"
POLICY = MAIN / "gov/anzong/androidnga/util/AutoClearCachePolicy.kt"
COORDINATOR = MAIN / "gov/anzong/androidnga/util/AppCacheCoordinator.kt"
SETTINGS = MAIN / "sp/phone/ui/fragment/SettingsFragment.java"
USER_MANAGER = MAIN / "sp/phone/common/UserManager.kt"
USER_MANAGER_IMPL = MAIN / "sp/phone/common/UserManagerImpl.kt"
STRINGS = MODULE / "src/main/res/values/settings_page_strings.xml"


def method(source, name):
    declaration = re.search(
        r"(?m)^\s*(?:(?:public|private|protected|internal|override|open|final|static)\s+)*"
        r"(?:fun\s+|[\w.<>]+\s+)" + re.escape(name) + r"\s*\(",
        source,
    )
    if declaration is None:
        raise AssertionError("missing method " + name)
    paren_depth = 1
    pos = declaration.end()
    while pos < len(source) and paren_depth > 0:
        paren_depth += (source[pos] == "(") - (source[pos] == ")")
        pos += 1
    if paren_depth != 0:
        raise AssertionError("unclosed parameter list for " + name)
    opening = source.index("{", pos)
    depth = 1
    for idx in range(opening + 1, len(source)):
        depth += (source[idx] == "{") - (source[idx] == "}")
        if depth == 0:
            return source[opening + 1:idx]
    raise AssertionError("unclosed method " + name)


class CacheClearContractTest(unittest.TestCase):
    def test_manual_completion_is_reported_by_shared_background_entry(self):
        clear = method(SETTINGS.read_text(), "clearCache")
        self.assertIn("AutoClearCache.clearManually(", clear)
        self.assertIn("result ->", clear)
        self.assertIn("AppCacheCoordinator.Result.CLEARED", clear)
        self.assertIn("ToastUtils.error", clear)
        self.assertNotIn("deleteDirectory", clear)
        self.assertNotIn("Coil.imageLoader(", clear)

    def test_application_configures_coil_image_loader(self):
        source = APP.read_text()
        self.assertIn("ImageLoaderFactory", source)
        self.assertIn("import coil.ImageLoaderFactory", source)
        loader = method(source, "newImageLoader")
        self.assertIn("ImageLoader.Builder(this)", loader)
        self.assertIn("MemoryCache.Builder(this)", loader)
        self.assertIn("DiskCache.Builder()", loader)
        self.assertIn("AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY", loader)
        self.assertIn("maxSizeBytes(", loader)
        self.assertIn("256L * 1024L * 1024L", source)
        install_pos = source.index("AutoClearCache.install(this)")
        transfer_pos = source.index("PreferenceUtils.transfer(this)")
        self.assertGreater(install_pos, transfer_pos)

    def test_automatic_and_manual_call_the_same_owner_coordinator(self):
        source = AUTO.read_text()
        self.assertIn("clearOnWorker(", method(source, "checkOnWorker"))
        self.assertIn("clearOnWorker(", method(source, "clearManually"))
        worker = method(source, "clearOnWorker")
        self.assertIn("AppCacheCoordinator.clear(", worker)
        self.assertIn("ProfileCacheStore.clearAll(", worker)
        self.assertIn("Coil.imageLoader(", worker)
        self.assertIn("memoryCache?.clear()", worker)
        self.assertIn("diskCache?.clear()", worker)
        self.assertIn("AutoClearCachePolicy.clearLegacyImageCache(", worker)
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
        policy = POLICY.read_text()
        self.assertIn('const val IMAGE_CACHE_DIRECTORY = "image_cache"', policy)
        self.assertIn("fun clearLegacyImageCache(", policy)

    def test_avatar_preferences_must_commit_and_read_back_before_reporting_success(self):
        interface = USER_MANAGER.read_text()
        implementation = USER_MANAGER_IMPL.read_text()
        source = COORDINATOR.read_text()
        self.assertIn("fun clearAvatarUrl(): Boolean", interface)
        self.assertIn("fun clearAvatarUrl(): Boolean", implementation)
        clear_avatar = method(implementation, "clearAvatarUrl")
        self.assertIn("commit()", clear_avatar)
        self.assertIn("preferences.all.isEmpty()", clear_avatar)
        self.assertIn("fun clearAvatarUrls(): Boolean", source)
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
