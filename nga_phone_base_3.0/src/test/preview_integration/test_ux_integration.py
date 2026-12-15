"""Cross-feature wiring only. These tests do not assert rendered device UI."""
import re
import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

SRC = Path(__file__).resolve().parents[2] / 'main'
APP = SRC / 'java/gov/anzong/androidnga'
PHONE = SRC / 'java/sp/phone'
ANDROID = '{http://schemas.android.com/apk/res/android}'


class PreviewIntegration(unittest.TestCase):
    def test_avatar_upload_uses_nga_attachment_protocol_after_confirmation(self):
        picker = (APP / 'activity/AvatarChangePickerFragment.java').read_text()
        task = (PHONE / 'task/AvatarFileUploadTask.java').read_text()
        self.assertNotIn('myauth.us', task)
        self.assertIn('AvatarAttachmentUpload', task)
        self.assertLess(picker.index('session.confirm()'), picker.index('new AvatarFileUploadTask('))
        self.assertIn('session.uploadComplete()', picker)
        self.assertLess(picker.index('session.uploadComplete()'), picker.index('new AvatarSetTask('))

    def test_photo_picker_is_the_only_avatar_entry(self):
        self.assertNotIn('AvatarPostActivity', (SRC / 'AndroidManifest.xml').read_text())
        for name in ('activity/ProfileActivity.java', 'activity/compose/drawer/MiuixMyProfileActions.kt'):
            source = (APP / name).read_text()
            self.assertIn('AvatarChangeFlow.start(', source)
            self.assertNotIn('AvatarPostActivity', source)
        profile = (APP / 'activity/ProfileActivity.java').read_text()
        self.assertNotIn('mAvatarEditGeneration', profile)
        self.assertIn('isSameLoginGeneration', profile)
        self.assertIn('invalidateProfileDataAndRefresh()', profile)

    def test_confirmations_registered_and_revalidate_deletion(self):
        self.assertIn('MiuixConfirmationDialogs.install();', (APP / 'NgaClientApp.java').read_text())
        listing = (APP / 'ui/miuix/MiuixTopicList.kt').read_text()
        self.assertIn('MiuixConfirmationDialog(', listing)
        self.assertNotIn('WindowDialog(', listing)
        self.assertIn('it.source === confirmed.row.source', listing)
        self.assertIn('confirmEnabled = canDelete', listing)

    def test_settings_cache_runtime_and_board_tools_are_connected(self):
        # Only the local project resource is parsed, never user or server input.
        settings = ET.parse(SRC / 'res/xml/settings.xml').getroot()
        others, = [node for node in settings if node.get(ANDROID+'title') == '其他设置']
        by_key = [node.get(ANDROID+'key') for node in others]
        cleanup = list(others)[by_key.index('key_clear_cache') + 1]
        policy = (APP / 'util/AutoClearCachePolicy.java').read_text()
        match = re.search(r'PREFERENCE_KEY\s*=\s*"([^"]+)"', policy)
        if not match:
            self.fail('Auto-cleanup has no preference key')
        key = match.group(1)
        self.assertEqual(key, cleanup.get(ANDROID+'key'))
        self.assertEqual('0', cleanup.get(ANDROID+'defaultValue'))
        self.assertIn('AutoClearCache.install(this)', (APP / 'NgaClientApp.java').read_text())
        for fragment in ('SettingsAiFragment', 'SettingsLabFragment'):
            self.assertTrue(any(fragment in node.get(ANDROID+'fragment','') for node in others))
        actions = (PHONE / 'ui/fragment/dialog/BoardSettingsActions.java').read_text()
        self.assertIn('BoardSettingsActions.show(', (PHONE / 'ui/fragment/SettingsFragment.java').read_text())
        for name in ('board_add_by_id', 'board_read_url', 'board_clear_favorites'):
            self.assertEqual(1, sum(n.get(ANDROID+'key') == name for n in settings.iter()))
            self.assertIn(name, actions)

    def test_reply_activity_has_one_editor_and_one_submission(self):
        host = (APP / 'activity/PostActivity.java').read_text()
        self.assertEqual(1, host.count('new TopicPostFragment()'))
        self.assertIn('mPostFragment.setHasOptionsMenu(true)', host)
        self.assertNotIn('MiuixReplyHost', host)
        editor = (PHONE / 'ui/fragment/TopicPostFragment.java').read_text()
        self.assertIn('item.getItemId() == R.id.send', editor)
        self.assertIn('private void submitPost()', editor)
        self.assertEqual(1, editor.count('mPresenter.post('))
        self.assertIn('Checkbox(', (APP / 'ui/miuix/MiuixPostEditorOptions.kt').read_text())


if __name__ == '__main__':
    unittest.main()
