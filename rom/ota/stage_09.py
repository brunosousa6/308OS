#!/usr/bin/env python3
"""Monta a pasta de USB da ROM 0.9 (imagens + 3 pacotes assinados + hashes). OFFLINE: nunca fala com a central.
Espelho do stage_08.py. Recusa variante lab (lab_only/install=false/nome *lab*) e qualquer imagem cuja receita traga replace_system_binary
(sem ADR); a decisão vem de rom/recipe_guard_09.py, a mesma usada por rom/build_09.sh.

  python rom/ota/stage_09.py build  --build-dir firmware/builds/308os-7.1-0.9-compat --out firmware/builds/usb_ROM_09
  python rom/ota/stage_09.py verify --dir <pasta ROM_09>          # relê tudo e compara com SHA256SUMS.txt
  python rom/ota/stage_09.py copy   --dir <pasta ROM_09 no PC> --dest F:\\308OS_STAGING\\ROM_09
  python rom/ota/stage_09.py build  --build-dir firmware/builds/308os-7.1-0.9-nativeexp --out <pasta> --nativeexp-approved rom/rom09_nativeexp_approval.json
      # variante nativeexp (EXPERIMENTO autorizado; ARM_EMULATED; NÃO é prova de campo) -> pasta 308OS_STAGING/ROM_09_NATIVEEXP, USB .../ROM_09_NATIVEEXP;
      # exige provenance com gocsdk_original/new e o gocsdk relido por debugfs de DENTRO da imagem == candidato aprovado; pacote 3 restaura o ORIGINAL (ed8562d8…).
      # O fluxo compat não muda; sem --nativeexp-approved uma receita nativeexp é recusada.

build recusa imagem sem APROVAVEL=SIM, sem <build-dir>/recipe.json aprovada pela guarda 0.9 e sem <build-dir>/provenance.json
(sha da receita e da imagem conferindo, variante compat, gocsdk_xr829 lido por debugfs DENTRO da imagem == original NWD; sem debugfs no ambiente = recusa). copy nunca sobrescreve nem formata: arquivo já existente com hash diferente = erro.
Depois de copy: ejetar, reconectar o pendrive e rodar verify nele (a leitura logo após a cópia pode vir do cache do Windows).
"""
import argparse
import hashlib
import io
import json
import os
import shutil
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
import build_ota  # noqa: E402

sys.path.insert(0, os.path.join(ROOT, "rom"))
import recipe_guard_09  # noqa: E402

read_gocsdk_sha = recipe_guard_09.read_image_file_sha256      # debugfs (somente leitura); testes trocam por patch. Sem debugfs = SystemExit
USB = "/usbhost/308OS_STAGING/ROM_09"
USB_NATIVEEXP = "/usbhost/308OS_STAGING/ROM_09_NATIVEEXP"        # embutido no 308os/config dos zips: pasta distinta da compat
ORIG = "backups/session_20261127_175531/system.img"
ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
ROM04_SHA = "4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc"
ROM05_SHA = "95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c"   # candidata 0.5: congelada, a 0.9 nunca a reaproveita
ROM06_SHA = "e45fd9c1cc381da544473dbc0c762e43f5abebe8ae34b873d5191294ea3ccc86"   # candidata 0.6: congelada, a 0.9 nunca a reaproveita
ROM08_SHA = "96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796"   # candidata 0.8 (instalada em campo): a 0.9 nunca a reaproveita
ROM07_SHA = "92f87f69726c4e31ef93408e3db021145e2bc2ac5884b97b483960335e06849a"   # candidata 0.7 (gerada, nunca copiada para USB): a 0.9 nunca a reaproveita
SIZE = 2147483648
REAL_SIZE = 2147483648      # tamanho real da system.img (nao mockado): so ele sustenta build_real_declared no perfil 1.0
KEYS = "firmware/ota_build_20261209/keys"
RES_KEYS = "firmware/extracted/recovery_audit_20261209/rd/res/keys"
SUMS = "SHA256SUMS.txt"


def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 22), b""):
            h.update(b)
    return h.hexdigest()


def need_openssl():
    if not shutil.which("openssl"):
        git = r"C:\Program Files\Git\usr\bin"
        if os.path.isfile(os.path.join(git, "openssl.exe")):
            os.environ["PATH"] = git + os.pathsep + os.environ["PATH"]
    if not shutil.which("openssl"):
        raise SystemExit("openssl não encontrado")


def _profile_name(a):
    """Nome do perfil vindo dos args; qualquer coisa que nao seja str (ex.: Mock em teste) = perfil 0.9 padrao."""
    p = getattr(a, "profile", None)
    return p if isinstance(p, str) else recipe_guard_09.DEFAULT_PROFILE


def approved_recipe(build_dir, nativeexp_manifest=None, profile=None):
    """Devolve a receita (dict) copiada por rom/build_09.sh em <build_dir>/recipe.json, SÓ se a guarda 0.9 para staging a aceita.
    Sem a cópia, ou com variante lab / replace_system_binary / install=false, levanta SystemExit (nada é montado).
    nativeexp_manifest (--nativeexp-approved): único caminho em que uma receita nativeexp (EXPERIMENTO autorizado) é aceita."""
    p = os.path.join(build_dir, "recipe.json")
    if not os.path.isfile(p):
        raise SystemExit(f"{p} ausente: o build_dir precisa vir de rom/build_09.sh (receita copiada); pacote recusado")
    with open(p, encoding="utf-8") as fh:
        d = json.load(fh)
    p100 = profile not in (None, recipe_guard_09.DEFAULT_PROFILE)
    if nativeexp_manifest is None:
        bad = recipe_guard_09.guard(d, "stage") if not p100 else recipe_guard_09.guard(d, "stage", profile=profile)   # perfil 1.0 recusa este contexto
    else:
        bad = recipe_guard_09.guard(d, "stage_nativeexp", root=ROOT, approval=nativeexp_manifest, profile=None if not p100 else profile)
    if p100:   # imagem 1.0/1.1 nunca leva as flags 0.9 nem as de outro perfil: overlay100 no 1.0.0, overlay110 no 1.1.0
        P = recipe_guard_09.get_profile(profile)
        overlay = f"rom/overlay{P['version'].replace('.', '')}/"
        cai = P["version"] == recipe_guard_09.CAI_PROFILE_VERSION     # ADR-028: unico add_file fora do overlay (a guarda fixa sha e meta)
        bad += [f"perfil {profile}: add_file de flags deve vir de {overlay} (recebido {o.get('src')!r})" for o in d.get("operations", [])
                if o.get("op") == "add_file" and not str(o.get("src", "")).replace("\\", "/").startswith(overlay)
                and not (cai and o.get("to") == recipe_guard_09.CAI_DST and o.get("src") == recipe_guard_09.CAI_SRC)]
    if bad:
        raise SystemExit("receita recusada para staging: " + "; ".join(bad))
    return d


def approved_image(build_dir, nativeexp_manifest=None, profile=None):
    """Devolve (caminho, sha) só se a receita passa na guarda, a imagem passou por rom/build_09.sh e o hash RELIDO agora confere."""
    recipe = approved_recipe(build_dir, nativeexp_manifest, profile)
    s = open(os.path.join(build_dir, "checks", "SUMMARY.txt"), encoding="utf-8").read()
    if "\nAPROVAVEL=SIM" not in "\n" + s or "allowlist=OK" not in s or "content=OK" not in s:
        raise SystemExit("imagem sem APROVAVEL=SIM/allowlist=OK/content=OK: pacote recusado")
    imgs = [f for f in os.listdir(build_dir) if f.endswith(".img")]
    if len(imgs) != 1:
        raise SystemExit(f"esperado 1 .img em {build_dir}: {imgs}")
    p = os.path.join(build_dir, imgs[0])
    # o .sha256 de build_09.sh traz original, APK e imagem: vale só a linha cujo caminho é ESTA imagem (uma linha só = o hash)
    rows = [l.split() for l in open(p + ".sha256", encoding="utf-8").read().splitlines() if l.strip()]
    mine = [r[0] for r in rows if len(r) == 1 or r[-1].replace("\\", "/").endswith("/" + imgs[0]) or r[-1] == imgs[0]]
    if len(mine) != 1:
        raise SystemExit(f"{p}.sha256 sem exatamente uma linha para {imgs[0]}: pacote recusado")
    want = mine[0]
    got = sha(p)
    if got != want or os.path.getsize(p) != SIZE:
        raise SystemExit(f"hash/tamanho da imagem não confere: {got} != {want}")
    if got in (ORIG_SHA, ROM04_SHA, ROM05_SHA, ROM06_SHA, ROM07_SHA, ROM08_SHA):
        raise SystemExit("a imagem é igual à original, à 0.4, à 0.5, à 0.6, à 0.7 ou à 0.8: não é uma ROM 0.9")
    # P1-2: receita amarrada à imagem. provenance.json (gravado por build_09.sh) + binário relido de DENTRO da imagem; sem debugfs = recusa
    if nativeexp_manifest is None:
        bad = recipe_guard_09.verify_provenance(build_dir, recipe, p, got, ROOT, reader=lambda i: read_gocsdk_sha(i))
        if bad:
            raise SystemExit("imagem sem amarração à receita compat aprovada: " + "; ".join(bad))
    else:   # nativeexp: provenance própria (sha original e novo do gocsdk) e binário relido da imagem == candidato aprovado
        bad = recipe_guard_09.verify_provenance_nativeexp(build_dir, recipe, p, got, ROOT, reader=lambda i: read_gocsdk_sha(i), profile=profile)
        if bad:
            raise SystemExit("imagem sem amarração à receita nativeexp aprovada: " + "; ".join(bad))
    return p, got


def check_package(path, mode, img, img_sha, cert, res_keys):
    """Confere o pacote já gravado em disco, sem confiar em quem o gerou. Devolve lista de problemas."""
    raw = open(path, "rb").read()
    bad = []
    e = build_ota.verify_like_recovery(raw, cert, res_keys)
    if e:
        bad.append("assinatura: " + e)
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        if z.testzip():
            bad.append("CRC do zip")
        cfg = dict(ln.split("=", 1) for ln in z.read("308os/config").decode().splitlines())
        want = {"MODE": mode, "IMG": img, "SHA256": img_sha, "SIZE": str(SIZE), "SECTORS": str(SIZE // 512), "MB": str(SIZE // 1048576)}
        if cfg != want:
            bad.append(f"config {cfg} != {want}")
        src = open(os.path.join(HERE, "update-binary.sh"), "rb").read().replace(b"\r\n", b"\n")
        if z.read("META-INF/com/google/android/update-binary") != src:
            bad.append("update-binary difere do repositório")
        extra = set(z.namelist()) - {"META-INF/com/google/android/update-binary", "META-INF/com/google/android/updater-script",
                                     "META-INF/com/android/metadata", "system/build.prop", "308os/config"}
        if extra:
            bad.append(f"entradas extras: {sorted(extra)}")
    # controle negativo: 1 byte trocado (no config, na assinatura e no fim do zip assinado) tem de reprovar
    for pos in (raw.index(b"MODE="), len(raw) - 200, len(raw) // 2):
        m = bytearray(raw)
        m[pos] ^= 1
        try:
            if build_ota.verify_like_recovery(bytes(m), cert, res_keys) is None:
                bad.append(f"mutação no byte {pos} NÃO foi detectada")
        except Exception:  # noqa: BLE001  (assinatura ilegível também é recusa)
            pass
    return bad


def copy_checked(src, dst, want):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    if os.path.exists(dst):
        if sha(dst) != want:
            raise SystemExit(f"{dst} já existe com outro conteúdo: não sobrescrevo")
        return "já existia, confere"
    part = dst + ".part"
    shutil.copyfile(src, part)
    if sha(part) != want:
        os.remove(part)
        raise SystemExit(f"cópia de {src} não confere")
    os.replace(part, dst)
    return "copiado, confere"


def write_sums(d):
    rows = []
    for r, _, fs in os.walk(d):
        for f in sorted(fs):
            rel = os.path.relpath(os.path.join(r, f), d).replace("\\", "/")
            if rel != SUMS:
                rows.append(f"{sha(os.path.join(r, f))}  {rel}")
    with open(os.path.join(d, SUMS), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(sorted(rows, key=lambda x: x.split("  ", 1)[1])) + "\n")


def read_sums(d):
    return [tuple(reversed(ln.split("  ", 1))) for ln in open(os.path.join(d, SUMS), encoding="utf-8").read().splitlines() if ln]


def check_restore_package(path, orig_sha):
    """nativeexp: o pacote 3 PRECISA restaurar o ORIGINAL (config lido do zip já gravado: modo write, sha = system.img original NWD)."""
    with zipfile.ZipFile(path) as z:
        cfg = dict(ln.split("=", 1) for ln in z.read("308os/config").decode().splitlines())
    if cfg.get("MODE") != "write" or cfg.get("SHA256") != orig_sha or not cfg.get("IMG", "").endswith("/ORIGINAL/system_original.img"):
        raise SystemExit(f"{os.path.basename(path)} não restaura o ORIGINAL ({orig_sha[:8]}…): {cfg}")


def build(a):
    need_openssl()
    nx = getattr(a, "nativeexp_approved", None)
    prof = _profile_name(a)
    P = recipe_guard_09.get_profile(prof)
    p100 = prof != recipe_guard_09.DEFAULT_PROFILE
    if p100 and nx is None:
        raise SystemExit(f"perfil {prof}: exige --nativeexp-approved (sem ele nada e montado)")
    recipe = approved_recipe(os.path.join(ROOT, a.build_dir), nx, prof)
    img, img_sha = approved_image(os.path.join(ROOT, a.build_dir), nx, prof)
    orig = os.path.join(ROOT, ORIG)
    if sha(orig) != ORIG_SHA:
        raise SystemExit("system.img original não confere com ed8562d8…: ABORTADO")
    name = os.path.basename(img)
    if p100:   # perfil 1.0.0: pasta propria (nunca toca ROM_09/ROM_09_NATIVEEXP); a.out e sempre um diretorio local explicito
        usb = f"/usbhost/308OS_STAGING/{P['usb_dir']}"
        out = os.path.join(ROOT, a.out, "308OS_STAGING", P["usb_dir"])
        usb_new, usb_orig = f"{usb}/CANDIDATE/{name}", f"{usb}/ORIGINAL/system_original.img"
    elif nx is None:
        out = os.path.join(ROOT, a.out, "308OS_STAGING", "ROM_09")
        usb_new, usb_orig = f"{USB}/CANDIDATE/{name}", f"{USB}/ORIGINAL/system_original.img"
    else:   # nativeexp: pasta e caminho do pendrive DISTINTOS (nunca sobrescreve a pasta compat)
        out = os.path.join(ROOT, a.out, "308OS_STAGING", "ROM_09_NATIVEEXP")
        usb_new, usb_orig = f"{USB_NATIVEEXP}/CANDIDATE/{name}", f"{USB_NATIVEEXP}/ORIGINAL/system_original.img"
    if os.path.exists(out):
        raise SystemExit(f"{out} já existe: use outra pasta")
    copy_checked(img, os.path.join(out, "CANDIDATE", name), img_sha)
    copy_checked(orig, os.path.join(out, "ORIGINAL", "system_original.img"), ORIG_SHA)
    cert, key = os.path.join(ROOT, KEYS, "testkey.x509.pem"), os.path.join(ROOT, KEYS, "testkey.pem")
    res = os.path.join(ROOT, RES_KEYS)
    checks = os.path.join(ROOT, a.build_dir, "checks")
    rom_label = next(o["value"] for o in recipe["operations"] if o.get("op") == "set_prop" and o.get("key") == "ro.308os.rom")
    man = {"rom": rom_label, "estado": "CANDIDATA_OFFLINE — NÃO INSTALAR sem decisão do proprietário", "imagem": name,
           "imagem_sha256": img_sha, "original_sha256": ORIG_SHA, "tamanho": SIZE, "pacotes": []}
    z1, z2 = ("1_TESTE_nao_grava_0.9.zip", "2_INSTALAR_rom_0.9.zip") if nx is None else \
        ("1_TESTE_nao_grava_0.9_nativeexp.zip", "2_INSTALAR_rom_0.9_nativeexp.zip")
    if p100:
        z1, z2 = P["zips"]
    if nx is not None:
        op = next(o for o in recipe["operations"] if o.get("op") == "replace_system_binary")
        man.update({"estado": "CANDIDATA_EXPERIMENTAL_OFFLINE — EXPERIMENTO autorizado pelo proprietário; NÃO é prova de campo; NÃO instalar sem decisão",
                    "variante": "nativeexp", "evidence_class": op["evidence_class"], "hardware_field_proven": False,
                    "gocsdk_original_sha256": op["src_sha256"], "gocsdk_novo_sha256": op["new_sha256"], "aprovacao": op["approval_id"],
                    "aprovacao_manifesto_sha256": op["approval_manifest_sha256"], "retorno": "3_RESTAURAR_original.zip regrava system.img ORIGINAL (ed8562d8…)"})
    if p100:
        real = os.path.getsize(img) == REAL_SIZE        # SIZE pode estar mockado em teste; so uma imagem de 2 GiB reais conta como build real
        man.update({"perfil": prof, "rom_product_version": P["version"], "status": "NOT_RELEASED", "build_real_declared": real, "simulated": not real,
                    "gates_campo": "NOT_RUN", "usb_dir": P["usb_dir"],
                    "estado": f"CANDIDATA_{P['version'].replace('.', '_')}_OFFLINE — NÃO INSTALAR sem decisão do proprietário; gates de campo NOT_RUN"})
    for zname, mode, path, h, prop in (
            (z1, "verify", usb_new, img_sha, "build_prop_cand.txt"),
            (z2, "write", usb_new, img_sha, "build_prop_cand.txt"),
            ("3_RESTAURAR_original.zip", "write", usb_orig, ORIG_SHA, "build_prop_orig.txt")):
        sys.argv = ["build_ota.py", "--name", zname, "--mode", mode, "--img-usb", path, "--sha256", h, "--size", str(SIZE),
                    "--build-prop", os.path.join(checks, prop), "--key", key, "--cert", cert, "--res-keys", res, "--out-dir", out]
        build_ota.main()
        bad = check_package(os.path.join(out, zname), mode, path, h, cert, res)
        if bad:
            raise SystemExit(f"{zname} REPROVADO: {bad}")
        if nx is not None and zname == "3_RESTAURAR_original.zip":
            check_restore_package(os.path.join(out, zname), ORIG_SHA)
        man["pacotes"].append({"nome": zname, "modo": mode, "imagem": path, "sha256": sha(os.path.join(out, zname)), "mutacao_detectada": True})
    with open(os.path.join(out, "MANIFEST_RELEASE.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(man, f, ensure_ascii=False, indent=2)
    for doc in a.doc or []:
        shutil.copyfile(os.path.join(ROOT, doc), os.path.join(out, os.path.basename(doc)))
    write_sums(out)
    print("OK pasta pronta:", out)


def verify(a):
    bad = [rel for rel, h in read_sums(a.dir) if not os.path.isfile(os.path.join(a.dir, rel)) or sha(os.path.join(a.dir, rel)) != h]
    print("DIVERGENTE: " + ", ".join(bad) if bad else f"OK: {len(read_sums(a.dir))} arquivos conferem em {a.dir}")
    return 1 if bad else 0


def check_dest_for_variant(src_dir, dest):
    """nativeexp: os zips levam /usbhost/308OS_STAGING/ROM_09_NATIVEEXP no 308os/config; copiar para outra pasta deixaria os 3 pacotes (inclusive o de
    restauracao) apontando para um caminho inexistente no pendrive. Sem MANIFEST_RELEASE.json de nativeexp nada muda (fluxo compat intacto)."""
    mp = os.path.join(src_dir, "MANIFEST_RELEASE.json")
    if not os.path.isfile(mp):
        return
    try:
        with open(mp, encoding="utf-8") as fh:
            mj = json.load(fh)
            variante, man_perfil = mj.get("variante"), mj.get("perfil")
    except (OSError, ValueError):
        return
    if variante != "nativeexp":
        return
    perfil = man_perfil if isinstance(man_perfil, str) and man_perfil in recipe_guard_09.PROFILES else recipe_guard_09.DEFAULT_PROFILE
    want_dir = "ROM_09_NATIVEEXP" if perfil == recipe_guard_09.DEFAULT_PROFILE else recipe_guard_09.PROFILES[perfil]["usb_dir"]
    d = os.path.normpath(os.path.abspath(dest))
    if os.path.basename(d) != want_dir or os.path.basename(os.path.dirname(d)) != "308OS_STAGING":
        raise SystemExit(f"nativeexp: --dest deve terminar em 308OS_STAGING\\{want_dir} (os pacotes apontam para /usbhost/308OS_STAGING/{want_dir}); recebido: {dest}")


def copy(a):
    if verify(argparse.Namespace(dir=a.dir)):
        return 1
    check_dest_for_variant(a.dir, a.dest)
    rows = read_sums(a.dir)
    drive = os.path.splitdrive(os.path.abspath(a.dest))[0] + os.sep
    if not os.path.isdir(drive):
        raise SystemExit(f"unidade ausente: {drive}")
    need = sum(os.path.getsize(os.path.join(a.dir, r)) for r, _ in rows if not os.path.exists(os.path.join(a.dest, r)))
    if shutil.disk_usage(drive).free < need + (64 << 20):
        raise SystemExit(f"espaço insuficiente em {drive}: preciso de {need >> 20} MiB. Nada foi copiado nem apagado.")
    for rel, h in rows:
        print(rel, copy_checked(os.path.join(a.dir, rel), os.path.join(a.dest, rel), h))
    copy_checked(os.path.join(a.dir, SUMS), os.path.join(a.dest, SUMS), sha(os.path.join(a.dir, SUMS)))
    print("Copiado. Agora ejete, reconecte e rode: python rom/ota/stage_09.py verify --dir", a.dest)
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser()
    s = ap.add_subparsers(dest="cmd", required=True)
    b = s.add_parser("build"); b.add_argument("--build-dir", required=True); b.add_argument("--out", required=True); b.add_argument("--doc", action="append")
    b.add_argument("--profile", default=recipe_guard_09.DEFAULT_PROFILE, choices=sorted(recipe_guard_09.PROFILES), help="perfil de release (padrao 0.9; 1.0 = ROM 1.0.0, exige --nativeexp-approved; use rom/ota/stage_100.py)")
    b.add_argument("--nativeexp-approved", metavar="MANIFESTO", help="variante nativeexp (EXPERIMENTO; ARM_EMULATED): rom/rom09_nativeexp_approval.json")
    v = s.add_parser("verify"); v.add_argument("--dir", required=True)
    c = s.add_parser("copy"); c.add_argument("--dir", required=True); c.add_argument("--dest", required=True)
    a = ap.parse_args(argv)
    return {"build": build, "verify": verify, "copy": copy}[a.cmd](a) or 0


if __name__ == "__main__":
    sys.exit(main())
