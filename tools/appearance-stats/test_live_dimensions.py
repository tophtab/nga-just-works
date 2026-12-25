"""Live-verifier contracts on production SQL / real local SQLite, not Cloudflare evidence."""
import copy
import hashlib
import hmac
import json
import io
import os
from pathlib import Path
import re
import sqlite3
import sys
import unittest
from unittest.mock import patch

HERE = Path(__file__).parent
sys.path.insert(0, str(HERE))
import live_verify as LIVE

DIMS = {
    'versions': [],
    'bottom_bar': ['classic', 'floating', 'os4', 'liquid', 'not_applicable'],
    'tablet_mode': ['phone', 'tablet'],
    'tablet_split': ['enabled', 'disabled', 'not_applicable'],
    'home_layout': ['fill', 'compact', 'not_applicable'],
    'predictive_back': ['enabled','disabled'], 'auto_clear_cache': ['0','50','100','200'],
    'board_tabs': ['enabled','disabled'], 'auto_check_updates': ['enabled','disabled'],
}
COLUMNS = dict(zip(DIMS, ['version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout',
    'predictive_back','auto_clear_cache','board_tabs','auto_check_updates']))
IDS = ['aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa', 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb']
SALT = 'local-test-only-identity-salt-with-32-characters'
HASHES = [hmac.new(SALT.encode(), value.encode(), hashlib.sha256).hexdigest() for value in IDS]
STATE = {'database_id': 'local-sqlite'}


class SQLiteAPI:
    prefix = '/accounts/local-fixture'

    def __init__(self):
        self.connection = sqlite3.connect(':memory:')
        self.connection.row_factory = sqlite3.Row
        for migration in sorted((HERE / 'migrations').glob('*.sql')):
            self.connection.executescript(migration.read_text())
        source = (HERE / 'src/index.mjs').read_text()
        self.sql = dict(re.findall(r'const (UPSERT_SQL|STATS_SQL) = `([^`]+)`;', source))
        assert len(self.sql) == 2
        self.posts = []
        self.ignore_details = False
        self.now = 1800000000000

    def api(self, method, path, data):
        assert method == 'POST' and path == self.prefix + '/d1/database/local-sqlite/query'
        cursor = self.connection.execute(data['sql'], data.get('params', []))
        rows = [dict(row) for row in cursor.fetchall()] if cursor.description else []
        return [{'success': True, 'results': rows}]

    def post(self, label, which, sequence, appearance=None, expected=204, details=None):
        assert expected == 204
        payload = {'installation_id': IDS[which], 'sequence': sequence}
        if appearance is not None:
            payload['appearance'] = appearance
        if details is not None:
            payload['details'] = copy.deepcopy(details)
        self.posts.append(payload)
        profile = details if not self.ignore_details and appearance is not None else None
        keys = tuple(LIVE.DETAIL_FIELDS.values())
        values = [profile.get(key) if profile else None for key in keys]
        snapshot = json.dumps([appearance, *values]) if appearance else None
        liquid = values[1] == 'liquid'
        if liquid:
            values[1] = None
        self.connection.execute(self.sql['UPSERT_SQL'], (
            HASHES[which], 'classic' if appearance == 'expressive' else appearance, sequence, self.now, 1 if appearance is None else 0,
            *values, '{"2027-01-15":' + snapshot + '}' if snapshot else '{}',
            appearance, self.now if appearance else 0, 'liquid' if liquid else None, snapshot,
            1797436800000, '2026-12-17', '2027-01-15',
        ))

    def statistics(self):
        cutoff = self.now - 30 * 86400000
        self.connection.execute('DELETE FROM installations WHERE last_seen < ?', [cutoff])
        groups = self.connection.execute(self.sql['STATS_SQL'], [cutoff]).fetchall()
        result = {'window_days': 30, 'as_of': '2027-01-15T08:00:00.000Z', 'total': 0, 'classic': 0, 'expressive': 0, 'miuix': 0}
        buckets = {name: {**dict.fromkeys(values, 0), None: 0} for name, values in DIMS.items()}
        for row in groups:
            result['total'] += row['count']
            result[row['appearance']] += row['count']
            for name, column in COLUMNS.items():
                buckets[name][row[column]] = buckets[name].get(row[column], 0) + row['count']
        for name, entries in buckets.items():
            result[name] = [{'key': key, 'count': count} for key, count in entries.items()]
        return result

    def http(self, base, path, payload=None, auth=None, extra_headers=None):
        assert path == '/admin/api/stats' and payload is None
        return 200, json.dumps(self.statistics()).encode(), {}


class LiveDimensionsTest(unittest.TestCase):
    def setUp(self):
        self.api = SQLiteAPI()
        self.addCleanup(self.api.connection.close)

    def test_live_fixture_writes_respect_the_existing_six_per_minute_installation_budget(self):
        clock, history, starts = {'now': 0.0}, {}, {0: [], 1: []}

        def sleep(seconds):
            self.assertGreater(seconds, 0)
            clock['now'] += seconds

        with patch.object(LIVE.time, 'monotonic', side_effect=lambda: clock['now']), patch.object(
                LIVE.time, 'sleep', side_effect=sleep):
            for index in range(28):
                which = index % 2
                LIVE.wait_for_installation_budget(history, which)
                starts[which].append(clock['now'])
        self.assertEqual(0, starts[0][0])
        self.assertEqual(0, starts[1][0])
        for times in starts.values():
            for position in range(6, len(times)):
                self.assertGreater(times[position] - times[position - 6], 60)

    def test_installation_budget_does_not_wait_again_after_real_work_consumed_the_interval(self):
        history = {0: 100.0}
        with patch.object(LIVE.time, 'monotonic', return_value=112.0), patch.object(LIVE.time, 'sleep') as sleep:
            LIVE.wait_for_installation_budget(history, 0)
        sleep.assert_not_called()
        self.assertEqual(112.0, history[0])

    def test_complete_distributions_keep_unknown_and_zero_categories(self):
        with patch.object(LIVE, 'http', side_effect=self.api.http):
            result = LIVE.dimension_stats('https://stats.invalid', {})
        self.assertEqual(0, result['total'])
        self.assertEqual(9, sum(name in result for name in DIMS))
        for name in DIMS:
            self.assertEqual({None, *DIMS[name]}, {entry['key'] for entry in result[name]})

    def test_dimensions_cli_is_explicit_and_only_passes_the_scoped_run_flag(self):
        with patch.object(sys, 'argv', ['live_verify.py', '--run', '--dimensions']), patch.object(
                LIVE, 'Cloudflare', return_value=self.api), patch.object(LIVE, 'run',
                return_value={'verification_passed': True}) as run, patch.object(sys, 'stdout', io.StringIO()):
            LIVE.main()
        self.assertIs(run.call_args.args[0], self.api)
        self.assertTrue(run.call_args.args[1].run)
        self.assertTrue(run.call_args.args[1].dimensions)

    def test_every_distribution_is_complete_and_exact_including_unknown(self):
        original = self.api.statistics()
        for name in DIMS:
            for failure in ('missing-unknown', 'wrong-total', 'boolean', 'duplicate'):
                data = copy.deepcopy(original)
                if failure == 'missing-unknown':
                    data[name] = [entry for entry in data[name] if entry['key'] is not None]
                elif failure == 'wrong-total':
                    data[name][-1]['count'] = 1
                elif failure == 'boolean':
                    data[name][-1]['count'] = False
                else:
                    data[name].append(copy.deepcopy(data[name][-1]))
                with self.subTest(name=name, failure=failure), patch.object(LIVE, 'http',
                        return_value=(200, json.dumps(data).encode(), {})):
                    with self.assertRaises(RuntimeError):
                        LIVE.dimension_stats('https://stats.invalid', {})

    def test_unsafe_or_non_ascii_version_values_are_rejected_before_reporting(self):
        for value in ['<script>', '6.4.3\n', '中文', 'x' * 65, True]:
            data = self.api.statistics()
            data['versions'].insert(0, {'key': value, 'count': 0})
            with self.subTest(value=value), patch.object(LIVE, 'http',
                    return_value=(200, json.dumps(data).encode(), {})):
                with self.assertRaises(RuntimeError):
                    LIVE.dimension_stats('https://stats.invalid', {})

    def test_overflow_negative_and_boolean_totals_cannot_pass_a_live_readback(self):
        for value in [9007199254740992, -1, False]:
            data = self.api.statistics()
            data['total'] = value
            data['classic'] = value
            with self.subTest(value=value), patch.object(LIVE, 'http',
                    return_value=(200, json.dumps(data).encode(), {})):
                with self.assertRaises(RuntimeError):
                    LIVE.dimension_stats('https://stats.invalid', {})

    def test_redirects_wait_boundedly_and_only_a_real_200_is_success(self):
        with patch.object(LIVE, 'http', return_value=(302, b'', {})) as request, patch.object(LIVE.time, 'sleep'):
            with self.assertRaises(RuntimeError):
                LIVE.dimension_stats('https://stats.invalid', {})
        self.assertEqual(12, request.call_count)

    def test_actual_sqlite_flow_checks_all_dimensions_latest_sequence_withdrawal_and_expiry(self):
        report = {'checks': []}
        baseline = self.api.statistics()
        with patch.object(LIVE, 'http', side_effect=self.api.http), patch.object(LIVE.time, 'time',
                return_value=self.api.now / 1000):
            LIVE.verify_dimension_fixtures(self.api, STATE, 'https://stats.invalid', {}, IDS, HASHES,
                report, baseline, self.api.post)
        self.assertTrue(report['dimensions_verified'])
        self.assertTrue(report['expiry_verified'])
        self.assertEqual(2, self.api.connection.execute('SELECT COUNT(*) FROM installations').fetchone()[0])
        self.assertGreaterEqual(len(self.api.posts), 10)
        self.assertLessEqual(max(sum(payload['installation_id'] == identity for payload in self.api.posts)
                                for identity in IDS), 20)
        self.assertNotIn('installation_id', json.dumps(report))
        self.assertTrue(all(len(json.dumps(payload).encode()) <= 512 for payload in self.api.posts))
        rows = [dict(row) for row in self.api.connection.execute('SELECT * FROM installations')]
        self.assertTrue(all(all(row[column] is None for column in COLUMNS.values()) for row in rows))

    def test_http_204_is_not_success_when_the_reported_details_were_not_committed(self):
        self.api.ignore_details = True
        report = {'checks': []}
        baseline = self.api.statistics()
        with patch.object(LIVE, 'http', side_effect=self.api.http), patch.object(LIVE.time, 'time',
                return_value=self.api.now / 1000):
            with self.assertRaises(RuntimeError):
                LIVE.verify_dimension_fixtures(self.api, STATE, 'https://stats.invalid', {}, IDS, HASHES,
                    report, baseline, self.api.post)
        self.assertFalse(report.get('dimensions_verified', False))
        self.assertGreater(len(self.api.posts), 0)


if __name__ == '__main__':
    unittest.main()