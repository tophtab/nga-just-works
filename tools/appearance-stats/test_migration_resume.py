"""Actual SQLite schema and lost-response migration tests. No Cloudflare/network writes."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import sqlite3
import tempfile
import unittest
from typing import Callable, Optional
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location('dimensions_deploy', Path(__file__).with_name('deploy.py'))
assert SPEC is not None and SPEC.loader is not None
DEPLOY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DEPLOY)
BASE = 'CREATE TABLE installations (id_hash TEXT PRIMARY KEY, sequence INTEGER NOT NULL);'
UPGRADE = "ALTER TABLE installations ADD COLUMN version_name TEXT CHECK (version_name IS NULL OR length(version_name) BETWEEN 1 AND 64);\nALTER TABLE installations ADD COLUMN tablet_mode TEXT CHECK (tablet_mode IS NULL OR tablet_mode IN ('phone', 'tablet'));"


class SQLiteApi:
    prefix = '/accounts/local-fixture'

    def __init__(self):
        self.sqlite = sqlite3.connect(':memory:')
        self.sqlite.row_factory = sqlite3.Row
        self.sqlite.executescript(BASE)
        self.sqlite.execute("INSERT INTO installations VALUES ('fixture-hash', 41)")
        self.alters = []
        self.lose_after: Optional[int] = None
        self.before_alter: Optional[Callable[[], None]] = None

    def api(self, method, path, data):
        assert method == 'POST' and path == self.prefix + '/d1/database/local-db/query'
        assert 'params' not in data
        sql = data['sql']
        if sql.lstrip().upper().startswith('ALTER'):
            if self.before_alter:
                self.before_alter()
            self.alters.append(sql)
        cursor = self.sqlite.execute(sql)
        result = [dict(row) for row in cursor.fetchall()] if cursor.description else []
        if len(self.alters) == self.lose_after and sql in self.alters:
            self.lose_after = None
            raise RuntimeError('Response was lost after actual SQLite committed the ALTER')
        return [{'success': True, 'results': result}]


class MigrationResumeTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(dir=os.environ.get('TMPDIR'))
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        migrations = self.directory / 'migrations'
        migrations.mkdir()
        (migrations / '0001_appearance.sql').write_text(BASE)
        (migrations / '0002_dimensions.sql').write_text(UPGRADE)
        self.state_file = self.directory / 'state.json'
        self.state = {'database_id': 'local-db', 'migrations': {
            '0001_appearance.sql': hashlib.sha256(BASE.encode()).hexdigest()}}
        self.api = SQLiteApi()
        self.addCleanup(self.api.sqlite.close)
        self.deploy_file = patch.object(DEPLOY, '__file__', str(self.directory / 'deploy.py'))
        self.deploy_file.start()
        self.addCleanup(self.deploy_file.stop)

    def test_write_ahead_intent_is_private_and_precedes_each_mutation(self):
        def observe():
            saved = json.loads(self.state_file.read_text())
            self.assertIn('migration_intent', saved)
            self.assertEqual(0, self.state_file.stat().st_mode & 0o077)
            intent = saved['migration_intent']
            self.assertEqual('0002_dimensions.sql', intent['migration'])
            self.assertIn('before_schema', intent)
            self.assertIn('after_schema', intent)
        self.api.before_alter = observe
        DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        self.assertEqual(2, len(self.api.alters))
        self.assertNotIn('migration_intent', self.state)
        self.assertEqual(('fixture-hash', 41), tuple(self.api.sqlite.execute(
            'SELECT id_hash, sequence FROM installations').fetchone()))

    def test_response_loss_resumes_from_exact_schema_without_reissuing_a_committed_alter(self):
        self.api.lose_after = 1
        with self.assertRaises(RuntimeError):
            DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        saved = json.loads(self.state_file.read_text())
        self.assertIn('migration_intent', saved)
        DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(2, len(self.api.alters))
        self.assertEqual(['id_hash', 'sequence', 'version_name', 'tablet_mode'],
            [r['name'] for r in self.api.sqlite.execute('PRAGMA table_info(installations)')])
        self.assertNotIn('migration_intent', saved)
        DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(2, len(self.api.alters))

    def test_changed_schema_blocks_resume_before_any_further_write(self):
        self.api.lose_after = 1
        with self.assertRaises(RuntimeError):
            DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        self.api.sqlite.execute('ALTER TABLE installations ADD COLUMN unrelated TEXT')
        saved = json.loads(self.state_file.read_text())
        with self.assertRaisesRegex(ValueError, 'schema|Schema|drift'):
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(1, len(self.api.alters))
        self.assertIn('migration_intent', json.loads(self.state_file.read_text()))

    def test_changed_migration_after_response_loss_is_not_adopted(self):
        self.api.lose_after = 1
        with self.assertRaises(RuntimeError):
            DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        migration = self.directory / 'migrations/0002_dimensions.sql'
        migration.write_text(UPGRADE + '\nALTER TABLE installations ADD COLUMN extra TEXT;')
        saved = json.loads(self.state_file.read_text())
        with self.assertRaisesRegex(ValueError, 'migration|Migration|changed|digest'):
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(1, len(self.api.alters))

    def test_additive_upgrade_never_drops_or_rebuilds_the_live_installation_table(self):
        migration = self.directory / 'migrations/0002_dimensions.sql'
        migration.write_text('DROP TABLE installations;')
        with self.assertRaisesRegex(ValueError, 'additive|ALTER|migration'):
            DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        self.assertEqual(1, self.api.sqlite.execute('SELECT count(*) FROM installations').fetchone()[0])

    def interrupt_after_final_checkpoint(self):
        original = DEPLOY.private_write

        def write_then_interrupt(path, data):
            original(path, data)
            progress = data.get('migration_progress', {}).get('0002_dimensions.sql', {})
            if (progress.get('next_statement') == len(DEPLOY.split_sql(UPGRADE))
                    and '0002_dimensions.sql' not in data['migrations']):
                raise InterruptedError('Process stopped after the actual final checkpoint was persisted')

        with patch.object(DEPLOY, 'private_write', side_effect=write_then_interrupt):
            with self.assertRaisesRegex(InterruptedError, 'final checkpoint'):
                DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        saved = json.loads(self.state_file.read_text())
        self.assertEqual(2, len(self.api.alters))
        self.assertEqual(0, self.state_file.stat().st_mode & 0o077)
        self.assertEqual(2, saved['migration_progress']['0002_dimensions.sql']['next_statement'])
        self.assertNotIn('0002_dimensions.sql', saved['migrations'])
        self.assertNotIn('migration_intent', saved)
        return saved

    def test_final_checkpoint_does_not_adopt_schema_changes_during_process_interruption(self):
        saved = self.interrupt_after_final_checkpoint()
        self.api.sqlite.execute('ALTER TABLE installations ADD COLUMN unrelated_after_checkpoint TEXT')
        with self.assertRaisesRegex(ValueError, 'schema|Schema|drift'):
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(2, len(self.api.alters))
        self.assertNotIn('0002_dimensions.sql', saved['migrations'])
        self.assertEqual(json.loads(self.state_file.read_text()), saved)

    def test_final_checkpoint_cannot_discard_a_residual_intent_without_validating_its_owner(self):
        saved = self.interrupt_after_final_checkpoint()
        saved['migration_intent'] = {'migration': 'foreign.sql', 'sha256': 'different', 'statement': 0}
        DEPLOY.private_write(self.state_file, saved)
        with self.assertRaisesRegex(ValueError, 'intent|Intent'):
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(2, len(self.api.alters))
        self.assertNotIn('0002_dimensions.sql', saved['migrations'])
        self.assertEqual(json.loads(self.state_file.read_text()), saved)

    def test_final_checkpoint_without_its_schema_cannot_be_declared_complete(self):
        saved = self.interrupt_after_final_checkpoint()
        del saved['migration_progress']['0002_dimensions.sql']['schema']
        DEPLOY.private_write(self.state_file, saved)
        with self.assertRaisesRegex(ValueError, 'schema|Schema|drift'):
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        self.assertEqual(2, len(self.api.alters))
        self.assertNotIn('0002_dimensions.sql', saved['migrations'])
        self.assertEqual(json.loads(self.state_file.read_text()), saved)

    def test_unchanged_final_checkpoint_resumes_after_exact_readback_without_replaying_an_alter(self):
        saved = self.interrupt_after_final_checkpoint()
        final_schema = saved['migration_progress']['0002_dimensions.sql']['schema']
        with patch.object(DEPLOY, 'migration_schema', wraps=DEPLOY.migration_schema) as readback:
            DEPLOY.apply_migrations(self.api, self.state_file, saved)
        readback.assert_called_once_with(self.api, saved)
        self.assertEqual(final_schema, DEPLOY.migration_schema(self.api, saved))
        self.assertEqual(2, len(self.api.alters))
        self.assertEqual(hashlib.sha256(UPGRADE.encode()).hexdigest(), saved['migrations']['0002_dimensions.sql'])
        self.assertNotIn('0002_dimensions.sql', saved['migration_progress'])
        self.assertNotIn('migration_intent', saved)
        self.assertEqual(saved, json.loads(self.state_file.read_text()))
        self.assertEqual(('fixture-hash', 41), tuple(self.api.sqlite.execute(
            'SELECT id_hash, sequence FROM installations').fetchone()))

    def test_cloudflare_internal_table_is_outside_the_target_schema_and_is_never_touched(self):
        self.api.sqlite.execute('CREATE TABLE _cf_KV (key TEXT PRIMARY KEY, value BLOB)')
        self.api.sqlite.execute("INSERT INTO _cf_KV VALUES ('platform-owned', X'01')")
        DEPLOY.apply_migrations(self.api, self.state_file, self.state)
        self.assertEqual(2, len(self.api.alters))
        self.assertEqual(('platform-owned', b'\x01'), tuple(self.api.sqlite.execute(
            'SELECT key, value FROM _cf_KV').fetchone()))


if __name__ == '__main__':
    unittest.main()
