"""Explicit local backup, no credentials on the command line or in output."""
from pathlib import Path
from datetime import datetime, timezone
from urllib.parse import urlsplit, parse_qs
import hashlib
import json
import os
import subprocess

root = Path(__file__).resolve().parents[1]
settings = {}
for line in (root / 'backend/.env').read_text(encoding='utf-8-sig').splitlines():
    if '=' in line and not line.lstrip().startswith('#'):
        key, value = line.split('=', 1)
        settings[key.strip()] = value.strip()
settings.update(os.environ)
for key in ('SUPABASE_DB_URL', 'SUPABASE_DB_USERNAME', 'SUPABASE_DB_PASSWORD'):
    if not settings.get(key):
        raise SystemExit('Backup refused: missing required database environment variable')
endpoint = urlsplit(settings['SUPABASE_DB_URL'].removeprefix('jdbc:'))
if endpoint.scheme != 'postgresql':
    raise SystemExit('Backup refused: expected PostgreSQL JDBC configuration')
tools = root / '.maven-user/postgres-tools/pgsql/bin'
directory = root / 'backend/.backups'
directory.mkdir(exist_ok=True)
stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
backup = directory / ('before-jobi-v2-' + stamp + '.dump')
environment = os.environ.copy()
environment.update(PGHOST=endpoint.hostname, PGPORT=str(endpoint.port or 5432),
                   PGDATABASE=endpoint.path.lstrip('/'), PGUSER=settings['SUPABASE_DB_USERNAME'],
                   PGPASSWORD=settings['SUPABASE_DB_PASSWORD'], PGCONNECT_TIMEOUT='15',
                   PGSSLMODE=parse_qs(endpoint.query).get('sslmode', ['require'])[0],
                   PGOPTIONS='-c default_transaction_read_only=on -c statement_timeout=120000')
environment['PATH'] = str(tools) + os.pathsep + environment.get('PATH', '')
result = subprocess.run([str(tools / 'pg_dump.exe'), '--format=custom', '--no-owner', '--no-acl',
                         '--file', str(backup)], env=environment, capture_output=True)
if result.returncode:
    # Never print stderr: libpq can include usernames and connection strings.
    reason = 'database backup failed'
    for text, safe in [(b'permission denied', 'insufficient database read privileges'),
                       (b'server version', 'pg_dump/server version mismatch'),
                       (b'could not connect', 'database connection failed')]:
        if text in result.stderr.lower(): reason = safe
    raise SystemExit('Backup refused migration: ' + reason + '; remote output suppressed')
listing = subprocess.run([str(tools / 'pg_restore.exe'), '--list', str(backup)], capture_output=True)
if listing.returncode or backup.read_bytes()[:5] != b'PGDMP':
    raise SystemExit('Backup archive validation failed; migration must not proceed')
expected = {'roles','users','candidate_profiles','employer_profiles','companies','categories','jobs','skills',
            'job_skills','candidate_skills','resumes','applications','saved_jobs','notifications','refresh_tokens',
            'flyway_schema_history'}
entries = listing.stdout.decode(errors='replace').splitlines()
present = {line.split('TABLE DATA public ',1)[1].split()[0] for line in entries if 'TABLE DATA public ' in line}
if not expected.issubset(present):
    raise SystemExit('Backup is missing expected application tables; migration must not proceed')
manifest = {'archive': backup.name, 'bytes': backup.stat().st_size,
            'sha256': hashlib.sha256(backup.read_bytes()).hexdigest(), 'full_database_dump': True,
            'expected_application_tables_verified': len(expected), 'created_at': stamp}
backup.with_suffix('.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
print('BACKUP OK: complete database custom archive; 15 business tables + Flyway history verified; bytes=' + str(backup.stat().st_size))
print('Backup stored privately in backend/.backups/' + backup.name)
