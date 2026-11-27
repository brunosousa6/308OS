"""Testes da política de backup (E2/Fase 1B): status por artefato (sem falso "OK"), política de hash opt-in, leitura dupla,
escopo declarado e recuperação em campo separado. Tudo offline: manifestos sintéticos e backends falsos; nenhuma conexão real.
python -m unittest discover -s tests -v
"""
from __future__ import annotations

import hashlib
import json
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import backup, recovery  # noqa: E402
from toolkit.device import SimulatedBackend  # noqa: E402

POL = backup.HASH_POLICY


class Tmp(unittest.TestCase):
    def setUp(self):
        self._td = tempfile.TemporaryDirectory()
        self.tmp = Path(self._td.name)

    def tearDown(self):
        self._td.cleanup()


# ------------------------------------------------------------------ A) status por artefato (coleta de arquivos)
class FakeBackend(SimulatedBackend):
    """Backend simulado com falhas roteirizadas por caminho: ok | raise | timeout | short | empty. Última ação se repete."""

    def __init__(self, script: dict[str, list[str]], size: int = 400):
        super().__init__()
        self.script, self.size, self.calls = script, size, {}

    def pull(self, remote, local):
        n = self.calls.get(remote, 0)
        self.calls[remote] = n + 1
        acts = self.script.get(remote, ["ok"])
        act = acts[min(n, len(acts) - 1)]
        local.parent.mkdir(parents=True, exist_ok=True)
        if act == "raise":
            local.with_suffix(local.suffix + ".part").write_bytes(b"x" * 10)
            raise OSError("adb: error: device offline")
        if act == "timeout":
            raise subprocess.TimeoutExpired("adb", 1)
        data = (remote.encode() * self.size)[: self.size]
        local.write_bytes({"ok": data, "short": data[: self.size - 100], "empty": b""}[act])


class TestStepStatus(unittest.TestCase):
    def test_table(self):
        s = backup.step_status
        self.assertEqual(s(10, 0, 0), "ok")
        self.assertEqual(s(9, 1, 0), "recovered")
        self.assertEqual(s(159, 0, 1), "partial")          # o caso da sessão de 2026-11-27 (159/160)
        self.assertEqual(s(0, 0, 3), "failed")
        self.assertEqual(s(5, 0, 0, partial=1), "partial")
        self.assertEqual(s(0, 0, 0), "failed")              # nada entregue (ex.: só exclusões) nunca é ok


class TestColetaVerificada(Tmp):
    def run_collect(self, script, remotes, **kw):
        b = FakeBackend(script)
        return b, backup.collect_files(b, remotes, "c", base=self.tmp, **kw)

    def manifest(self):
        return json.loads((self.tmp / "c" / "manifest.json").read_text(encoding="utf-8"))

    def test_all_ok(self):
        _, r = self.run_collect({}, ["/system/a.so", "/system/b.so"])
        self.assertEqual((r["status"], r["ok"], r["recovered"], r["failed"]), ("ok", 2, 0, 0))

    def test_queda_e_recuperacao_completa_vira_recovered(self):
        b, r = self.run_collect({"/system/a.so": ["raise", "ok"]}, ["/system/a.so", "/system/b.so"])
        self.assertEqual(r["status"], "recovered")
        it = self.manifest()["items"]["/system/a.so"]
        self.assertEqual((it["status"], it["attempts"]), ("recovered", 2))
        self.assertEqual(list((self.tmp / "c").rglob("*.part")), [])
        v = backup.verify(self.tmp / "c")
        self.assertTrue(v["all_ok"], "recovered é entrega completa e verificada: verify aceita")

    def test_retry_esgotado_nao_sai_ok(self):
        _, r = self.run_collect({"/system/a.so": ["raise"]}, ["/system/a.so", "/system/b.so"], retries=2)
        self.assertEqual((r["status"], r["failed"], r["ok"]), ("partial", 1, 1))
        it = self.manifest()["items"]["/system/a.so"]
        self.assertEqual((it["status"], it["attempts"]), ("failed", 3))
        self.assertEqual(list((self.tmp / "c").rglob("*.part")), [])

    def test_159_de_160_com_falha_de_transferencia(self):
        remotes = [f"/system/lib/f{i}.so" for i in range(160)]
        _, r = self.run_collect({"/system/lib/f77.so": ["timeout"]}, remotes, retries=1)
        self.assertEqual((r["status"], r["ok"], r["failed"]), ("partial", 159, 1))
        self.assertNotEqual(r["status"], "ok")

    def test_tudo_falhou(self):
        _, r = self.run_collect({"/system/a.so": ["raise"]}, ["/system/a.so"], retries=0)
        self.assertEqual(r["status"], "failed")

    def test_tamanho_errado_e_zero(self):
        _, r = self.run_collect({"/system/a.so": ["short"], "/system/z.so": ["empty"]}, ["/system/a.so", "/system/z.so"],
                                retries=1, expected_sizes={"/system/a.so": 400})
        self.assertEqual((r["status"], r["failed"]), ("failed", 2))
        items = self.manifest()["items"]
        self.assertIn("size-mismatch", items["/system/a.so"]["error"])
        self.assertIn("size-zero", items["/system/z.so"]["error"])
        self.assertFalse((self.tmp / "c" / "files" / "system" / "a.so").exists(), "arquivo truncado não pode ficar com cara de coletado")

    def test_tamanho_esperado_certo_passa(self):
        _, r = self.run_collect({}, ["/system/a.so"], expected_sizes={"/system/a.so": 400})
        self.assertEqual(r["status"], "ok")

    def test_recusado_pela_guarda_e_excluded_com_motivo(self):
        _, r = self.run_collect({}, ["/system/a.so", "/data/data/x/secret"])
        self.assertEqual((r["status"], r["denied"]), ("ok", 1))
        self.assertIn("guarda", self.manifest()["excluded"]["/data/data/x/secret"])
        _, r2 = self.run_collect({}, ["/data/data/x/secret"])    # só exclusões: nada entregue => failed
        self.assertEqual(r2["status"], "failed")

    def test_verify_detecta_manifesto_incompleto_e_adulterado(self):
        self.run_collect({}, ["/system/a.so", "/system/b.so"])
        self.assertTrue(backup.verify(self.tmp / "c")["all_ok"])
        (self.tmp / "c" / "files" / "system" / "b.so").write_bytes(b"adulterado")
        v = backup.verify(self.tmp / "c")
        self.assertFalse(v["all_ok"])
        self.assertEqual(v["status"], "PROBLEMAS")


# ------------------------------------------------------------------ B) política de hash / leitura dupla / escopo / recuperação
def sha1(b: bytes) -> str:
    return hashlib.sha1(b).hexdigest()  # noqa: S324


def sha256(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


class TestPoliticaDeBackup(Tmp):
    """Manifestos de partições sintéticos (mesmo formato do scripts/07)."""

    NAMES = ["boot", "env", "misc", "system"]

    def mk(self, policy=POL, algo="sha1sum", simulated=False, origin_ok=True, dr=None, status="ok", skip=(), scope_required=None,
           extra=None):
        d = self.tmp / "p"
        d.mkdir(exist_ok=True)
        items = {}
        for n in self.NAMES:
            if n in skip:
                continue
            data = (n.encode() * 100)[:256]
            (d / f"{n}.img").write_bytes(data)
            it = {"name": n, "status": status, "expected_size": len(data), "size": len(data), "sha256": sha256(data),
                  "remote_algo": algo, "hash_policy": policy}
            if policy == POL:
                it["local_sha1"] = sha1(data)
                it["remote_hash"] = (sha1(data) if origin_ok else "0" * 40) if algo == "sha1sum" else None
            if algo == "sha256sum":
                it["remote_hash"] = sha256(data)
            if dr is not None:
                it["double_read"] = dr
            items[n] = it
        m = {"simulated": simulated, "map_hash": "abc", "items": items,
             "map_partitions": [{"name": n, "size_bytes": 256, "personal": False} for n in self.NAMES],
             "recovery_status": {"status": "não verificado", "note": "x"}}
        if scope_required is not None:
            m["scope"] = {"declared": "lote:small-critical", "required": scope_required}
        m.update(extra or {})
        (d / "manifest.json").write_text(json.dumps(m), encoding="utf-8")
        return d

    def test_padrao_nao_muda_sha1_de_origem_nunca_e_integro(self):
        v = backup.verify(self.mk(policy="default"))
        self.assertEqual(v["status"], "PARCIAL")
        self.assertEqual(v["status_basis"], "default")
        self.assertFalse(v["all_ok"])

    def test_politica_sem_opt_in_continua_parcial(self):
        v = backup.verify(self.mk())
        self.assertEqual(v["status"], "PARCIAL")
        self.assertEqual(v["policy"]["origin_sha1_match"], "4/4")
        self.assertFalse(v["policy"]["accepted"])
        self.assertTrue(all(r["verdict"] == "PARCIAL" for r in v["items"]))

    def test_opt_in_explicito_integro_com_base_registrada(self):
        v = backup.verify(self.mk(), accept_hash_policy=True)
        self.assertEqual(v["status"], "INTEGRO")
        self.assertTrue(v["all_ok"])
        self.assertEqual(v["status_basis"], f"opt-in:{POL}")
        self.assertTrue(v["policy"]["accepted"])
        self.assertEqual(v["recovery_status"]["status"], "não verificado", "recuperação nunca é alegada")

    def test_sha1_de_origem_divergente_reprova_mesmo_com_opt_in(self):
        for acc in (False, True):
            v = backup.verify(self.mk(origin_ok=False), accept_hash_policy=acc)
            self.assertEqual(v["status"], "PROBLEMAS")
            self.assertTrue(all(r["origin_sha1_ok"] is False for r in v["items"]))

    def test_adulteracao_do_arquivo_reprova(self):
        d = self.mk()
        (d / "boot.img").write_bytes(b"\x00" * 256)
        v = backup.verify(d, accept_hash_policy=True)
        self.assertEqual(v["status"], "PROBLEMAS")

    def test_leitura_dupla(self):
        ok = {"done": True, "match": True}
        self.assertEqual(backup.verify(self.mk(dr=ok), accept_hash_policy=True)["status"], "INTEGRO")
        self.assertEqual(backup.verify(self.mk(dr={"done": True, "match": False}), accept_hash_policy=True)["status"], "PROBLEMAS")
        v = backup.verify(self.mk(dr={"done": False, "match": False}), accept_hash_policy=True)
        self.assertEqual(v["status"], "PARCIAL", "leitura dupla pedida e não concluída não promove")
        self.assertEqual(v["policy"]["double_read_mismatch"], 0)

    def test_simulado_usa_consistencia_local_e_nao_finge_origem(self):
        v = backup.verify(self.mk(algo="simulated", simulated=True))
        self.assertTrue(v["simulated"])
        self.assertEqual(v["status"], "INTEGRO")             # simulado: algoritmo 'simulated' aceito, como já era
        d = self.mk(algo="simulated", simulated=True)
        m = json.loads((d / "manifest.json").read_text(encoding="utf-8"))
        m["items"]["env"]["local_sha1"] = "0" * 40
        (d / "manifest.json").write_text(json.dumps(m), encoding="utf-8")
        self.assertEqual(backup.verify(d)["status"], "PROBLEMAS")
        d2 = self.mk(algo="simulated", simulated=False)       # manifesto real com algoritmo simulated nunca é íntegro
        self.assertNotEqual(backup.verify(d2)["status"], "INTEGRO")

    def test_sha256sum_remoto_continua_integro_sem_opt_in(self):
        v = backup.verify(self.mk(policy="default", algo="sha256sum"))
        self.assertEqual(v["status"], "INTEGRO")

    def test_escopo_declarado_separado_da_cobertura_do_mapa(self):
        d = self.mk(policy="default", algo="sha256sum", skip=("system",), scope_required=["boot", "env"])
        v = backup.verify(d)
        self.assertEqual(v["scope_coverage"]["text"], "2/2")
        self.assertEqual(v["coverage"]["text"], "3/4")        # mapa inteiro: system ausente
        self.assertEqual(v["status"], "PARCIAL")
        self.assertIn("system", v["coverage"]["missing_or_not_ok"])

    def test_recuperacao_e_regioes_fora_do_by_name_so_registradas(self):
        regions = [{"dev": "mmcblk0boot0", "size_bytes": 4194304, "boot_like": True, "included": False, "role": "não verificado"}]
        v = backup.verify(self.mk(extra={"regions_outside_by_name": regions}), accept_hash_policy=True)
        self.assertEqual(v["regions_outside_by_name"][0]["dev"], "mmcblk0boot0")
        self.assertFalse(v["regions_outside_by_name"][0]["included"])
        self.assertNotIn("recuper", json.dumps(v["status"]).lower())
        self.assertEqual(v["recovery_status"]["status"], "não verificado")

    def test_recovery_catalog_expoe_politica_e_recuperacao_separadas(self):
        self.mk()
        cat = [{"name": "p", "path": str(self.tmp / "p"), "kind": "partitions", "simulated": False, "items": 4, "bytes": 1024}]
        from unittest import mock
        with mock.patch.object(backup, "catalog", return_value=cat):
            c = recovery.catalog_and_validate()[0]
            txt = recovery.instructions()
        self.assertFalse(c["verified"], "o catálogo usa a verificação padrão: sha1-origin+sha256 não é ÍNTEGRO sem opt-in")
        self.assertEqual(c["hash_policies"], [POL])
        self.assertEqual(c["recovery_status"], "não verificado")
        self.assertIn("recuperação: não verificado", txt)


# ------------------------------------------------------------------ lotes (dados em scripts/lib/backup_batches.json)
class TestLotes(unittest.TestCase):
    PERSONAL = re.compile(r"^(UDISK|userdata|data|cache|frp|private|metadata)(_[ab])?$", re.I)

    def setUp(self):
        self.spec = json.loads((ROOT / "scripts" / "lib" / "backup_batches.json").read_text(encoding="utf-8"))

    def test_lotes_conhecidos_sem_sobreposicao_e_sem_pessoais(self):
        batches = self.spec["batches"]
        self.assertEqual(set(batches), {"small-critical", "system"})
        seen = []
        for b in batches.values():
            self.assertIsInstance(b["double_read"], bool)
            seen += b["partitions"]
        self.assertEqual(len(seen), len(set(seen)), "partição em mais de um lote")
        self.assertFalse([n for n in seen if self.PERSONAL.match(n)], "lote com dados pessoais")
        self.assertEqual(set(batches["small-critical"]["partitions"]),
                         {"boot", "env", "bootloader", "recovery", "misc", "nwdconfig", "nwdprivate", "carconfig", "persistent", "Reserve0"})
        self.assertTrue(batches["small-critical"]["double_read"])
        self.assertFalse(batches["system"]["double_read"])

    def test_alog_fica_sem_lote_decisao_do_arquiteto(self):
        names = [n for b in self.spec["batches"].values() for n in b["partitions"]]
        self.assertNotIn("alog", names)


if __name__ == "__main__":
    unittest.main()
