"""Local safety/contract tests for the live verifier; no network or Cloudflare writes."""
from email.message import Message
from urllib.error import HTTPError
import io
import importlib.util
from pathlib import Path
import copy
import hashlib
import json
import os
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
SPEC = importlib.util.spec_from_file_location('appearance_live_verify', HERE / 'live_verify.py')
assert SPEC is not None and SPEC.loader is not None
LIVE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(LIVE)


class Response:
    status = 200
    headers = Message()
    headers['Content-Security-Policy'] = "default-src 'none'"
    def read(self):
        return b'healthy'
    def __enter__(self):
        return self
    def __exit__(self, *args):
        return False


class LiveVerifierContractTest(unittest.TestCase):
    def test_header_case_cannot_cause_false_missing_csp(self):
        with patch.object(LIVE.OPENER, 'open', return_value=Response()):
            status, body, headers = LIVE.http('https://stats.invalid', '/healthz')
        self.assertEqual(200, status)
        self.assertEqual(b'healthy', body)
        self.assertEqual("default-src 'none'", headers.get('Content-Security-Policy'))

    def test_lowercase_live_csp_header_is_case_insensitive(self):
        response = Response()
        response.headers = Message()
        response.headers['content-security-policy'] = "default-src 'none'"
        with patch.object(LIVE.OPENER, 'open', return_value=response):
            _, _, headers = LIVE.http('https://stats.invalid', '/admin')
        self.assertEqual("default-src 'none'", headers.get('Content-Security-Policy'))

    def test_opt_in_run_flag_is_mandatory_and_cannot_touch_cloudflare(self):
        with patch.object(sys, 'argv', ['live_verify.py']), patch.object(LIVE, 'Cloudflare') as cf:
            with self.assertRaises(SystemExit) as error:
                LIVE.main()
            self.assertEqual(2, error.exception.code)
            cf.assert_not_called()

    def test_stats_rejects_bool_or_mismatched_counts(self):
        for body in (b'{"window_days":30,"total":true,"classic":1,"miuix":0}',
                     b'{"window_days":30,"total":2,"classic":1,"miuix":0}'):
            with patch.object(LIVE, 'http', return_value=(200, body, {})):
                with self.assertRaises(RuntimeError):
                    LIVE.stats('https://stats.invalid', {})

    def test_stats_never_accepts_a_redirect_as_authenticated_success(self):
        with patch.object(LIVE, 'http', return_value=(302, b'', {'Location': 'https://identity.invalid'})), patch('time.sleep'):
            with self.assertRaises(RuntimeError):
                LIVE.stats('https://stats.invalid', {})
        self.assertIsNone(LIVE.NoRedirect().redirect_request(None, None, 302, None, {}, 'https://other.invalid'))

    def test_temporary_access_propagation_waits_for_real_200_without_following_login(self):
        data = b'{"window_days":30,"total":0,"classic":0,"expressive":0,"miuix":0}'
        responses = [(302, b'', {}), (303, b'', {}), (200, data, {})]
        with patch.object(LIVE, 'http', side_effect=responses) as request, patch('time.sleep') as pause:
            self.assertEqual({'total': 0, 'classic': 0, 'expressive': 0, 'miuix': 0}, LIVE.stats('https://stats.invalid', {}))
        self.assertEqual(3, request.call_count)
        self.assertEqual(2, pause.call_count)

    def test_descriptive_fixed_user_agent_avoids_urllib_edge_block_without_user_data(self):
        with patch.object(LIVE.OPENER, 'open', side_effect=HTTPError(
                'https://stats.fixture.invalid/healthz', 403, 'fixture', Message(), io.BytesIO(b''))) as call:
            LIVE.http('https://stats.fixture.invalid', '/healthz')
        request = call.call_args.args[0]
        self.assertEqual('NGA-Just-Works-Statistics-Verifier/1', request.get_header('User-agent'))

    def test_ingestion_matches_native_wire_without_a_user_agent(self):
        with patch.object(LIVE.OPENER, 'open', side_effect=HTTPError(
                'https://stats.fixture.invalid/v1/appearance', 403, 'fixture', Message(), io.BytesIO(b''))) as call:
            LIVE.http('https://stats.fixture.invalid', '/v1/appearance', {'sequence': 1})
        self.assertIsNone(call.call_args.args[0].get_header('User-agent'))
        self.assertEqual([], LIVE.OPENER.addheaders)

    def test_query_checks_every_d1_result_and_keeps_bound_params(self):
        class API:
            prefix = '/accounts/fixture'
            def api(self, method, path, data):
                self.last = (method, path, data)
                return [{'success': True, 'results': []}, {'success': False}]
        api = API()
        with self.assertRaises(RuntimeError):
            LIVE.query(api, {'database_id': 'fixture'}, 'DELETE FROM installations WHERE id_hash = ?', ['fixture-hash'])
        self.assertEqual(['fixture-hash'], api.last[2]['params'])


class TemporaryAPI:
    """Fault injection at the HTTP boundary, not evidence of Cloudflare state."""
    prefix = '/accounts/fixture'
    account = 'fixture'

    def __init__(self, failure=None, broad_policy=False):
        self.failure = failure
        self.broad_policy = broad_policy
        self.tokens = [{'id': 'unrelated-token', 'name': 'unrelated'}]
        self.policies = [{'id': 'owner-policy', 'name': 'Account owner only', 'decision': 'allow'}]
        self.calls = []

    def get(self, suffix):
        self.calls.append(('GET', suffix))
        path, _, query = suffix.partition('?')
        from urllib.parse import parse_qs
        parameters = parse_qs(query)
        page = int(parameters.get('page', ['1'])[0])
        per_page = int(parameters.get('per_page', ['100'])[0])
        rows = self.tokens if path == '/access/service_tokens' else self.policies
        return copy.deepcopy(rows[(page - 1) * per_page:page * per_page])

    def api(self, method, path, data=None):
        self.calls.append((method, path))
        tokens = '/access/service_tokens' in path
        rows = self.tokens if tokens else self.policies
        if method == 'POST':
            item = {'id': 'temporary-token' if tokens else 'temporary-policy', **copy.deepcopy(data)}
            if not tokens and self.broad_policy:
                item['include'] = [{'everyone': {}}]
                item['require'] = [{'email': {'email': 'other@example.invalid'}}]
            rows.append(item)
            if self.failure == ('token' if tokens else 'policy'):
                raise RuntimeError('fixture create response lost after side effect')
            if tokens:
                item = {**item, 'client_id': 'fixture-client-id', 'client_secret': 'fixture-client-secret'}
            return copy.deepcopy(item)
        if method == 'DELETE':
            if self.failure == 'delete-stuck':
                raise RuntimeError('fixture deletion failed before side effect')
            rows[:] = [row for row in rows if row['id'] != path.rsplit('/', 1)[-1]]
            if self.failure == 'delete-response':
                raise RuntimeError('fixture delete response lost after side effect')
            return {}
        raise AssertionError((method, path))


class TemporaryResourceSafetyTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory(dir=os.environ.get('TMPDIR'))
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        secret = self.folder / 'secret.json'
        self.salt = 'local-fixture-identity-salt-with-32-characters'
        secret.write_text(json.dumps({'identity_salt': self.salt}))
        secret.chmod(0o600)
        self.args = SimpleNamespace(state_file=self.folder / 'state.json', secret_file=secret,
                                    report_file=self.folder / 'report.json', html_file=self.folder / 'page.html')
        self.state = {'hostname': 'stats.fixture.invalid', 'database_id': 'fixture-db',
                      'access_app_id': 'fixture-app',
                      'salt_sha256': hashlib.sha256(self.salt.encode()).hexdigest()}
        for name, kwargs in (
            ('verify', {'return_value': {}}),
            ('load_state', {'return_value': self.state}),
            ('http', {'side_effect': lambda base, path, *a, **kw: (200, b'healthy', {}) if path == '/healthz' else (403, b'', {})}),
            ('query', {'side_effect': lambda api, state, sql, params: [{'total': 0}] if sql.startswith('SELECT') else []}),
            ('stats', {'side_effect': RuntimeError('fixture stop after policy validation')}),
        ):
            guard = patch.object(LIVE, name, **kwargs)
            value = guard.start()
            self.addCleanup(guard.stop)
            if name == 'stats':
                self.stats = value

    def execute_failure(self, api):
        with self.assertRaises(RuntimeError):
            LIVE.run(api, self.args)
        return json.loads(self.args.report_file.read_text())

    def assert_original_only(self, api):
        self.assertEqual(['unrelated-token'], [x['id'] for x in api.tokens])
        self.assertEqual(['owner-policy'], [x['id'] for x in api.policies])

    def test_route_propagation_is_checked_before_creating_temporary_resources(self):
        api = TemporaryAPI()
        health_checks = []
        def response(base, path, *args, **kwargs):
            if path != '/healthz':
                return (403, b'', {})
            self.assertFalse(any(method == 'POST' for method, _ in api.calls))
            health_checks.append(path)
            return (404, b'error code: 1042\n', {}) if len(health_checks) == 1 else (200, b'healthy', {})
        with patch.object(LIVE, 'http', side_effect=response), patch('time.sleep') as pause:
            self.execute_failure(api)
        self.assertEqual(['/healthz', '/healthz'], health_checks)
        self.assertEqual(1, pause.call_count)
        self.assert_original_only(api)

    def test_wrong_identity_salt_stops_before_any_remote_operation(self):
        self.args.secret_file.write_text(json.dumps({'identity_salt': 'different-local-salt-with-more-than-32-characters'}))
        api = TemporaryAPI()
        with patch.object(LIVE, 'verify') as verify, patch.object(LIVE, 'http', wraps=LIVE.http) as request:
            with self.assertRaises((RuntimeError, ValueError)) as error:
                LIVE.run(api, self.args)
            self.assertIsInstance(error.exception, ValueError)
            self.assertIn('fingerprint', str(error.exception))
            verify.assert_not_called()
            request.assert_not_called()
        self.assertEqual([], api.calls)
        self.stats.assert_not_called()
        self.assertFalse(self.args.report_file.with_suffix('.pending.json').exists())

    def test_unpinned_identity_salt_stops_before_any_remote_operation(self):
        del self.state['salt_sha256']
        api = TemporaryAPI()
        with patch.object(LIVE, 'verify') as verify, patch.object(LIVE, 'http', wraps=LIVE.http) as request:
            with self.assertRaises((RuntimeError, ValueError)) as error:
                LIVE.run(api, self.args)
            self.assertIsInstance(error.exception, ValueError)
            self.assertIn('fingerprint', str(error.exception))
            verify.assert_not_called()
            request.assert_not_called()
        self.assertEqual([], api.calls)
        self.assertFalse(self.args.report_file.with_suffix('.pending.json').exists())

    def test_failed_preflight_does_not_leave_stale_success_report(self):
        self.args.report_file.write_text(json.dumps({'verification_passed': True}))
        api = TemporaryAPI()
        with patch.object(LIVE, 'verify', side_effect=RuntimeError('fixture preflight failed')):
            report = self.execute_failure(api)
        self.assertFalse(report['verification_passed'])
        self.assertEqual([], [item for item in api.calls if item[0] != 'GET'])

    def test_route_unready_is_bounded_and_never_creates_temporary_resources(self):
        api = TemporaryAPI()
        with patch.object(LIVE, 'http', return_value=(404, b'error code: 1042\n', {})) as request, patch('time.sleep') as pause:
            with self.assertRaises(RuntimeError):
                LIVE.run(api, self.args)
        self.assertEqual(12, request.call_count)
        self.assertEqual(11, pause.call_count)
        self.assertFalse(json.loads(self.args.report_file.read_text())['verification_passed'])
        self.assertEqual([], [item for item in api.calls if item[0] != 'GET'])

    def test_lost_token_creation_response_is_discovered_and_removed(self):
        api = TemporaryAPI(failure='token')
        report = self.execute_failure(api)
        self.assert_original_only(api)
        self.assertTrue(report['temporary_token_removed'])
        self.assertFalse(report['cleanup_errors'])

    def test_lost_policy_creation_response_is_discovered_and_removed(self):
        api = TemporaryAPI(failure='policy')
        report = self.execute_failure(api)
        self.assert_original_only(api)
        self.assertTrue(report['temporary_policy_removed'])
        self.assertFalse(report['cleanup_errors'])

    def test_broadened_policy_readback_never_reaches_authenticated_request(self):
        api = TemporaryAPI(broad_policy=True)
        self.execute_failure(api)
        self.stats.assert_not_called()
        self.assert_original_only(api)

    def test_successful_cleanup_with_lost_delete_response_uses_exact_readback(self):
        api = TemporaryAPI(failure='delete-response')
        report = self.execute_failure(api)
        self.assert_original_only(api)
        self.assertEqual([], report['cleanup_errors'])

    def test_failed_cleanup_cannot_claim_removed_and_preserves_creation_intent(self):
        api = TemporaryAPI(failure='delete-stuck')
        report = self.execute_failure(api)
        self.assertFalse(report.get('temporary_policy_removed', False))
        self.assertFalse(report.get('temporary_token_removed', False))
        self.assertTrue(report['cleanup_errors'])
        pending = self.args.report_file.with_suffix('.pending.json')
        self.assertTrue(pending.exists())
        intent = json.loads(pending.read_text())
        self.assertEqual(api.tokens[-1]['name'], intent['token_name'])
        self.assertEqual(api.policies[-1]['name'], intent['policy_name'])
        self.assertEqual(0, pending.stat().st_mode & 0o077)

    def test_pending_intent_blocks_new_run_before_any_cloudflare_write(self):
        pending = self.args.report_file.with_suffix('.pending.json')
        pending.write_text('{}')
        api = TemporaryAPI()
        with self.assertRaisesRegex(RuntimeError, 'pending|intent'):
            LIVE.run(api, self.args)
        self.assertEqual([], [c for c in api.calls if c[0] != 'GET'])

    def test_response_loss_cleanup_enumerates_past_first_page(self):
        api = TemporaryAPI(failure='token')
        api.tokens = [{'id': f'original-{n}', 'name': f'original-{n}'} for n in range(110)]
        original_ids = [x['id'] for x in api.tokens]
        report = self.execute_failure(api)
        self.assertEqual(original_ids, [x['id'] for x in api.tokens])
        self.assertTrue(report['temporary_token_removed'])


if __name__ == '__main__':
    unittest.main()