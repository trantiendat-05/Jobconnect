"""Download verified, portable EDB PostgreSQL tools into the ignored local tools cache."""
from pathlib import Path
import hashlib
import re
import urllib.request
import zipfile

root = Path(__file__).resolve().parents[1] / '.maven-user' / 'postgres-tools'
root.mkdir(parents=True, exist_ok=True)
name = 'postgresql-17.12-4-windows-x64-binaries.zip'
base = 'https://get.enterprisedb.com/postgresql/'
archive = root / name
checksum = urllib.request.urlopen(base + name + '.sha256', timeout=45).read().decode()
expected = re.search(r'\b[0-9a-fA-F]{64}\b', checksum).group(0).lower()
if not archive.exists():
    with urllib.request.urlopen(base + name, timeout=90) as response, archive.open('wb') as out:
        while chunk := response.read(1024 * 1024):
            out.write(chunk)
with archive.open('rb') as data:
    actual = hashlib.file_digest(data, 'sha256').hexdigest()
if actual != expected:
    raise SystemExit('Portable PostgreSQL checksum mismatch; extraction refused')
with zipfile.ZipFile(archive) as source:
    for entry in source.infolist():
        if entry.filename.startswith(('pgsql/bin/', 'pgsql/lib/', 'pgsql/share/extension/')):
            target = (root / entry.filename).resolve()
            if root.resolve() not in target.parents:
                raise SystemExit('Unsafe archive path rejected')
            source.extract(entry, root)
print('Portable PostgreSQL 17 tools downloaded; SHA-256 verified; no global installation.')
