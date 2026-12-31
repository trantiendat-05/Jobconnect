"""Isolated regression checks for the publication scanner; no external services."""
import contextlib
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('check_secrets', Path(__file__).with_name('check-secrets.py'))
scanner = importlib.util.module_from_spec(spec)
spec.loader.exec_module(scanner)


class PublicationScannerTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)

    def write(self, name, text):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
        return path

    def test_known_backend_secret_is_reported_without_printing_its_value(self):
        secret = 'isolated-scanner-credential'
        self.write('backend/.env', 'SUPABASE_DB_PASSWORD=' + secret)
        self.write('README.md', secret)
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            self.assertEqual(scanner.main(self.root), 1)
        self.assertIn('README.md', output.getvalue())
        self.assertNotIn(secret, output.getvalue())

    def test_frontend_and_root_environment_values_are_checked(self):
        self.write('frontend/.env', 'VITE_API_KEY=isolated-frontend-credential')
        self.write('.env', 'JWT_SECRET_BASE64=isolated-root-credential')
        self.write('frontend/src/leak.js', 'isolated-frontend-credential')
        self.write('config.txt', 'isolated-root-credential')
        findings, _ = scanner.scan(self.root)
        self.assertEqual(set(findings), {'config.txt', str(Path('frontend/src/leak.js'))})

    def test_generic_provider_key_is_detected_without_a_local_env(self):
        self.write('config.js', 'AIza' + 'a' * 35)
        self.assertEqual(scanner.scan(self.root)[0], ['config.js'])

    def test_private_key_is_detected(self):
        self.write('notes.txt', '-----BEGIN ' + 'PRIVATE KEY-----')
        self.assertEqual(scanner.scan(self.root)[0], ['notes.txt'])

    def test_untracked_generated_outputs_and_local_env_are_excluded(self):
        key = 'sb_secret_' + 'x' * 30
        for name in ('backend/.env', 'backend/target/output.txt', 'frontend/node_modules/output.txt',
                     'frontend/test-results/output.txt', 'old.log', 'tools/__pycache__/output.txt'):
            self.write(name, key)
        self.assertEqual(scanner.scan(self.root)[0], [])

    def test_safe_example_remains_publishable(self):
        self.write('backend/.env.example', 'GEMINI_API_KEY=\nFLYWAY_ENABLED=false\n')
        self.assertEqual(scanner.scan(self.root)[0], [])

    def test_tracked_sensitive_and_generated_files_are_rejected(self):
        files = [self.write('.env', ''), self.write('old.log', '')]
        with patch.object(scanner, 'discover_files', return_value=(files, 'Git')):
            self.assertEqual(scanner.scan(self.root)[0], ['.env', 'old.log'])


if __name__ == '__main__':
    unittest.main()
