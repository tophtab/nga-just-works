"""Pure deployment contract tests; never contacts Cloudflare."""
import copy
import importlib.util
import json
import os
import sqlite3
import sys
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

MODULE_PATH = Path(__file__).with_name('deploy.py')
SPEC = importlib.util.spec_from_file_location('appearance_stats_deploy', MODULE_PATH)
assert SPEC is not None and SPEC.loader is not None
DEPLOY = importlib.util.module_from_spec(SPEC)
if MODULE_PATH.is_file():
    SPEC.loader.exec_module(DEPLOY)


class DeploymentContractTest(unittest.TestCase):
    def setUp(self):
        for name in ('access_payload', 'worker_metadata', 'encode_multipart', 'parse_configuration', 'owner_email'):
            self.assertTrue(callable(getattr(DEPLOY, name, None)), f'Production deployment contract is missing: {name}')
    def test_only_new_admin_path_and_owner_are_authorized(self):
        payload = DEPLOY.access_payload('stats.example.workers.dev', 'owner@example.invalid', ['cloudflare-idp'])
        self.assertEqual('stats.example.workers.dev/admin', payload['domain'])
        self.assertEqual([{'type': 'public', 'uri': 'stats.example.workers.dev/admin'}], payload['destinations'])
        self.assertEqual(['cloudflare-idp'], payload['allowed_idps'])
        self.assertEqual('allow', payload['policies'][0]['decision'])
        self.assertEqual([{'email': {'email': 'owner@example.invalid'}}], payload['policies'][0]['include'])
        self.assertFalse(payload['app_launcher_visible'])

    def test_upload_explicitly_disables_logs_and_preserves_salt(self):
        metadata = DEPLOY.worker_metadata('db-id', 'fixture-hmac-salt', 'worker.mjs')
        bindings = {b['name']: b for b in metadata['bindings']}
        self.assertEqual('db-id', bindings['DB']['id'])
        self.assertEqual('secret_text', bindings['IDENTITY_SALT']['type'])
        self.assertEqual('fixture-hmac-salt', bindings['IDENTITY_SALT']['text'])
        self.assertEqual(6, bindings['INSTALL_LIMITER']['simple']['limit'])
        self.assertEqual(600, bindings['WRITE_LIMITER']['simple']['limit'])
        self.assertFalse(metadata['observability']['enabled'])
        self.assertFalse(metadata['logpush'])
        self.assertEqual('worker.mjs', metadata['main_module'])
        self.assertFalse(metadata['workers_dev'])
        namespace_ids = [int(bindings[name]['namespace_id']) for name in ('INSTALL_LIMITER', 'WRITE_LIMITER')]
        self.assertTrue(all(0 < value <= 9007199254740991 for value in namespace_ids))
        self.assertEqual(2, len(set(namespace_ids)))

    def test_multipart_has_metadata_and_all_modules(self):
        body, content_type = DEPLOY.encode_multipart({'main_module': 'worker.mjs'}, {'worker.mjs': b'export default {};', 'dashboard.mjs': b'export const html = "hello";'})
        boundary = content_type.split('boundary=')[1].encode()
        self.assertTrue(body.startswith(b'--' + boundary))
        self.assertTrue(body.endswith(b'--' + boundary + b'--\r\n'))
        self.assertIn(b'name="metadata"', body)
        self.assertIn(b'application/javascript+module', body)
        self.assertIn(b'name="worker.mjs"; filename="worker.mjs"', body)
        self.assertIn(b'name="dashboard.mjs"; filename="dashboard.mjs"', body)
        self.assertIn(b'"main_module": "worker.mjs"', body)

    def test_configuration_does_not_interpret_shell_or_drop_equals(self):
        result = DEPLOY.parse_configuration('export CLOUDFLARE_API_TOKEN="opaque=value"\nCLOUDFLARE_ACCOUNT_ID=account-id\n# comment\nUNUSED=$(touch /never-execute)\n')
        self.assertEqual('opaque=value', result['CLOUDFLARE_API_TOKEN'])
        self.assertEqual('account-id', result['CLOUDFLARE_ACCOUNT_ID'])
        self.assertEqual('$(touch /never-execute)', result['UNUSED'])

    def test_admin_owner_is_not_guessed_from_multiple_members(self):
        owner = {'status': 'accepted', 'user': {'email': 'one@example.invalid'}, 'roles': [{'name': 'Super Administrator - All Privileges'}]}
        self.assertEqual('one@example.invalid', DEPLOY.owner_email([owner]))
        with self.assertRaises(ValueError):
            DEPLOY.owner_email([owner, {**owner, 'user': {'email': 'two@example.invalid'}}])
        with self.assertRaises(ValueError):
            DEPLOY.owner_email([])


HOST = DEPLOY.NAME + '.fixture.workers.dev'
OWNER = 'owner@example.invalid'
OWNER_UUID = '00000000-0000-4000-8000-000000000001'
MARKER = DEPLOY.NAME + '-owner:' + OWNER_UUID
SALT = 'local-test-fixture-' + 'x' * 64


class FakeCF:
    """In-memory API boundary, not evidence of real Cloudflare effects."""
    account = 'fixture-account'
    prefix = '/accounts/fixture-account'

    def __init__(self, worker=True):
        self.calls = []
        # Migration reads/writes execute actual SQLite; do not fabricate schema successes.
        self.sqlite = sqlite3.connect(':memory:')
        self.sqlite.row_factory = sqlite3.Row
        self.worker = worker
        self.enabled = worker
        self.fail_upload = False
        self.fail_schedules = False
        self.app = {'id': 'fixture-app', **DEPLOY.access_payload(HOST, OWNER, ['fixture-idp'])}
        self.settings = DEPLOY.worker_metadata('fixture-db', SALT, 'worker.mjs')
        self.settings['tags'] = [DEPLOY.NAME, MARKER]
        self.settings['tail_consumers'] = []
        self.settings['bindings'][1].pop('text')
        self.domain = {'enabled': True, 'previews_enabled': False}
        self.schedules = {'schedules': []}
        self.script = {'id': DEPLOY.NAME, 'tag': 'fixture-worker-tag', 'etag': 'fixture-etag',
                       'tags': [DEPLOY.NAME, MARKER], 'routes': []}
        self.deployment = {'id': 'fixture-deployment',
                           'versions': [{'percentage': 100, 'version_id': 'fixture-version'}]}
        self.version = {'id': 'fixture-version', 'resources': {
            'script': {'etag': 'fixture-etag'},
            'script_runtime': {'compatibility_date': DEPLOY.COMPATIBILITY_DATE, 'compatibility_flags': []}}}

    def get(self, suffix):
        self.calls.append(('GET', suffix))
        values = {
            '/workers/subdomain': {'subdomain': 'fixture'},
            '/d1/database?per_page=1000': [],
            '/d1/database/fixture-db': {'uuid': 'fixture-db', 'name': DEPLOY.NAME},
            '/members': [{'status': 'accepted', 'user': {'email': OWNER},
                          'roles': [{'name': 'Super Administrator - All Privileges'}]}],
            '/access/identity_providers': [{'id': 'fixture-idp', 'type': 'cloudflare'}],
            '/access/apps': [self.app],
            '/access/apps/fixture-app': self.app,
            '/access/apps/fixture-app/policies': self.app['policies'],
            '/workers/scripts': [self.script] if self.worker else [],
            '/workers/scripts/' + DEPLOY.NAME + '/settings': self.settings,
            '/workers/scripts/' + DEPLOY.NAME + '/script-settings': getattr(self, 'script_settings', {
                'logpush': self.settings.get('logpush'),
                'tags': self.settings.get('tags'),
                'tail_consumers': self.settings.get('tail_consumers'),
                'observability': self.settings.get('observability'),
            }),
            '/workers/scripts/' + DEPLOY.NAME + '/subdomain': self.domain,
            '/workers/scripts/' + DEPLOY.NAME + '/schedules': self.schedules,
            '/workers/scripts/' + DEPLOY.NAME + '/deployments': {'deployments': [self.deployment]},
            '/workers/scripts/' + DEPLOY.NAME + '/versions/fixture-version': self.version,
        }
        if suffix not in values:
            raise AssertionError('Unexpected fixture GET: ' + suffix)
        return copy.deepcopy(values[suffix])

    def api(self, method, path, data=None, raw=None, content_type=None):
        self.calls.append((method, path))
        if method == 'POST' and path.endswith('/d1/database'):
            return {'uuid': 'fixture-db'}
        if method == 'POST' and path.endswith('/access/apps'):
            return {'id': 'fixture-app'}
        if method == 'PUT' and path.endswith('/workers/scripts/' + DEPLOY.NAME):
            if self.fail_upload:
                raise RuntimeError('fixture upload response unknown')
            self.worker = True
            self.settings = DEPLOY.worker_metadata('fixture-db', SALT, 'index.mjs')
            self.settings['tags'] = [DEPLOY.NAME, MARKER]
            self.settings['tail_consumers'] = []
            self.script['etag'] = 'fixture-new-etag'
            self.script['tag'] = 'fixture-new-tag'
            self.script['tags'] = [DEPLOY.NAME, MARKER]
            self.version['resources']['script']['etag'] = 'fixture-new-etag'
            self.version['resources']['script_runtime']['compatibility_date'] = DEPLOY.COMPATIBILITY_DATE
            self.deployment['versions'][0]['percentage'] = 100
            return copy.deepcopy(self.script)
        if method == 'POST' and path.endswith('/subdomain'):
            self.domain = copy.deepcopy(data)
            return self.domain
        if method == 'PUT' and path.endswith('/schedules'):
            self.schedules = {'schedules': [] if self.fail_schedules else copy.deepcopy(data)}
            return self.schedules
        if method == 'POST' and path.endswith('/query'):
            assert isinstance(data, dict)
            cursor = self.sqlite.execute(data['sql'])
            rows = [dict(row) for row in cursor.fetchall()] if cursor.description else []
            return [{'success': True, 'results': rows}]
        raise AssertionError('Unexpected fixture mutation: ' + method + ' ' + path)


class SafetyTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(dir=os.environ.get('TMPDIR'))
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        self.state_file = self.directory / 'state.json'
        self.secret_file = self.directory / 'secret.json'
        self.api = FakeCF()
        self.addCleanup(self.api.sqlite.close)
        guard = patch.object(DEPLOY, 'urlopen', side_effect=AssertionError('Network forbidden in unit tests'))
        guard.start()
        self.addCleanup(guard.stop)
        self.state = {'name': DEPLOY.NAME, 'account_id': self.api.account, 'hostname': HOST,
                      'database_id': 'fixture-db', 'access_app_id': 'fixture-app',
                      'existing_access_apps': {}, 'migrations': {},
                      'ownership_uuid': OWNER_UUID, 'ownership_marker': MARKER,
                      'worker_tag': 'fixture-worker-tag', 'worker_etag': 'fixture-etag',
                      'worker_version_id': 'fixture-version', 'worker_deployment_id': 'fixture-deployment'}

    def save_state(self):
        DEPLOY.private_write(self.state_file, self.state)

    def test_verify_missing_manifest_cannot_create_resources(self):
        self.api.worker = False
        self.api.app = {**self.api.app, 'id': 'unrelated-app', 'name': 'Unrelated', 'domain': 'other.invalid'}
        with self.assertRaises(ValueError):
            DEPLOY.verify(self.api, self.state_file)
        self.assertEqual([], [c for c in self.api.calls if c[0] != 'GET'])
        self.assertFalse(self.state_file.exists())

    def test_verify_incomplete_manifest_cannot_complete_provisioning(self):
        del self.state['access_app_id']
        self.save_state()
        before = self.state_file.read_bytes()
        with self.assertRaises(ValueError):
            DEPLOY.verify(self.api, self.state_file)
        self.assertEqual([], [c for c in self.api.calls if c[0] != 'GET'])
        self.assertEqual(before, self.state_file.read_bytes())

    def test_access_destination_public_override_is_rejected(self):
        self.save_state()
        self.api.app['destinations'][0]['overrides'] = [{'behavior': 'public', 'path_pattern': '/admin/*'}]
        with self.assertRaisesRegex(ValueError, 'Access'):
            DEPLOY.verify(self.api, self.state_file)

    def test_access_extra_destination_is_rejected(self):
        self.save_state()
        self.api.app['destinations'].append({'type': 'public', 'uri': 'unrelated.invalid/admin'})
        with self.assertRaisesRegex(ValueError, 'Access'):
            DEPLOY.verify(self.api, self.state_file)

    def test_plain_text_salt_and_wrong_limiter_binding_are_rejected(self):
        self.save_state()
        self.api.settings['bindings'][1]['type'] = 'plain_text'
        with self.assertRaisesRegex(ValueError, 'binding'):
            DEPLOY.verify(self.api, self.state_file)
        self.api.settings = DEPLOY.worker_metadata('fixture-db', SALT, 'worker.mjs')
        self.api.settings['tags'] = [DEPLOY.NAME, MARKER]
        self.api.settings['tail_consumers'] = []
        self.api.settings['bindings'][1].pop('text')
        self.api.settings['bindings'][2]['simple']['limit'] = 7
        with self.assertRaisesRegex(ValueError, 'binding'):
            DEPLOY.verify(self.api, self.state_file)

    def test_tail_consumer_and_compatibility_drift_are_rejected(self):
        self.save_state()
        self.api.settings['tail_consumers'] = [{'service': 'fixture-log-sink'}]
        with self.assertRaisesRegex(ValueError, 'log|consumer|tail'):
            DEPLOY.verify(self.api, self.state_file)
        self.api.settings['tail_consumers'] = []
        self.api.version['resources']['script_runtime']['compatibility_date'] = '2020-01-01'
        with self.assertRaisesRegex(ValueError, 'compatibility|version|Worker'):
            DEPLOY.verify(self.api, self.state_file)

    def test_worker_without_unique_tag_is_rejected(self):
        self.save_state()
        self.api.script['tags'] = [DEPLOY.NAME]
        with self.assertRaisesRegex(ValueError, 'ownership|owned|marker'):
            DEPLOY.verify(self.api, self.state_file)

    def test_live_d1_alias_and_explicitly_disabled_null_observability_are_supported(self):
        self.save_state()
        self.api.settings['bindings'][0]['database_id'] = 'fixture-db'
        self.api.settings.pop('observability')
        self.api.script_settings = {
            'logpush': False, 'tags': [DEPLOY.NAME, MARKER],
            'tail_consumers': None, 'observability': None,
        }
        result = DEPLOY.verify(self.api, self.state_file)
        self.assertTrue(result['settings_verified'])

    def test_conflicting_d1_alias_is_rejected(self):
        self.save_state()
        self.api.settings['bindings'][0]['database_id'] = 'unrelated-database'
        with self.assertRaisesRegex(ValueError, 'binding'):
            DEPLOY.verify(self.api, self.state_file)

    def test_script_level_logging_and_missing_readback_are_rejected(self):
        self.save_state()
        for bad in (
                {'logpush': True, 'observability': None, 'tail_consumers': None},
                {'logpush': False, 'observability': {'enabled': True}, 'tail_consumers': None},
                {'logpush': False, 'observability': None, 'tail_consumers': [{'service': 'unrelated'}]},
                {'logpush': False, 'tail_consumers': None}):
            self.api.script_settings = bad
            with self.assertRaisesRegex(ValueError, 'logging|observability|tail'):
                DEPLOY.verify(self.api, self.state_file)

    def test_worker_changed_etag_is_rejected(self):
        self.save_state()
        self.api.script['etag'] = 'external-etag'
        with self.assertRaisesRegex(ValueError, 'etag|ownership|version'):
            DEPLOY.verify(self.api, self.state_file)

    def test_worker_no_longer_deployed_is_rejected(self):
        self.save_state()
        self.api.deployment['versions'][0]['percentage'] = 50
        with self.assertRaisesRegex(ValueError, 'deployment|version|traffic'):
            DEPLOY.verify(self.api, self.state_file)

    def test_migrations_are_single_statements_without_empty_params(self):
        calls = []
        import sqlite3
        connection = sqlite3.connect(':memory:')
        self.addCleanup(connection.close)
        def query(method, path, data):
            self.assertNotIn('params', data)
            cursor = connection.execute(data['sql'])
            if not data['sql'].lstrip().upper().startswith('SELECT'):
                calls.append((method, path, data))
            rows = [dict(zip([column[0] for column in cursor.description], row))
                    for row in cursor.fetchall()] if cursor.description else []
            return [{'success': True, 'results': rows}]
        state = copy.deepcopy(self.state)
        state['migrations'] = {}
        with patch.object(self.api, 'api', side_effect=query):
            DEPLOY.apply_migrations(self.api, self.state_file, state)
        assert isinstance(DEPLOY.__file__, str)
        statements = sum(len(DEPLOY.split_sql(migration.read_text()))
                         for migration in (Path(DEPLOY.__file__).parent / 'migrations').glob('*.sql'))
        self.assertEqual(statements, len(calls))
        self.assertGreaterEqual(statements, 2)
        self.assertNotIn('migration_intent', state)

    def test_explicit_provision_upgrades_existing_resource_state_in_place(self):
        DEPLOY.private_write(self.state_file, {'name': DEPLOY.NAME, 'account_id': self.api.account,
                          'hostname': HOST, 'database_id': 'fixture-db', 'access_app_id': 'fixture-app',
                          'existing_access_apps': {}, 'migrations': {}})
        upgraded = DEPLOY.provision(self.api, self.state_file)
        self.assertEqual('fixture-db', upgraded['database_id'])
        self.assertEqual('fixture-app', upgraded['access_app_id'])
        self.assertIn('ownership_uuid', upgraded)
        self.assertEqual(0, len([c for c in self.api.calls if c[0] == 'POST' and '/d1/database' in c[1]]))
        self.assertEqual(0, len([c for c in self.api.calls if c[0] == 'POST' and '/access/apps' in c[1]]))

    def test_owned_worker_tag_collision_is_never_adopted(self):
        self.save_state()
        self.api.script['tags'] = [DEPLOY.NAME + '-owner:unrelated']
        with self.assertRaisesRegex(ValueError, 'ownership|adoption'):
            DEPLOY.verify(self.api, self.state_file)

    def test_unexpected_schedule_is_rejected_before_worker_enablement(self):
        self.save_state()
        self.api.domain = {'enabled': False, 'previews_enabled': False}
        self.api.schedules = {'schedules': [{'cron': '17 3 * * *'}]}
        with self.assertRaisesRegex(ValueError, 'schedule'):
            DEPLOY.verify(self.api, self.state_file, expected_enabled=False)

    def test_existing_salt_requires_fingerprint_and_secure_mode(self):
        self.save_state()
        self.secret_file.write_text(json.dumps({'identity_salt': SALT}))
        self.secret_file.chmod(0o644)
        with self.assertRaisesRegex(ValueError, 'permission|fingerprint|salt'):
            DEPLOY.read_identity_salt(self.state, self.secret_file)

    def test_missing_fingerprinted_salt_is_not_regenerated(self):
        self.save_state()
        self.state['salt_sha256'] = 'a' * 64
        with self.assertRaisesRegex(ValueError, 'missing|fingerprint|salt'):
            DEPLOY.read_identity_salt(self.state, self.secret_file)

    def test_unknown_worker_upload_response_leaves_write_ahead_intent(self):
        self.save_state()
        self.state['salt_sha256'] = DEPLOY.hash_salt(SALT)
        DEPLOY.private_write(self.secret_file, {'identity_salt': SALT})
        self.secret_file.chmod(0o600)
        self.api.worker = False
        self.api.settings = {}
        self.api.fail_upload = True
        DEPLOY.private_write(self.state_file, self.state)
        args = SimpleNamespace(state_file=self.state_file, secret_file=self.secret_file,
                               entry=Path(DEPLOY.__file__).parent / 'src/index.mjs')
        with self.assertRaisesRegex(RuntimeError, 'upload'):
            DEPLOY.deploy(self.api, args)
        pending = json.loads(self.state_file.read_text())
        self.assertIn('worker_upload_intent', pending)

    def test_unexpected_schedule_never_enables_workers_dev(self):
        self.state['salt_sha256'] = DEPLOY.hash_salt(SALT)
        self.save_state()
        DEPLOY.private_write(self.secret_file, {'identity_salt': SALT})
        self.api.worker = False
        self.api.domain = {'enabled': False, 'previews_enabled': False}
        self.api.schedules = {'schedules': [{'cron': '17 3 * * *'}]}
        args = SimpleNamespace(state_file=self.state_file, secret_file=self.secret_file,
                               entry=Path(DEPLOY.__file__).parent / 'src/index.mjs')
        with self.assertRaisesRegex(ValueError, 'schedule'):
            DEPLOY.deploy(self.api, args)
        self.assertIs(False, self.api.domain['enabled'])

    def test_deploy_without_cron_preserves_resources_and_never_writes_schedules(self):
        self.state['salt_sha256'] = DEPLOY.hash_salt(SALT)
        self.save_state()
        DEPLOY.private_write(self.secret_file, {'identity_salt': SALT})
        args = SimpleNamespace(state_file=self.state_file, secret_file=self.secret_file,
                               entry=Path(DEPLOY.__file__).parent / 'src/index.mjs')
        result = DEPLOY.deploy(self.api, args)
        self.assertTrue(result['settings_verified'])
        saved = json.loads(self.state_file.read_text())
        self.assertEqual('fixture-db', saved['database_id'])
        self.assertEqual('fixture-app', saved['access_app_id'])
        self.assertEqual(DEPLOY.hash_salt(SALT), saved['salt_sha256'])
        self.assertFalse(any(method != 'GET' and '/schedules' in path for method, path in self.api.calls))
        self.assertTrue(self.api.domain['enabled'])

    def test_replacement_rejects_changed_active_deployment(self):
        self.api.deployment['versions'][0]['percentage'] = 50
        with self.assertRaisesRegex(ValueError, 'deployment|version|traffic'):
            DEPLOY.prepare_first_upload(self.api, self.state_file, self.state)

    def test_exact_worker_existing_without_local_marker_blocks_first_upload(self):
        self.save_state()
        self.state.pop('worker_etag')
        self.state.pop('worker_version_id')
        self.state.pop('worker_deployment_id')
        DEPLOY.private_write(self.state_file, self.state)
        with self.assertRaisesRegex(ValueError, 'ownership|marker|adoption'):
            DEPLOY.prepare_first_upload(self.api, self.state_file, self.state)

    def test_suspend_requires_both_production_and_preview_explicitly_false(self):
        self.save_state()
        for result in ({'enabled': False, 'previews_enabled': True}, {'enabled': False}, {}):
            with patch.object(self.api, 'get', wraps=self.api.get) as get:
                get.side_effect = lambda suffix, result=result: result if suffix.endswith('/subdomain') else FakeCF.get(self.api, suffix)
                with patch.object(DEPLOY, 'Cloudflare', return_value=self.api), patch.object(sys, 'argv', [
                        'deploy.py', 'suspend', '--state-file', str(self.state_file)]):
                    with self.assertRaisesRegex(ValueError, 'Suspension'):
                        DEPLOY.main()

    def test_update_keeps_remote_identity_salt_without_replacing_it(self):
        state = copy.deepcopy(self.state)
        metadata = DEPLOY.verified_upload_metadata(state, 'fixture-db', 'must-not-upload', 'index.mjs')
        self.assertNotIn('IDENTITY_SALT', {b['name'] for b in metadata['bindings']})
        self.assertEqual(['secret_text'], metadata['keep_bindings'])

    def test_exact_existing_custom_domain_access_app_can_be_verified(self):
        custom = copy.deepcopy(self.state)
        custom.update(hostname='nga.fixture.invalid', access_app_id='fixture-app',
                      access_app_name='nga-fluidcrystal-admin')
        self.api.app = {'id':'fixture-app', **DEPLOY.access_payload(custom['hostname'], OWNER, ['fixture-idp'])}
        self.api.app['name'] = custom['access_app_name']
        DEPLOY.private_write(self.state_file, custom)
        self.assertTrue(DEPLOY.verify(self.api, self.state_file)['settings_verified'])

    def test_verify_is_byte_for_byte_read_only(self):
        self.save_state()
        before = self.state_file.read_bytes()
        result = DEPLOY.verify(self.api, self.state_file)
        self.assertTrue(result['settings_verified'])
        self.assertEqual(before, self.state_file.read_bytes())
        self.assertEqual([], [c for c in self.api.calls if c[0] != 'GET'])


if __name__ == '__main__':
    unittest.main()
