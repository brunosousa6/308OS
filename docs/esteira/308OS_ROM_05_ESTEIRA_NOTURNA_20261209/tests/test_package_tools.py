"""Testes locais dos verificadores, sem arquivos da central e sem ADB."""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

PKG = Path(__file__).resolve().parent.parent
SCRIPTS = PKG / 'scripts'


def run(script, *args):
    return subprocess.run([sys.executable, str(SCRIPTS / script), *map(str, args)],
                          capture_output=True, text=True, check=False)


class PackageTests(unittest.TestCase):
    def test_model_all_not_preenched(self):
        p = run('check_gates.py', '--file', PKG / 'modelos/gates_TEMPLATE.json', '--level', 'offline')
        self.assertEqual(p.returncode, 2)
        self.assertIn('G14', p.stdout)

    def test_flash_is_never_approved(self):
        p = run('check_gates.py', '--file', PKG / 'modelos/gates_TEMPLATE.json', '--level', 'flash')
        self.assertEqual(p.returncode, 4)

    def test_passed_avd_is_not_valid_rom_image(self):
        with tempfile.TemporaryDirectory() as t:
            path = Path(t) / 'gates.json'
            source = json.loads((PKG / 'modelos/gates_TEMPLATE.json').read_text(encoding='utf-8'))
            for gate in source['gates']:
                if gate['id'] in {'G00', 'G09', 'G10', 'G11', 'G12', 'G13', 'G14', 'G15', 'G16'}:
                    gate['estado'] = 'PASSOU_AVD' if gate['id'] in {'G09', 'G10', 'G14'} else 'PASSOU_OFFLINE'
                    gate['evidencia'] = 'fixtures/teste'
            path.write_text(json.dumps(source), encoding='utf-8')
            p = run('check_gates.py', '--file', path, '--level', 'offline')
            self.assertEqual(p.returncode, 2)
            self.assertIn('G14', p.stdout)

    def test_manifest_hashes_and_refuses_second_run(self):
        with tempfile.TemporaryDirectory() as t:
            t = Path(t)
            src, dest = t / 'source', t / 'hashes'
            src.mkdir(); dest.mkdir()
            (src / 'file.txt').write_text('conteudo real\n', encoding='utf-8')
            ok = run('manifest_release.py', '--source', src, '--output-dir', dest)
            self.assertEqual(ok.returncode, 0, ok.stderr)
            doc = json.loads((dest / 'MANIFEST_RELEASE.json').read_text(encoding='utf-8'))
            self.assertEqual(doc['count'], 1)
            self.assertEqual(len(doc['files'][0]['sha256']), 64)
            dup = run('manifest_release.py', '--source', src, '--output-dir', dest)
            self.assertNotEqual(dup.returncode, 0)
            self.assertTrue((dest / 'SHA256SUMS.txt').is_file())

    def test_manifest_rejects_partial_and_nested_destination(self):
        with tempfile.TemporaryDirectory() as t:
            t = Path(t)
            src, dest = t / 'source', t / 'out'
            src.mkdir(); dest.mkdir()
            (src / 'bad.img.part').write_bytes(b'bad')
            p = run('manifest_release.py', '--source', src, '--output-dir', dest)
            self.assertNotEqual(p.returncode, 0)
            (src / 'bad.img.part').unlink()
            (src / 'valid.img').write_bytes(b'ok')
            nested = src / 'manifest'; nested.mkdir()
            p = run('manifest_release.py', '--source', src, '--output-dir', nested)
            self.assertNotEqual(p.returncode, 0)

    def test_precheck_does_not_claim_original_is_hashed(self):
        with tempfile.TemporaryDirectory() as t:
            root = Path(t)
            (root / 'android').mkdir()
            (root / 'android/version.properties').write_text('VERSION_CODE=34\n', encoding='utf-8')
            p = run('verificar_repositorio.py', '--root', root)
            self.assertEqual(p.returncode, 0)
            data = json.loads(p.stdout)
            self.assertTrue(data['original']['hash_nao_executado'])
            self.assertEqual(data['version']['VERSION_CODE'], '34')


if __name__ == '__main__':
    unittest.main()
