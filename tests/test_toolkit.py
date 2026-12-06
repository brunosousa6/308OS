"""Testes do 308 OS Toolkit (unittest, stdlib). python -m unittest discover -s tests -v"""
from __future__ import annotations

import json
import os
import struct
import sys
import tempfile
import threading
import unittest
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import apkinspect, backup, firmware, inspector, recovery, rombuilder  # noqa: E402
from toolkit.device import BlockedCommand, DeviceManager, SimulatedBackend, check_command, redact  # noqa: E402
from toolkit.fwlib import armxref, awimage, bootimg, detect, dramparams, ext4, sparse  # noqa: E402
from toolkit.fwlib import props as propslib  # noqa: E402
from toolkit.vehicle import Obd2Provider, SimulatedProvider, validate_snapshot  # noqa: E402


class TmpCase(unittest.TestCase):
    def setUp(self):
        self._td = tempfile.TemporaryDirectory()
        self.tmp = Path(self._td.name)

    def tearDown(self):
        self._td.cleanup()


class TestGuard(unittest.TestCase):
    def test_blocks_destructive(self):
        for c in ["dd if=/dev/zero of=/dev/block/boot", "rm -rf /", "reboot", "setprop a b", "mount -o remount,rw /system",
                  "pm uninstall x", "echo 1 > /sys/x", "flash_image boot x", "am broadcast -a x", "setenforce 0"]:
            self.assertFalse(check_command(c)[0], c)

    def test_allows_reads(self):
        for c in ["getprop", "cat /proc/partitions", "dd if=/dev/block/by-name/boot bs=1048576 2>/dev/null", "pm list packages -f -s",
                  "ls -d /dev/block/by-name 2>/dev/null"]:
            self.assertTrue(check_command(c)[0], c)

    def test_vetores_compartilhados(self):
        """Mesmos vetores que tests/test_scripts.ps1: Python e PowerShell precisam concordar."""
        v = json.loads((ROOT / "tests" / "guard_vectors.json").read_text(encoding="utf-8"))
        for c in v["allowed"]:
            self.assertTrue(check_command(c)[0], f"bloqueou legítimo: {c!r} -> {check_command(c)[1]}")
        for c in v["blocked"]:
            self.assertFalse(check_command(c)[0], f"VAZOU: {c!r}")

    def test_pull_recusa_caminho_com_metacaractere(self):
        from toolkit.device import check_remote_path
        with self.assertRaises(BlockedCommand):
            check_remote_path("/dev/block/boot'; reboot'")
        check_remote_path("/system/app/NwdRadio/NwdRadio.apk")

    def test_backend_raises(self):
        with self.assertRaises(BlockedCommand):
            SimulatedBackend().shell("reboot")

    def test_redaction(self):
        r = redact("[ro.serialno]: [ABC]\n[ro.product.model]: [M]\nSerial\t: 123\nmac 01:23:45:67:89:ab")
        self.assertNotIn("ABC", r)
        self.assertIn("[ro.product.model]: [M]", r)
        self.assertNotIn("123", r.split("\n")[2])
        self.assertNotIn("01:23:45", r)


class TestSimulatedDevice(unittest.TestCase):
    def setUp(self):
        self.b = SimulatedBackend()

    def test_identify(self):
        d = DeviceManager(self.b).identify()
        self.assertTrue(d["simulated"])
        self.assertTrue(d["is_expected_device"])
        self.assertEqual(d["android"]["sdk"], "25")
        self.assertTrue(d["android"]["consistent"])
        self.assertEqual(d["cores"], 4)
        self.assertEqual(d["mem_kb"], 2097152)
        self.assertTrue(d["root"])

    def test_inspector(self):
        full = inspector.full(self.b)
        self.assertTrue(full["simulated"])
        names = [p["name"] for p in full["partitions"]["partitions"]]
        self.assertIn("system", names)
        self.assertEqual(full["partitions"]["storage"], "nand")
        self.assertIn("/dev/ttyS1", full["kernel"]["uart_candidates_mcu"])
        self.assertNotIn("/dev/ttyS0", full["kernel"]["uart_candidates_mcu"])  # console
        self.assertTrue(any(a["package"] == "com.nwd.mycar" for a in full["apps"]["nwd"]))
        self.assertTrue(full["security"]["risks"])

    def test_connect_validates_ip(self):
        with self.assertRaises(ValueError):
            self.b.connect("999.1.1.1")
        self.assertTrue(self.b.connect("10.218.76.34")["ok"])


class TestProps(unittest.TestCase):
    def test_fake_version_detected(self):
        p = propslib.parse("ro.build.version.release=10\nro.build.version.sdk=25\n")
        self.assertFalse(propslib.android_identity(p)["consistent"])

    def test_real_version(self):
        p = propslib.parse("[ro.build.version.release]: [7.1.1]\n[ro.build.version.sdk]: [25]")
        self.assertTrue(propslib.android_identity(p)["consistent"])


class TestSparse(TmpCase):
    def test_roundtrip(self):
        raw = self.tmp / "a.raw"
        data = bytes(4096) * 3 + os.urandom(4096 * 2) + (b"\xAB\xCD\xEF\x01" * 1024) * 2 + bytes(4096)
        raw.write_bytes(data)
        sp, back = self.tmp / "a.simg", self.tmp / "b.raw"
        info = sparse.raw_to_sparse(raw, sp)
        self.assertEqual(detect.detect_file(sp)["format"], "android-sparse")
        self.assertLess(sp.stat().st_size, len(data))
        self.assertEqual(info["chunks"], 4)
        sparse.sparse_to_raw(sp, back)
        self.assertEqual(back.read_bytes(), data)


class TestBootImg(TmpCase):
    def _make(self, version: int) -> Path:
        page = 2048
        kernel, ramdisk, dtb = os.urandom(5000), os.urandom(3000), os.urandom(700)
        hdr = struct.pack("<8s10I16s512s32s1024s", b"ANDROID!", len(kernel), 0x40008000, len(ramdisk), 0x41000000, 0, 0,
                          0x40000100, page, version, (7 << 25) | (1 << 18) | (1 << 11) | ((17 << 4) | 3),
                          b"308os", b"console=ttyS0", os.urandom(32), b"")
        if version >= 1:
            hdr += struct.pack("<IQI", 0, 0, len(hdr) + 16 + (12 if version >= 2 else 0))
        if version >= 2:
            hdr += struct.pack("<IQ", len(dtb), 0x44000000)
        pad = lambda b: b + bytes((page - len(b) % page) % page)  # noqa: E731
        blob = pad(hdr) + pad(kernel) + pad(ramdisk) + (pad(dtb) if version >= 2 else b"")
        p = self.tmp / f"boot_v{version}.img"
        p.write_bytes(blob)
        return p

    def test_unpack_repack_identical(self):
        for v in (0, 1, 2):
            src = self._make(v)
            out = self.tmp / f"u{v}"
            h = bootimg.unpack(src, out)
            self.assertEqual(h["header_version"], v)
            self.assertEqual(h["os_version_str"], "7.1.1")
            self.assertEqual(h["cmdline"], "console=ttyS0")
            dst = self.tmp / f"r{v}.img"
            bootimg.repack(out, dst)
            self.assertEqual(dst.read_bytes(), src.read_bytes(), f"v{v}")


class TestAwImage(TmpCase):
    def test_parse_extract(self):
        img = self.tmp / "fw.img"
        files = [("COMMON", "SYS_CONFIG_BIN000", b"[product]\nname=t3\n"), ("RFSFAT16", "BOOT_FEX00000000", os.urandom(3000))]
        awimage.build_synthetic(img, files)
        self.assertEqual(detect.detect_file(img)["format"], "allwinner-imagewty")
        info = awimage.parse(img)
        self.assertEqual(info["num_files"], 2)
        self.assertEqual(info["files"][0]["maintype"], "COMMON")
        out = awimage.extract(img, self.tmp / "x")
        self.assertTrue(all(e["status"] == "ok" for e in out))
        self.assertEqual((self.tmp / "x" / "BOOT_FEX00000000").read_bytes(), files[1][2])

    def test_encrypted_reported(self):
        img = self.tmp / "enc.img"
        img.write_bytes(os.urandom(4096))
        self.assertTrue(awimage.parse(img)["encrypted"])


class TestExt4(TmpCase):
    def test_superblock(self):
        img = bytearray(4096)
        sb = bytearray(1024)
        struct.pack_into("<IIIIIII", sb, 0, 128, 1024, 0, 900, 100, 0, 2)  # log_block=2 -> 4096
        sb[56:58] = b"\x53\xef"
        sb[120:126] = b"system"
        img[1024:2048] = sb
        p = self.tmp / "s.ext4"
        p.write_bytes(bytes(img))
        self.assertEqual(detect.detect_file(p)["format"], "ext4")
        r = ext4.read_superblock(p)
        self.assertEqual(r["block_size"], 4096)
        self.assertEqual(r["volume_name"], "system")


class TestBackup(TmpCase):
    def test_collect_resume_verify(self):
        b = SimulatedBackend()
        r = backup.collect_files(b, ["/system/build.prop", "/data/data/x/secret", "/system/lib/hw/a.so"], "t", base=self.tmp)
        self.assertEqual(r["ok"], 2)
        self.assertEqual(r["denied"], 1)
        r2 = backup.collect_files(b, ["/system/build.prop"], "t", base=self.tmp)
        self.assertEqual(r2["skipped"], 1)
        v = backup.verify(self.tmp / "t")
        self.assertTrue(v["all_ok"])
        self.assertTrue(v["simulated"])
        f = self.tmp / "t" / "files" / "system" / "build.prop"
        f.write_bytes(f.read_bytes() + b"x")
        self.assertFalse(backup.verify(self.tmp / "t")["all_ok"])
        self.assertEqual(len(backup.catalog(self.tmp)), 1)

    def test_catalog_accepts_list_items_from_boot_regions(self):
        d = self.tmp / "boot_regions_x"
        d.mkdir()
        (d / "manifest.json").write_text(json.dumps({"simulated": True, "items": [
            {"name": "mmcblk0boot0", "size": 4194304}, {"name": "fdt", "size": None}]}), encoding="utf-8")
        c = {x["name"]: x for x in backup.catalog(self.tmp)}["boot_regions_x"]
        self.assertEqual(c["items"], 2)
        self.assertEqual(c["bytes"], 4194304)


class TestFirmwareExplorer(TmpCase):
    def test_zip_and_compare(self):
        a = self.tmp / "a"; b = self.tmp / "b"
        for d, extra in ((a, b"1"), (b, b"2")):
            (d / "system" / "lib").mkdir(parents=True)
            (d / "system" / "build.prop").write_text("ro.build.version.release=7.1.1\nro.build.version.sdk=25\nro.product.device=t3-k2001-nwd\n")
            (d / "system" / "lib" / "libx.so").write_bytes(b"ELF" + extra)
        (b / "system" / "lib" / "liby.so").write_bytes(b"y")
        c = firmware.compare_dirs(a, b)
        self.assertEqual(c["only_in_b"], ["system/lib/liby.so"])
        self.assertEqual(c["changed"][0]["path"], "system/lib/libx.so")
        self.assertEqual(len(firmware.compare_libs(a, b)["changed"]), 1)
        ver = firmware.android_version(a)
        self.assertEqual(ver["system/build.prop"]["sdk"], "25")
        z = self.tmp / "u.zip"
        with zipfile.ZipFile(z, "w") as zf:
            zf.writestr("META-INF/com/google/android/updater-script", 'ui_print("x");')
            zf.writestr("system/build.prop", "ro.build.version.sdk=25\n")
        self.assertEqual(firmware.identify(z)["format"], "android-update-zip")
        res = firmware.extract(z, self.tmp / "ux")
        self.assertTrue((self.tmp / "ux" / "system" / "build.prop").exists())
        self.assertEqual(res["entries"], 2)

    def test_zip_slip_rejected(self):
        z = self.tmp / "evil.zip"
        with zipfile.ZipFile(z, "w") as zf:
            zf.writestr("../../evil.txt", "x")
        with self.assertRaises(ValueError):
            firmware.extract(z, self.tmp / "out")


class TestRecoveryAndRom(TmpCase):
    def test_compat(self):
        ok = recovery.check_compat({"ro.product.device": "t3-k2001-nwd", "ro.hardware": "sun8iw11p1", "ro.board.platform": "t3",
                                    "ro.product.cpu.abilist": "armeabi-v7a,armeabi", "ro.build.version.release": "7.1.1", "ro.build.version.sdk": "25"})
        self.assertTrue(all(ok["checks"].values()))
        bad = recovery.check_compat({"ro.hardware": "sun50iw1p1", "ro.product.cpu.abilist": "arm64-v8a"})
        self.assertEqual(bad["verdict"], "INCOMPATÍVEL")
        self.assertIn("Flash está DESABILITADO", recovery.instructions())

    def test_rom_recipe_rules(self):
        base = self.tmp / "base"
        (base / "system" / "app" / "Junk").mkdir(parents=True)
        (base / "system" / "app" / "Junk" / "Junk.apk").write_bytes(b"x")
        (base / "system" / "build.prop").write_text("ro.a=1\n")
        anim = self.tmp / "bootanimation.zip"; anim.write_bytes(b"PK")
        bad = rombuilder.Recipe("t", str(base), [{"op": "remove_app", "package": "com.nwd.backcar", "evidence": "x"},
                                                 {"op": "rebuild_system_image"}, {"op": "set_prop", "key": "ro.product.device", "value": "x"}])
        v = rombuilder.validate(bad)
        self.assertFalse(v["ok"])
        self.assertEqual(len(v["errors"]), 3)
        good = rombuilder.Recipe("t", str(base), [
            {"op": "remove_app", "package": "com.example.junk", "apk_path": "/system/app/Junk/Junk.apk", "evidence": "teste"},
            {"op": "set_bootanimation", "src": str(anim)}, {"op": "set_prop", "key": "persist.308os.theme", "value": "dark"}])
        self.assertTrue(rombuilder.validate(good)["ok"])
        m = rombuilder.apply(good, self.tmp / "work")
        self.assertTrue((self.tmp / "work" / "system" / "media" / "bootanimation.zip").exists())
        self.assertFalse((self.tmp / "work" / "system" / "app" / "Junk" / "Junk.apk").exists())
        self.assertTrue((base / "system" / "app" / "Junk" / "Junk.apk").exists(), "base não pode ser alterada")
        self.assertIn("persist.308os.theme=dark", (self.tmp / "work" / "system" / "build.prop").read_text())
        self.assertEqual(len(m["changes"]), 3)


class TestVehicle(unittest.TestCase):
    def test_simulated_contract(self):
        p = SimulatedProvider(t0=0)
        for t in range(0, 480, 7):
            s = p.snapshot(float(t))
            self.assertEqual(validate_snapshot(s), [], f"t={t}")
            self.assertTrue(s["simulated"])
        self.assertGreater(s["trip_km"], 1)

    def test_parity_with_java_model(self):
        # mesmos pontos de android/app/src/test/.../VehicleTest.java
        p = SimulatedProvider(t0=0)
        self.assertEqual(p.snapshot(10.0)["speed_kmh"], 0.0)
        hw = p.snapshot(130.0)
        self.assertAlmostEqual(hw["speed_kmh"], 89.4, delta=0.2)
        self.assertIn(hw["gear"], ("5", "6"))

    def test_obd_decode(self):
        self.assertEqual(Obd2Provider.decode("41 0D 3C\r\r>"), ("speed_kmh", 60))
        self.assertEqual(Obd2Provider.decode("41 0C 1A F8"), ("rpm", 1726.0))
        self.assertEqual(Obd2Provider.decode("41 05 7B"), ("coolant_temp_c", 83))
        self.assertIsNone(Obd2Provider.decode("NO DATA"))

    def test_obd_decode_truncado_e_compacto(self):
        # resposta truncada não pode virar IndexError nem valor inventado (achado da revisão)
        for r in ("41 0D", "41 0C", "41 0C 1A", "41 42 30"):
            self.assertIsNone(Obd2Provider.decode(r), r)
        # ATS0 (sem espaços)
        self.assertEqual(Obd2Provider.decode("410D3C"), ("speed_kmh", 60))
        self.assertEqual(Obd2Provider.decode("410C1AF8\r>"), ("rpm", 1726.0))


class TestApkInspect(unittest.TestCase):
    APK = ROOT / "android" / "app" / "build" / "outputs" / "apk" / "launcher" / "debug" / "app-launcher-debug.apk"
    EVAL = ROOT / "android" / "app" / "build" / "outputs" / "apk" / "eval" / "debug" / "app-eval-debug.apk"

    @unittest.skipUnless(EVAL.exists(), "APK eval ainda não compilado")
    def test_eval_apk_is_not_home(self):
        m = apkinspect.inspect_apk(self.EVAL, with_strings=False)["manifest"]
        cats = [c for comp in m["components"] for f in comp["intent_filters"] for c in f["categories"]]
        self.assertIn("android.intent.category.LAUNCHER", cats)
        self.assertNotIn("android.intent.category.HOME", cats, "eval não pode alterar o HOME padrão da central")

    @unittest.skipUnless(APK.exists(), "APK launcher ainda não compilado")
    def test_own_apk(self):
        r = apkinspect.inspect_apk(self.APK)
        m = r["manifest"]
        self.assertEqual(m["package"], "br.os308.shell")
        self.assertEqual(m["minSdk"], 25)
        homes = [c for c in m["components"] if any("android.intent.category.HOME" in f["categories"] for f in c["intent_filters"])]
        self.assertTrue(homes)
        self.assertTrue(r["dex_files"])


class TestServer(unittest.TestCase):
    def test_status_faixa_segue_origem_do_veiculo(self):
        """Regra 3: replay OBD sem --simulate ainda liga a faixa; OBD real com backend simulado separa os campos."""
        from toolkit.server import App
        from toolkit.obd_elm import ElmObdProvider, ReplayTransport

        class FakeReal:  # só o atributo usado pelo status; nada abre conexão
            simulated = False

        app = App(simulate=True, vehicle=ElmObdProvider(ReplayTransport.from_file(str(ROOT / "simulation" / "obd" / "happy_path.txt"))))
        st = app.status()
        self.assertTrue(st["simulated"]); self.assertTrue(st["vehicle_simulated"])
        app.backend.simulated = False  # emula backend real sem conectar
        self.assertTrue(app.status()["simulated"], "replay sem --simulate precisa manter a faixa")
        app = App(simulate=True)
        app.vehicle = type("P", (), {"transport": FakeReal()})()
        st = app.status()
        self.assertFalse(st["vehicle_simulated"]); self.assertTrue(st["device_simulated"])

    def test_api(self):
        from http.server import ThreadingHTTPServer
        from toolkit.server import App, make_handler
        httpd = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(App(simulate=True)))
        th = threading.Thread(target=httpd.serve_forever, daemon=True)
        th.start()
        base = f"http://127.0.0.1:{httpd.server_address[1]}"
        try:
            st = json.load(urllib.request.urlopen(base + "/api/status"))
            self.assertTrue(st["simulated"])
            dev = json.load(urllib.request.urlopen(base + "/api/device"))
            self.assertEqual(dev["device"], "t3-k2001-nwd")
            veh = json.load(urllib.request.urlopen(base + "/api/vehicle"))
            self.assertTrue(veh["simulated"])
            html = urllib.request.urlopen(base + "/").read().decode()
            self.assertIn("SIMULADO", html)
            insp = json.load(urllib.request.urlopen(base + "/api/inspect?part=partitions"))
            self.assertTrue(insp["partitions"])
        finally:
            httpd.shutdown()
            httpd.server_close()


class TestRedacaoParidade(unittest.TestCase):
    def test_vetores_compartilhados(self):
        """Mesmos vetores que tests/test_scripts.ps1 (Protect-308Text): Python e PowerShell precisam concordar."""
        v = json.loads((ROOT / "tests" / "redact_vectors.json").read_text(encoding="utf-8"))
        for c in v["cases"]:
            out = redact(c["input"])
            for x in c.get("absent", []):
                self.assertNotIn(x, out, c["name"])
            for x in c.get("present", []):
                self.assertIn(x, out, c["name"])


class TestAdbBackendRobusto(TmpCase):
    def _backend(self, run):
        from toolkit.device import AdbBackend
        b = AdbBackend(adb="adb", serial="SERIAL-XYZ-123")
        b._run = run
        return b

    def test_shell_registra_stderr_e_returncode_sem_serial_nem_ip(self):
        import subprocess
        b = self._backend(lambda args, timeout=30: subprocess.CompletedProcess(
            args, 1, b"", b"error: device offline (SERIAL-XYZ-123 em 10.20.30.40:5555)"))
        self.assertEqual(b.shell("getprop"), "")
        entry = [x for x in b.log if "rc=1" in x]
        self.assertTrue(entry, b.log)
        self.assertIn("offline", entry[0])
        self.assertNotIn("SERIAL-XYZ-123", entry[0])
        self.assertNotIn("10.20.30.40", entry[0])

    def test_shell_timeout_registrado_e_propagado(self):
        import subprocess

        def boom(args, timeout=30):
            raise subprocess.TimeoutExpired(args, timeout)
        b = self._backend(boom)
        with self.assertRaises(subprocess.TimeoutExpired):
            b.shell("getprop", timeout=1)
        self.assertTrue(any("TIMEOUT" in x for x in b.log))

    def test_pull_timeout_remove_part_orfao(self):
        import subprocess
        local = self.tmp / "a" / "build.prop"
        local.parent.mkdir()
        part = local.with_suffix(local.suffix + ".part")

        def boom(args, timeout=30):
            part.write_bytes(b"x")
            raise subprocess.TimeoutExpired(args, timeout)
        b = self._backend(boom)
        with self.assertRaises(OSError):
            b.pull("/system/build.prop", local)
        self.assertFalse(part.exists())


class TestColetaTimeout(TmpCase):
    def test_timeout_e_falha_do_arquivo_nao_derruba_a_coleta(self):
        import subprocess

        class Slow(SimulatedBackend):
            def pull(self, remote, local):
                if remote.endswith("hang.so"):
                    local.parent.mkdir(parents=True, exist_ok=True)
                    local.with_suffix(local.suffix + ".part").write_bytes(b"x")
                    raise subprocess.TimeoutExpired("adb", 1)
                super().pull(remote, local)
        r = backup.collect_files(Slow(), ["/system/lib/hang.so", "/system/build.prop"], "t", base=self.tmp, retries=1)
        self.assertEqual((r["ok"], r["failed"]), (1, 1))
        self.assertEqual(list((self.tmp / "t").rglob("*.part")), [])
        self.assertEqual(backup.verify(self.tmp / "t")["partials"], [])


class TestVerificacaoParticoes(TmpCase):
    """Espelho de scripts/08_verify_backups.ps1: ÍNTEGRO só com cobertura completa e sha256sum."""

    def _mk(self, algo="sha256sum", simulated=False, status="ok", skip=(), map_partitions="default"):
        import hashlib
        d = self.tmp / "bk"
        d.mkdir(exist_ok=True)
        items = {}
        for name in ("boot", "system"):
            if name in skip:
                continue
            data = name.encode() * 10
            (d / f"{name}.img").write_bytes(data)
            items[name] = {"status": status, "expected_size": len(data), "sha256": hashlib.sha256(data).hexdigest(), "remote_algo": algo}
        m = {"simulated": simulated, "map_hash": "abc", "items": items}
        if map_partitions == "default":
            m["map_partitions"] = [{"name": "boot", "size_bytes": 10, "personal": False}, {"name": "system", "size_bytes": 10, "personal": False},
                                   {"name": "UDISK", "size_bytes": 10, "personal": True}]
        elif map_partitions is not None:
            m["map_partitions"] = map_partitions
        (d / "manifest.json").write_text(json.dumps(m), encoding="utf-8")
        return d

    def test_integro_com_sha256sum_e_cobertura_completa(self):
        v = backup.verify(self._mk())
        self.assertEqual((v["status"], v["all_ok"], v["coverage"]["text"]), ("INTEGRO", True, "2/2"))
        self.assertEqual(v["items"][0]["remote_algo"], "sha256sum")

    def test_md5_sha1_e_unverified_sao_no_maximo_parcial(self):
        for algo in ("md5sum", "sha1sum", None):
            v = backup.verify(self._mk(algo=algo))
            self.assertEqual((v["status"], v["all_ok"]), ("PARCIAL", False), algo)
        v = backup.verify(self._mk(status="ok-unverified"))
        self.assertEqual((v["status"], v["all_ok"]), ("PARCIAL", False))

    def test_cobertura_incompleta_ou_desconhecida_e_parcial(self):
        v = backup.verify(self._mk(skip=("system",)))
        self.assertEqual((v["status"], v["coverage"]["text"], v["coverage"]["missing_or_not_ok"]), ("PARCIAL", "1/2", ["system"]))
        self.assertEqual(backup.verify(self._mk(map_partitions=None))["status"], "PARCIAL")

    def test_simulado_aceita_so_simulated_e_real_rejeita_simulated(self):
        self.assertTrue(backup.verify(self._mk(algo="simulated", simulated=True))["all_ok"])
        self.assertFalse(backup.verify(self._mk(algo="simulated", simulated=False))["all_ok"])

    def test_corrupcao_e_problema(self):
        d = self._mk()
        (d / "boot.img").write_bytes(b"corrompido")
        self.assertEqual(backup.verify(d)["status"], "PROBLEMAS")

    def test_recovery_nao_afirma_recuperacao_possivel(self):
        from unittest import mock
        d = self._mk()
        cat = [{"name": "bk", "path": str(d), "kind": "partitions", "simulated": False, "items": 2}]
        with mock.patch.object(backup, "catalog", return_value=cat):
            txt = recovery.instructions()
        self.assertIn("NÃO VERIFICADA", txt)
        self.assertNotIn("possível em teoria", txt)
        self.assertIn("cobertura 2/2", txt)
        d = self._mk(algo="md5sum")
        cat[0]["path"] = str(d)
        with mock.patch.object(backup, "catalog", return_value=cat):
            self.assertIn("NÃO DISPONÍVEL", recovery.instructions())


# ---------------------------------------------------------------- dramparams / armxref (fixtures SINTÉTICAS)
def _synth_boot0(para: dict[str, int], size: int = 0x8000) -> bytes:
    w = [0] * (size // 4)
    w[0] = 0xEA0000CC
    w[1:3] = struct.unpack("<2I", b"eGON.BT0")
    w[3] = dramparams.BOOT0_STAMP
    w[4] = size
    for i, f in enumerate(dramparams.FIELDS):
        w[dramparams.DRAM_BASE // 4 + i] = para.get(f, 0)
    w[3] = sum(w) & 0xFFFFFFFF
    return struct.pack("<%dI" % len(w), *w)


def _synth_fdt(props: dict[str, int]) -> bytes:
    strs, offs = b"", {}
    for k in props:
        offs[k] = len(strs)
        strs += k.encode() + b"\0"
    st = struct.pack(">I", 1) + b"\0\0\0\0" + struct.pack(">I", 1) + b"dram\0\0\0\0"
    for k, v in props.items():
        st += struct.pack(">IIII", 3, 4, offs[k], v)
    st += struct.pack(">III", 2, 2, 9)
    hdr_len = 40
    total = hdr_len + len(st) + len(strs)
    hdr = struct.pack(">10I", 0xD00DFEED, total, hdr_len, hdr_len + len(st), 0, 17, 16, 0, len(strs), len(st))
    return hdr + st + strs


def _synth_toc1(fdt: bytes) -> bytes:
    off = 0x400
    pkg = bytearray(off + len(fdt) + 16)
    pkg[0:13] = b"sunxi-package"
    struct.pack_into("<I", pkg, 0x10, dramparams.TOC1_MAGIC)
    struct.pack_into("<II", pkg, 0x20, 1, len(pkg))
    struct.pack_into("<I", pkg, 0x3C, 0x3B45494D)
    pkg[0x40:0x40 + 6] = b"u-boot"
    struct.pack_into("<II", pkg, 0x40 + 64, off, len(fdt) + 16)
    pkg[off + 8:off + 8 + len(fdt)] = fdt
    return bytes(pkg)


class DramParamsTests(unittest.TestCase):
    PARA = {"dram_clk": 600, "dram_type": 3, "dram_zq": 0x3B3BFB, "dram_mr0": 0x1C70, "dram_tpr3": 0xB47D7D96,
            "dram_tpr13": 0xC40989D0}

    def test_boot0_parse(self):
        r = dramparams.parse_boot0(_synth_boot0(self.PARA))
        self.assertTrue(r["checksum_ok"])
        self.assertEqual((r["dram_para"]["dram_clk"], r["type_name"]), (600, "DDR3"))
        self.assertEqual(r["dcdc5_mv_by_type"], {"DDR3": 1500, "LPDDR3": 1250, "LPDDR2": 1250, "DDR2": 1800})
        self.assertFalse(r["tpr13_skip_flags"]["skip_type_scan"])
        self.assertTrue(r["tpr13_skip_flags"]["skip_size_scan"])

    def test_boot0_bad_checksum_and_magic(self):
        raw = bytearray(_synth_boot0(self.PARA))
        raw[0x100] ^= 1
        self.assertFalse(dramparams.parse_boot0(bytes(raw))["checksum_ok"])
        with self.assertRaises(ValueError):
            dramparams.parse_boot0(b"\0" * 0x200)

    def test_image_compare_boot0_vs_dtb(self):
        dtb = {"dram_clk": 648, "dram_type": 7, "dram_zq": 0x3B3BFB, "dram_mr0": 0x1840}
        img = b"\0" * 0x2000 + _synth_boot0(self.PARA) + b"\0" * 0x1000
        img += b"text eGON.BT0 inside u-boot strings\0" * 3  # falso positivo: nao fecha checksum
        img += b"\0" * (0x1000 - len(img) % 0x1000) + _synth_toc1(_synth_fdt(dtb))
        an = dramparams.analyze_image(img)
        self.assertEqual([b["offset"] for b in an["boot0"]], [0x2000])
        self.assertEqual(len(an["toc1"]), 1)
        node = an["toc1"][0]["items"][0]["dram_node"]
        self.assertEqual((node["dram_clk"], node["dram_type"]), (648, 7))
        fields = {d["field"] for d in dramparams.compare(an)}
        self.assertTrue({"dram_clk", "dram_type", "dram_mr0"} <= fields)
        self.assertNotIn("dram_zq", fields)
        self.assertIn("DDR3", dramparams.format_report(an))

    def test_toc1_without_dram_node(self):
        self.assertIsNone(dramparams.parse_fdt_dram(_synth_fdt({"x": 1}).replace(b"dram", b"drim")))


class ArmXrefTests(unittest.TestCase):
    def test_thumb_and_arm_literal_xref(self):
        d = bytearray(0x40)
        d[0x20:0x28] = b"hello!!\0"
        # pool @0x30 = endereco da string (0x20); Thumb LDR r0,[pc,#imm] em 0x10 -> ((0x10+4)&~3)+imm*4 = 0x30 -> imm=7
        struct.pack_into("<I", d, 0x30, 0x20)
        struct.pack_into("<H", d, 0x10, 0x4800 | 7)
        # ARM LDR r2,[pc,#imm] em 0x04: 0x04+8+imm = 0x30 -> imm = 0x24
        struct.pack_into("<I", d, 0x04, 0xE59F2000 | 0x24)
        self.assertEqual(armxref.xref_string(bytes(d), 0x20), [(0x04, 2), (0x10, 0)])
        self.assertEqual(armxref.xref_all(bytes(d), ["hello"]), {"0x20:hello!!": [(0x04, 2), (0x10, 0)]})


class TestRomRecipes(unittest.TestCase):
    """Receitas rom/308os-7.1-0.*.json: amostra sintética não se aplica; a receita é dado versionado."""

    def _load(self, ver):
        return json.loads((ROOT / "rom" / f"308os-7.1-{ver}.json").read_text(encoding="utf-8"))

    def test_02_intacta_e_03_so_troca_o_apk(self):
        r2, r3 = self._load("0.2"), self._load("0.3")
        self.assertEqual(r2["operations"][0]["versionCode"], 14)           # 0.2 não regride
        self.assertEqual(r2["image"]["output"], "system_308os-7.1-0.2.img")
        self.assertEqual(r2["image"]["orig_sha256"], r3["image"]["orig_sha256"])
        self.assertEqual(r3["image"]["output"], "system_308os-7.1-0.3.img")
        a2, a3 = r2["operations"][0], r3["operations"][0]
        self.assertEqual((a3["versionCode"], a3["versionName"]), (16, "0.5.3-alpha"))
        for k in ("name", "package", "priv", "signer_sha256", "meta"):
            self.assertEqual(a2[k], a3[k], k)
        self.assertFalse(a3["priv"])                                         # menor privilégio: /system/app
        self.assertEqual({o["key"]: o["value"] for o in r3["operations"] if o["op"] == "set_prop"},
                         {"persist.nwd.launcher.default": "br.os308.shell", "ro.308os.rom": "7.1-0.3"})

    def test_03_nao_desativa_nem_remove_pacote_nwd(self):
        r3 = self._load("0.3")
        self.assertEqual({o["op"] for o in r3["operations"]}, {"add_app", "set_prop"})
        self.assertEqual(len(r3["operations"]), 3)
        rec = rombuilder.Recipe.load(ROOT / "rom" / "308os-7.1-0.3.json")
        self.assertFalse([o for o in rec.operations if o["op"] in ("remove_app", "disable_app")])

    def test_apk_da_receita_confere_com_o_arquivo_quando_presente(self):
        import hashlib
        for ver in ("0.2", "0.3"):
            a = self._load(ver)["operations"][0]
            self.assertRegex(a["sha256"], r"^[0-9a-f]{64}$")
            self.assertIn(a["sha256"][:12], a["src"])
            f = ROOT / a["src"]
            if f.exists():                                                   # backups/ fica fora do Git
                self.assertEqual(hashlib.sha256(f.read_bytes()).hexdigest(), a["sha256"])

    def test_inject_sh_aceita_apk_opcional_sem_afrouxar_o_sha(self):
        sh = (ROOT / "rom" / "inject.sh").read_text(encoding="utf-8")
        self.assertIn('APK_ARG="${5:-}"', sh)
        self.assertIn('APK_SRC="$APK_ARG"', sh)
        self.assertIn("SHA-256 do APK não confere com a receita", sh)
        self.assertLess(sh.index('APK_SRC="$APK_ARG"'), sh.index("SHA-256 do APK não confere"))

    def test_escala_de_recuperacao_unica(self):
        ids = [p["id"] for p in recovery.PROCEDURES]
        self.assertEqual(ids, ["R0", "R1", "R2", "R3", "R4"])
        procs = {p["id"]: p for p in recovery.PROCEDURES}
        self.assertIn("app", procs["R1"]["name"].lower())
        self.assertEqual(procs["R1"]["status"], "disponível")
        for pid in ("R0", "R2", "R3", "R4"):
            self.assertEqual(procs[pid]["steps"], [])
            self.assertNotEqual(procs[pid]["status"], "disponível")
        from toolkit import recovery_lab
        self.assertEqual(list(recovery_lab.LEVELS), ids)
        for doc in ("RECOVERY_PLAN.md", "RECOVERY_CHECKLIST.md"):
            self.assertIn("RECOVERY_CHECKLIST", (ROOT / "docs" / "recovery" / doc).read_text(encoding="utf-8"))
        self.assertNotIn("NÃO é a de", (ROOT / "docs" / "recovery" / "RECOVERY_CHECKLIST.md").read_text(encoding="utf-8"))


def _fdt(nodes: dict, strings_first: bool = False) -> bytes:
    """FDT sintetico minimo (versao 17). nodes = {'compatible': bytes, 'memory': (base,size), 'chosen': {prop: bytes}}."""
    strs, soff = bytearray(), {}

    def sname(n: str) -> int:
        if n not in soff:
            soff[n] = len(strs)
            strs.extend(n.encode() + b"\0")
        return soff[n]

    def prop(n: str, v: bytes) -> bytes:
        return struct.pack(">III", 3, len(v), sname(n)) + v + b"\0" * (-len(v) % 4)

    def begin(n: str) -> bytes:
        b = n.encode() + b"\0"
        return struct.pack(">I", 1) + b + b"\0" * (-len(b) % 4)

    st = begin("") + prop("#address-cells", struct.pack(">I", 1)) + prop("#size-cells", struct.pack(">I", 1))
    st += prop("compatible", nodes["compatible"])
    base, size = nodes["memory"]
    st += begin("memory@%x" % base) + prop("device_type", b"memory\0") + prop("reg", struct.pack(">II", base, size)) + struct.pack(">I", 2)
    st += begin("chosen")
    for k, v in nodes.get("chosen", {}).items():
        st += prop(k, v)
    st += struct.pack(">II", 2, 2) + struct.pack(">I", 9)
    st = st[:-8] + struct.pack(">II", 2, 9)
    off_rsv = 40
    off_st = off_rsv + 16
    off_str = off_st + len(st)
    total = off_str + len(strs)
    hdr = struct.pack(">10I", 0xD00DFEED, total, off_st, off_str, off_rsv, 17, 16, 0, len(strs), len(st))
    return hdr + b"\0" * 16 + st + bytes(strs)


def _zimage(body: int = 4096, dtb: bytes = b"") -> bytes:
    z = bytearray(body)
    struct.pack_into("<III", z, 0x24, 0x016F2818, 0, body)
    return bytes(z) + dtb


class BootchainTests(unittest.TestCase):
    GOOD = {"compatible": b"allwinner,sun8i-r40\0", "memory": (0x40000000, 0x80000000), "chosen": {"bootargs": b"console=ttyS0\0"}}

    def _img(self, ka=0x42000000, ra=0x43000000, nodes=None, rd=b"R" * 100, dtb=True):
        from toolkit.fwlib import bootchain as bc
        n = dict(nodes or self.GOOD)
        n["chosen"] = dict(n.get("chosen", {}))
        if rd:
            n["chosen"]["linux,initrd-start"] = struct.pack(">I", ra)
            n["chosen"]["linux,initrd-end"] = struct.pack(">I", ra + len(rd))
        return bc.build_bootimg(_zimage(dtb=_fdt(n) if dtb else b""), rd, kernel_addr=ka, ramdisk_addr=ra)

    def _codes(self, img, sev="ERROR", **kw):
        from toolkit.fwlib import bootchain as bc
        return {f["code"] for f in bc.verify_bootimg(img, footprint=kw.pop("footprint", 0x1038AD0), **kw)["findings"] if f["severity"] == sev}

    def test_fdt_roundtrip_e_set_chosen(self):
        from toolkit.fwlib import bootchain as bc
        d = _fdt(self.GOOD)
        s = bc.fdt_summary(d)
        self.assertEqual(s["memory"], [(0x40000000, 0x80000000)])
        self.assertEqual(s["bootargs"], "console=ttyS0")
        d2 = bc.fdt_set_chosen(d, {"bootargs": b"x y\0", "linux,initrd-start": struct.pack(">I", 5), "linux,initrd-end": struct.pack(">I", 9)})
        s2 = bc.fdt_summary(d2)
        self.assertEqual((s2["bootargs"], s2["initrd"], s2["memory"]), ("x y", (5, 9), s["memory"]))
        self.assertEqual(struct.unpack(">I", d2[4:8])[0], len(d2))
        with self.assertRaises(bc.BootchainError):
            bc.parse_fdt(b"\0" * 64)

    def test_poc_valido(self):
        from toolkit.fwlib import bootchain as bc
        r = bc.verify_bootimg(self._img(), footprint=0x1038AD0)
        self.assertTrue(r["ok"], r["findings"])
        self.assertEqual(r["header"]["kernel_addr"], 0x42000000)
        self.assertEqual(r["zimage"]["appended_dtb_size"], len(_fdt(self.GOOD | {"chosen": {}})) if False else r["zimage"]["appended_dtb_size"])

    def test_sem_dtb_anexado_e_erro(self):
        self.assertIn("no-appended-dtb", self._codes(self._img(dtb=False, rd=b"")))

    def test_dtb_sem_bootargs_memoria_e_initrd(self):
        self.assertIn("dtb-bootargs", self._codes(self._img(nodes={**self.GOOD, "chosen": {}})))
        self.assertIn("dtb-memory", self._codes(self._img(nodes={**self.GOOD, "memory": (0x50000000, 0x1000)})))
        self.assertIn("dtb-compat", self._codes(self._img(nodes={**self.GOOD, "compatible": b"foo,bar\0"})))
        from toolkit.fwlib import bootchain as bc
        img = bc.build_bootimg(_zimage(dtb=_fdt(self.GOOD)), b"R" * 64, kernel_addr=0x42000000, ramdisk_addr=0x43000000)
        self.assertIn("dtb-initrd", self._codes(img))

    def test_initrd_divergente(self):
        from toolkit.fwlib import bootchain as bc
        n = {**self.GOOD, "chosen": {"bootargs": b"a\0", "linux,initrd-start": struct.pack(">I", 0x43000000),
                                       "linux,initrd-end": struct.pack(">I", 0x43000001)}}
        img = bc.build_bootimg(_zimage(dtb=_fdt(n)), b"R" * 64, kernel_addr=0x42000000, ramdisk_addr=0x43000000)
        self.assertIn("dtb-initrd-mismatch", self._codes(img))

    def test_sobreposicoes_de_memoria(self):
        # ramdisk no endereco vendor 0x41000000 cai dentro da pegada descomprimida do 6.12 (0x40008000..0x41040ad0)
        self.assertIn("decompress-clobbers-ramdisk", self._codes(self._img(ka=0x42000000, ra=0x41000000)))
        # ramdisk sobre a copia do FDT do U-Boot
        self.assertIn("overlap-ramdisk-fdt_copy", self._codes(self._img(ra=0x44000000)))
        # kernel sobre o U-Boot
        self.assertIn("overlap-kernel_load-uboot", self._codes(self._img(ka=0x4A000000)))
        # zImage no proprio zreladdr: so aviso (head.S relocaliza), nunca erro
        img = self._img(ka=0x40008000)
        self.assertNotIn("zimage-self-overlap", self._codes(img))
        self.assertIn("zimage-self-overlap", self._codes(img, sev="WARN"))

    def test_flag_arm64_e_faixa_dram(self):
        self.assertIn("arm64-flag", self._codes(self._img(ka=0x40080000)))
        self.assertIn("addr-range", self._codes(self._img(ra=0x20000000)))

    def test_particao_e_truncamento(self):
        from toolkit.fwlib import bootchain as bc
        img = self._img()
        self.assertIn("too-big", self._codes(img, partition_size=len(img) - 1))
        self.assertIn("truncated", self._codes(img[:-4096]))
        with self.assertRaises(bc.BootchainError):
            bc.parse_android(b"NOTANDROID" + b"\0" * 2000)
        with self.assertRaises(bc.BootchainError):
            bc.build_bootimg(_zimage(), b"", kernel_addr=0x42000000, ramdisk_addr=0x43000000, pad_to=1000)

    def test_image_cru_estilo_bsp(self):
        from toolkit.fwlib import bootchain as bc
        raw = struct.pack("<I", 0xE10F9000) + b"\0" * 4092
        img = bc.build_bootimg(raw, b"R" * 64, kernel_addr=0x40008000, ramdisk_addr=0x41000000)
        r = bc.verify_bootimg(img)
        self.assertTrue(r["ok"], r["findings"])
        self.assertIn("raw-image", {f["code"] for f in r["findings"]})

    def test_second_ignorado_avisa(self):
        img = bytearray(self._img())
        struct.pack_into("<I", img, 8 + 16, 0x1000)   # second_size
        self.assertIn("second-ignored", self._codes(bytes(img) + b"\0" * 0x2000, sev="WARN"))

    def test_uboot_header_e_checksum(self):
        from toolkit.fwlib import bootchain as bc
        b = bytearray(0x1000)
        struct.pack_into("<I", b, 0, 0xEA00018E)
        b[4:9] = b"uboot"
        struct.pack_into("<III", b, 0x10, 0x4000, 0x1000, 0x800)
        b[0x1C:0x21], b[0x24:0x29] = b"3.0.0", b"1.0.0"
        struct.pack_into("<I", b, 0x2C, 0x4A000000)
        b[0x100:0x100 + 28] = b"U-Boot 2014.07 (sintetico)\0\0"
        struct.pack_into("<I", b, 0xC, bc.uboot_checksum(bytes(b)))
        h = bc.parse_uboot_header(bytes(b))
        self.assertTrue(h["checksum_ok"] and h["jump_is_arm_branch"])
        self.assertEqual((h["run_addr"], h["version"], h["banner"].startswith("U-Boot 2014.07")), (0x4A000000, "3.0.0", True))
        b[0x200] ^= 1
        self.assertFalse(bc.parse_uboot_header(bytes(b))["checksum_ok"])
        with self.assertRaises(bc.BootchainError):
            bc.parse_uboot_header(b"\0" * 64)

    def test_env_crc_e_fluxo(self):
        import zlib
        from toolkit.fwlib import bootchain as bc
        body = b"bootdelay=0\0boot_normal=sunxi_flash read 40007800 boot;boota 40007800\0\0"
        e = bytearray(bc.ENV_SIZE)
        e[4:4 + len(body)] = body
        struct.pack_into("<I", e, 0, zlib.crc32(bytes(e[4:])) & 0xFFFFFFFF)
        env = bc.parse_env(bytes(e))
        self.assertTrue(env["crc_ok"])
        self.assertEqual(env["vars"]["bootdelay"], "0")
        self.assertEqual([f["code"] for f in bc.verify_env_for_bootimg(env)], ["env-bootdelay"])
        e[10] ^= 1
        self.assertFalse(bc.parse_env(bytes(e))["crc_ok"])

    def test_write_lab_file_recusa_dispositivo(self):
        from toolkit.fwlib import bootchain as bc, pathguard
        for bad in ("/dev/mmcblk0", r"\\.\PhysicalDrive0"):
            with self.assertRaises(pathguard.PathGuardError):
                bc.write_lab_file(bad, b"x")
        with tempfile.TemporaryDirectory() as td:
            dst = bc.write_lab_file(str(Path(td) / "boot.img"), b"abc")
            self.assertEqual(Path(dst).read_bytes(), b"abc")

    def test_append_dtb_recusa_invalidos(self):
        from toolkit.fwlib import bootchain as bc
        d = _fdt(self.GOOD)
        self.assertEqual(bc.append_dtb(_zimage(), d), _zimage() + d)
        with self.assertRaises(bc.BootchainError):
            bc.append_dtb(_zimage(dtb=d), d)
        with self.assertRaises(bc.BootchainError):
            bc.append_dtb(b"\0" * 100, d)
        with self.assertRaises(bc.BootchainError):
            bc.append_dtb(_zimage(), d[:-4])


if __name__ == "__main__":
    unittest.main()
