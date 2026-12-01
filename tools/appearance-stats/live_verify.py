#!/usr/bin/env python3
"""Explicit live fixture verification. Does not install or run an Android APK."""
import argparse
import hashlib
import hmac
import json
from pathlib import Path
import sys
import time
import uuid
from urllib.error import HTTPError
from urllib.request import Request, HTTPRedirectHandler, build_opener

from deploy import Cloudflare, NAME, ROOT, load_state, private_write, read_identity_salt, verify


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


OPENER = build_opener(NoRedirect)
OPENER.addheaders = []  # Do not inject Python-urllib into native-wire report probes.


def http(base, path, payload=None, auth=None, extra_headers=None):
    # workers.dev BIC rejects Python urllib's default UA before invoking the
    # Worker. Identify this verifier honestly, without OS/device/user details.
    headers = {'Accept': 'application/json'}
    if payload is None:
        headers['User-Agent'] = 'NGA-Just-Works-Statistics-Verifier/1'
    if auth:
        headers.update({'CF-Access-Client-ID': auth['client_id'], 'CF-Access-Client-Secret': auth['client_secret']})
    if extra_headers:
        headers.update(extra_headers)
    body = json.dumps(payload).encode() if payload is not None else None
    if body is not None:
        headers['Content-Type'] = 'application/json'
    request = Request(base + path, data=body, headers=headers, method='POST' if body is not None else 'GET')
    try:
        with OPENER.open(request, timeout=30) as response:
            return response.status, response.read(), dict(response.headers)
    except HTTPError as error:
        return error.code, error.read(), dict(error.headers)


def stats(base, auth):
    for attempt in range(12):
        code, body, _ = http(base, '/admin/api/stats', auth=auth)
        # Newly created Access rules take time to reach the serving edge. A
        # redirect is never success: wait boundedly, do not follow it or login.
        if code in (302, 303) and attempt < 11:
            time.sleep(5)
            continue
        break
    if code != 200:
        raise RuntimeError(f'Authenticated stats returned HTTP {code}, not 200')
    result = json.loads(body)
    if result.get('window_days') != 30 or any(type(result.get(k)) is not int for k in ('total', 'classic', 'miuix')):
        raise RuntimeError('Invalid statistics shape')
    if result['total'] != result['classic'] + result['miuix']:
        raise RuntimeError('Statistics do not add up')
    return {k: result[k] for k in ('total', 'classic', 'miuix')}


def query(api, state, sql, params):
    rows = api.api('POST', api.prefix + '/d1/database/' + state['database_id'] + '/query', {'sql': sql, 'params': params})
    if not rows or any(not r.get('success') for r in rows):
        raise RuntimeError('D1 did not confirm query success')
    return rows[0].get('results', [])


def access_resources(api, path):
    """Enumerate completely; a partial first page is not absence evidence."""
    rows, seen = [], set()
    for page in range(1, 1001):
        batch = api.get(path + f'?page={page}&per_page=100')
        if not isinstance(batch, list) or any(not isinstance(row, dict) or not row.get('id') for row in batch):
            raise RuntimeError('Access resource listing was malformed')
        for row in batch:
            if row['id'] in seen:
                raise RuntimeError('Access resource pagination repeated an ID')
            seen.add(row['id'])
        rows.extend(batch)
        if len(batch) < 100:
            return rows
    raise RuntimeError('Access resource enumeration exceeded its safety bound')


def remove_temporary(api, path, name, original_ids, created):
    """Recover by pre-recorded unique name even if POST response was lost."""
    rows = access_resources(api, path)
    target_ids = {row['id'] for row in rows if row.get('name') == name}
    if created is not None:
        target_ids.add(created['id'])
    if target_ids & set(original_ids):
        raise RuntimeError('Refusing to delete a pre-existing Access resource')
    for identity in target_ids:
        try:
            api.api('DELETE', api.prefix + path + '/' + identity)
        except Exception:
            # A DELETE response can be lost after success too. Exact readback,
            # not the transport result, decides whether cleanup succeeded.
            pass
    remaining = access_resources(api, path)
    if any(row['id'] in target_ids or row.get('name') == name for row in remaining):
        raise RuntimeError('Temporary Access resource remains after cleanup')


def run(api, args):
    pending_file = args.report_file.with_suffix('.pending.json')
    if pending_file.exists():
        raise RuntimeError('A pending live-verification intent requires cleanup before another run')
    private_write(args.report_file, {'verification_passed': False, 'stage': 'preflight', 'device_or_apk_executed': False})
    state = load_state(args.state_file, api)
    # Validate the cleanup identity before any remote read or temporary write.
    salt = read_identity_salt(state, args.secret_file)
    verify(api, args.state_file)
    base = 'https://' + state['hostname']
    report = {'base': base, 'checks': [], 'device_or_apk_executed': False}
    for attempt in range(12):
        code, body, _ = http(base, '/healthz')
        if code == 200 and body == b'healthy':
            break
        if code == 404 and body.strip() == b'error code: 1042' and attempt < 11:
            time.sleep(5)
            continue
        raise RuntimeError('Worker route is not ready; no temporary credentials were created')
    for path in ('/admin', '/admin/', '/admin/api/stats'):
        code, _, _ = http(base, path)
        if code not in (302, 303, 401, 403):
            raise RuntimeError(f'Anonymous admin path unexpectedly returned HTTP {code}')
        report['checks'].append({'check': 'anonymous admin denied', 'path': path, 'http': code})
    code, _, _ = http(base, '/admin/api/stats', extra_headers={
        'Cf-Access-Authenticated-User-Email': 'forged@example.invalid', 'Cf-Access-Jwt-Assertion': 'forged',
    })
    if code not in (302, 303, 401, 403):
        raise RuntimeError('Forged caller headers bypassed Access')
    report['checks'].append({'check': 'forged access headers denied', 'http': code})
    token = policy = None
    fixture_ids = [str(uuid.uuid4()), str(uuid.uuid4())]
    fixture_hashes = [hmac.new(salt.encode(), value.encode(), hashlib.sha256).hexdigest() for value in fixture_ids]
    baseline = None
    cleanup_errors = []
    run_id = uuid.uuid4().hex
    token_name = NAME + '-live-token-' + run_id
    policy_name = NAME + '-live-policy-' + run_id
    token_path = '/access/service_tokens'
    policy_path = '/access/apps/' + state['access_app_id'] + '/policies'
    original_tokens = access_resources(api, token_path)
    original_policies = access_resources(api, policy_path)
    if any(row.get('name') == token_name for row in original_tokens) or any(
            row.get('name') == policy_name for row in original_policies):
        raise RuntimeError('Temporary Access resource name already exists')
    original_token_ids = [row['id'] for row in original_tokens]
    original_policy_ids = [row['id'] for row in original_policies]
    # No secrets in this journal. Keep it on failed cleanup for exact recovery;
    # never start another run and lose ownership of an unknown POST result.
    private_write(pending_file, {
        'account_id': api.account, 'access_app_id': state['access_app_id'],
        'database_id': state['database_id'], 'token_name': token_name, 'policy_name': policy_name,
        'original_token_ids': original_token_ids, 'original_policy_ids': original_policy_ids,
        'fixture_hashes': fixture_hashes,
    })
    report['verification_passed'] = False
    report['temporary_token_removed'] = False
    report['temporary_policy_removed'] = False
    try:
        token = api.api('POST', api.prefix + '/access/service_tokens', {
            'name': token_name,
            'duration': '15m', 'enabled': True,
        })
        tokens = access_resources(api, token_path)
        if not any(t.get('id') == token['id'] for t in tokens):
            raise RuntimeError('Temporary token was not read back')
        policy = api.api('POST', api.prefix + '/access/apps/' + state['access_app_id'] + '/policies', {
            'name': policy_name, 'decision': 'non_identity',
            'include': [{'service_token': {'token_id': token['id']}}], 'exclude': [], 'require': [], 'precedence': 100,
        })
        current = access_resources(api, policy_path)
        expected = {'name': policy_name, 'decision': 'non_identity',
                    'include': [{'service_token': {'token_id': token['id']}}], 'exclude': [], 'require': []}
        selected = [item for item in current if item['id'] == policy['id']]
        if (len(selected) != 1 or any(selected[0].get(key) != value for key, value in expected.items()) or
                {item['id'] for item in current} != set(original_policy_ids + [policy['id']])):
            raise RuntimeError('Temporary policy authorization scope did not read back exactly')
        baseline = stats(base, token)
        report['baseline'] = baseline
        code, html, headers = http(base, '/admin', auth=token)
        if code != 200 or 'NGA 外观统计'.encode() not in html or 'nonce-' not in headers.get('Content-Security-Policy', ''):
            raise RuntimeError('Authenticated HTML/CSP verification failed')
        report['checks'].append({'check': 'authenticated real dashboard HTML and CSP', 'http': code})
        args.html_file.parent.mkdir(parents=True, exist_ok=True)
        args.html_file.write_bytes(html)

        def post(label, which, sequence, appearance=None, expected=204):
            payload = {'installation_id': fixture_ids[which], 'sequence': sequence}
            if appearance is not None:
                payload['appearance'] = appearance
            code, body, _ = http(base, '/v1/appearance' if appearance is not None else '/v1/opt-out', payload)
            if code != expected or (expected == 204 and body):
                raise RuntimeError(f'{label} returned HTTP {code}, expected {expected}')
            report['checks'].append({'check': label, 'http': code})

        def expect(label, total, classic, miuix):
            actual = stats(base, token)
            expected = {k: baseline[k] + delta for k, delta in [('total', total), ('classic', classic), ('miuix', miuix)]}
            if actual != expected:
                raise RuntimeError(label + ' real counts mismatch')
            report['checks'].append({'check': label, 'counts': actual})

        post('public classic report', 0, 1, 'classic'); expect('first report counts once', 1, 1, 0)
        post('same sequence retry', 0, 1, 'classic'); expect('duplicate does not add installation', 1, 1, 0)
        post('switch to miuix', 0, 2, 'miuix'); expect('switch moves group without duplicate', 1, 0, 1)
        post('second independent classic installation', 1, 1, 'classic'); expect('two installations', 2, 1, 1)
        post('opt-out miuix installation', 0, 3); expect('opt-out excluded immediately', 1, 1, 0)
        post('stale report after opt-out', 0, 2, 'miuix'); expect('late report cannot resurrect', 1, 1, 0)
        post('re-opt-in same installation', 0, 4, 'classic'); expect('re-opt-in does not double count', 2, 2, 0)
        post('second installation opt-out', 1, 2); expect('second opt-out excluded', 1, 1, 0)
        code, _, _ = http(base, '/v1/appearance', {
            'installation_id': str(uuid.uuid4()), 'sequence': 1, 'appearance': 'classic', 'account': 'not-allowed',
        })
        if code != 400:
            raise RuntimeError('Additional account field was not rejected')
        report['checks'].append({'check': 'unexpected account field rejected', 'http': code})
        rows = query(api, state, 'SELECT COUNT(*) AS total FROM installations WHERE id_hash IN (?, ?)', fixture_hashes)
        if rows != [{'total': 2}]:
            raise RuntimeError('Real D1 fixture rows are not unique')
        report['checks'].append({'check': 'real D1 fixture unique rows', 'rows': 2})
        report['verification_passed'] = True
    finally:
        try:
            query(api, state, 'DELETE FROM installations WHERE id_hash IN (?, ?)', fixture_hashes)
            rows = query(api, state, 'SELECT COUNT(*) AS total FROM installations WHERE id_hash IN (?, ?)', fixture_hashes)
            if rows != [{'total': 0}]:
                raise RuntimeError('Fixture rows were not removed')
            report['fixture_rows_removed'] = True
            if token and policy and baseline is not None:
                if stats(base, token) != baseline:
                    raise RuntimeError('Stats did not return to the pre-fixture baseline')
                report['counts_restored'] = True
        except Exception as error:
            cleanup_errors.append(type(error).__name__ + ': fixture cleanup verification failed')
        for key, path, name, originals, created in (
                ('temporary_policy_removed', policy_path, policy_name, original_policy_ids, policy),
                ('temporary_token_removed', token_path, token_name, original_token_ids, token)):
            try:
                remove_temporary(api, path, name, originals, created)
                report[key] = True
            except Exception:
                cleanup_errors.append(key + ': exact cleanup could not be verified')
        try:
            current = access_resources(api, policy_path)
            if sorted(item['id'] for item in current) != sorted(original_policy_ids):
                raise RuntimeError('Original sole-owner policy was not restored')
            verify(api, args.state_file)
            report['final_settings_verified'] = True
        except Exception:
            cleanup_errors.append('Final access/resource read-back failed')
        report['cleanup_errors'] = cleanup_errors
        if cleanup_errors:
            report['verification_passed'] = False
        private_write(args.report_file, report)
        if not cleanup_errors:
            pending_file.unlink()
        if cleanup_errors:
            raise RuntimeError('; '.join(cleanup_errors))
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run', action='store_true', help='Explicitly permit temporary scoped Cloudflare fixtures and credentials')
    parser.add_argument('--auth-file', type=Path, default=Path.home() / '.hermes/cloudflare.env')
    parser.add_argument('--state-file', type=Path, default=ROOT / '.hermes/deployments/appearance-stats.json')
    parser.add_argument('--secret-file', type=Path, default=Path.home() / '.hermes/secrets/nga-appearance-stats.json')
    parser.add_argument('--report-file', type=Path, default=ROOT / '.hermes/evidence/appearance-statistics/live-verification.json')
    parser.add_argument('--html-file', type=Path, default=Path.home() / '.hermes/cache/scratch/nga-appearance-stats-real.html')
    args = parser.parse_args()
    if not args.run:
        parser.error('--run is required; this command changes only temporary scoped test data and Access resources')
    report = run(Cloudflare(args.auth_file), args)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, RuntimeError, KeyError, OSError) as error:
        print(type(error).__name__ + ': ' + str(error), file=sys.stderr)
        sys.exit(1)
