"""ROM 0.5: pacotes OTA (assinatura, mutação, caminho, modo verify sem escrita), staging sem sobrescrita e receita. Offline.

A chave usada aqui é gerada na hora (RSA-2048 e=3) e descartada; nenhuma chave do projeto é lida.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "rom" / "ota"))
import build_ota  # noqa: E402
import stage_05  # noqa: E402

try:
    stage_05.need_openssl()
    OPENSSL = True
except SystemExit:
    OPENSSL = False
PROP = b"ro.build.display.id=K2001N_LTDZ_S212101.20230220.092923\n"
IMG = "/usbhost/308OS_STAGING/ROM_05/CANDIDATE/x.img"


@unittest.skipUnless(OPENSSL, "openssl ausente")
class Pacote(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.t = tempfile.mkdtemp()
        cls.key, cls.cert = os.path.join(cls.t, "k.pem"), os.path.join(cls.t, "c.pem")

        def run(*a):
            subprocess.run(["openssl", *a], check=True, capture_output=True, env={**os.environ, "MSYS_NO_PATHCONV": "1"})
        run("genrsa", "-3", "-out", cls.key, "2048")
        run("req", "-new", "-x509", "-key", cls.key, "-out", cls.cert, "-days", "2", "-sha1", "-subj", "/CN=teste")
        mod = subprocess.run(["openssl", "x509", "-in", cls.cert, "-noout", "-modulus"], capture_output=True, text=True).stdout
        n = int(mod.strip().split("=", 1)[1], 16)
        words = ",".join(str((n >> (32 * i)) & 0xFFFFFFFF) for i in range(64))
        cls.res = os.path.join(cls.t, "keys")
        Path(cls.res).write_text("{64,0x1,{%s},{%s}}" % (words, words))

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.t, ignore_errors=True)

    def pkg(self, mode="write", img=IMG):
        raw = build_ota.sign_whole_file(build_ota.build_zip(mode, img, "ab" * 32, stage_05.SIZE, PROP), self.key, self.cert)
        p = os.path.join(self.t, mode + ".zip")
        Path(p).write_bytes(raw)
        return p

    def test_pacote_confere_e_mutacoes_sao_detectadas(self):
        for mode in ("verify", "write"):
            self.assertEqual(stage_05.check_package(self.pkg(mode), mode, IMG, "ab" * 32, self.cert, self.res), [])

    def test_config_trocado_e_pego(self):
        p = self.pkg("write")
        self.assertTrue(stage_05.check_package(p, "verify", IMG, "ab" * 32, self.cert, self.res))
        self.assertTrue(stage_05.check_package(p, "write", IMG, "cd" * 32, self.cert, self.res))
        self.assertTrue(stage_05.check_package(p, "write", IMG.replace("ROM_05", "0.4"), "ab" * 32, self.cert, self.res))

    def test_chave_de_outro_recovery_reprova(self):
        outra = os.path.join(self.t, "outra")
        Path(outra).write_text("{64,0x1,{%s},{%s}}" % (",".join(["7"] * 64), ",".join(["7"] * 64)))
        self.assertIn("módulo", build_ota.verify_like_recovery(Path(self.pkg()).read_bytes(), self.cert, outra))

    def test_caminho_fora_do_usbhost_recusado(self):
        for ruim in ("C:/Program Files/Git/usbhost/x.img", "/data/x.img", "/usbhost/../dev/x.img", "/usbhost/a b.img", "/usbhost/x.zip"):
            r = subprocess.run([sys.executable, str(ROOT / "rom/ota/build_ota.py"), "--name", "x.zip", "--mode", "verify", "--img-usb", ruim,
                                "--sha256", "ab" * 32, "--size", "1048576", "--build-prop", self.cert, "--key", self.key, "--cert", self.cert,
                                "--res-keys", self.res, "--out-dir", self.t], capture_output=True, text=True)
            self.assertNotEqual(r.returncode, 0, ruim)
            self.assertFalse(os.path.exists(os.path.join(self.t, "x.zip")))


class Instalador(unittest.TestCase):
    SRC = (ROOT / "rom/ota/update-binary.sh").read_text(encoding="utf-8")

    def linhas(self):
        return [ln for ln in self.SRC.splitlines() if not ln.lstrip().startswith("#")]

    def test_modo_verify_sai_antes_de_qualquer_escrita(self):
        body = "\n".join(self.linhas())
        sai = body.index('if [ "$MODE" = verify ]')
        self.assertIn("exit 0", body[sai:body.index("fi", sai)])
        for escrita in (' of="$DEV"', "umount"):
            self.assertGreater(body.index(escrita), sai, escrita)
        self.assertGreater(sai, body.index('[ "$GOT_SHA" = "$SHA" ]'))

    def test_unico_destino_e_system_e_sem_wipe(self):
        body = "\n".join(self.linhas())
        self.assertEqual(body.count(" of="), 1)
        self.assertIn('DEV="$($BB readlink -f /dev/block/by-name/system)"', body)
        for proibido in ("by-name/boot", "by-name/recovery", "by-name/misc", "by-name/data", "mke2fs", "make_ext4fs", "rm -", "reboot", "setenforce"):
            self.assertNotIn(proibido, body)


class Staging(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.t, True)

    def build_dir(self, resumo):
        d = os.path.join(self.t, "b")
        os.makedirs(os.path.join(d, "checks"))
        Path(d, "checks", "SUMMARY.txt").write_text(resumo, encoding="utf-8")
        Path(d, "s.img").write_bytes(b"x")
        Path(d, "s.img.sha256").write_text(hashlib.sha256(b"x").hexdigest())
        return d

    def test_imagem_sem_aprovacao_e_recusada(self):
        for s in ("allowlist=OK content=OK\nAPROVAVEL=NAO\n", "allowlist=VIOLACOES(1) content=OK\nAPROVAVEL=SIM\n", ""):
            with self.assertRaises(SystemExit):
                stage_05.approved_image(self.build_dir(s))
            shutil.rmtree(os.path.join(self.t, "b"))

    def test_sha256_de_tres_linhas_do_build_05_usa_a_linha_da_imagem(self):
        # build_05.sh/check_images.sh gravam original, APK e imagem (nesta ordem) no .sha256 (2026-12-10: o staging lia a 1ª linha)
        d = self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n")
        img = hashlib.sha256(b"x").hexdigest()
        linhas = f"{stage_05.ORIG_SHA}  backups/session_20261127_175531/system.img\n{'ab' * 32}  /mnt/c/308OS/backups/apk/35_launcher_x.apk\n"
        Path(d, "s.img.sha256").write_text(linhas + f"{img}  /mnt/c/308OS/firmware/builds/b/s.img\n")
        with mock.patch.object(stage_05, "SIZE", 1):
            self.assertEqual(stage_05.approved_image(d)[1], img)
            Path(d, "s.img.sha256").write_text(linhas + f"{'cd' * 32}  /mnt/c/308OS/firmware/builds/b/s.img\n")
            with self.assertRaises(SystemExit):
                stage_05.approved_image(d)
            Path(d, "s.img.sha256").write_text(linhas)                     # sem linha da imagem: recusa
            with self.assertRaises(SystemExit):
                stage_05.approved_image(d)

    def test_imagem_truncada_e_recusada(self):
        with self.assertRaises(SystemExit):
            stage_05.approved_image(self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n"))

    def test_copia_nao_sobrescreve_e_verify_pega_mutacao(self):
        src, dst = os.path.join(self.t, "src"), os.path.join(self.t, "dst")
        os.makedirs(src)
        Path(src, "a.bin").write_bytes(b"abc")
        stage_05.write_sums(src)
        self.assertEqual(stage_05.main(["copy", "--dir", src, "--dest", dst]), 0)
        self.assertEqual(stage_05.main(["verify", "--dir", dst]), 0)
        Path(dst, "a.bin").write_bytes(b"abd")
        self.assertEqual(stage_05.main(["verify", "--dir", dst]), 1)
        with self.assertRaises(SystemExit):
            stage_05.main(["copy", "--dir", src, "--dest", dst])
        self.assertEqual(Path(dst, "a.bin").read_bytes(), b"abd")


class Receita05(unittest.TestCase):
    P = ROOT / "rom/308os-7.1-0.5-integrado.json"

    @unittest.skipUnless(P.exists(), "receita 0.5 ainda não gerada")
    def test_so_operacoes_permitidas(self):
        d = json.loads(self.P.read_text(encoding="utf-8"))
        ops = d["operations"]
        self.assertEqual([o["op"] for o in ops], ["add_app", "add_file", "set_prop", "set_prop"])
        self.assertEqual(d["image"]["orig_sha256"], stage_05.ORIG_SHA)
        self.assertNotIn("0.4", d["image"]["build_dir"])
        self.assertFalse(ops[0]["priv"])
        self.assertGreaterEqual(ops[0]["versionCode"], 35)
        self.assertEqual(ops[1]["to"], "system/etc/308os_rom_features.json")
        raw = (ROOT / ops[1]["src"]).read_bytes().replace(b"\r\n", b"\n")
        self.assertEqual(hashlib.sha256(raw).hexdigest(), ops[1]["sha256"])
        self.assertEqual({o["key"]: o["value"] for o in ops[2:]},
                         {"persist.nwd.launcher.default": "br.os308.shell", "ro.308os.rom": "7.1-0.5-integrado"})


if __name__ == "__main__":
    unittest.main()
