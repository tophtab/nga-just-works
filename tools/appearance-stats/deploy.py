#!/usr/bin/env python3
"""Scoped, resumable Cloudflare REST deployment. Never prints auth or HMAC secrets."""
import argparse
from contextlib import closing
import hashlib
import json
import os
import re
from pathlib import Path
import secrets
import sqlite3
import sys
import uuid
from urllib.error import HTTPError
from urllib.request import Request, urlopen

NAME = 'nga-appearance-stats'
COMPATIBILITY_DATE = '2026-12-01'
ROOT = Path(__file__).resolve().parents[2]
MARKER_PREFIX = NAME + '-owner:'


def ownership_marker(state):
    return MARKER_PREFIX + state['ownership_uuid']


def require_ownership_state(state):
    marker = state.get('ownership_marker')
    if not state.get('ownership_uuid') or marker != ownership_marker(state):
        raise ValueError('Explicit provision ownership upgrade is required before Worker operations.')
    return marker


def fresh_ownership_state(state):
    state['ownership_uuid'] = str(uuid.uuid4())
    state['ownership_marker'] = ownership_marker(state)


def hash_salt(salt):
    return hashlib.sha256(salt.encode('utf-8')).hexdigest()


def read_identity_salt(state, path):
    if not path.is_file():
        raise ValueError('Pinned identity salt is missing; refusing to create a second dataset identity.')
    if path.stat().st_mode & 0o077:
        raise ValueError('Identity salt file permissions must be 0600.')
    try:
        salt = json.loads(path.read_text()).get('identity_salt')
    except (ValueError, OSError, AttributeError):
        raise ValueError('Identity salt file is invalid.') from None
    if not isinstance(salt, str) or len(salt) < 32 or not state.get('salt_sha256'):
        raise ValueError('Identity salt fingerprint is absent; explicit adoption is required.')
    if not secrets.compare_digest(hash_salt(salt), state['salt_sha256']):
        raise ValueError('Identity salt does not match its pinned fingerprint.')
    return salt


def prepare_first_upload(api, state_path, state):
    marker = require_ownership_state(state)
    script = exact_worker(api)
    if script is None:
        return None
    if marker not in script.get('tags', []):
        raise ValueError('Existing Worker has no matching ownership marker; refusing adoption.')
    if not state.get('worker_etag') or not state.get('worker_deployment_id'):
        raise ValueError('Worker upload ownership is uncertain; refusing to overwrite without verification.')
    if script.get('etag') != state['worker_etag']:
        raise ValueError('Owned Worker etag changed; refusing to overwrite.')
    validate_worker_settings(api, state)
    return script


def verified_upload_metadata(state, database_id, salt, entrypoint):
    metadata = worker_metadata(database_id, salt, entrypoint)
    if state.get('worker_etag'):
        metadata['bindings'] = [binding for binding in metadata['bindings'] if binding['type'] != 'secret_text']
        metadata['keep_bindings'] = ['secret_text']
    metadata['tags'] = [NAME, require_ownership_state(state)]
    return metadata


def parse_configuration(text):
    result = {}
    for line in text.splitlines():
        line = line.strip()
        if line.startswith('export '):
            line = line[7:]
        if line and not line.startswith('#') and '=' in line:
            key, value = line.split('=', 1)
            result[key.strip()] = value.strip().strip('\"\'')
    return result


def owner_email(members):
    owners = [m.get('user', {}).get('email') for m in members
              if m.get('status') == 'accepted' and any(
                  role.get('name') == 'Super Administrator - All Privileges' for role in m.get('roles', []))]
    if len(owners) != 1 or not owners[0]:
        raise ValueError('Exactly one verified account owner is required; choose an admin identity explicitly otherwise.')
    return owners[0]


def access_payload(hostname, email, idps):
    if not idps:
        raise ValueError('A pre-existing Cloudflare identity provider is required.')
    domain = hostname + '/admin'
    return {
        'name': NAME + '-admin', 'type': 'self_hosted', 'domain': domain,
        'destinations': [{'type': 'public', 'uri': domain}],
        'allowed_idps': idps, 'auto_redirect_to_identity': True,
        'session_duration': '24h', 'app_launcher_visible': False,
        'policies': [{'name': 'Account owner only', 'decision': 'allow',
                      'include': [{'email': {'email': email}}], 'exclude': [], 'require': []}],
    }


def worker_metadata(database_id, salt, entrypoint):
    def limiter(name, limit):
        # Cloudflare account-wide unique namespace, stable, positive, JS-safe, and
        # with 52 bits of entropy to make accidental cross-Worker collisions negligible.
        namespace = str(int(hashlib.sha256((NAME + ':' + name).encode()).hexdigest()[:13], 16) + 1)
        return {'type': 'ratelimit', 'name': name, 'namespace_id': namespace,
                'simple': {'limit': limit, 'period': 60}}
    return {
        'main_module': entrypoint, 'compatibility_date': COMPATIBILITY_DATE,
        'compatibility_flags': [], 'workers_dev': False, 'logpush': False,
        'observability': {'enabled': False, 'logs': {'enabled': False, 'invocation_logs': False}},
        'bindings': [
            {'type': 'd1', 'name': 'DB', 'id': database_id},
            {'type': 'secret_text', 'name': 'IDENTITY_SALT', 'text': salt},
            limiter('INSTALL_LIMITER', 6), limiter('WRITE_LIMITER', 600),
        ],
        'tags': [NAME],
    }


def encode_multipart(metadata, modules):
    boundary = 'appearance-stats-' + secrets.token_hex(16)
    chunks = []
    def add(name, body, content_type, filename=None):
        header = '--' + boundary + '\r\nContent-Disposition: form-data; name="' + name + '"'
        if filename is not None:
            header += '; filename="' + filename + '"'
        header += '\r\nContent-Type: ' + content_type + '\r\n\r\n'
        chunks.extend([header.encode(), body, b'\r\n'])
    add('metadata', json.dumps(metadata).encode(), 'application/json')
    for name, source in modules.items():
        if any(c in name for c in '\r\n"'):
            raise ValueError('Invalid module name')
        add(name, source, 'application/javascript+module', name)
    chunks.append(('--' + boundary + '--\r\n').encode())
    return b''.join(chunks), 'multipart/form-data; boundary=' + boundary


def private_write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + '.new')
    fd = os.open(str(temporary), os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    try:
        with os.fdopen(fd, 'w') as stream:
            json.dump(data, stream, ensure_ascii=False, indent=2)
            stream.flush()
            os.fsync(stream.fileno())
        os.chmod(temporary, 0o600)
        os.replace(temporary, path)
    finally:
        if temporary.exists():
            temporary.unlink()


class Cloudflare:
    def __init__(self, auth_file):
        if auth_file.stat().st_mode & 0o077:
            raise ValueError('Auth file must not be group/world readable.')
        config = parse_configuration(auth_file.read_text())
        self.token = config['CLOUDFLARE_API_TOKEN']
        self.account = config['CLOUDFLARE_ACCOUNT_ID']
        self.prefix = '/accounts/' + self.account

    def api(self, method, path, data=None, raw=None, content_type='application/json'):
        body = raw if raw is not None else json.dumps(data).encode() if data is not None else None
        request = Request('https://api.cloudflare.com/client/v4' + path, method=method, data=body,
                          headers={'Authorization': 'Bearer ' + self.token, 'Content-Type': content_type})
        try:
            with urlopen(request, timeout=45) as response:
                result = json.load(response)
        except HTTPError as error:
            try:
                result = json.load(error)
                codes = [str(e.get('code')) for e in result.get('errors', [])]
            except (ValueError, TypeError):
                codes = []
            raise RuntimeError(f'Cloudflare {method} {path}: HTTP {error.code}, error codes {codes}') from None
        if not result.get('success'):
            raise RuntimeError('Cloudflare API did not confirm success: ' + method + ' ' + path)
        return result.get('result')

    def get(self, suffix):
        return self.api('GET', self.prefix + suffix)


def load_state(path, api):
    state = json.loads(path.read_text()) if path.exists() else {}
    if state and (state.get('account_id') != api.account or state.get('name') != NAME):
        raise ValueError('State belongs to a different account or deployment; refusing to adopt resources.')
    return state


def provision(api, state_path):
    state = load_state(state_path, api)
    if not state:
        databases = api.get('/d1/database?per_page=1000')
        scripts = api.get('/workers/scripts')
        apps = api.get('/access/apps')
        if any(d.get('name') == NAME for d in databases) or any(s.get('id') == NAME for s in scripts):
            raise ValueError('Target resource already exists without an ownership manifest; refusing to adopt it.')
        subdomain = api.get('/workers/subdomain')['subdomain']
        hostname = NAME + '.' + subdomain + '.workers.dev'
        if any(a.get('domain') == hostname + '/admin' or a.get('name') == NAME + '-admin' for a in apps):
            raise ValueError('Target Access application already exists without an ownership manifest.')
        state = {'name': NAME, 'account_id': api.account, 'hostname': hostname,
                 'existing_access_apps': {a['id']: a.get('domain') for a in apps}, 'migrations': {}}
        private_write(state_path, state)
    if not state.get('database_id'):
        database = api.api('POST', api.prefix + '/d1/database', {'name': NAME})
        state['database_id'] = database['uuid']
        private_write(state_path, state)
    database = api.get('/d1/database/' + state['database_id'])
    if database.get('name') != NAME:
        raise ValueError('Database ownership mismatch')
    email = owner_email(api.get('/members'))
    idps = [p['id'] for p in api.get('/access/identity_providers') if p.get('type') == 'cloudflare']
    if not state.get('access_app_id'):
        app = api.api('POST', api.prefix + '/access/apps', access_payload(state['hostname'], email, idps))
        state['access_app_id'] = app['id']
        private_write(state_path, state)
    app = api.get('/access/apps/' + state['access_app_id'])
    if app.get('domain') != state['hostname'] + '/admin':
        raise ValueError('Access ownership mismatch')
    policies = api.get('/access/apps/' + state['access_app_id'] + '/policies')
    if len(policies) != 1 or policies[0].get('decision') != 'allow' or policies[0].get('include') != [{'email': {'email': email}}]:
        raise ValueError('Admin policy is not the sole verified account owner; refusing deployment.')
    if not state.get('ownership_uuid'):
        fresh_ownership_state(state)
    require_ownership_state(state)
    state['provisioned_verified'] = True
    private_write(state_path, state)
    return state


def split_sql(sql):
    statements, pending = [], ''
    for character in sql:
        pending += character
        if character == ';' and sqlite3.complete_statement(pending):
            statements.append(pending.strip())
            pending = ''
    if pending.strip():
        if not sqlite3.complete_statement(pending + ';'):
            raise ValueError('Incomplete SQL migration statement')
        statements.append(pending.strip())
    if not statements:
        raise ValueError('Empty SQL migration')
    return statements


SCHEMA_QUERY = ("SELECT type, name, tbl_name, sql FROM sqlite_master "
                "WHERE tbl_name = 'installations' AND name NOT LIKE 'sqlite_%' ORDER BY type, name")


def migration_schema(api, state):
    result = api.api('POST', api.prefix + '/d1/database/' + state['database_id'] + '/query',
                     {'sql': SCHEMA_QUERY})
    if not isinstance(result, list) or len(result) != 1 or result[0].get('success') is not True:
        raise RuntimeError('D1 schema read was not confirmed.')
    rows = result[0].get('results')
    if not isinstance(rows, list) or not rows or len(rows) > 32:
        raise ValueError('Migration schema is missing or unexpected.')
    normalized = []
    for row in rows:
        if not isinstance(row, dict) or set(row) != {'type', 'name', 'tbl_name', 'sql'} or any(
                not isinstance(row[key], str) or not row[key] for key in row):
            raise ValueError('Migration schema row is malformed.')
        if row['type'] not in {'table', 'index'} or row['tbl_name'] != 'installations':
            raise ValueError('Migration schema contains an unrelated object.')
        normalized.append(row)
    if len({(row['type'], row['name']) for row in normalized}) != len(normalized):
        raise ValueError('Migration schema contains duplicate objects.')
    return sorted(normalized, key=lambda row: (row['type'], row['name']))


def expected_additive_schema(before, statement):
    # This upgrade path deliberately cannot drop, rewrite or backfill live installation rows.
    clean = re.sub(r'(?m)^\s*--[^\n]*', '', statement).strip()
    if not re.match(
            r'^(?:ALTER\s+TABLE\s+installations\s+ADD\s+COLUMN\s+[a-z_]+\s+'
            r'|CREATE\s+INDEX\s+(?:IF\s+NOT\s+EXISTS\s+)?[a-z_]+\s+ON\s+installations\s*\()',
            clean, re.I):
        raise ValueError('Only additive ALTER TABLE installations ADD COLUMN or CREATE INDEX migrations are supported.')
    with closing(sqlite3.connect(':memory:')) as connection:
        connection.row_factory = sqlite3.Row
        for kind in ('table', 'index'):
            for row in before:
                if row['type'] == kind:
                    connection.execute(row['sql'])
        connection.execute(statement)
        return [dict(row) for row in connection.execute(SCHEMA_QUERY)]


def apply_additive_migration(api, state_path, state, migration, digest, statements):
    progress = state.setdefault('migration_progress', {})
    saved = progress.get(migration.name, {'sha256': digest, 'next_statement': 0})
    if saved.get('sha256') != digest:
        raise ValueError('Pending migration digest changed.')
    start = saved.get('next_statement')
    if type(start) is not int or not 0 <= start <= len(statements):
        raise ValueError('Migration progress is malformed.')
    for index in range(start, len(statements)):
        intent = state.get('migration_intent')
        current = migration_schema(api, state)
        if intent:
            if (intent.get('migration'), intent.get('sha256'), intent.get('statement')) != (
                    migration.name, digest, index):
                raise ValueError('Pending migration intent changed or belongs to another step.')
            before, after = intent['before_schema'], intent['after_schema']
            if expected_additive_schema(before, statements[index]) != after:
                raise ValueError('Pending migration expected schema changed.')
            if current not in (before, after):
                raise ValueError('Live schema drift blocks migration resume.')
        else:
            if saved.get('schema') is not None and current != saved['schema']:
                raise ValueError('Live schema drift blocks the next migration step.')
            before = current
            after = expected_additive_schema(before, statements[index])
            state['migration_intent'] = {'migration': migration.name, 'sha256': digest,
                'statement': index, 'before_schema': before, 'after_schema': after}
            private_write(state_path, state)
        if current == before:
            try:
                result = api.api('POST', api.prefix + '/d1/database/' + state['database_id'] + '/query',
                                 {'sql': statements[index]})
                if not isinstance(result, list) or len(result) != 1 or result[0].get('success') is not True:
                    raise RuntimeError('Migration response was not confirmed.')
            except Exception:
                raise RuntimeError('Migration outcome is unknown; the private write-ahead intent is preserved.') from None
            if migration_schema(api, state) != after:
                raise ValueError('Migration schema readback did not match the expected additive change.')
        saved = {'sha256': digest, 'next_statement': index + 1, 'schema': after}
        progress[migration.name] = saved
        state.pop('migration_intent', None)
        private_write(state_path, state)
    if 'migration_intent' in state:
        raise ValueError('Pending migration intent blocks completion.')
    if migration_schema(api, state) != saved.get('schema'):
        raise ValueError('Live schema drift blocks migration completion.')
    progress.pop(migration.name, None)


def apply_migrations(api, state_path, state):
    for migration in sorted((Path(__file__).parent / 'migrations').glob('*.sql')):
        digest = hashlib.sha256(migration.read_bytes()).hexdigest()
        old = state['migrations'].get(migration.name)
        if old and old != digest:
            raise ValueError('Previously applied migration changed: ' + migration.name)
        if not old:
            statements = split_sql(migration.read_text())
            if migration.name != '0001_appearance.sql':
                apply_additive_migration(api, state_path, state, migration, digest, statements)
            else:
                for statement in statements:
                    results = api.api('POST', api.prefix + '/d1/database/' + state['database_id'] + '/query',
                                      {'sql': statement})
                    if not isinstance(results, list) or not results or any(item.get('success') is not True for item in results):
                        raise RuntimeError('D1 did not confirm migration success')
            state['migrations'][migration.name] = digest
            private_write(state_path, state)
    if not state['migrations']:
        raise ValueError('At least one versioned SQL migration is required.')


def deploy(api, args):
    state = provision(api, args.state_file)
    if state.get('worker_upload_intent'):
        raise RuntimeError('An earlier upload may have completed without confirmation; verify it manually before retrying.')
    if state.get('salt_sha256'):
        salt = read_identity_salt(state, args.secret_file)
    elif args.secret_file.exists():
        raise ValueError('Identity salt exists without a pinned fingerprint; explicit adoption is required.')
    else:
        salt = secrets.token_urlsafe(48)
        state['salt_sha256'] = hash_salt(salt)
        private_write(args.secret_file, {'identity_salt': salt})
        private_write(args.state_file, state)
    apply_migrations(api, args.state_file, state)
    entry = args.entry.resolve()
    source_root = Path(__file__).parent.resolve()
    if not entry.is_file() or not entry.is_relative_to(source_root):
        raise ValueError('Entrypoint must be inside the appearance-stats source tree.')
    modules = {str(p.relative_to(entry.parent)): p.read_bytes() for p in entry.parent.rglob('*.mjs')
               if 'test' not in p.parts and not p.name.endswith('.test.mjs')}
    source_hashes = {k: hashlib.sha256(v).hexdigest() for k, v in modules.items()}
    prepare_first_upload(api, args.state_file, state)
    metadata = verified_upload_metadata(state, state['database_id'], salt, entry.name)
    body, content_type = encode_multipart(metadata, modules)
    state['worker_upload_intent'] = {'source_sha256': source_hashes, 'ownership_marker': require_ownership_state(state)}
    private_write(args.state_file, state)
    try:
        uploaded = api.api('PUT', api.prefix + '/workers/scripts/' + NAME, raw=body, content_type=content_type)
    except Exception:
        raise RuntimeError('Worker upload outcome is unknown; the write-ahead intent is preserved.') from None
    if not isinstance(uploaded, dict) or not uploaded.get('etag') or not uploaded.get('tag'):
        raise RuntimeError('Worker upload was not positively identified; the write-ahead intent is preserved.')
    state['worker_tag'] = uploaded['tag']
    state['worker_etag'] = uploaded['etag']
    state['source_sha256'] = source_hashes
    state.pop('worker_upload_intent', None)
    private_write(args.state_file, state)

    deployment = active_deployment(api)
    if not deployment or not deployment.get('id') or not deployment.get('versions'):
        raise RuntimeError('Worker deployment is not visible after upload.')
    active = [v for v in deployment['versions'] if v.get('percentage') == 100]
    if len(active) != 1 or not active[0].get('version_id'):
        raise RuntimeError('Worker deployment does not have exactly one fully active version.')
    state['worker_deployment_id'] = deployment['id']
    state['worker_version_id'] = active[0]['version_id']
    private_write(args.state_file, state)

    # No available Cron Trigger slot: cleanup runs only when the protected
    # dashboard is read; aggregate queries always apply the strict cutoff.
    endpoint = api.get('/workers/scripts/' + NAME + '/subdomain')
    if endpoint.get('enabled') is not False or endpoint.get('previews_enabled') is not False:
        api.api('POST', api.prefix + '/workers/scripts/' + NAME + '/subdomain',
                {'enabled': False, 'previews_enabled': False})
    verify(api, args.state_file, expected_enabled=False)
    enabled = api.api('POST', api.prefix + '/workers/scripts/' + NAME + '/subdomain',
                      {'enabled': True, 'previews_enabled': False})
    if enabled.get('enabled') is not True or enabled.get('previews_enabled') is not False:
        raise RuntimeError('Production endpoint enablement was not confirmed.')
    return verify(api, args.state_file, expected_enabled=True)


def exact_worker(api):
    scripts = api.get('/workers/scripts')
    matches = [script for script in scripts if script.get('id') == NAME]
    if len(matches) > 1:
        raise ValueError('Worker inventory contains duplicate target identifiers.')
    return matches[0] if matches else None


def active_deployment(api):
    result = api.get('/workers/scripts/' + NAME + '/deployments')
    deployments = result.get('deployments') if isinstance(result, dict) else None
    if not isinstance(deployments, list):
        raise ValueError('Worker deployment listing is malformed.')
    return deployments[0] if deployments else None


def owned_worker_identity(api, state, allow_no_worker=False):
    marker = require_ownership_state(state)
    script = exact_worker(api)
    if script is None:
        if allow_no_worker:
            return None
        raise ValueError('Owned Worker is missing.')
    if marker not in script.get('tags', []):
        raise ValueError('Existing Worker has no matching ownership tag; refusing adoption.')
    if state.get('worker_tag') and script.get('tag') != state['worker_tag']:
        raise ValueError('Worker tag changed since the owned upload.')
    if state.get('worker_etag') and script.get('etag') != state['worker_etag']:
        raise ValueError('Worker etag changed since the owned upload.')
    return script


def validate_access_readback(api, state):
    hostname = state.get('hostname')
    app_id = state.get('access_app_id')
    if not hostname or not app_id:
        raise ValueError('Complete Access ownership state is required.')
    app = api.get('/access/apps/' + app_id)
    domain = hostname + '/admin'
    destinations = app.get('destinations')
    expected = [{'type': 'public', 'uri': domain}]
    if (app.get('id') != app_id or app.get('name') != state.get('access_app_name', NAME + '-admin') or
            app.get('type') != 'self_hosted' or app.get('domain') != domain or
            destinations != expected):
        raise ValueError('Access application destinations or identity changed.')
    for destination in destinations:
        for override in destination.get('overrides', []):
            if override.get('behavior') == 'public':
                raise ValueError('Public Access destination override is forbidden.')
    email = owner_email(api.get('/members'))
    idps = [p.get('id') for p in api.get('/access/identity_providers') if p.get('type') == 'cloudflare']
    if app.get('allowed_idps') != idps or not idps:
        raise ValueError('Access identity-provider set changed.')
    policies = api.get('/access/apps/' + app_id + '/policies')
    if len(policies) != 1:
        raise ValueError('Access application must have exactly one owner policy.')
    policy = policies[0]
    if (policy.get('name') != 'Account owner only' or policy.get('decision') != 'allow' or
            policy.get('include') != [{'email': {'email': email}}] or policy.get('exclude') != [] or
            policy.get('require') != []):
        raise ValueError('Access policy is not the exact owner-only allow policy.')


def validate_worker_settings(api, state):
    marker = require_ownership_state(state)
    script = owned_worker_identity(api, state)
    settings = api.get('/workers/scripts/' + NAME + '/settings')
    if settings.get('tags') is not None and marker not in settings['tags']:
        raise ValueError('Worker settings ownership tag mismatch.')
    if settings.get('etag') is not None and state.get('worker_etag') and settings['etag'] != state['worker_etag']:
        raise ValueError('Worker settings etag mismatch.')
    bindings = settings.get('bindings')
    expected = worker_metadata(state['database_id'], '', 'worker.mjs')['bindings']
    if not isinstance(bindings, list) or len(bindings) != len(expected):
        raise ValueError('Worker binding set differs from the reviewed configuration.')
    by_name = {binding.get('name'): binding for binding in bindings}
    if len(by_name) != len(bindings) or set(by_name) != {b['name'] for b in expected}:
        raise ValueError('Worker binding names are not exact.')
    for binding in expected:
        actual = by_name[binding['name']]
        comparable = {k: v for k, v in binding.items() if not (binding['type'] == 'secret_text' and k == 'text')}
        if any(actual.get(k) != v for k, v in comparable.items()):
            raise ValueError('Worker binding type or value mismatch: ' + binding['name'])
        if binding['type'] == 'd1' and 'database_id' in actual and actual['database_id'] != binding['id']:
            raise ValueError('Worker binding database alias mismatch: ' + binding['name'])
        if binding['type'] == 'secret_text' and actual.get('type') != 'secret_text':
            raise ValueError('Identity salt must remain a secret_text binding.')
    if (settings.get('compatibility_date') not in (COMPATIBILITY_DATE, COMPATIBILITY_DATE + 'T00:00:00Z') or
            settings.get('compatibility_flags', []) != []):
        raise ValueError('Worker compatibility settings changed.')
    # Script-level observability is authoritative. Cloudflare returns explicit
    # null for an unconfigured (disabled) subsystem; an absent key is not proof.
    privacy = api.get('/workers/scripts/' + NAME + '/script-settings')
    if not isinstance(privacy, dict) or privacy.get('logpush') is not False or 'observability' not in privacy:
        raise ValueError('Worker logging and observability must read back disabled.')
    for configuration in (settings, privacy):
        if 'logpush' in configuration and configuration['logpush'] is not False:
            raise ValueError('Worker logging must stay disabled.')
        observability = configuration.get('observability')
        if observability is not None:
            if not isinstance(observability, dict) or observability.get('enabled') is not False:
                raise ValueError('Worker observability must stay disabled.')
            for name in ('logs', 'traces', 'agents', 'issues'):
                subsystem = observability.get(name)
                if subsystem is not None and (not isinstance(subsystem, dict) or subsystem.get('enabled') is not False):
                    raise ValueError('Worker observability subsystem must stay disabled.')
            if observability.get('logs', {}).get('invocation_logs', False) is not False:
                raise ValueError('Worker invocation logging must stay disabled.')
        if configuration.get('tail_consumers') not in (None, []):
            raise ValueError('Worker tail consumers must be empty.')
    if 'tail_consumers' not in privacy:
        raise ValueError('Worker tail consumer readback is missing.')
    if settings.get('routes', []) != [] or settings.get('custom_domains', []) != []:
        raise ValueError('Worker must not have additional public routes or domains.')
    deployment = active_deployment(api)
    if not deployment or deployment.get('id') != state.get('worker_deployment_id'):
        raise ValueError('Active Worker deployment identity changed.')
    if deployment.get('versions') != [{'percentage': 100, 'version_id': state.get('worker_version_id')}]:
        raise ValueError('Active Worker version or traffic allocation changed.')
    version_id = state['worker_version_id']
    version = api.get('/workers/scripts/' + NAME + '/versions/' + version_id)
    if version.get('id') != version_id:
        raise ValueError('Active Worker version identity mismatch.')
    resources = version.get('resources', {})
    script_resource = resources.get('script', {})
    runtime = resources.get('script_runtime', {})
    if script_resource.get('etag') != state.get('worker_etag'):
        raise ValueError('Active Worker version etag mismatch.')
    if runtime.get('compatibility_date') not in (COMPATIBILITY_DATE, COMPATIBILITY_DATE + 'T00:00:00Z'):
        raise ValueError('Active Worker version compatibility date mismatch.')
    if runtime.get('compatibility_flags', []) != []:
        raise ValueError('Active Worker version compatibility flags mismatch.')
    return settings, bindings, script


def check_provisioned(api, state):
    if not state or not all(state.get(k) for k in ('database_id', 'access_app_id', 'hostname')):
        raise ValueError('Complete ownership state is required; run explicit provision first.')
    database = api.get('/d1/database/' + state['database_id'])
    if database.get('uuid') != state['database_id'] or database.get('name') != NAME:
        raise ValueError('Database ownership mismatch')
    validate_access_readback(api, state)


def verify(api, state_path, expected_enabled=True):
    state = load_state(state_path, api)
    check_provisioned(api, state)
    settings, binding_rows, _ = validate_worker_settings(api, state)
    bindings = {binding['name']: binding for binding in binding_rows}
    domain = api.get('/workers/scripts/' + NAME + '/subdomain')
    if domain.get('enabled') is not expected_enabled or domain.get('previews_enabled') is not False:
        raise ValueError('Only the explicitly requested production endpoint state is permitted')
    schedules = api.get('/workers/scripts/' + NAME + '/schedules')
    rows = schedules.get('schedules') if isinstance(schedules, dict) else None
    if rows != []:
        raise ValueError('Unexpected retention schedule; this deployment uses dashboard-triggered cleanup.')
    apps = api.get('/access/apps')
    for app_id, domain in state.get('existing_access_apps', {}).items():
        current = next((a for a in apps if a['id'] == app_id), None)
        if not current or current.get('domain') != domain:
            raise ValueError('Existing unrelated Access application changed')
    return {'name': NAME, 'url': 'https://' + state['hostname'] + '/admin',
            'database_id': state['database_id'], 'access_app_id': state['access_app_id'],
            'bindings': sorted(bindings), 'logging_enabled': False, 'previews_enabled': False,
            'retention_cleanup': 'authenticated-dashboard-read', 'schedules': [], 'settings_verified': True}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=['provision', 'deploy', 'verify', 'suspend'])
    parser.add_argument('--auth-file', type=Path, default=Path.home() / '.hermes/cloudflare.env')
    parser.add_argument('--state-file', type=Path, default=ROOT / '.hermes/deployments/appearance-stats.json')
    parser.add_argument('--secret-file', type=Path, default=Path.home() / '.hermes/secrets/nga-appearance-stats.json')
    parser.add_argument('--entry', type=Path)
    args = parser.parse_args()
    api = Cloudflare(args.auth_file)
    if args.command == 'provision':
        state = provision(api, args.state_file)
        result = {k: state[k] for k in ('name', 'hostname', 'database_id', 'access_app_id', 'provisioned_verified')}
    elif args.command == 'deploy':
        if args.entry is None:
            parser.error('--entry is required for deployment')
        result = deploy(api, args)
    elif args.command == 'verify':
        result = verify(api, args.state_file)
    else:
        state = load_state(args.state_file, api)
        if not state.get('worker_etag'):
            raise ValueError('No owned deployed Worker exists to suspend')
        owned_worker_identity(api, state)
        api.api('POST', api.prefix + '/workers/scripts/' + NAME + '/subdomain', {'enabled': False, 'previews_enabled': False})
        result = api.get('/workers/scripts/' + NAME + '/subdomain')
        if result.get('enabled') is not False or result.get('previews_enabled') is not False:
            raise ValueError('Suspension was not confirmed for both production and previews')
        result = {'suspended': True, 'database_and_access_preserved': True}
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, RuntimeError, KeyError, OSError) as error:
        print(type(error).__name__ + ': ' + str(error), file=sys.stderr)
        sys.exit(1)
