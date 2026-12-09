"""B3 — `recovery lab-check`: validador somente leitura de R0-R4 com backup e candidata FALSOS (gerados no teste)."""
from __future__ import annotations

import contextlib
import hashlib
import io
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from toolkit import __main__ as cli  # noqa: E402
from toolkit import recovery_lab as rl  # noqa: E402


def sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def snapshot(*dirs: Path) -> list:
    out = []
    for d in dirs:
        for p in sorted(d.rglob("*")):
            st = p.stat()
            out.append((str(p), p.is_dir(), 0 if p.is_dir() else st.st_size, st.st_mtime_ns))
    return out


class Fake(unittest.TestCase):
    NAMES = ("system", "boot", "recovery", "env", "misc", "bootloader")

    def setUp(self):
        self._t = tempfile.TemporaryDirectory(prefix="308-reclab-")
        self.addCleanup(self._t.cleanup)
        self.root = Path(self._t.name)
        self.bk = self.root / "backups" / "session_fake"
        self.bk.mkdir(parents=True)
        self.payload = {n: (n.encode() * 50 + b"\x00\x01") for n in self.NAMES}
        items = {}
        for n, b in self.payload.items():
            (self.bk / f"{n}.img").write_bytes(b)
            items[n] = {"status": "ok", "remote_algo": "sha256sum", "sha256": sha(b), "size": len(b), "expected_size": len(b)}
        self.write_json(self.bk / "manifest.json", {
            "map_hash": "fake", "simulated": False, "items": items,
            "map_partitions": [{"name": n, "size_bytes": len(self.payload[n])} for n in self.NAMES],
            "regions_outside_by_name": [{"dev": "mmcblk0boot0", "boot_like": True, "included": False}]})
        self.copy = self.root / "copy1"
        shutil.copytree(self.bk, self.copy)
        # apk arquivado (relativo à raiz de repositório fictícia = pasta que contém backups/)
        (self.root / "backups" / "apk").mkdir()
        self.apk = b"PK-fake-apk"
        (self.root / "backups" / "apk" / "x.apk").write_bytes(self.apk)
        self.cand = self.make_candidate()

    @staticmethod
    def write_json(p: Path, obj) -> None:
        p.write_text(json.dumps(obj, indent=1), encoding="utf-8")

    def make_candidate(self, name="cand") -> Path:
        c = self.root / name
        (c / "checks").mkdir(parents=True)
        img = b"CANDIDATE-IMG" * 100
        (c / "system_c.img").write_bytes(img)
        (c / "ROLLBACK.md").write_text("rollback", encoding="utf-8")
        (c / "checks" / "SUMMARY.txt").write_text("ok", encoding="utf-8")
        (c / "system_c.img.sha256").write_text(f"{sha(self.payload['system'])}  /mnt/c/x/system.img\n{sha(img)}  /mnt/c/y/system_c.img\n", encoding="utf-8")
        files = {"ROLLBACK.md": sha(b"rollback"), "checks/SUMMARY.txt": sha(b"ok"), "system_c.img": sha(img)}
        (c / "SHA256SUMS").write_text("# cabeçalho\r\n" + "".join(f"{h}  {f}\r\n" for f, h in files.items()), encoding="utf-8", newline="")
        self.write_json(c / "manifest.json", {
            "name": "fake", "simulated": False, "installed": False, "validated_on_hardware": False, "flash_blocked": True,
            "input": {"sha256": sha(self.payload["system"])}, "candidate": {"path": "firmware/builds/fake/system_c.img", "sha256": sha(img)},
            "apk": {"path": "backups/apk/x.apk", "sha256": sha(self.apk)}, "files_sha256": files})
        return c

    def run_check(self, **kw):
        kw.setdefault("candidate_dir", self.cand)
        kw.setdefault("copies", [self.copy])
        return rl.lab_check(self.bk, **kw)


class TestLabCheck(Fake):
    def test_happy_path(self):
        r = self.run_check()
        self.assertTrue(r["ok"], r["fail"])
        self.assertEqual(r["schema"], rl.SCHEMA)
        self.assertTrue(r["read_only"])
        self.assertEqual(r["levels"]["R0"]["status"], "comprovado")
        self.assertTrue(r["levels"]["R1"]["status"].startswith("comprovado"))
        self.assertTrue(r["candidate"]["ok"])
        self.assertTrue(all(c["ok"] for c in r["levels"]["R1"]["checks"]))
        self.assertTrue(all(c["ok"] for c in r["levels"]["R2"]["checks"]))      # artefatos íntegros, e MESMO ASSIM:
        for lv in ("R2", "R3", "R4"):
            self.assertEqual(r["levels"][lv]["status"], "não comprovado", lv)   # restauração nunca foi comprovada

    def test_levels_have_static_evidence_and_stop_criteria(self):
        r = self.run_check()
        self.assertEqual(list(r["levels"]), ["R0", "R1", "R2", "R3", "R4"])
        for k, lv in r["levels"].items():
            for field in ("preconditions", "artifacts", "evidence", "stop"):
                self.assertTrue(lv[field], f"{k}.{field}")
            self.assertTrue(all(e["class"] and e["source"] for e in lv["evidence"]))
        blob = json.dumps(r["levels"]["R2"]["evidence"], ensure_ascii=False)
        self.assertIn("nunca foi aberto", blob)
        self.assertIn("não tem Wi-Fi", blob)
        self.assertIn("update.zip", blob)
        self.assertIn("provável", [e["class"] for e in r["levels"]["R2"]["evidence"] if "Wi-Fi" in e["fact"]])
        self.assertIn("NÃO COMPROVADO", json.dumps(r["levels"]["R3"]["evidence"], ensure_ascii=False))   # FEL
        self.assertFalse([c for c in r["levels"]["R3"]["checks"] if c["ok"]], "boot0/1 não cobertos e FEL não comprovado")

    def test_single_copy_is_only_partial(self):
        r = self.run_check(copies=[])
        self.assertEqual(r["levels"]["R0"]["status"], "parcial")
        self.assertTrue(any("1 cópia" in c["detail"] for c in r["levels"]["R0"]["checks"]))
        self.assertTrue(r["ok"])                                                # falta de cópia não é corrupção

    def test_original_listed_as_its_own_copy_does_not_count(self):
        r = self.run_check(copies=[self.bk, self.bk])
        self.assertEqual(r["levels"]["R0"]["status"], "parcial")

    def test_tampered_backup_item_fails(self):
        (self.bk / "system.img").write_bytes(b"adulterado")
        r = self.run_check()
        self.assertFalse(r["ok"])
        self.assertIn("backup:system", r["fail"])
        self.assertEqual(r["levels"]["R0"]["status"], "não comprovado")

    def test_tampered_or_missing_copy_fails(self):
        (self.copy / "system.img").write_bytes(self.payload["system"][:-1] + b"X")
        r = self.run_check()
        self.assertFalse(r["ok"])
        self.assertEqual(r["levels"]["R0"]["status"], "parcial")
        (self.copy / "system.img").unlink()
        r = self.run_check()
        self.assertTrue(any(f.startswith("copia:") for f in r["fail"]))
        r = self.run_check(copies=[self.root / "nao_existe"])
        self.assertTrue(any("não existe" in f for f in r["fail"]))

    def test_candidate_hash_and_links(self):
        (self.cand / "system_c.img").write_bytes(b"corrompida")
        r = self.run_check()
        self.assertFalse(r["ok"])
        self.assertTrue(any("SHA256SUMS:system_c.img" in f for f in r["fail"]))
        self.assertTrue(any("imagem recalculada" in f for f in r["fail"]))

    def test_tampered_archived_apk_fails_and_downgrades_r1(self):
        (self.root / "backups" / "apk" / "x.apk").write_bytes(b"adulterado")
        r = self.run_check()
        self.assertFalse(r["ok"])
        self.assertTrue(any(f.startswith("apk:") for f in r["fail"]), r["fail"])
        self.assertFalse(r["levels"]["R1"]["status"].startswith("comprovado"))

    def test_candidate_input_must_match_backup_system(self):
        m = json.loads((self.cand / "manifest.json").read_text(encoding="utf-8"))
        m["input"]["sha256"] = sha(b"outro insumo")
        self.write_json(self.cand / "manifest.json", m)
        r = self.run_check()
        self.assertTrue(any("input.sha256" in f for f in r["fail"]))

    def test_candidate_missing_sums_or_dir(self):
        (self.cand / "SHA256SUMS").unlink()
        r = self.run_check()
        self.assertTrue(any("SHA256SUMS" in f for f in r["fail"]))
        r = self.run_check(candidate_dir=self.root / "ausente")
        self.assertFalse(r["candidate"]["exists"])
        self.assertTrue(r["ok"], "candidata ausente é relatada, não é divergência")

    def test_manifest_files_sha_vs_sums_mismatch(self):
        m = json.loads((self.cand / "manifest.json").read_text(encoding="utf-8"))
        m["files_sha256"]["ROLLBACK.md"] = sha(b"x")
        self.write_json(self.cand / "manifest.json", m)
        self.assertTrue(any("files_sha256:ROLLBACK.md" in f for f in self.run_check()["fail"]))

    def test_simulated_backup_never_counts(self):
        m = json.loads((self.bk / "manifest.json").read_text(encoding="utf-8"))
        m["simulated"] = True
        for it in m["items"].values():
            it["remote_algo"] = "simulated"
        self.write_json(self.bk / "manifest.json", m)
        r = self.run_check()
        self.assertNotEqual(r["levels"]["R0"]["status"], "comprovado")
        self.assertTrue(any("SIMULADO" in w for w in r["warnings"]))

    def test_missing_backup_or_manifest(self):
        r = rl.lab_check(self.root / "nada", self.cand)
        self.assertIn("backup:diretório do backup não existe", r["fail"])
        (self.bk / "manifest.json").write_text("{ não é json", encoding="utf-8")
        r = rl.lab_check(self.bk, self.cand)
        self.assertFalse(r["ok"])
        self.assertEqual(r["levels"]["R0"]["status"], "não comprovado")

    def test_parse_sums_hardening(self):
        h = "a" * 64
        txt = f"# c\r\n\r\n{h}  ok.bin\r\n{h} *star.bin\n{h}  ../fuga\n{h}  /abs\n{h}  C:/x\n{h}  d/../e\n{h}  ok.bin\nlixo\n"
        sums, problems = rl.parse_sums(txt)
        self.assertEqual(sorted(sums), ["ok.bin", "star.bin"])
        self.assertEqual(len(problems), 6, problems)

    def test_never_writes_anything(self):
        before = snapshot(self.root)
        self.run_check()
        rl.format_text(self.run_check())
        self.assertEqual(snapshot(self.root), before)


class TestBootRegions(Fake):
    """`backups/boot_regions_*` (scripts/11) ao lado do backup: head_64MiB cobre boot0/TOC1 fora do by-name."""

    def make_regions(self, simulated=False, name="boot_regions_20260101_000000"):
        d = self.root / "backups" / name
        d.mkdir()
        head = b"eGON.BT0" + b"\x00" * 64
        (d / "mmcblk0_head_64MiB.img").write_bytes(head)
        self.write_json(d / "manifest.json", {"simulated": simulated, "read_only": True, "items": [
            {"name": "mmcblk0boot0", "status": "ok", "size": 4, "sha256": sha(b"\0\0\0\0")},
            {"name": "mmcblk0_head_64MiB", "status": "ok", "size": len(head), "sha256": sha(head)}]})
        return d

    def r3_cover(self, r):
        return [c for c in r["levels"]["R3"]["checks"] if "cobertas" in c["check"]][0]

    def test_without_regions_dir_gap_remains(self):
        c = self.r3_cover(self.run_check())
        self.assertFalse(c["ok"])
        self.assertIn("nenhum", c["detail"])

    def test_verified_head_covers_boot_regions_but_not_r3(self):
        self.make_regions()
        r = self.run_check()
        self.assertTrue(self.r3_cover(r)["ok"])
        self.assertEqual(r["levels"]["R3"]["status"], "não comprovado")         # FEL continua nunca comprovado
        self.assertFalse([c for c in r["levels"]["R3"]["checks"] if "FEL" in c["check"] and c["ok"]])
        self.assertTrue(r["ok"], r["fail"])                                      # veredito de integridade inalterado

    def test_tampered_missing_or_simulated_head_does_not_count(self):
        d = self.make_regions()
        (d / "mmcblk0_head_64MiB.img").write_bytes(b"eGON.BT0" + b"\x01" * 64)
        self.assertFalse(self.r3_cover(self.run_check())["ok"])
        (d / "mmcblk0_head_64MiB.img").unlink()
        self.assertFalse(self.r3_cover(self.run_check())["ok"])
        shutil.rmtree(d)
        self.make_regions(simulated=True)
        self.assertFalse(self.r3_cover(self.run_check())["ok"])

    def test_regions_check_never_writes(self):
        self.make_regions()
        before = snapshot(self.root)
        self.run_check()
        self.assertEqual(snapshot(self.root), before)


class TestCli(Fake):
    def run_cli(self, *args):
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            rc = cli.main(["recovery", *args])
        return rc, buf.getvalue()

    def test_cli_json_and_exit_codes(self):
        before = snapshot(self.root)
        rc, out = self.run_cli("lab-check", str(self.bk), "--candidate", str(self.cand), "--copy", str(self.copy), "--json")
        self.assertEqual(rc, 0)
        self.assertEqual(json.loads(out)["levels"]["R0"]["status"], "comprovado")
        rc, out = self.run_cli("lab-check", str(self.bk), "--candidate", str(self.cand), "--copy", str(self.copy))
        self.assertEqual(rc, 0)
        self.assertIn("R4 Unidade sem boot", out)
        self.assertEqual(snapshot(self.root), before)
        (self.bk / "boot.img").write_bytes(b"x")
        rc, _ = self.run_cli("lab-check", str(self.bk), "--candidate", str(self.cand))
        self.assertEqual(rc, 1)

    def test_module_has_no_exec_network_or_write_surface(self):
        src = Path(rl.__file__).read_text(encoding="utf-8")
        for banned in ("subprocess", "socket", "os.system", "shutil.", "write_bytes", "write_text", ".unlink", ".mkdir", 'open(", "w'):
            self.assertNotIn(banned, src, banned)

    def test_cli_requires_backup_dir(self):
        with self.assertRaises(SystemExit), contextlib.redirect_stderr(io.StringIO()):
            self.run_cli("lab-check")


if __name__ == "__main__":
    unittest.main()
