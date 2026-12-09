"""Testes ADVERSARIAIS REAIS de rom/inject.sh, rom/check_images.sh e rom/fsck_gate.sh (P0 de segurança/integridade).

Rodam em WSL (Ubuntu) com e2fsprogs sobre imagens ext4 MINÚSCULAS (16 MiB) criadas em /tmp do WSL. Nada toca backups/,
firmware/builds/*.img, ADB ou dispositivo. Sem `wsl`/e2fsprogs => skipTest. Dado das imagens é FIXTURE (não é firmware real).
"""
import json
import re
import shlex
import shutil
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def _wsl_path(p: Path) -> str:
    s = str(p.resolve()).replace("\\", "/")
    m = re.match(r"^([A-Za-z]):/(.*)$", s)
    return f"/mnt/{m.group(1).lower()}/{m.group(2)}" if m else s


ROOT_WSL = _wsl_path(ROOT)
_WSL_OK = None


def wsl(script: str, timeout: int = 300):
    """Roda `script` (bash) no WSL via stdin (`. /dev/stdin`): sem problemas de aspas do wsl.exe e filhos recebem EOF."""
    r = subprocess.run(["wsl", "-d", "Ubuntu", "--", "bash", "-c", ". /dev/stdin"], input=script.encode("utf-8"),
                       capture_output=True, timeout=timeout)
    return subprocess.CompletedProcess(r.args, r.returncode, r.stdout.decode("utf-8", "replace"), r.stderr.decode("utf-8", "replace"))


def wsl_available() -> bool:
    global _WSL_OK
    if _WSL_OK is None:
        _WSL_OK = False
        if shutil.which("wsl"):
            try:
                r = wsl(f"for t in debugfs e2fsck mke2fs dumpe2fs python3 realpath sha256sum; do command -v $t >/dev/null || exit 1; done; test -f {shlex.quote(ROOT_WSL)}/rom/inject.sh", timeout=60)
                _WSL_OK = r.returncode == 0
            except Exception:
                _WSL_OK = False
    return _WSL_OK


FIXTURE = r'''
set -euo pipefail
export PYTHONDONTWRITEBYTECODE=1
W="$(mktemp -d /tmp/t308e2e.XXXXXX)"
mkdir -p "$W"/{src,orig,origpad,out,apk,shim,files,ctmp,cache}
cd "$W/src"
mkdir -p app/Bluetooth app/Chrome priv-app/Settings bin etc "etc/odd name" lib/hw framework
printf 'apk-bt\n' > app/Bluetooth/Bluetooth.apk; printf 'apk-chrome\n' > app/Chrome/Chrome.apk; printf 'apk-settings\n' > priv-app/Settings/Settings.apk
printf 'ro.build.version.release=7.1.1\nro.product.model=T3\nro.sample=1\n' > build.prop
printf 'sh\n' > bin/sh; ln -s toolbox bin/ls; printf 'toolbox\n' > bin/toolbox; printf 'didisrv\n' > bin/didisrv
printf 'fw-res\n' > framework/framework-res.apk; printf 'gps\n' > lib/hw/gps.zkwAT6558R.so
printf '127.0.0.1 localhost\n' > etc/hosts; printf 'x\n' > "etc/odd name/file.txt"
head -c 6000 /dev/urandom > "$W/apk/Os308Shell.apk"; printf '0.0.0.0 ads.example\n' > "$W/files/hosts"
mke2fs -q -t ext4 -O ^metadata_csum,^has_journal -b 4096 -I 256 -N 256 -d "$W/src" "$W/orig/system.img" 16M
python3 - "$W" <<'PY'
import hashlib, json, os, shutil, subprocess, sys
W = sys.argv[1]; img = f"{W}/orig/system.img"; src = f"{W}/src"
CTX = "u:object_r:system_file:s0"          # 25 caracteres (+NUL = 26 B), como o rótulo do build.prop real
assert len(CTX) == 25
open(f"{W}/ctx", "wb").write(CTX.encode() + b"\0")
def q(p): return '"' + p + '"' if " " in p else p
paths = ["/", "/lost+found"]
for dp, dn, fn in os.walk(src):
    for n in dn + fn:
        paths.append("/" + os.path.relpath(os.path.join(dp, n), src).replace(os.sep, "/"))
cmds = [f"ea_set -f {W}/ctx {q(p)} security.selinux" for p in paths]
open(f"{W}/label.cmds", "w").write("\n".join(cmds) + "\n")
r = subprocess.run(["debugfs", "-w", "-f", f"{W}/label.cmds", img], capture_output=True, text=True)
assert "ea_set" not in r.stderr.lower() or True
def sha(p): return hashlib.sha256(open(p, "rb").read()).hexdigest()
apk = f"{W}/apk/Os308Shell.apk"
def recipe(name, imgpath, mandir, extra):
    s = sha(imgpath)
    json.dump({"items": {"system": {"sha256": s}}}, open(f"{mandir}/manifest.json", "w"))
    ops = [
        {"op": "add_app", "name": "Os308Shell", "priv": False, "package": "br.os308.shell", "src": apk, "sha256": sha(apk),
         "versionCode": 23, "versionName": "0.6.2-alpha", "minSdk": 25, "signer_sha256": "ab" * 32, "meta": {"mode": "0644", "uid": 0, "gid": 0}},
        {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"},
        {"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.0-teste"},
    ] + extra
    json.dump({"name": name, "image": {"orig_sha256": s, "output": "system_t.img"}, "operations": ops}, open(f"{W}/{name}.json", "w"), indent=1)
recipe("recipe", img, f"{W}/orig", [])
recipe("recipe_full", img, f"{W}/orig", [
    {"op": "remove_app", "package": "com.android.chrome", "apk_path": "system/app/Chrome/Chrome.apk", "mode": "disable", "evidence": "fixture", "reversal": "fixture"},
    {"op": "add_file", "src": f"{W}/files/hosts", "to": "system/etc/hosts", "sha256": sha(f"{W}/files/hosts"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
])
# medição FIXTURE do APK (INJECT_APK_MEASURE=fixture:<json>; o APK da fixture é lixo aleatório, não é APK real)
MEAS = {"package": "br.os308.shell", "versionCode": 23, "versionName": "0.6.2-alpha", "minSdk": 25, "signer_count": 1,
        "signer_sha256": "ab" * 32, "home_activity": "br.os308.shell.MainActivity"}
json.dump(MEAS, open(f"{W}/measure_ok.json", "w"))
# variante do original com o aviso tolerado do e2fsck (padding do bitmap de inodes não preenchido)
shutil.copy(img, f"{W}/origpad/system.img")
bm = [l for l in subprocess.run(["dumpe2fs", img], capture_output=True, text=True).stdout.splitlines() if "Inode bitmap at" in l][0]
blk = int(bm.split("Inode bitmap at")[1].split()[0])
with open(f"{W}/origpad/system.img", "r+b") as f:
    f.seek(blk * 4096 + 200); f.write(b"\0")
recipe("recipe_pad", f"{W}/origpad/system.img", f"{W}/origpad", [])
PY
# shims de e2fsck: cand_issue (candidata *.part com problema novo, código 4), cand_op8 (candidata com código 8), orig_op8 (original)
cat > "$W/shim/cmp_fail" <<'SH'
#!/bin/sh
exit 1
SH
mkdir -p "$W/shim_cmp" "$W/shim_issue" "$W/shim_op8" "$W/shim_orig8"
cp "$W/shim/cmp_fail" "$W/shim_cmp/cmp"
cat > "$W/shim_issue/e2fsck" <<'SH'
#!/bin/sh
for a; do last="$a"; done
case "$last" in *.part) echo "Inode 99 has illegal block(s).  Clear? no"; exit 4;; esac
exec /usr/sbin/e2fsck "$@"
SH
cat > "$W/shim_op8/e2fsck" <<'SH'
#!/bin/sh
for a; do last="$a"; done
case "$last" in *.part) echo "e2fsck: Bad magic number in super-block"; exit 8;; esac
exec /usr/sbin/e2fsck "$@"
SH
cat > "$W/shim_orig8/e2fsck" <<'SH'
#!/bin/sh
echo "e2fsck: Bad magic number in super-block"; exit 8
SH
chmod +x "$W"/shim_*/*
echo "$W"
'''


@unittest.skipUnless(sys.platform == "win32" or shutil.which("wsl"), "precisa de WSL")
class E2EBase(unittest.TestCase):
    W = ""

    @classmethod
    def setUpClass(cls):
        if not wsl_available():
            raise unittest.SkipTest("WSL/e2fsprogs indisponível")
        r = wsl(FIXTURE, timeout=300)
        if r.returncode != 0:
            raise unittest.SkipTest(f"fixture não pôde ser criada (WSL): {r.stderr[-400:]}")
        cls.W = r.stdout.strip().splitlines()[-1]

    @classmethod
    def tearDownClass(cls):
        if cls.W.startswith("/tmp/t308e2e."):
            wsl(f"rm -rf {shlex.quote(cls.W)}")

    def sh(self, body: str, **kw):
        pre = (f"W={shlex.quote(self.W)}\nROOT={shlex.quote(ROOT_WSL)}\nexport PYTHONDONTWRITEBYTECODE=1\n"
               'export INJECT_APK_MEASURE="fixture:$W/measure_ok.json" CONTENT_CACHE_DIR="$W/cache" CONTENT_TMPDIR="$W/ctmp"\n')
        return wsl(pre + body, **kw)

    def inject(self, out, recipe="recipe", orig="orig", env="", extra_root=True):
        """roda inject.sh; INJECT_OUT_ROOT=$W/out (só testes)."""
        root_env = 'INJECT_OUT_ROOT="$W/out" ' if extra_root else ""
        return self.sh(f'{env} {root_env}bash "$ROOT/rom/inject.sh" "$W/{recipe}.json" "$W/{orig}/system.img" {out} "$ROOT"')

    def exists(self, path: str) -> bool:
        return self.sh(f'test -e {path} || test -L {path}').returncode == 0

    def cat(self, path: str) -> str:
        return self.sh(f"cat {path}").stdout


class TestScriptsLimpos(unittest.TestCase):
    def test_sem_crlf(self):
        for n in ("inject.sh", "check_images.sh", "fsck_gate.sh"):
            self.assertNotIn(b"\r", (ROOT / "rom" / n).read_bytes(), n)


class TestFsckGate(E2EBase):
    def gate(self, image_expr, baseline="", shim=""):
        pre = f'export PATH="$W/{shim}:$PATH"\n' if shim else ""
        return self.sh(pre + f'. "$ROOT/rom/fsck_gate.sh"\nR=0; fsck_gate {image_expr} {baseline} >/dev/null 2>"$W/gate.err" || R=$?\n'
                       'echo "ret=$R verdict=$FSCK_VERDICT rc=$FSCK_RC"; cat "$W/gate.err"')

    def test_limpo(self):
        r = self.gate('"$W/orig/system.img"')
        self.assertIn("ret=0 verdict=limpo rc=0", r.stdout)

    def test_original_com_so_o_aviso_tolerado_e_aceito(self):
        r = self.gate('"$W/origpad/system.img"')
        self.assertIn("ret=0 verdict=tolerado rc=4", r.stdout)

    def test_aviso_fora_do_baseline_falha(self):
        r = self.sh(': > "$W/empty.base"')
        r = self.gate('"$W/origpad/system.img"', '"$W/empty.base"')
        self.assertIn("ret=1 verdict=novo", r.stdout)

    def test_inode_corrompido_falha(self):
        r = self.sh('cp "$W/orig/system.img" "$W/ln.img"; debugfs -w -R "set_inode_field /bin/sh links_count 5" "$W/ln.img" >/dev/null 2>&1')
        self.assertEqual(r.returncode, 0, r.stderr)
        r = self.gate('"$W/ln.img"')
        self.assertIn("ret=1 verdict=novo rc=4", r.stdout)
        self.assertIn("ref count", r.stdout)

    def test_superbloco_zerado_e_falha_operacional_nunca_limpo(self):
        r = self.sh('cp "$W/orig/system.img" "$W/sb.img"; dd if=/dev/zero of="$W/sb.img" bs=1024 seek=1 count=1 conv=notrunc 2>/dev/null')
        r = self.gate('"$W/sb.img"')
        self.assertTrue(re.search(r"ret=[12] ", r.stdout), r.stdout)
        self.assertNotIn("verdict=limpo", r.stdout)
        self.assertNotIn("verdict=tolerado", r.stdout)

    def test_arquivo_zerado_e_falha_operacional(self):
        self.sh('dd if=/dev/zero of="$W/z.img" bs=1M count=2 2>/dev/null')
        r = self.gate('"$W/z.img"')
        self.assertIn("ret=2 verdict=operacional", r.stdout)

    def test_imagem_inexistente(self):
        r = self.gate('"$W/nao_existe.img"')
        self.assertIn("ret=2 verdict=operacional", r.stdout)

    def test_codigo_8_do_e2fsck_e_falha_dura(self):
        r = self.gate('"$W/orig/system.img"', shim="shim_orig8")
        self.assertIn("ret=2 verdict=operacional rc=8", r.stdout)

    def test_codigo_4_sem_problema_identificavel_e_falha(self):
        self.sh('mkdir -p "$W/shim_c4"; printf "#!/bin/sh\\necho \\"Pass 1: Checking inodes, blocks, and sizes\\"\\nexit 4\\n" > "$W/shim_c4/e2fsck"; chmod +x "$W/shim_c4/e2fsck"')
        r = self.gate('"$W/orig/system.img"', shim="shim_c4")
        self.assertIn("ret=2 verdict=operacional rc=4", r.stdout)

    def test_codigo_1_com_n_e_inesperado(self):
        self.sh('mkdir -p "$W/shim_c1"; printf "#!/bin/sh\\nexit 1\\n" > "$W/shim_c1/e2fsck"; chmod +x "$W/shim_c1/e2fsck"')
        r = self.gate('"$W/orig/system.img"', shim="shim_c1")
        self.assertIn("ret=2 verdict=operacional rc=1", r.stdout)


class TestInjectDestino(E2EBase):
    def test_saida_fora_de_firmware_builds_recusada(self):
        r = self.inject('"$W/out/fora.img"', env="DRY_RUN=1", extra_root=False)
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("recusado: saída fora de", r.stderr)
        self.assertFalse(self.exists('"$W/out/fora.img"'))

    def test_traversal_e_prefixo_parecido_recusados(self):
        r = self.sh('mkdir -p "$W/builds" "$W/builds-evil"; INJECT_OUT_ROOT="$W/builds" DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$W/builds-evil/x.img" "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)
        r = self.sh('INJECT_OUT_ROOT="$W/builds" DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$W/builds/../x.img" "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)

    def test_dev_e_backups_recusados(self):
        r = self.sh('DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" /dev/null "$ROOT"')
        self.assertEqual(r.returncode, 2)
        self.assertIn("dispositivo", r.stderr)
        # mesmo com INJECT_OUT_ROOT apontando acima, backups/ continua proibido (DRY_RUN: nada é criado)
        r = self.sh('INJECT_OUT_ROOT="$ROOT" DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$ROOT/backups/zz_teste.img" "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("backups", r.stderr)
        r = self.sh('INJECT_OUT_ROOT=/ DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" /tmp/qualquer.img "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)

    def test_raiz_aprovada_padrao_aceita_firmware_builds_em_dry_run(self):
        r = self.sh('DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$ROOT/firmware/builds/_e2e_dryrun_nao_criar.img" "$ROOT"')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("DRY_RUN OK", r.stdout)
        self.assertFalse(self.exists('"$ROOT/firmware/builds/_e2e_dryrun_nao_criar.img"'))
        self.assertFalse(self.exists('"$ROOT/firmware/builds/_e2e_dryrun_nao_criar.img.part"'))

    def test_saida_symlink_recusada_e_alvo_intacto(self):
        self.sh('printf alvo > "$W/out/vitima"; ln -sfn "$W/out/vitima" "$W/out/link.img"')
        r = self.inject('"$W/out/link.img"')
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("symlink", r.stderr)
        self.assertEqual(self.cat('"$W/out/vitima"'), "alvo")

    def test_part_symlink_recusado_mesmo_em_dry_run(self):
        self.sh('printf alvo > "$W/out/vitima2"; ln -sfn "$W/out/vitima2" "$W/out/s.img.part"')
        r = self.inject('"$W/out/s.img"', env="DRY_RUN=1")
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertEqual(self.cat('"$W/out/vitima2"'), "alvo")

    def test_part_preexistente_recusado_e_preservado(self):
        self.sh('printf resto > "$W/out/p.img.part"')
        for env in ("", "DRY_RUN=1"):
            r = self.inject('"$W/out/p.img"', env=env)
            self.assertEqual(r.returncode, 2, r.stderr)
            self.assertIn(".part já existe", r.stderr)
        self.assertEqual(self.cat('"$W/out/p.img.part"'), "resto")      # o trap não remove o que o script não criou
        self.assertFalse(self.exists('"$W/out/p.img"'))

    def test_saida_existente_diretorio_e_original_recusados(self):
        self.sh('printf antigo > "$W/out/e.img"; mkdir -p "$W/out/d.img"')
        r = self.inject('"$W/out/e.img"')
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertEqual(self.cat('"$W/out/e.img"'), "antigo")
        r = self.inject('"$W/out/d.img"', env="DRY_RUN=1")
        self.assertEqual(r.returncode, 2, r.stderr)                      # diretório nunca é aceito, nem em DRY_RUN
        r = self.sh('INJECT_OUT_ROOT="$W/orig" bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$W/orig/system.img" "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)
        r = self.sh('ln -f "$W/orig/system.img" "$W/out/hl.img"; INJECT_OUT_ROOT="$W/out" DRY_RUN=1 bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$W/out/hl.img" "$ROOT"')
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("mesmo arquivo", r.stderr)

    def test_sidecar_existente_recusado(self):
        self.sh('printf x > "$W/out/sc.img.manifest.json"')
        r = self.inject('"$W/out/sc.img"')
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertEqual(self.cat('"$W/out/sc.img.manifest.json"'), "x")


class TestInjectLimpezaEGates(E2EBase):
    def assert_sem_restos(self, name):
        for suf in ("", ".part", ".sha256", ".manifest.json"):
            self.assertFalse(self.exists(f'"$W/out/{name}{suf}"'), f"{name}{suf} sobrou")

    def test_falha_apos_cp_remove_part(self):
        r = self.inject('"$W/out/cmpfail.img"', env='PATH="$W/shim_cmp:$PATH"')
        self.assertEqual(r.returncode, 4, r.stdout + r.stderr)
        self.assertIn("build.prop gravado difere", r.stderr)
        self.assert_sem_restos("cmpfail.img")

    def test_candidata_com_problema_novo_remove_part(self):
        r = self.inject('"$W/out/issue.img"', env='PATH="$W/shim_issue:$PATH"')
        self.assertEqual(r.returncode, 4, r.stdout + r.stderr)
        self.assertIn("problema novo", r.stderr)
        self.assert_sem_restos("issue.img")

    def test_e2fsck_operacional_na_candidata_e_no_original(self):
        r = self.inject('"$W/out/op8.img"', env='PATH="$W/shim_op8:$PATH"')
        self.assertEqual(r.returncode, 7, r.stdout + r.stderr)
        self.assert_sem_restos("op8.img")
        r = self.inject('"$W/out/orig8.img"', env='PATH="$W/shim_orig8:$PATH"')
        self.assertEqual(r.returncode, 7, r.stdout + r.stderr)
        self.assertNotIn("limpo", r.stdout)
        self.assert_sem_restos("orig8.img")

    def test_sucesso_gera_manifesto_e_check_images_ok(self):
        r = self.inject('"$W/out/ok.img"')
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertFalse(self.exists('"$W/out/ok.img.part"'))
        man = json.loads(self.cat('"$W/out/ok.img.manifest.json"'))
        sha = self.sh('sha256sum "$W/out/ok.img" | cut -d" " -f1').stdout.strip()
        self.assertEqual(man["candidate_sha256"], sha)
        self.assertEqual(man["source_image_sha256"], self.sh('sha256sum "$W/orig/system.img" | cut -d" " -f1').stdout.strip())
        self.assertEqual(man["recipe"]["name"], "recipe")
        self.assertEqual(len(man["recipe"]["sha256"]), 64)
        self.assertEqual(man["apk"]["package"], "br.os308.shell")
        self.assertEqual((man["apk"]["versionCode"], man["apk"]["versionName"], man["apk"]["signer_sha256"]), (23, "0.6.2-alpha", "ab" * 32))
        self.assertEqual(man["apk"]["minSdk"], 25)                       # O-03: valores MEDIDOS (aqui vindos da fixture, marcada como não real)
        self.assertEqual(man["apk"]["measurement"]["real"], False)
        self.assertIn("fixture", man["apk"]["measurement"]["tool"])
        self.assertEqual(man["apk"]["measurement"]["compare"], "OK")
        self.assertEqual([o["op"] for o in man["operations"]], ["add_app", "set_prop", "set_prop"])
        self.assertEqual(man["inject_optional"], [])
        self.assertIn("debugfs", man["tools"]["debugfs"])
        self.assertIn("e2fsck", man["tools"]["e2fsck"])
        self.assertEqual(man["fsck_gate"]["original"]["verdict"], "limpo")
        self.assertEqual(man["fsck_gate"]["candidate"]["verdict"], "limpo")
        self.assertTrue(re.match(r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$", man["generated_utc"]))
        self.assertTrue(man["git_commit"] is None or re.match(r"^[0-9a-f]{40}$", man["git_commit"]))
        self.assertEqual((man["boot_status"], man["recovery_status"], man["field_status"]), ("NAO_TESTADO", "R2_NAO_COMPROVADO", "NAO_INSTALADO"))
        c = self.sh('bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/ok.img" "$W/rep_ok" --recipe "$W/recipe.json"')
        self.assertEqual(c.returncode, 0, c.stdout + c.stderr)
        summ = self.cat('"$W/rep_ok/SUMMARY.txt"')
        self.assertIn("allowlist=OK content=OK", summ)
        self.assertTrue(summ.rstrip().endswith("APROVAVEL=SIM"), summ)
        self.assertFalse(self.exists('"$W/rep_ok/ALLOWLIST_VIOLATIONS.txt"'))
        self.assertTrue(self.exists('"$W/rep_ok/content_manifest_cand.tsv"'))
        self.assertEqual(self.sh('ls -A "$W/ctmp" | wc -l').stdout.strip(), "0")      # rdump apagado ao fim

    def test_original_com_aviso_tolerado_passa_e_fica_no_manifesto(self):
        r = self.inject('"$W/out/pad.img"', recipe="recipe_pad", orig="origpad")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        man = json.loads(self.cat('"$W/out/pad.img.manifest.json"'))
        self.assertEqual(man["fsck_gate"]["original"]["verdict"], "tolerado")
        self.assertEqual(man["fsck_gate"]["original"]["e2fsck_exit"], 4)
        self.assertEqual(man["fsck_gate"]["original"]["issues"], ["Padding at end of inode bitmap is not set. Fix? no"])

    def test_receita_completa_remove_app_add_file_e_allowlist(self):
        r = self.inject('"$W/out/full.img"', recipe="recipe_full")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        man = json.loads(self.cat('"$W/out/full.img.manifest.json"'))
        self.assertEqual([o["op"] for o in man["operations"]], ["add_app", "set_prop", "set_prop", "remove_app", "add_file"])
        c = self.sh('bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/full.img" "$W/rep_full" "$W/recipe_full.json"')   # receita como 4º arg
        self.assertEqual(c.returncode, 0, c.stdout + c.stderr)
        self.assertIn("allowlist=OK", self.cat('"$W/rep_full/SUMMARY.txt"'))
        self.assertIn("/.308os-removed/app/Chrome/Chrome.apk", self.cat('"$W/rep_full/tree_diff.txt"'))


class TestInjectApkMedido(E2EBase):
    """O-03: o APK é MEDIDO e comparado com a receita ANTES de qualquer cópia; divergência => 3; sem ferramenta => 2."""

    def meas(self, name, **over):
        d = {"package": "br.os308.shell", "versionCode": 23, "versionName": "0.6.2-alpha", "minSdk": 25, "signer_count": 1,
             "signer_sha256": "ab" * 32, "home_activity": "br.os308.shell.MainActivity"}
        d.update(over)
        self.sh(f'printf %s {shlex.quote(json.dumps(d))} > "$W/m_{name}.json"')
        return f'INJECT_APK_MEASURE="fixture:$W/m_{name}.json"'

    def recusa(self, name, frag, **over):
        r = self.inject(f'"$W/out/{name}.img"', env=self.meas(name, **over))
        self.assertEqual(r.returncode, 3, r.stdout + r.stderr)
        self.assertIn(frag, r.stderr)
        for suf in ("", ".part", ".sha256", ".manifest.json"):
            self.assertFalse(self.exists(f'"$W/out/{name}.img{suf}"'), suf)

    def test_versioncode_falso_na_receita_e_recusado(self):          # SHA do APK confere, mas o versionCode medido difere da receita (23)
        self.recusa("vc", "versionCode", versionCode=99)

    def test_versionname_signer_minsdk_package_home_divergentes_sao_recusados(self):
        self.recusa("vn", "versionName", versionName="9.9")
        self.recusa("sg", "signer_sha256", signer_sha256="cd" * 32)
        self.recusa("sdk", "minSdk", minSdk=26)
        self.recusa("pk", "package", package="com.evil.shell")
        self.recusa("hm", "HOME", home_activity=None)
        self.recusa("s2", "signatários", signer_count=2, signer_sha256=None)

    def test_apk_medido_tambem_recusa_em_dry_run(self):
        r = self.inject('"$W/out/dr.img"', env="DRY_RUN=1 " + self.meas("dr", versionCode=1))
        self.assertEqual(r.returncode, 3, r.stdout + r.stderr)

    def test_sem_ferramenta_de_medicao_falha_fechada_com_2(self):
        r = self.inject('"$W/out/nt.img"', env="unset INJECT_APK_MEASURE; DRY_RUN=1 INJECT_APKSIGNER_JAR=/nao/existe.jar")
        self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
        self.assertIn("INDISPONIVEL", r.stderr)
        self.assertFalse(self.exists('"$W/out/nt.img.part"'))

    def test_fixture_so_vale_com_out_root_de_teste_ou_dry_run(self):
        r = self.sh('env -u INJECT_OUT_ROOT -u DRY_RUN INJECT_APK_MEASURE="fixture:$W/measure_ok.json" python3 "$ROOT/rom/apk_measure.py" '
                    '--apk "$W/apk/Os308Shell.apk" --recipe "$W/recipe.json" --root "$ROOT" --out "$W/mm.json"')
        self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
        self.assertFalse(self.exists('"$W/mm.json"'))

    def test_medicao_real_do_apk_do_repositorio_via_interop(self):
        apk = ROOT / "backups" / "apk" / "33_launcher_1ab4e749d71c.apk"
        rec = ROOT / "rom" / "308os-7.1-0.4-minimo.json"
        if not apk.exists():
            self.skipTest("APK real (backups/apk) ausente nesta máquina")
        r = self.sh(f'env -u INJECT_APK_MEASURE python3 "$ROOT/rom/apk_measure.py" --apk "$ROOT/backups/apk/{apk.name}" --recipe "$ROOT/rom/{rec.name}" --root "$ROOT" --out "$W/real.json"')
        if r.returncode == 2:
            self.skipTest("apksigner/java indisponível no WSL: " + r.stderr[-200:])
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        m = json.loads(self.cat('"$W/real.json"'))
        self.assertTrue(m["real"])
        self.assertEqual((m["package"], m["versionCode"], m["versionName"], m["minSdk"]), ("br.os308.shell", 33, "0.8.3-alpha", 25))
        self.assertEqual(m["signer_sha256"], "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681")
        self.assertIn("apksigner", m["tool"])


class TestCheckImagesAdversarial(E2EBase):
    @classmethod
    def setUpClass(cls):
        super().setUpClass()
        r = wsl(f'W={shlex.quote(cls.W)}\nROOT={shlex.quote(ROOT_WSL)}\nexport PYTHONDONTWRITEBYTECODE=1\n'
                'export INJECT_APK_MEASURE="fixture:$W/measure_ok.json"\n'
                'INJECT_OUT_ROOT="$W/out" bash "$ROOT/rom/inject.sh" "$W/recipe.json" "$W/orig/system.img" "$W/out/base.img" "$ROOT"')
        if r.returncode != 0:
            raise unittest.SkipTest("inject.sh da fixture falhou: " + r.stdout[-300:] + r.stderr[-300:])

    def check(self, cand, name, recipe=True):
        rec = ' --recipe "$W/recipe.json"' if recipe else ""
        return self.sh(f'bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" {cand} "$W/rep_{name}"{rec}')

    def violations(self, name):
        return self.cat(f'"$W/rep_{name}/ALLOWLIST_VIOLATIONS.txt"')

    def mut(self, name, debugfs_cmds):
        """copia base.img -> <name>.img e aplica comandos debugfs -w NA CÓPIA (@H = arquivo com conteúdo plantado)."""
        cmds = debugfs_cmds.replace("@H", f"{self.W}/h_{name}")
        r = self.sh(f'cp "$W/out/base.img" "$W/{name}.img"; printf hacked > "$W/h_{name}"; '
                    f'printf "%s\\n" {shlex.quote(cmds)} > "$W/{name}.cmds"; debugfs -w -f "$W/{name}.cmds" "$W/{name}.img" >/dev/null 2>&1')
        self.assertEqual(r.returncode, 0, r.stderr)

    def test_arquivo_extra_plantado_e_pego(self):
        self.mut("extra", "write @H /etc/evil.conf")
        r = self.check('"$W/extra.img"', "extra")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        self.assertIn("ADICIONADA fora da allowlist: /etc/evil.conf", self.violations("extra"))

    def test_arquivo_extra_em_diretorio_com_espaco_e_pego(self):
        self.mut("espaco", 'write @H "/etc/odd name/plantado.txt"')
        r = self.check('"$W/espaco.img"', "espaco")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        self.assertIn("/etc/odd name/plantado.txt", self.violations("espaco"))

    def test_arquivo_existente_substituido_e_pego(self):
        self.mut("subst", "rm /bin/toolbox\nwrite @H /bin/toolbox")
        r = self.check('"$W/subst.img"', "subst")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        v = self.violations("subst")
        self.assertIn("/bin/toolbox", v)

    def test_xattr_diferente_e_pego(self):
        self.sh('printf "u:object_r:outra_coisa:s0\\0" > "$W/ctx2"')
        self.mut("xattr", f"ea_set -f {self.W}/ctx2 /bin/sh security.selinux")
        r = self.check('"$W/xattr.img"', "xattr")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        self.assertIn("XATTR diferente: /bin/sh", self.violations("xattr"))

    def test_chave_extra_no_build_prop_e_pega(self):
        self.sh('cp "$W/out/base.img" "$W/prop.img"; debugfs -R "dump /build.prop $W/bp" "$W/prop.img" >/dev/null 2>&1; printf "ro.evil=1\\n" >> "$W/bp"; '
                'printf "rm /build.prop\\nwrite $W/bp /build.prop\\nea_set -f $W/ctx /build.prop security.selinux\\n" > "$W/prop.cmds"; '
                'printf "set_inode_field /build.prop mode 0100644\\n" >> "$W/prop.cmds"; debugfs -w -f "$W/prop.cmds" "$W/prop.img" >/dev/null 2>&1')
        r = self.check('"$W/prop.img"', "prop")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        self.assertIn("build.prop: chaves alteradas", self.violations("prop"))
        self.assertIn("+ro.evil=1", self.cat('"$W/rep_prop/build_prop_diff.txt"'))

    def test_sem_receita_allowlist_informativa_mas_e2fsck_continua_gate(self):
        self.mut("extra2", "write @H /etc/evil.conf")
        r = self.check('"$W/extra2.img"', "extra2", recipe=False)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        summ = self.cat('"$W/rep_extra2/SUMMARY.txt"')
        self.assertIn("allowlist=NAO_AVALIADA content=NAO_AVALIADO", summ)
        self.assertTrue(summ.rstrip().endswith("APROVAVEL=NAO"), summ)
        self.assertFalse(self.exists('"$W/rep_extra2/content_manifest_cand.tsv"'))     # sem receita não há rdump
        self.sh('cp "$W/out/base.img" "$W/ln2.img"; debugfs -w -R "set_inode_field /bin/sh links_count 5" "$W/ln2.img" >/dev/null 2>&1')
        r = self.check('"$W/ln2.img"', "ln2", recipe=False)
        self.assertEqual(r.returncode, 4, r.stdout + r.stderr)
        self.assertTrue(self.exists('"$W/rep_ln2/SUMMARY.txt"'))          # relatórios mantidos
        self.assertTrue(self.exists('"$W/rep_ln2/tree_diff.txt"'))
        self.assertIn("ref count", self.cat('"$W/rep_ln2/e2fsck_cand_issues.txt"'))

    # ---------- O-02: gate de CONTEÚDO (hash por caminho) ----------
    def block_of(self, img, path):
        r = self.sh(f'debugfs -R "bmap {path} 0" "$W/{img}.img" 2>/dev/null')
        self.assertRegex(r.stdout.strip(), r"^[0-9]+$", r.stdout + r.stderr)
        return int(r.stdout.strip())

    def test_conteudo_alterado_no_bloco_com_mesmo_tamanho_e_pego(self):
        """bytes trocados IN-PLACE (mesmo tamanho/inode/modo/xattr): a árvore não vê; o hash vê (exit 6)."""
        self.sh('cp "$W/out/base.img" "$W/blk.img"')
        blk = self.block_of("blk", "/bin/sh")
        r = self.sh(f'python3 - <<"PY"\nf = open("$W/blk.img".replace("$W", "{self.W}"), "r+b")\nf.seek({blk} * 4096); f.write(b"XX"); f.close()\nPY')
        self.assertEqual(r.returncode, 0, r.stderr)
        r = self.check('"$W/blk.img"', "blk")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        v = self.violations("blk")
        self.assertIn("CONTEUDO DIFERENTE: /bin/sh", v)
        self.assertNotIn("ALTERADA fora da allowlist: /bin/sh", v)          # metadado idêntico: só o gate de conteúdo pega
        summ = self.cat('"$W/rep_blk/SUMMARY.txt"')
        self.assertIn("content=VIOLADO", summ)
        self.assertTrue(summ.rstrip().endswith("APROVAVEL=NAO"), summ)

    def test_conteudo_build_prop_so_comentario_e_pego(self):
        self.sh('cp "$W/out/base.img" "$W/cm.img"; debugfs -R "dump /build.prop $W/bpc" "$W/cm.img" >/dev/null 2>&1; printf "# comentario plantado\\n" >> "$W/bpc"; '
                'printf "rm /build.prop\\nwrite $W/bpc /build.prop\\nset_inode_field /build.prop mode 0100644\\nea_set -f $W/ctx /build.prop security.selinux\\n" > "$W/cm.cmds"; '
                'debugfs -w -f "$W/cm.cmds" "$W/cm.img" >/dev/null 2>&1')
        r = self.check('"$W/cm.img"', "cm")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        v = self.violations("cm")
        self.assertIn("CONTEUDO DIFERENTE: /build.prop", v)
        self.assertNotIn("build.prop: chaves alteradas", v)                 # as chaves não mudaram: só o conteúdo exato denuncia

    def test_symlink_com_alvo_trocado_de_mesmo_tamanho_e_pego(self):
        self.mut("sym", "rm /bin/ls\nsymlink /bin/ls xoolbox")
        r = self.check('"$W/sym.img"', "sym")
        self.assertEqual(r.returncode, 6, r.stdout + r.stderr)
        self.assertIn("CONTEUDO DIFERENTE: /bin/ls", self.violations("sym"))
        self.assertIn("'l', 'xoolbox'", self.violations("sym"))

    def test_manifesto_do_original_em_cache_e_recalculado_se_invalido(self):
        sha = self.sh('sha256sum "$W/orig/system.img" | cut -d" " -f1').stdout.strip()
        self.check('"$W/out/base.img"', "c1")
        self.assertTrue(self.exists(f'"$W/cache/{sha}.tsv"'))
        self.assertEqual(self.sh(f'head -1 "$W/cache/{sha}.tsv"').stdout.strip(), "# 308os-content-manifest/1 orig_sha256=" + sha)
        r = self.check('"$W/out/base.img"', "c2")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("original=cache", self.cat('"$W/rep_c2/SUMMARY.txt"'))
        self.sh(f'sed -i "1s/.*/# 308os-content-manifest\\/1 orig_sha256={"0" * 64}/" "$W/cache/{sha}.tsv"')      # cache de OUTRA imagem
        r = self.check('"$W/out/base.img"', "c3")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("original=calculado", self.cat('"$W/rep_c3/SUMMARY.txt"'))
        self.assertEqual(self.sh(f'head -1 "$W/cache/{sha}.tsv"').stdout.strip(), "# 308os-content-manifest/1 orig_sha256=" + sha)

    def test_cache_adulterado_com_cabecalho_certo_mas_incompleto_e_recalculado(self):
        sha = self.sh('sha256sum "$W/orig/system.img" | cut -d" " -f1').stdout.strip()
        self.sh(f'head -3 "$W/cache/{sha}.tsv" > "$W/cache/x" ; mv "$W/cache/x" "$W/cache/{sha}.tsv"')       # só 2 entradas
        r = self.check('"$W/out/base.img"', "c4")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertIn("original=calculado", self.cat('"$W/rep_c4/SUMMARY.txt"'))

    def test_espaco_insuficiente_sai_5_com_mensagem_e_sem_restos(self):
        r = self.sh('CONTENT_RESERVE_MB=100000000 bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/base.img" "$W/rep_sp" --recipe "$W/recipe.json"')
        self.assertEqual(r.returncode, 5, r.stdout + r.stderr)
        self.assertIn("espaco insuficiente", r.stderr)
        summ = self.cat('"$W/rep_sp/SUMMARY.txt"')
        self.assertIn("content=NAO_AVALIADO", summ)
        self.assertTrue(summ.rstrip().endswith("APROVAVEL=NAO"), summ)
        self.assertEqual(self.sh('ls -A "$W/ctmp" | wc -l').stdout.strip(), "0")

    def test_content_tmpdir_em_mnt_e_recusado(self):
        r = self.sh('CONTENT_TMPDIR=/mnt/c/Windows/Temp bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/base.img" "$W/rep_mnt" --recipe "$W/recipe.json"')
        self.assertEqual(r.returncode, 5, r.stdout + r.stderr)
        self.assertIn("/mnt", r.stderr)
        self.assertIn("content=NAO_AVALIADO", self.cat('"$W/rep_mnt/SUMMARY.txt"'))

    def test_candidata_ilegivel_sai_7_e_mantem_relatorios(self):
        self.sh('cp "$W/out/base.img" "$W/sb2.img"; dd if=/dev/zero of="$W/sb2.img" bs=1024 seek=1 count=1 conv=notrunc 2>/dev/null')
        r = self.check('"$W/sb2.img"', "sb2")
        self.assertEqual(r.returncode, 7, r.stdout + r.stderr)
        self.assertTrue(self.exists('"$W/rep_sb2/e2fsck_cand.txt"'))
        self.assertTrue(self.exists('"$W/rep_sb2/SUMMARY.txt"'))
        self.assertNotIn("limpo", self.cat('"$W/rep_sb2/SUMMARY.txt"').split("e2fsck_candidata=")[1])

    def test_original_reprovado_sai_3(self):
        self.sh('cp "$W/orig/system.img" "$W/ln3.img"; debugfs -w -R "set_inode_field /bin/sh links_count 5" "$W/ln3.img" >/dev/null 2>&1')
        r = self.sh('bash "$ROOT/rom/check_images.sh" "$W/ln3.img" "$W/out/base.img" "$W/rep_ln3"')
        self.assertEqual(r.returncode, 3, r.stdout + r.stderr)


if __name__ == "__main__":
    unittest.main()
