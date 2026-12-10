"""ROM 0.8 (espelho de tests/test_rom06_ota.py): pacotes OTA (assinatura, mutação, caminho, modo verify sem escrita), staging sem sobrescrita e receita. Offline.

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
import stage_08  # noqa: E402

try:
    stage_08.need_openssl()
    OPENSSL = True
except SystemExit:
    OPENSSL = False
PROP = b"ro.build.display.id=K2001N_LTDZ_S212101.20230220.092923\n"
IMG = "/usbhost/308OS_STAGING/ROM_08/CANDIDATE/x.img"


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
        raw = build_ota.sign_whole_file(build_ota.build_zip(mode, img, "ab" * 32, stage_08.SIZE, PROP), self.key, self.cert)
        p = os.path.join(self.t, mode + ".zip")
        Path(p).write_bytes(raw)
        return p

    def test_pacote_confere_e_mutacoes_sao_detectadas(self):
        for mode in ("verify", "write"):
            self.assertEqual(stage_08.check_package(self.pkg(mode), mode, IMG, "ab" * 32, self.cert, self.res), [])

    def test_config_trocado_e_pego(self):
        p = self.pkg("write")
        self.assertTrue(stage_08.check_package(p, "verify", IMG, "ab" * 32, self.cert, self.res))
        self.assertTrue(stage_08.check_package(p, "write", IMG, "cd" * 32, self.cert, self.res))
        self.assertTrue(stage_08.check_package(p, "write", IMG.replace("ROM_08", "0.4"), "ab" * 32, self.cert, self.res))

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
                stage_08.approved_image(self.build_dir(s))
            shutil.rmtree(os.path.join(self.t, "b"))

    def test_sha256_de_tres_linhas_do_build_08_usa_a_linha_da_imagem(self):
        # build_08.sh/check_images.sh gravam original, APK e imagem (nesta ordem) no .sha256 (2026-12-10: o staging lia a 1ª linha)
        d = self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n")
        img = hashlib.sha256(b"x").hexdigest()
        linhas = f"{stage_08.ORIG_SHA}  backups/session_20261127_175531/system.img\n{'ab' * 32}  /mnt/c/308OS/backups/apk/35_launcher_x.apk\n"
        Path(d, "s.img.sha256").write_text(linhas + f"{img}  /mnt/c/308OS/firmware/builds/b/s.img\n")
        with mock.patch.object(stage_08, "SIZE", 1):
            self.assertEqual(stage_08.approved_image(d)[1], img)
            Path(d, "s.img.sha256").write_text(linhas + f"{'cd' * 32}  /mnt/c/308OS/firmware/builds/b/s.img\n")
            with self.assertRaises(SystemExit):
                stage_08.approved_image(d)
            Path(d, "s.img.sha256").write_text(linhas)                     # sem linha da imagem: recusa
            with self.assertRaises(SystemExit):
                stage_08.approved_image(d)

    def test_imagem_truncada_e_recusada(self):
        with self.assertRaises(SystemExit):
            stage_08.approved_image(self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n"))

    def test_copia_nao_sobrescreve_e_verify_pega_mutacao(self):
        src, dst = os.path.join(self.t, "src"), os.path.join(self.t, "dst")
        os.makedirs(src)
        Path(src, "a.bin").write_bytes(b"abc")
        stage_08.write_sums(src)
        self.assertEqual(stage_08.main(["copy", "--dir", src, "--dest", dst]), 0)
        self.assertEqual(stage_08.main(["verify", "--dir", dst]), 0)
        Path(dst, "a.bin").write_bytes(b"abd")
        self.assertEqual(stage_08.main(["verify", "--dir", dst]), 1)
        with self.assertRaises(SystemExit):
            stage_08.main(["copy", "--dir", src, "--dest", dst])
        self.assertEqual(Path(dst, "a.bin").read_bytes(), b"abd")

    def test_recusa_original_rom04_rom05_e_rom06(self):
        # a imagem de teste (b"x") passa a ser, em cada rodada, "a original", "a 0.4", "a 0.5" ou "a 0.6": tem de ser recusada
        h = hashlib.sha256(b"x").hexdigest()
        self.assertEqual("95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c", stage_08.ROM05_SHA)
        self.assertEqual("e45fd9c1cc381da544473dbc0c762e43f5abebe8ae34b873d5191294ea3ccc86", stage_08.ROM06_SHA)
        self.assertEqual("92f87f69726c4e31ef93408e3db021145e2bc2ac5884b97b483960335e06849a", stage_08.ROM07_SHA)
        self.assertEqual("4d3c356a", stage_08.ROM04_SHA[:8])
        self.assertEqual("ed8562d8", stage_08.ORIG_SHA[:8])
        for nome in ("ORIG_SHA", "ROM04_SHA", "ROM05_SHA", "ROM06_SHA", "ROM07_SHA"):
            d = self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n")
            with mock.patch.object(stage_08, "SIZE", 1), mock.patch.object(stage_08, nome, h):
                with self.assertRaises(SystemExit, msg=nome):
                    stage_08.approved_image(d)
            shutil.rmtree(os.path.join(self.t, "b"))
        d = self.build_dir("allowlist=OK content=OK\nAPROVAVEL=SIM\n")           # imagem diferente das quatro: passa
        with mock.patch.object(stage_08, "SIZE", 1):
            self.assertEqual(stage_08.approved_image(d)[1], h)

    def test_nomes_e_pasta_da_08(self):
        self.assertEqual("/usbhost/308OS_STAGING/ROM_08", stage_08.USB)
        src = (ROOT / "rom/ota/stage_08.py").read_text(encoding="utf-8")
        for n in ("1_TESTE_nao_grava_0.8.zip", "2_INSTALAR_rom_0.8.zip", "3_RESTAURAR_original.zip"):
            self.assertIn(n, src)
        for velho in ("0.5.zip", "0.6.zip", "0.7.zip", "ROM_05", "ROM_06", "ROM_07"):
            self.assertNotIn(velho, src)
        # pacote de restauração autossuficiente: ORIGINAL/ fica dentro da própria pasta ROM_08
        self.assertIn('f"{USB}/ORIGINAL/system_original.img"', src)
        self.assertIn('f"{USB}/CANDIDATE/{name}"', src)
        self.assertIn('os.path.join(ROOT, a.out, "308OS_STAGING", "ROM_08")', src)


class Receita08(unittest.TestCase):
    P = ROOT / "rom/308os-7.1-0.8-integrado.json"
    FLAGS = ROOT / "rom/overlay08/308os_rom_features.json"

    def test_flags_08_raise_trip_query_off_e_rotulo(self):
        d = json.loads(self.FLAGS.read_text(encoding="utf-8"))
        self.assertEqual(d["rom"], "7.1-0.8-integrado")
        self.assertEqual(d["features"]["raise_trip_query"], "off")
        self.assertNotIn(b"\r", self.FLAGS.read_bytes())
        f5 = json.loads((ROOT / "rom/overlay/308os_rom_features.json").read_text(encoding="utf-8"))
        # mesmas features da 0.5, mais raise_trip_query
        self.assertEqual({k: v for k, v in d["features"].items() if k != "raise_trip_query"}, f5["features"])
        # flags idênticas às da 0.6 (só o rótulo muda)
        f6 = json.loads((ROOT / "rom/overlay06/308os_rom_features.json").read_text(encoding="utf-8"))
        self.assertEqual(d["features"], f6["features"])
        self.assertEqual(d["schema"], f6["schema"])

    def test_flags_08_nao_ligam_recurso_travado(self):
        j = ROOT / "android/app/src/main/java/br/os308/shell/core/RomFeatures.java"
        import re
        travados = re.findall(r'^\s+[A-Z0-9_]+\("([a-z0-9_]+)", "[^"]*[:]', j.read_text(encoding="utf-8"), re.M)
        self.assertGreaterEqual(len(travados), 6, travados)
        d = json.loads(self.FLAGS.read_text(encoding="utf-8"))
        for k in travados:
            self.assertEqual("off", d["features"].get(k), k)

    def test_gerador_exige_vc38_e_nao_toca_a_05_nem_a_06(self):
        import re
        src = (ROOT / "rom/make_recipe_08.py").read_text(encoding="utf-8")
        self.assertGreaterEqual(int(re.search(r"^MIN_VC = (\d+)", src, re.M).group(1)), 36)
        self.assertIn('rom/overlay08/308os_rom_features.json', src)
        self.assertIn('"7.1-0.8-integrado"', src)
        self.assertNotIn("7.1-0.5", src)
        self.assertNotIn("7.1-0.6", src)
        self.assertIn('default="rom/308os-7.1-0.8-integrado.json"', src)
        self.assertIn('default="308os-7.1-0.8-integrado"', src)
        self.assertEqual("7.1-0.6-integrado", json.loads((ROOT / "rom/overlay06/308os_rom_features.json").read_text(encoding="utf-8"))["rom"])
        self.assertEqual("7.1-0.5-integrado", json.loads((ROOT / "rom/overlay/308os_rom_features.json").read_text(encoding="utf-8"))["rom"])

    def test_imagem_candidata_leva_o_nome_da_08(self):
        src = (ROOT / "rom/make_recipe_08.py").read_text(encoding="utf-8")
        self.assertIn('"output": f"system_{build_name}.img"', src)
        self.assertIn('default="308os-7.1-0.8-integrado"', src)   # => CANDIDATE/system_308os-7.1-0.8-integrado.img

    def test_scripts_08_so_aceitam_pastas_08(self):
        b = (ROOT / "rom/build_08.sh").read_text(encoding="utf-8")
        n = (ROOT / "rom/negative_control_08.sh").read_text(encoding="utf-8")
        self.assertIn("firmware/builds/308os-7.1-0.8-*)", b)
        self.assertIn("firmware/builds/308os-7.1-0.8-dryrun)", n)
        for t in (b, n):
            for velho in ("0.5", "0.6", "0.7", "_05", "_06", "_07"):
                self.assertNotIn(velho, t)
            self.assertNotIn(b"\r".decode(), t)

    @unittest.skipUnless(P.exists(), "receita 0.8 ainda não gerada (falta APK vc38)")
    def test_so_operacoes_permitidas(self):
        d = json.loads(self.P.read_text(encoding="utf-8"))
        ops = d["operations"]
        self.assertEqual([o["op"] for o in ops], ["add_app", "add_file", "set_prop", "set_prop"])
        self.assertEqual(d["image"]["orig_sha256"], stage_08.ORIG_SHA)
        self.assertEqual(d["image"]["orig_manifest"], "backups/session_20261127_175531/manifest.json")
        self.assertNotIn("0.4", d["image"]["build_dir"])
        self.assertNotIn("0.5", d["image"]["build_dir"])
        self.assertNotIn("0.6", d["image"]["build_dir"])
        self.assertFalse(ops[0]["priv"])
        self.assertGreaterEqual(ops[0]["versionCode"], 36)
        self.assertEqual(ops[0]["signer_sha256"], "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681")
        self.assertEqual(ops[1]["src"], "rom/overlay08/308os_rom_features.json")
        self.assertEqual(ops[1]["to"], "system/etc/308os_rom_features.json")
        raw = (ROOT / ops[1]["src"]).read_bytes().replace(b"\r\n", b"\n")
        self.assertEqual(hashlib.sha256(raw).hexdigest(), ops[1]["sha256"])
        self.assertEqual(json.loads(raw)["features"]["raise_trip_query"], "off")
        self.assertEqual({o["key"]: o["value"] for o in ops[2:]},
                         {"persist.nwd.launcher.default": "br.os308.shell", "ro.308os.rom": "7.1-0.8-integrado"})


if __name__ == "__main__":
    unittest.main()
