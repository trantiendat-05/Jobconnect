"""Check files intended for publication without printing credential values."""
from pathlib import Path
import fnmatch
import os
import re
import subprocess
import sys

IGNORED_DIRECTORIES = {
    '.git', '.demo-seed', '.backups', '.ai-reports', '.maven-user', '.m2',
    'node_modules', 'target', 'dist', 'test-results', 'playwright-report',
    '__pycache__', '.pytest_cache', '.venv', '.vite', 'coverage', '.idea', '.vscode', 'logs',
}
GENERATED_PATTERNS = (
    '*.log', '*.tmp', '*.pyc', '*.pyo', '*.tsbuildinfo', '*.dump', '*.backup',
    '*.sql.gz', '*.swp', '*.swo', '*~', 'Thumbs.db', 'Desktop.ini', 'hs_err_pid*',
)
SENSITIVE_FILES = ('.env', '.env.*', '.pgpass', '*.pem', '*.key', '*.p12', '*.jks')
SECRET_PATTERNS = (
    re.compile(r'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----'),
    re.compile(r'sb_secret_[A-Za-z0-9_-]{20,}'),
    re.compile(r'AIza[0-9A-Za-z_-]{30,}'),
    re.compile(r'eyJ[A-Za-z0-9_-]{15,}\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+'),
)


def sensitive_file(path):
    return path.name != '.env.example' and any(
        fnmatch.fnmatch(path.name, pattern) for pattern in SENSITIVE_FILES
    )


def generated_file(path):
    return any(fnmatch.fnmatch(path.name, pattern) for pattern in GENERATED_PATTERNS)


def configured_secrets(root):
    values = set()
    for path in (root / '.env', root / 'backend/.env', root / 'frontend/.env'):
        if not path.is_file():
            continue
        for line in path.read_text(encoding='utf-8-sig').splitlines():
            if '=' not in line or line.lstrip().startswith('#'):
                continue
            key, value = line.split('=', 1)
            if any(part in key.upper() for part in (
                'PASSWORD', 'SECRET', 'API_KEY', 'SERVICE_ROLE_KEY',
                'DB_USERNAME', 'DB_URL', 'SUPABASE_URL', 'SMTP_USERNAME',
            )):
                value = value.strip().strip('\'"')
                if len(value) >= 8:
                    values.add(value)
    return values


def discover_files(root):
    try:
        git = subprocess.run(
            ['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'],
            cwd=root, capture_output=True, check=False,
        )
        if git.returncode == 0:
            paths = dict.fromkeys(git.stdout.decode('utf-8').split('\0'))
            return [root / p for p in paths if p], 'Git tracked and untracked publishable files'
    except FileNotFoundError:
        pass
    files = []
    for base, directories, names in os.walk(root):
        directories[:] = [d for d in directories if d not in IGNORED_DIRECTORIES]
        for name in names:
            path = Path(base) / name
            if not sensitive_file(path) and not generated_file(path):
                files.append(path)
    return files, 'publishable working files (no Git repository/history available)'


def scan(root):
    root = Path(root).resolve()
    secrets = configured_secrets(root)
    files, scope = discover_files(root)
    findings = set()
    for path in files:
        relative = path.relative_to(root)
        if sensitive_file(path) or generated_file(path) or any(
            part in IGNORED_DIRECTORIES for part in relative.parts[:-1]
        ):
            findings.add(str(relative))
            continue
        try:
            text = path.read_text(encoding='utf-8-sig')
        except (UnicodeError, OSError):
            continue
        if any(secret in text for secret in secrets) or any(
            pattern.search(text) for pattern in SECRET_PATTERNS
        ):
            findings.add(str(relative))
    return sorted(findings), scope


def main(root=None):
    findings, scope = scan(root or Path(__file__).resolve().parents[1])
    print('Scan scope: ' + scope)
    for path in findings:
        print('FAIL: sensitive content or generated file detected in ' + path)
    print('FAIL: resolve findings before publication' if findings else
          'PASS: no configured credentials or recognized secret patterns detected')
    return int(bool(findings))


if __name__ == '__main__':
    sys.exit(main())
