"""ROM 0.9 nativeexp: testes REAIS de rom/inject.sh --nativeexp-approved e rom/check_images.sh em WSL (Ubuntu) com e2fsprogs,
sobre imagem ext4 MINUSCULA (16 MiB) criada em /tmp do WSL. EXPERIMENTO autorizado; ARM_EMULATED; NAO e prova de campo.

A fixture leva o gocsdk_xr829 ORIGINAL real (firmware/extracted, fora do Git; sem ele: skip) em /bin com mode 0755, uid 0, gid 2000 e
security.selinux como no original. Nada toca backups/, firmware/builds/*.img, ADB ou dispositivo. Sem `wsl`/e2fsprogs => skipTest.
"""
import hashlib
import json
import os
import shlex
import sys
import unittest
from pathlib import Path

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(os.path.dirname(HERE), "rom"))
import test_rom_e2e_wsl as E  # noqa: E402
import make_recipe_09 as mr  # noqa: E402
import nativeexp_approval as NX  # noqa: E402

ROOT = Path(HERE).parent
ORIG_BIN = ROOT / "firmware/extracted/S212101/system/bin/gocsdk_xr829"
CAND_BIN = ROOT / NX.CANDIDATE_REL
APPROVAL = ROOT / NX.APPROVAL_REL

NX_FIXTURE = E.FIXTURE.replace(
    "printf 'sh\\n' > bin/sh;",
    f"cp {shlex.quote(E.ROOT_WSL)}/firmware/extracted/S212101/system/bin/gocsdk_xr829 bin/gocsdk_xr829; chmod 755 bin/gocsdk_xr829; printf 'sh\\n' > bin/sh;", 1
).replace(
    'python3 - "$W" <<\'PY\'',
    'debugfs -w -R "set_inode_field /bin/gocsdk_xr829 gid 2000" "$W/orig/system.img" >/dev/null 2>&1\n'
    'debugfs -w -R "set_inode_field /bin/gocsdk_xr829 uid 0" "$W/orig/system.img" >/dev/null 2>&1\n'
    'python3 - "$W" <<\'PY\'', 1)
assert "gocsdk_xr829" in NX_FIXTURE and "set_inode_field /bin/gocsdk_xr829 gid 2000" in NX_FIXTURE

# receita nativeexp sobre a fixture: reaproveita recipe.json (add_app/set_prop) e troca o rotulo + acrescenta a op real
MK_RECIPE = r'''
import json, os
W = os.environ["W"]
r = json.load(open(W + "/recipe.json"))
r["name"] = "308os-7.1-0.9-nativeexp"
for o in r["operations"]:
    if o.get("key") == "ro.308os.rom":
        o["value"] = "7.1-0.9-nativeexp"
r["operations"].append(json.load(open(W + "/nx_op.json")))
json.dump(r, open(W + "/nx_recipe.json", "w"), indent=1)
'''


@unittest.skipUnless(ORIG_BIN.is_file() and CAND_BIN.is_file() and APPROVAL.is_file(), "firmware/candidato/aprovacao ausentes (fora do Git)")
class NativeexpE2E(E.E2EBase):
    @classmethod
    def setUpClass(cls):
        if not E.wsl_available():
            raise unittest.SkipTest("WSL/e2fsprogs indisponivel")
        r = E.wsl(NX_FIXTURE, timeout=300)
        if r.returncode != 0:
            raise unittest.SkipTest(f"fixture nao pode ser criada (WSL): {r.stderr[-400:]}")
        cls.W = r.stdout.strip().splitlines()[-1]
        op = mr._nativeexp_op(NX.APPROVAL_REL)
        r = E.wsl(f"cat > {shlex.quote(cls.W)}/nx_op.json <<'EOF'\n{json.dumps(op)}\nEOF\n"
                  f"W={shlex.quote(cls.W)} python3 - <<'PY'\n{MK_RECIPE}\nPY\n")
        if r.returncode != 0:
            raise unittest.SkipTest(f"receita nativeexp nao pode ser criada: {r.stderr[-400:]}")

    def nx_inject(self, out, extra="", recipe="nx_recipe", env="", flag=True):
        f = f'--nativeexp-approved "{NX.APPROVAL_REL}" ' if flag else ""
        return self.sh(f'cd "$ROOT"; {env} INJECT_OUT_ROOT="$W/out" bash "$ROOT/rom/inject.sh" {f}{extra}"$W/{recipe}.json" '
                       f'"$W/orig/system.img" "$W/out/{out}" "$ROOT"')

    def image_sha(self, img, path="/bin/gocsdk_xr829"):
        r = self.sh(f'debugfs -R "dump {path} $W/_x.bin" "{img}" 2>/dev/null; sha256sum "$W/_x.bin" | cut -d" " -f1; rm -f "$W/_x.bin"')
        return r.stdout.strip()

    # --- positivo ----------------------------------------------------------------------------------------------------
    def test_aplica_somente_na_copia_e_relê_da_imagem(self):
        orig_before = self.image_sha("$W/orig/system.img")
        self.assertEqual(orig_before, NX.BASE_SHA)
        r = self.nx_inject("nx_ok.img")
        self.assertEqual(r.returncode, 0, r.stdout[-800:] + r.stderr[-800:])
        self.assertIn("relido da imagem candidata", r.stdout)
        self.assertEqual(self.image_sha("$W/out/nx_ok.img"), NX.NEW_SHA)
        self.assertEqual(self.image_sha("$W/orig/system.img"), NX.BASE_SHA)           # original intocado
        self.assertTrue(self.exists('"$W/out/nx_ok.img.sha256"'))
        man = json.loads(self.cat('"$W/out/nx_ok.img.manifest.json"'))
        op = [o for o in man["operations"] if o["op"] == "replace_system_binary"][0]
        self.assertEqual((op["src_sha256"], op["new_sha256"], op["read_back_sha256_from_image"]), (NX.BASE_SHA, NX.NEW_SHA, NX.NEW_SHA))
        self.assertEqual((op["evidence_class"], op["hardware_field_proven"]), ("ARM_EMULATED", False))
        # metadados e rotulo preservados
        st_o = self.sh('debugfs -R "stat /bin/gocsdk_xr829" "$W/orig/system.img" 2>/dev/null | grep -E "Mode|User|Size"').stdout.split()
        st_n = self.sh('debugfs -R "stat /bin/gocsdk_xr829" "$W/out/nx_ok.img" 2>/dev/null | grep -E "Mode|User|Size"').stdout.split()
        self.assertEqual(st_o, st_n)
        lab_o = self.sh('debugfs -R "ea_list /bin/gocsdk_xr829" "$W/orig/system.img" 2>/dev/null').stdout
        lab_n = self.sh('debugfs -R "ea_list /bin/gocsdk_xr829" "$W/out/nx_ok.img" 2>/dev/null').stdout
        self.assertEqual(lab_o, lab_n)
        self.assertIn("security.selinux", lab_n)
        # check_images admite SO essa diferenca
        c = self.sh('bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/nx_ok.img" "$W/rep_nx_ok" --recipe "$W/nx_recipe.json"')
        self.assertEqual(c.returncode, 0, c.stdout[-800:] + c.stderr[-800:])
        self.assertIn("APROVAVEL=SIM", c.stdout)

    # --- negativos: habilitacao ---------------------------------------------------------------------------------------
    def test_sem_flag_nunca_aplica_nem_com_variavel_de_ambiente(self):
        for env in ("", "INJECT_ENABLE_REPLACE_BINARY=1"):
            r = self.nx_inject("nx_noflag.img", env=env, flag=False)
            self.assertNotEqual(r.returncode, 0, env)
            self.assertFalse(self.exists('"$W/out/nx_noflag.img"'), env)
            self.assertFalse(self.exists('"$W/out/nx_noflag.img.part"'), env)

    def test_flag_com_outro_manifesto_ou_adulterado_recusa(self):
        # manifesto adulterado (copia com 1 campo trocado) => hash declarado na op diverge e/ou validador reprova
        r = self.sh('cd "$ROOT"; cp rom/rom09_nativeexp_approval.json "$W/appr_bad.json"; sed -i "s/NATIVEEXP-GOC-20261215-01/NATIVEEXP-GOC-20261215-99/" "$W/appr_bad.json"; '
                    'INJECT_OUT_ROOT="$W/out" bash "$ROOT/rom/inject.sh" --nativeexp-approved "$W/appr_bad.json" "$W/nx_recipe.json" '
                    '"$W/orig/system.img" "$W/out/nx_badappr.img" "$ROOT"')
        self.assertNotEqual(r.returncode, 0)
        self.assertFalse(self.exists('"$W/out/nx_badappr.img"'))

    # --- negativos: base e candidato ----------------------------------------------------------------------------------
    def test_base_errada_dentro_da_imagem_recusa_exit_3(self):
        script = (
            'set -e; mkdir -p "$W/badbase"; cp "$W/orig/system.img" "$W/badbase/system.img"\n'
            'debugfs -w -R "rm /bin/gocsdk_xr829" "$W/badbase/system.img" >/dev/null 2>&1\n'
            'printf "binario-diferente" > "$W/badbase/other.bin"\n'
            'debugfs -w -R "write $W/badbase/other.bin /bin/gocsdk_xr829" "$W/badbase/system.img" >/dev/null 2>&1\n'
            'python3 - <<PY\nimport hashlib, json\nW="$W"\n'
            's=hashlib.sha256(open(W+"/badbase/system.img","rb").read()).hexdigest()\n'
            'json.dump({"items":{"system":{"sha256":s}}}, open(W+"/badbase/manifest.json","w"))\n'
            'r=json.load(open(W+"/nx_recipe.json")); r["image"]["orig_sha256"]=s; json.dump(r, open(W+"/badbase/nx_recipe.json","w"))\nPY\n'
            'cd "$ROOT"; INJECT_OUT_ROOT="$W/out" bash "$ROOT/rom/inject.sh" --nativeexp-approved "' + NX.APPROVAL_REL + '" "$W/badbase/nx_recipe.json" '
            '"$W/badbase/system.img" "$W/out/nx_badbase.img" "$ROOT"')
        r = self.sh(script)
        self.assertEqual(r.returncode, 3, r.stdout[-500:] + r.stderr[-500:])
        self.assertIn("difere da base conhecida", r.stderr)
        self.assertFalse(self.exists('"$W/out/nx_badbase.img"'))
        self.assertFalse(self.exists('"$W/out/nx_badbase.img.part"'))

    # --- check_images: so a diferenca esperada ------------------------------------------------------------------------
    def tamper(self, name, cmds):
        cmds = cmds.replace("$W", self.W)                       # debugfs -f nao expande variaveis do shell
        r = self.nx_inject(f"{name}.img")
        self.assertEqual(r.returncode, 0, r.stderr[-400:])
        self.sh(f'cp "$W/out/{name}.img" "$W/out/{name}_t.img"; printf "%s\\n" {shlex.quote(cmds)} | head -c 0; '
                f'debugfs -w -f <(printf "%b" {shlex.quote(cmds)}) "$W/out/{name}_t.img" >/dev/null 2>&1')
        return self.sh(f'bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/{name}_t.img" "$W/rep_{name}" --recipe "$W/nx_recipe.json"')

    def test_check_images_recusa_byte_fora_da_janela_e_outro_arquivo(self):
        # (1) candidato com 1 byte extra alterado FORA da janela (mesmo tamanho/modo/xattr): hash e diff reprovam
        self.sh('python3 - <<PY\nd=bytearray(open("$ROOT/firmware/modified/rom09-nativeexp/gocsdk_xr829","rb").read()); d[0x20000]^=1\n'
                'open("$W/tamper.bin","wb").write(bytes(d))\nPY')
        cmds = ("rm /bin/gocsdk_xr829\\nwrite $W/tamper.bin /bin/gocsdk_xr829\\nset_inode_field /bin/gocsdk_xr829 mode 0100755\\n"
                "set_inode_field /bin/gocsdk_xr829 uid 0\\nset_inode_field /bin/gocsdk_xr829 gid 2000\\n"
                "ea_set -f $W/ctx /bin/gocsdk_xr829 security.selinux\\n")
        r = self.tamper("nx_t1", cmds)
        self.assertEqual(r.returncode, 6, r.stdout[-600:] + r.stderr[-600:])
        self.assertIn("APROVAVEL=NAO", r.stdout)
        viol = self.cat('"$W/rep_nx_t1/ALLOWLIST_VIOLATIONS.txt"')
        self.assertIn("nativeexp /bin/gocsdk_xr829", viol)
        self.assertIn("CONTEUDO DIFERENTE: /bin/gocsdk_xr829", viol)
        # (2) outro arquivo alterado (/bin/sh) alem do esperado
        cmds = "rm /bin/sh\\nwrite $W/tamper.bin /bin/sh\\nset_inode_field /bin/sh mode 0100644\\nea_set -f $W/ctx /bin/sh security.selinux\\n"
        r = self.tamper("nx_t2", cmds)
        self.assertEqual(r.returncode, 6, r.stdout[-600:] + r.stderr[-600:])
        self.assertIn("/bin/sh", self.cat('"$W/rep_nx_t2/ALLOWLIST_VIOLATIONS.txt"'))

    def test_check_images_recusa_troca_do_binario_sem_variante_nativeexp(self):
        """Mesma imagem candidata, mas a receita compat (sem a op) nao admite a troca de /bin/gocsdk_xr829."""
        r = self.nx_inject("nx_t3.img")
        self.assertEqual(r.returncode, 0, r.stderr[-400:])
        r = self.sh('bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/nx_t3.img" "$W/rep_nx_t3" --recipe "$W/recipe.json"')
        self.assertEqual(r.returncode, 6, r.stdout[-600:] + r.stderr[-600:])
        self.assertIn("/bin/gocsdk_xr829", self.cat('"$W/rep_nx_t3/ALLOWLIST_VIOLATIONS.txt"'))


if __name__ == "__main__":
    unittest.main()
