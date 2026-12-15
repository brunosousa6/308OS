#!/usr/bin/env python3
"""Monta a pasta de USB da ROM 0.9 (imagens + 3 pacotes assinados + hashes). OFFLINE: nunca fala com a central.
Espelho do stage_08.py. Recusa variante lab (lab_only/install=false/nome *lab*) e qualquer imagem cuja receita traga replace_system_binary
(sem ADR); a decisão vem de rom/recipe_guard_09.py, a mesma usada por rom/build_09.sh.

  python rom/ota/stage_09.py build  --build-dir firmware/builds/308os-7.1-0.9-compat --out firmware/builds/usb_ROM_09
  python rom/ota/stage_09.py verify --dir <pasta ROM_09>          # relê tudo e compara com SHA256SUMS.txt
  python rom/ota/stage_09.py copy   --dir <pasta ROM_09 no PC> --dest F:\\308OS_STAGING\\ROM_09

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
ORIG = "backups/session_20261127_175531/system.img"
ORIG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
ROM04_SHA = "4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc"
ROM05_SHA = "95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c"   # candidata 0.5: congelada, a 0.9 nunca a reaproveita
ROM06_SHA = "e45fd9c1cc381da544473dbc0c762e43f5abebe8ae34b873d5191294ea3ccc86"   # candidata 0.6: congelada, a 0.9 nunca a reaproveita
ROM08_SHA = "96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796"   # candidata 0.8 (instalada em campo): a 0.9 nunca a reaproveita
ROM07_SHA = "92f87f69726c4e31ef93408e3db021145e2bc2ac5884b97b483960335e06849a"   # candidata 0.7 (gerada, nunca copiada para USB): a 0.9 nunca a reaproveita
SIZE = 2147483648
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


def approved_recipe(build_dir):
    """Devolve a receita (dict) copiada por rom/build_09.sh em <build_dir>/recipe.json, SÓ se a guarda 0.9 para staging a aceita.
    Sem a cópia, ou com variante lab / replace_system_binary / install=false, levanta SystemExit (nada é montado)."""
    p = os.path.join(build_dir, "recipe.json")
    if not os.path.isfile(p):
        raise SystemExit(f"{p} ausente: o build_dir precisa vir de rom/build_09.sh (receita copiada); pacote recusado")
    with open(p, encoding="utf-8") as fh:
        d = json.load(fh)
    bad = recipe_guard_09.guard(d, "stage")
    if bad:
        raise SystemExit("receita recusada para staging: " + "; ".join(bad))
    return d


def approved_image(build_dir):
    """Devolve (caminho, sha) só se a receita passa na guarda, a imagem passou por rom/build_09.sh e o hash RELIDO agora confere."""
    recipe = approved_recipe(build_dir)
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
    bad = recipe_guard_09.verify_provenance(build_dir, recipe, p, got, ROOT, reader=lambda i: read_gocsdk_sha(i))
    if bad:
        raise SystemExit("imagem sem amarração à receita compat aprovada: " + "; ".join(bad))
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


def build(a):
    need_openssl()
    recipe = approved_recipe(os.path.join(ROOT, a.build_dir))
    img, img_sha = approved_image(os.path.join(ROOT, a.build_dir))
    orig = os.path.join(ROOT, ORIG)
    if sha(orig) != ORIG_SHA:
        raise SystemExit("system.img original não confere com ed8562d8…: ABORTADO")
    out = os.path.join(ROOT, a.out, "308OS_STAGING", "ROM_09")
    if os.path.exists(out):
        raise SystemExit(f"{out} já existe: use outra pasta")
    name = os.path.basename(img)
    usb_new, usb_orig = f"{USB}/CANDIDATE/{name}", f"{USB}/ORIGINAL/system_original.img"
    copy_checked(img, os.path.join(out, "CANDIDATE", name), img_sha)
    copy_checked(orig, os.path.join(out, "ORIGINAL", "system_original.img"), ORIG_SHA)
    cert, key = os.path.join(ROOT, KEYS, "testkey.x509.pem"), os.path.join(ROOT, KEYS, "testkey.pem")
    res = os.path.join(ROOT, RES_KEYS)
    checks = os.path.join(ROOT, a.build_dir, "checks")
    rom_label = next(o["value"] for o in recipe["operations"] if o.get("op") == "set_prop" and o.get("key") == "ro.308os.rom")
    man = {"rom": rom_label, "estado": "CANDIDATA_OFFLINE — NÃO INSTALAR sem decisão do proprietário", "imagem": name,
           "imagem_sha256": img_sha, "original_sha256": ORIG_SHA, "tamanho": SIZE, "pacotes": []}
    for zname, mode, path, h, prop in (
            ("1_TESTE_nao_grava_0.9.zip", "verify", usb_new, img_sha, "build_prop_cand.txt"),
            ("2_INSTALAR_rom_0.9.zip", "write", usb_new, img_sha, "build_prop_cand.txt"),
            ("3_RESTAURAR_original.zip", "write", usb_orig, ORIG_SHA, "build_prop_orig.txt")):
        sys.argv = ["build_ota.py", "--name", zname, "--mode", mode, "--img-usb", path, "--sha256", h, "--size", str(SIZE),
                    "--build-prop", os.path.join(checks, prop), "--key", key, "--cert", cert, "--res-keys", res, "--out-dir", out]
        build_ota.main()
        bad = check_package(os.path.join(out, zname), mode, path, h, cert, res)
        if bad:
            raise SystemExit(f"{zname} REPROVADO: {bad}")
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


def copy(a):
    if verify(argparse.Namespace(dir=a.dir)):
        return 1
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
    v = s.add_parser("verify"); v.add_argument("--dir", required=True)
    c = s.add_parser("copy"); c.add_argument("--dir", required=True); c.add_argument("--dest", required=True)
    a = ap.parse_args(argv)
    return {"build": build, "verify": verify, "copy": copy}[a.cmd](a) or 0


if __name__ == "__main__":
    sys.exit(main())
