from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java/gov/anzong/androidnga/activity"


def source(path):
    file = path if isinstance(path, Path) else JAVA / path
    return file.read_text(encoding="utf-8") if file.is_file() else ""


def method(text, signature):
    start = text.index(signature)
    left = text.index("{", start)
    depth = 1
    for index in range(left + 1, len(text)):
        if text[index] == "{": depth += 1
        if text[index] == "}": depth -= 1
        if depth == 0: return text[left + 1:index]
    raise AssertionError("Unclosed method: " + signature)


class AvatarChangeFlowContractTest(unittest.TestCase):
    def test_public_entry_launches_android_image_picker_without_url_activity(self):
        flow = source("AvatarChangeFlow.java")
        self.assertIn("public static void start(FragmentActivity activity, Runnable onSuccess)", flow)
        for guard in ("AvatarChangePickerFragment", "isStateSaved()", "findFragmentByTag", "commitNow()"):
            self.assertIn(guard, flow)
        self.assertNotIn("AvatarPostActivity.class", flow)
        picker = source("AvatarChangePickerFragment.java")
        self.assertIn("ActivityResultContracts.PickVisualMedia", picker)
        self.assertIn("PickVisualMedia.ImageOnly.INSTANCE", picker)
        self.assertIn("picker.launch", picker)

    def test_selection_only_prepares_preview_and_confirm_owns_upload(self):
        picker = source("AvatarChangePickerFragment.java")
        selected = method(picker, "private void selected(")
        self.assertIn("AvatarImageInput.prepare", selected)
        self.assertIn("session.previewReady()", selected)
        self.assertNotIn("new AvatarFileUploadTask", selected)
        self.assertNotIn("new AvatarSetTask", selected)
        confirm = method(picker, "private void confirm()")
        self.assertLess(confirm.index("session.confirm()"), confirm.index("new AvatarFileUploadTask"))
        self.assertIn("selectedUri, prepared, this::mayContinue", confirm)

    def test_success_handoff_is_after_server_validation_and_keeps_pinned_owner(self):
        picker = source("AvatarChangePickerFragment.java")
        complete = method(picker, "public int finishUpload(")
        self.assertLess(complete.index("session.uploadComplete()"), complete.index("new AvatarSetTask"))
        self.assertIn("endpoint, cookie, picUrl, this::mayContinue", complete)
        self.assertLess(complete.index("if (!success)"), complete.index("successCallback.run()"))
        self.assertLess(complete.index("session.succeed()"), complete.index("successCallback.run()"))
        self.assertIn("setAvatarUrl(ownerUid, picUrl)", complete)
        task = source("AvatarSetTask.java")
        for token in ("AvatarPostAction", "HttpPostClient", "AvatarReplyParser.isSuccess", "mayContinue()"):
            self.assertIn(token, task)

    def test_uri_and_image_are_bounded_and_snapshotted_without_file_paths(self):
        image = source("AvatarImageInput.java")
        for token in ('"content".equals(uri.getScheme())', "getAuthority()", "readBounded", "inJustDecodeBounds",
                      "sampleSize", "Bitmap.CompressFormat.PNG", "copyUploadBytes", "Arrays.fill"):
            self.assertIn(token, image)
        for forbidden in ("_data", "getDataColumn", "takePersistableUriPermission", "getPath()"):
            self.assertNotIn(forbidden, image)
        policy = source("AvatarImagePolicy.java")
        for token in ("MAX_BYTES", "MAX_PIXELS", "MAX_DIMENSION", "isAllowed", "image/svg"):
            if token != "image/svg": self.assertIn(token, policy)
        self.assertNotIn('type.equals("image/svg+xml")', policy)

    def test_upload_has_cancellation_timeouts_closed_streams_and_failure_callback(self):
        task = source(ROOT / "src/main/java/sp/phone/task/AvatarFileUploadTask.java")
        self.assertIn("transport.send(snapshot)", task)
        self.assertNotIn("myauth.us", task)
        task += source(ROOT / "src/main/java/sp/phone/task/AvatarAttachmentUpload.java")
        for token in ("prepared.copyUploadBytes()", "AvatarImagePolicy.MAX_BYTES", "try (OutputStream", "try (InputStream",
                      "setConnectTimeout", "setReadTimeout", "setInstanceFollowRedirects(false)", "cancelUpload", "failedUpload()"):
            self.assertIn(token, task)
        self.assertNotIn("printStackTrace", task)
        self.assertNotIn("NLog.", task)

    def test_account_changes_and_cancel_failures_never_refresh(self):
        picker = source("AvatarChangePickerFragment.java")
        for token in ("ProfileActionOwner", "sameSession", "observeForever", "removeObserver", "RESULT_CANCELED", "isFinishing", "savedInstanceState != null"):
            self.assertIn(token, picker)
        failure = method(picker, "private void fail(int message)")
        self.assertIn("session.cancel()", failure)
        self.assertNotIn("successCallback.run()", failure)
        self.assertNotIn("onSuccess.run()", failure)
        cleanup = method(picker, "private void cleanup()")
        for token in ("cancelUpload()", "cancelPost()", "surface.close()", "prepared.release()", "cookie = null"):
            self.assertIn(token, cleanup)

    def test_preview_is_one_bottom_floating_window_and_buttons_do_not_scroll(self):
        surface = source("AvatarChangePreviewSurface.kt")
        for token in ("isMiuixHost(activity)", "WindowDialog(", "largeScreen = false", "defaultWindowInsetsPadding = true",
                      "outsideMargin = DialogDefaults.outsideMargin", "weight(1f, fill = false)", "verticalScroll", "Gravity.BOTTOM",
                      "AndroidColor.TRANSPARENT", "cancelRequested", "busyMessage == 0", "setViewTreeNavigationEventDispatcherOwner"):
            self.assertIn(token, surface)
        self.assertLess(surface.index('testTag("avatar_change_preview_scroll")'), surface.index('testTag("avatar_change_actions")'))
        self.assertIn("androidx.appcompat.R.attr.colorAccent", surface)

    def test_avatar_post_request_is_https_pinned_and_never_reads_live_cookie(self):
        client = source("AvatarPostClient.java")
        for token in ("extends HttpPostClient", '"https".equals(url.getProtocol())', "getCookie()", "setFixedLengthStreamingMode",
                      "setInstanceFollowRedirects(false)", "setConnectTimeout", "setReadTimeout", "allowed.getAsBoolean()"):
            self.assertIn(token, client)
        self.assertNotIn("UserManager", client)
        self.assertNotIn("PhoneConfiguration", client)
        self.assertNotIn("NLog.", client)

    def test_legacy_activity_is_only_compatibility_forwarder(self):
        legacy = source("AvatarPostActivity.java")
        self.assertIn("AvatarChangeFlow.start", legacy)
        for token in ("EditText", "ArticlePostTask", "AvatarFileUploadTask", "activity_change_avatar", "getDataColumn"):
            self.assertNotIn(token, legacy)
        self.assertIn('setResult(123, new Intent().putExtra("avatar"', legacy)

    def test_feature_resources_are_valid_and_translated(self):
        # Only the two repository-owned feature XML files are parsed; no external/untrusted XML.
        names = []
        for qualifier in ("values", "values-en"):
            root = ET.parse(ROOT / "src/main/res" / qualifier / "avatar_change_flow.xml").getroot()
            names.append({child.attrib["name"] for child in root})
        self.assertEqual(names[0], names[1])
        references = set(re.findall(r"R\.string\.(avatar_change_[a-z_]+)", "\n".join(source(name) for name in
                                  ("AvatarChangePickerFragment.java", "AvatarChangePreviewSurface.kt"))))
        self.assertTrue(references <= names[0])


if __name__ == "__main__":
    unittest.main(verbosity=2)
