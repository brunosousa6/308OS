"""Testes do motor de inventário NWD (toolkit/nwdre.py + manifest em toolkit/apkinspect.py).

Tudo offline e sintético: APKs mínimos, AXML e ELF32 gerados aqui; jadx simulado por mock (nunca executado).
"""
import hashlib
import json
import struct
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import apkinspect, nwdre  # noqa: E402


# ---------------------------------------------------------------- geradores sintéticos

def build_axml(elements) -> bytes:
    """AXML binário mínimo. elements: ('start', tag, {attr: str|int|bool}) ou ('end', tag)."""
    strings: list[str] = []

    def sid(s):
        if s not in strings:
            strings.append(s)
        return strings.index(s)

    body = b""
    for el in elements:
        if el[0] == "start":
            ab = b""
            for k, v in el[2].items():
                kn = sid(k)
                if isinstance(v, bool):
                    ab += struct.pack("<iiiHBBi", -1, kn, -1, 8, 0, 0x12, -1 if v else 0)
                elif isinstance(v, int):
                    ab += struct.pack("<iiiHBBi", -1, kn, -1, 8, 0, 0x10, v)
                else:
                    vi = sid(v)
                    ab += struct.pack("<iiiHBBi", -1, kn, vi, 8, 0, 0x03, vi)
            body += struct.pack("<HHIIi", 0x0102, 16, 36 + len(ab), 1, -1)
            body += struct.pack("<iiHHHHHH", -1, sid(el[1]), 20, 20, len(el[2]), 0, 0, 0) + ab
        else:
            body += struct.pack("<HHIIiii", 0x0103, 16, 24, 1, -1, -1, sid(el[1]))
    data = b""
    offs = []
    for s in strings:
        offs.append(len(data))
        data += struct.pack("<H", len(s)) + s.encode("utf-16-le") + b"\0\0"
    data += b"\0" * (-len(data) % 4)
    sstart = 28 + 4 * len(strings)
    pool = struct.pack("<HHIIIIII", 1, 28, sstart + len(data), len(strings), 0, 0, sstart, 0)
    pool += b"".join(struct.pack("<I", o) for o in offs) + data
    total = 8 + len(pool) + len(body)
    return struct.pack("<HHI", 3, 8, total) + pool + body


def manifest_axml() -> bytes:
    E = []
    E.append(("start", "manifest", {"package": "com.nwd.kernel", "sharedUserId": "com.nwd.kernel.setting",
                                     "versionName": "1.2.3", "versionCode": 7}))
    E.append(("start", "uses-permission", {"name": "android.permission.INTERNET"})); E.append(("end", "uses-permission"))
    E.append(("start", "application", {"process": "com.nwd.kernel.setting", "debuggable": True}))
    E.append(("start", "service", {"name": ".Svc", "exported": True})); E.append(("end", "service"))
    E.append(("start", "receiver", {"name": ".Rcv", "process": ":rx"}))
    E.append(("start", "intent-filter", {}))
    E.append(("start", "action", {"name": "com.nwd.ACTION_X"})); E.append(("end", "action"))
    E.append(("end", "intent-filter")); E.append(("end", "receiver"))
    E.append(("start", "activity", {"name": ".Act", "process": "other.proc"})); E.append(("end", "activity"))
    E.append(("end", "application")); E.append(("end", "manifest"))
    return build_axml(E)


def build_elf32(arm=True) -> bytes:
    """ELF32 LE sintético: PT_LOAD(0..fim) + PT_DYNAMIC; DT_NEEDED, DT_STRTAB/SYMTAB/HASH; sem section headers."""
    names = [b"", b"libc.so", b"Java_a_B_c", b"JNI_OnLoad", b"undef_sym", b"/dev/ttyS3"]
    strtab, off = b"", []
    for n in names:
        off.append(len(strtab)); strtab += n + b"\0"
    base = 0x100
    symtab = struct.pack("<IIIBBH", 0, 0, 0, 0, 0, 0)
    symtab += struct.pack("<IIIBBH", off[2], 0x10, 4, 0x12, 0, 1)
    symtab += struct.pack("<IIIBBH", off[3], 0x20, 4, 0x12, 0, 1)
    symtab += struct.pack("<IIIBBH", off[4], 0, 0, 0x12, 0, 0)   # indefinido: não exportado
    hashsec = struct.pack("<II", 1, 4) + struct.pack("<I", 0) + b"\0" * 16
    a_str = base
    a_sym = a_str + len(strtab) + (-len(strtab) % 4)
    a_hash = a_sym + len(symtab)
    a_dyn = a_hash + len(hashsec)
    dyn = b"".join(struct.pack("<iI", t, v) for t, v in
                   [(1, off[1]), (5, a_str), (6, a_sym), (10, len(strtab)), (4, a_hash), (0, 0)])
    body = strtab + b"\0" * (-len(strtab) % 4) + symtab + hashsec + dyn
    total = base + len(body)
    ident = b"\x7fELF" + bytes([1, 1, 1]) + b"\0" * 9
    eh = ident + struct.pack("<HHIIIIIHHHHHH", 3, 40 if arm else 3, 1, 0, 52, 0, 0, 52, 32, 2, 40, 0, 0)
    ph = struct.pack("<IIIIIIII", 1, 0, 0, 0, total, total, 5, 0x1000)
    ph += struct.pack("<IIIIIIII", 2, a_dyn, a_dyn, a_dyn, len(dyn), len(dyn), 6, 4)
    return (eh + ph).ljust(base, b"\0") + body


DEX = b"dex\n035\0" + b"\0" * 104   # cabeçalho de 112 bytes, string_ids_size = 0


def make_apk(path: Path, dex=True, manifest=True, so=True) -> Path:
    with zipfile.ZipFile(path, "w") as z:
        if manifest:
            z.writestr("AndroidManifest.xml", manifest_axml())
        if dex:
            z.writestr("classes.dex", DEX)
        if so:
            z.writestr("lib/armeabi/libserial_port.so", build_elf32())
            z.writestr("res/raw/libarm.so", b"NOTELF /dev/ttyS3 blob")
    return path


def walk_keys(o):
    if isinstance(o, dict):
        for k, v in o.items():
            yield k
            yield from walk_keys(v)
    elif isinstance(o, list):
        for x in o:
            yield from walk_keys(x)


JAVA_SRC = ('package com.nwd.k;\npublic class Foo {\n    public void run() {\n'
            '        String a = "com.nwd.ACTION_SECRET_NAME";\n        sendBroadcast(i);\n'
            '        open("/dev/ttyS3");\n    }\n}\n')


def fake_jadx_ok(apk, dst, log, timeout, has_dex):
    p = dst / "sources" / "com" / "nwd" / "k"
    p.mkdir(parents=True, exist_ok=True)
    (p / "Foo.java").write_text(JAVA_SRC, encoding="utf-8")
    return nwdre._stage("ok", "", rc=0, timeout_s=timeout, java_files=1)


# ---------------------------------------------------------------- manifest / processo

class TestManifestProcess(unittest.TestCase):
    def test_axml_roundtrip_process_and_shared_uid(self):
        m = apkinspect.summarize_manifest(apkinspect.parse_axml(manifest_axml()))
        self.assertEqual(m["package"], "com.nwd.kernel")
        self.assertEqual(m["sharedUserId"], "com.nwd.kernel.setting")
        self.assertEqual(m["application"]["process"], "com.nwd.kernel.setting")
        by = {c["name"]: c for c in m["components"]}
        self.assertEqual(by["com.nwd.kernel.Svc"]["process_effective"], "com.nwd.kernel.setting")   # herdado do application
        self.assertEqual(by["com.nwd.kernel.Rcv"]["process_effective"], "com.nwd.kernel:rx")        # ':x' = privado
        self.assertTrue(by["com.nwd.kernel.Rcv"]["exported_effective"])                              # implícito por intent-filter
        self.assertEqual(by["com.nwd.kernel.Act"]["process_effective"], "other.proc")                # literal

    def test_process_attr_id_is_0x01010011(self):
        self.assertEqual(apkinspect.ATTR_IDS[0x01010011], "process")
        self.assertNotIn(0x01010022, apkinspect.ATTR_IDS)

    def test_resolve_process(self):
        self.assertEqual(apkinspect.resolve_process("a.b", None), "a.b")
        self.assertEqual(apkinspect.resolve_process("a.b", ":x"), "a.b:x")
        self.assertEqual(apkinspect.resolve_process("a.b", "c.d"), "c.d")


# ---------------------------------------------------------------- ELF

class TestElf(unittest.TestCase):
    def test_parse_elf32(self):
        i = nwdre.parse_elf(build_elf32())
        self.assertEqual((i["class"], i["endian"], i["machine"], i["type"]), (32, "little", "ARM", "DYN"))
        self.assertEqual(i["needed"], ["libc.so"])
        self.assertEqual(i["java_symbols"], ["Java_a_B_c"])
        self.assertEqual(i["jni_symbols"], ["JNI_OnLoad"])
        self.assertEqual(i["exports_total"], 2)   # indefinido não conta
        self.assertEqual(i["symbols_method"], "DT_HASH.nchain")

    def test_dev_strings_and_not_elf(self):
        self.assertEqual(nwdre.scan_dev_strings(build_elf32()), ["/dev/ttyS3"] if b"/dev/ttyS3" in build_elf32() else [])
        r = nwdre.analyze_so("res/raw/libarm.so", b"NOTELF /dev/ttyS3 blob", None, None)
        self.assertEqual((r["kind"], r["status"]), ("não-ELF", "ok"))   # blob não-ELF é fato, não falha de análise
        self.assertIn("não verificado", r["note"])
        self.assertEqual(r["dev_refs"], ["/dev/ttyS3"])
        r7 = nwdre.analyze_so("res/raw/x.so", bytes.fromhex("377abcaf271c0004") + b"0" * 8, None, None)
        self.assertIn("7-Zip", r7["note"])   # só pelos magic bytes; conteúdo segue não verificado
        self.assertIn("não verificado", r7["note"])

    def test_truncated_elf_never_raises_in_analyze(self):
        with self.assertRaises(ValueError):
            nwdre.parse_elf(build_elf32()[:40])
        r = nwdre.analyze_so("x.so", build_elf32()[:60], None, None)
        self.assertIn(r["status"], ("partial", "failed"))

    def test_analyze_so_arch(self):
        r = nwdre.analyze_so("lib/x.so", build_elf32(), None, None)
        self.assertEqual((r["status"], r["arch"], r["method"]), ("ok", "ARM", "stdlib"))
        self.assertEqual(r["java_symbols"], ["Java_a_B_c"])

    @unittest.skipUnless(nwdre.find_readelf(), "llvm-readelf do NDK ausente")
    def test_crosscheck_with_llvm_readelf(self):
        with tempfile.TemporaryDirectory() as td:
            r = nwdre.analyze_so("lib/x.so", build_elf32(), nwdre.find_readelf(), Path(td))
        self.assertEqual(r.get("crosscheck"), "coincide", r)


# ---------------------------------------------------------------- execução de ferramentas / jadx

class TestRunTool(unittest.TestCase):
    def test_real_timeout_is_handled(self):
        r = nwdre._run_tool([sys.executable, "-c", "import time; time.sleep(30)"], timeout=1)
        self.assertTrue(r["timed_out"])
        self.assertLess(r["elapsed_s"], 20)

    def test_returncode_and_output(self):
        r = nwdre._run_tool([sys.executable, "-c", "print('ola'); raise SystemExit(3)"], timeout=30)
        self.assertEqual((r["rc"], r["timed_out"]), (3, False))
        self.assertIn("ola", r["output"])

    def test_missing_binary_is_error_not_exception(self):
        r = nwdre._run_tool(["__nao_existe_308__"], timeout=5)
        self.assertIsNone(r["rc"])
        self.assertIn("error", r)


class TestJadxStage(unittest.TestCase):
    def setUp(self):
        self.td = tempfile.TemporaryDirectory()
        self.t = Path(self.td.name)
        fake = self.t / "jadx.cmd"
        fake.write_text("x")
        p = mock.patch.object(nwdre, "JADX", fake)
        p.start()
        self.addCleanup(p.stop)
        self.addCleanup(self.td.cleanup)
        self.dst, self.log = self.t / "d", self.t / "l.log"
        self.log.write_text("INFO ok\nERROR boom\n")

    def stage(self, rc=0, timed_out=False, make_src=True, has_dex=True):
        def fake_run(cmd, timeout, log=None):
            if make_src:
                (self.dst / "sources").mkdir(parents=True, exist_ok=True)
                (self.dst / "sources" / "A.java").write_text("class A{}")
            return {"rc": rc, "timed_out": timed_out, "elapsed_s": 1.0}
        with mock.patch.object(nwdre, "_run_tool", fake_run):
            return nwdre._jadx_stage(self.t / "a.apk", self.dst, self.log, 600, has_dex)

    def test_ok(self):
        s = self.stage(rc=0)
        self.assertEqual((s["status"], s["rc"]), ("ok", 0))

    def test_nonzero_with_sources_is_partial_and_records_rc(self):
        s = self.stage(rc=1)
        self.assertEqual((s["status"], s["rc"]), ("partial", 1))
        self.assertEqual(s["log_errors"], 1)

    def test_jadx_error_count_from_summary_line(self):
        self.log.write_text("INFO - progress: 1 of 2\rERROR - finished with errors, count: 6\n")
        s = self.stage(rc=3)
        self.assertEqual((s["status"], s["rc"], s["log_errors"]), ("partial", 3, 6))

    def test_timeout_without_sources_fails_with_flag(self):
        s = self.stage(rc=None, timed_out=True, make_src=False)
        self.assertEqual(s["status"], "failed")
        self.assertTrue(s["timed_out"])
        self.assertEqual(s["timeout_s"], 600)

    def test_timeout_with_partial_tree_is_partial(self):
        s = self.stage(rc=None, timed_out=True)
        self.assertEqual(s["status"], "partial")
        self.assertIn("timeout", s["reason"])

    def test_no_sources_fails(self):
        self.assertEqual(self.stage(rc=0, make_src=False)["status"], "failed")

    def test_no_dex_is_partial_odex_and_jadx_not_called(self):
        with mock.patch.object(nwdre, "_run_tool", side_effect=AssertionError("não deveria rodar")):
            s = nwdre._jadx_stage(self.t / "a.apk", self.dst, self.log, 600, False)
        self.assertEqual((s["status"], s["reason"]), ("partial", "odex não coletado"))

    def test_stale_tree_is_wiped_before_run(self):
        (self.dst / "sources").mkdir(parents=True)
        (self.dst / "sources" / "OLD.java").write_text("class OLD{}")
        s = self.stage(rc=None, timed_out=True, make_src=False)
        self.assertEqual(s["status"], "failed")   # a árvore antiga não pode virar "sucesso"
        self.assertFalse((self.dst / "sources" / "OLD.java").exists())


class TestResumeRules(unittest.TestCase):
    O = {"jadx": True, "timeout": 600.0, "resume": True}

    def test_rules(self):
        n = nwdre._needs_run
        self.assertTrue(n(None, self.O, "jadx"))
        self.assertFalse(n({"status": "ok"}, self.O, "jadx"))
        self.assertFalse(n({"status": "partial", "reason": "odex não coletado"}, self.O, "jadx"))
        self.assertTrue(n({"status": "skipped", "reason": nwdre.NOT_REQUESTED}, self.O, "jadx"))
        self.assertFalse(n({"status": "skipped", "reason": "sem .so no APK"}, self.O, "elf"))
        self.assertTrue(n({"status": "failed", "reason": "x"}, self.O, "jadx"))
        # timeout: só com limite maior
        prev = {"status": "failed", "timed_out": True, "timeout_s": 600}
        self.assertFalse(n(prev, self.O, "jadx"))
        self.assertTrue(n(prev, dict(self.O, timeout=900.0), "jadx"))


# ---------------------------------------------------------------- lote ponta a ponta (sintético)

class TestBatch(unittest.TestCase):
    def setUp(self):
        self.td = tempfile.TemporaryDirectory()
        self.addCleanup(self.td.cleanup)
        self.sess = Path(self.td.name) / "sess"
        self.apks = self.sess / "apks"
        self.apks.mkdir(parents=True)
        self.out = Path(self.td.name) / "out"
        p = mock.patch.object(nwdre, "tool_versions", lambda r: {"jadx": "teste"})
        p.start()
        self.addCleanup(p.stop)
        self.good = make_apk(self.apks / "com.nwd.kernel.apk")
        self.odex = make_apk(self.apks / "com.android.settings.apk", dex=False, so=False)
        (self.apks / "com.bad.apk").write_bytes(b"isto nao e um zip")

    def run_dir(self, **kw):
        kw.setdefault("use_readelf", False)
        return nwdre.analyze_dir(self.apks, self.out, log=lambda m: None, **kw)

    def catalog(self):
        return json.loads((self.out / "nwd_catalog.json").read_text(encoding="utf-8"))

    def test_totals_schema_and_per_apk_isolation(self):
        r = self.run_dir()
        self.assertEqual((r["found"], r["count"]), (3, 3))
        self.assertEqual((r["complete"], r["partial"], r["failed"]), (1, 1, 1))   # o zip corrompido não derruba o lote
        c = self.catalog()
        self.assertEqual(c["schema"], "308os.nwd-catalog/1")
        self.assertFalse(c["simulated"])
        st = {a["apk"]: a for a in c["apks"]}
        self.assertEqual(st["com.bad.apk"]["status"], "failed")
        self.assertEqual(st["com.android.settings.apk"]["status"], "partial")
        self.assertEqual(st["com.android.settings.apk"]["stages"]["inspect"]["reason"], "odex não coletado")
        self.assertTrue((self.out / "NWD_APK_REPORT.md").exists())

    def test_catalog_content(self):
        self.run_dir()
        a = {x["apk"]: x for x in self.catalog()["apks"]}["com.nwd.kernel.apk"]
        raw = self.good.read_bytes()
        self.assertEqual(a["sha256"], hashlib.sha256(raw).hexdigest())
        self.assertEqual(a["sha1"], hashlib.sha1(raw).hexdigest())
        self.assertNotIn("\\", a["path"])
        m = a["manifest"]
        self.assertEqual(m["sharedUserId"], "com.nwd.kernel.setting")
        self.assertEqual(m["application"]["process_effective"], "com.nwd.kernel.setting")
        self.assertEqual(m["versionName"], "1.2.3")
        self.assertIn("android.permission.INTERNET", m["uses_permissions"])
        paths = {lib["path"]: lib for lib in a["native"]["libs"]}
        self.assertEqual(paths["lib/armeabi/libserial_port.so"]["java_symbols"], ["Java_a_B_c"])
        self.assertEqual(paths["lib/armeabi/libserial_port.so"]["arch"], "ARM")
        self.assertEqual(paths["res/raw/libarm.so"]["kind"], "não-ELF")   # .so fora de lib/ também entra
        idx = self.catalog()["name_index"]
        roles = {(r["role"], r["apk"]) for r in idx["com.nwd.kernel.setting"]}
        self.assertIn(("sharedUserId", "com.nwd.kernel.apk"), roles)
        self.assertIn(("application.process", "com.nwd.kernel.apk"), roles)

    def test_session_crosscheck(self):
        raw = self.good.read_bytes()
        pk = {"simulated": False, "mode": "Live", "data": {"collected": [
            {"package": "com.nwd.kernel", "apk": "/x/k.apk", "versionName": "1.2.3",
             "pull": {"local": "C:\\x\\apks\\com.nwd.kernel.apk", "remote": "/x/k.apk", "status": "ok", "size": len(raw),
                      "sha256": hashlib.sha256(raw).hexdigest(), "remote_algo": "sha1sum", "remote_hash": hashlib.sha1(raw).hexdigest()},
             "dir_listing": "drwxr-xr-x 3 root root 4096 x oat\n"},
            {"package": "com.android.settings", "apk": "/y.apk",
             "pull": {"local": "C:\\x\\apks\\com.android.settings.apk", "status": "ok", "sha256": "0" * 64,
                      "remote_algo": "sha1sum", "remote_hash": "1" * 40}}]}}
        (self.sess / "packages.json").write_text(json.dumps(pk), encoding="utf-8")
        self.run_dir()
        st = {a["apk"]: a for a in self.catalog()["apks"]}
        sc = st["com.nwd.kernel.apk"]["session_check"]
        self.assertEqual((sc["status"], sc["sha1_match"], sc["sha256_match"]), ("confere", True, True))
        self.assertTrue(sc["oat_dir_on_device"])
        self.assertEqual(st["com.android.settings.apk"]["session_check"]["status"], "DIVERGE")
        self.assertEqual(st["com.bad.apk"]["session_check"]["status"], "não listado no manifesto")

    def test_simulated_session_propagates_banner(self):
        (self.sess / "packages.json").write_text(json.dumps({"simulated": True, "data": {"collected": []}}), encoding="utf-8")
        self.run_dir()
        c = self.catalog()
        self.assertTrue(c["simulated"])
        self.assertIn("SIMULADO", c["banner"])
        self.assertIn("SIMULADO", (self.out / "NWD_APK_REPORT.md").read_text(encoding="utf-8"))

    def test_jadx_scan_keeps_code_only_in_raw(self):
        with mock.patch.object(nwdre, "_jadx_stage", fake_jadx_ok):
            self.run_dir(use_jadx=True, only=["com.nwd.kernel"])
        rawj = json.loads((self.out / "raw" / "com.nwd.kernel.json").read_text(encoding="utf-8"))
        self.assertTrue(any("code" in h for lst in rawj["source_hits"].values() for h in lst))   # bruto tem
        cat_text = (self.out / "nwd_catalog.json").read_text(encoding="utf-8")
        md = (self.out / "NWD_APK_REPORT.md").read_text(encoding="utf-8")
        self.assertNotIn("code", set(walk_keys(json.loads(cat_text))))
        for needle in ("String a =", "open(\"/dev/ttyS3\")", "sendBroadcast(i);"):
            self.assertNotIn(needle, cat_text)
            self.assertNotIn(needle, md)
        items = self.catalog()["apks"][0]["code_findings"]["items"]
        loc = items["intent_action_literal"][0]
        self.assertEqual(loc["locator"], "com/nwd/k/Foo.java:4")
        self.assertEqual(loc["symbol"], "com.nwd.ACTION_SECRET_NAME")
        self.assertEqual((loc["class"], loc["method"]), ("com.nwd.k.Foo", "run"))
        self.assertEqual(items["serial_port"][0]["symbol"], "/dev/ttyS3")  # só o token casado, sem a linha

    def test_odex_with_jadx_is_partial_and_scan_skipped(self):
        with mock.patch.object(nwdre, "_jadx_stage", wraps=nwdre._jadx_stage):
            self.run_dir(use_jadx=True, only=["com.android.settings"])
        a = {x["apk"]: x for x in self.catalog()["apks"]}["com.android.settings.apk"]
        self.assertEqual(a["status"], "partial")
        self.assertEqual(a["stages"]["jadx"]["reason"], "odex não coletado")
        self.assertEqual(a["stages"]["scan"]["status"], "skipped")

    def test_resume_skips_done_and_reruns_when_jadx_requested(self):
        self.run_dir()
        prog = json.loads((self.out / "progress.json").read_text(encoding="utf-8"))
        self.assertEqual(prog["schema"], nwdre.PROGRESS_SCHEMA)
        self.assertEqual(prog["apks"]["com.nwd.kernel.apk"]["sha256"], hashlib.sha256(self.good.read_bytes()).hexdigest())
        self.assertEqual(prog["apks"]["com.nwd.kernel.apk"]["stages"]["jadx"]["reason"], nwdre.NOT_REQUESTED)
        calls = []

        def counting(apk, dst, log, timeout, has_dex):
            calls.append(apk.name)
            return fake_jadx_ok(apk, dst, log, timeout, has_dex)
        with mock.patch.object(nwdre, "_jadx_stage", counting), \
                mock.patch.object(nwdre.apkinspect, "inspect_apk", side_effect=AssertionError("inspect não deveria repetir")):
            self.run_dir(use_jadx=True, resume=True, only=["com.nwd.kernel"])
        self.assertEqual(calls, ["com.nwd.kernel.apk"])
        e = json.loads((self.out / "progress.json").read_text(encoding="utf-8"))["apks"]["com.nwd.kernel.apk"]
        self.assertTrue(e["stages"]["inspect"].get("reused"))
        self.assertEqual(e["stages"]["jadx"]["status"], "ok")
        # terceira passada: tudo completo => nada roda
        with mock.patch.object(nwdre, "_jadx_stage", side_effect=AssertionError("jadx não deveria repetir")):
            self.run_dir(use_jadx=True, resume=True, only=["com.nwd.kernel"])
        # o catálogo continua listando os 3 APKs mesmo com --only
        self.assertEqual(len(self.catalog()["apks"]), 3)

    def test_changed_sha_invalidates_resume(self):
        self.run_dir()
        with zipfile.ZipFile(self.good, "a") as z:
            z.writestr("assets/novo.txt", "mudou")
        real = nwdre.apkinspect.inspect_apk
        calls = []

        def spy(p, *a, **k):
            calls.append(Path(p).name)
            return real(p, *a, **k)
        with mock.patch.object(nwdre.apkinspect, "inspect_apk", spy):
            self.run_dir(resume=True, only=["com.nwd.kernel"])
        self.assertEqual(calls, ["com.nwd.kernel.apk"])

    def test_shareable_outputs_have_no_user_home(self):
        home = str(Path.home())
        fake = {"llvm-readelf": f"LLVM 18 ({home}/AppData/Local/Android/Sdk/ndk/27/bin/llvm-readelf.exe)"}
        with mock.patch.object(nwdre, "tool_versions", lambda r: fake):
            self.run_dir()
        for f in ("nwd_catalog.json", "NWD_APK_REPORT.md"):
            txt = (self.out / f).read_text(encoding="utf-8")
            for bad in (home, home.replace("\\", "/"), "/Users/", "\\Users\\"):
                self.assertNotIn(bad, txt, f)
        self.assertIn("%USERPROFILE%", (self.out / "nwd_catalog.json").read_text(encoding="utf-8"))

    def test_loose_so_dir(self):
        so = Path(self.td.name) / "vf" / "system" / "lib"
        so.mkdir(parents=True)
        (so / "libserial_port_nwd.so").write_bytes(build_elf32())
        self.run_dir(so_dir=so.parent.parent)
        loose = self.catalog()["loose_libs"]
        self.assertEqual(len(loose), 1)
        self.assertEqual(loose[0]["arch"], "ARM")


class TestRedaction(unittest.TestCase):
    def test_hashes_survive_redaction_and_strings_are_redacted(self):
        h = "1" * 15 + "a" * 49   # 15 dígitos consecutivos pareceriam IMEI
        o = nwdre._redact_obj({"sha256": h, "x": "mac 00:11:22:33:44:55"})
        self.assertEqual(o["sha256"], h)
        self.assertNotIn("00:11:22", o["x"])


if __name__ == "__main__":
    unittest.main()
