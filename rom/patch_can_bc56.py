#!/usr/bin/env python3
"""patch_can_bc56 - patch minimo do CanAllInOne.apk (com.nwd.can.setting) para o codigo 56.

Problema (docs/research/CAN_BC56_PATCH_20261216.md): FD 04 02 20 26 -> codigo interno 56 ->
CarKeyEventManager.handleKeyEvent -> AppStartHelper.startCanApp -> abre com.nwd.can.setting/.ui.MainActivity
e tira o 308OS do topo. O patch faz o ramo 56 retornar sem startActivity quando
Settings.System "308os_bc_keep_shell" == 1 (fail-open: ausente/0 = comportamento original).

Esta ferramenta e OFFLINE e so gera ARTEFATOS no PC. Ela NAO instala, NAO grava em /nwdappconfig,
NAO assina com chave NWD (nao temos). Sem --keystore o APK de saida fica com META-INF ORIGINAL
(assinatura invalida para o dex novo): serve para estudo/emulador, nao para a central.
Stdlib + apktool (tools/bin/apktool.jar) + java. jarsigner so se --keystore for dado.
"""
from __future__ import annotations

import argparse
import difflib
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APKTOOL_JAR = ROOT / "tools" / "bin" / "apktool.jar"
EXPECTED_SHA256 = "351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3"
DEFAULT_INPUT = ROOT / "firmware" / "extracted" / "S212101" / "carconfig" / "app" / ".app" / "CanAllInOne.apk"
TARGET_SMALI = "com/nwd/can/service/impl/manager/CarKeyEventManager.smali"
FLAG_KEY = "308os_bc_keep_shell"

# Ancora: dentro de handleKeyEvent(BBB)V, ramo 'if (b == 56) { if (b3 == 1) startCanApp(ctx); return; }'.
# Grupos: 1 = trecho ate o 'if-ne p3, v0, :LBL' ; 2 = rotulo de saida ; 3 = move do contexto e invoke.
ANCHOR = re.compile(
    r"(?P<head>(?P<c38>[ \t]*const/16 p2, 0x38\n(?:[ \t]*\.line \d+\n|[ \t]*\n)*"
    r"[ \t]*if-ne p1, p2, :\w+\n(?:[ \t]*\.line \d+\n|[ \t]*\n)*"
    r"[ \t]*if-ne p3, v0, (?P<label>:\w+)\n(?:[ \t]*\.line \d+\n|[ \t]*\n)*))"
    r"(?P<body>[ \t]*iget-object p1, p0, Lcom/nwd/can/service/impl/manager/CarKeyEventManager;->mContext:Landroid/content/Context;\n"
    r"(?:[ \t]*\.line \d+\n|[ \t]*\n)*"
    r"[ \t]*invoke-static \{p1\}, Lcom/nwd/can/service/util/AppStartHelper;->startCanApp\(Landroid/content/Context;\)V\n)"
)

GUARD = (
    "    # 308OS: BC56 guard - Settings.System {key} == 1 => nao abre a tela CAN (fail-open)\n"
    "    invoke-virtual {{p1}}, Landroid/content/Context;->getContentResolver()Landroid/content/ContentResolver;\n"
    "    move-result-object p2\n"
    "    const-string v1, \"{key}\"\n"
    "    const/4 v2, 0x0\n"
    "    invoke-static {{p2, v1, v2}}, Landroid/provider/Settings$System;->getInt(Landroid/content/ContentResolver;Ljava/lang/String;I)I\n"
    "    move-result p2\n"
    "    const/4 v1, 0x1\n"
    "    if-eq p2, v1, {label}\n"
)


class PatchError(Exception):
    pass


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def patch_smali_text(text: str, key: str = FLAG_KEY) -> tuple[str, str]:
    """Aplica o patch ao texto smali de CarKeyEventManager. Devolve (novo_texto, diff_unificado)."""
    if f'const-string v1, "{key}"' in text:
        raise PatchError("ja patchado (guard presente)")
    ms = list(ANCHOR.finditer(text))
    if len(ms) != 1:
        raise PatchError(f"ancora do ramo 56 encontrada {len(ms)}x (esperado 1); smali diferente do APK conhecido")
    m = ms[0]
    guard = GUARD.format(key=key, label=m.group("label"))
    # o guard entra antes do iget-object do contexto; p1 ainda e o byte keyCode -> iget precisa vir antes
    body = m.group("body")
    iget_end = body.index("\n") + 1
    iget = body[:iget_end]
    rest = body[iget_end:]
    new = text[: m.start("body")] + iget + guard + rest + text[m.end("body"):]
    diff = "".join(difflib.unified_diff(
        text.splitlines(True), new.splitlines(True), "a/" + TARGET_SMALI, "b/" + TARGET_SMALI, n=3))
    return new, diff


def find_apktool() -> list[str]:
    java = shutil.which("java")
    if not java:
        raise PatchError("java nao encontrado no PATH (apktool.jar exige JDK 17: JAVA_HOME=C:\\Program Files\\Eclipse Adoptium\\jdk-17...)")
    if not APKTOOL_JAR.exists():
        raise PatchError(f"{APKTOOL_JAR} ausente")
    return [java, "-jar", str(APKTOOL_JAR)]


def run(cmd: list[str], cwd: Path | None = None) -> None:
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if r.returncode != 0:
        raise PatchError(f"falhou: {' '.join(cmd[:4])}... rc={r.returncode}\n{(r.stdout + r.stderr)[-1500:]}")


def replace_dex_in_zip(orig: Path, out: Path, dex_name: str, dex_bytes: bytes) -> None:
    """Copia o APK original trocando SO o dex indicado (resto byte-identico em conteudo)."""
    with zipfile.ZipFile(orig) as zin, zipfile.ZipFile(out, "w") as zout:
        for info in zin.infolist():
            data = dex_bytes if info.filename == dex_name else zin.read(info.filename)
            ni = zipfile.ZipInfo(info.filename, info.date_time)
            ni.compress_type = info.compress_type
            ni.external_attr = info.external_attr
            zout.writestr(ni, data)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--input", type=Path, default=DEFAULT_INPUT)
    ap.add_argument("--output", type=Path, default=ROOT / "build" / "can_bc56" / "CanAllInOne.bc56.apk")
    ap.add_argument("--manifest", type=Path, default=None, help="default: <output>.manifest.json")
    ap.add_argument("--flag-key", default=FLAG_KEY)
    ap.add_argument("--keystore", type=Path, default=None, help="opcional: assina com jarsigner (NAO e a chave NWD)")
    ap.add_argument("--key-alias", default=None)
    ap.add_argument("--dry-run", action="store_true", help="so verifica hash, ferramentas e ancora; nao grava saida")
    a = ap.parse_args(argv)

    if not a.input.exists():
        print(f"ERRO: APK de entrada ausente: {a.input} (proprietario, fora do Git)", file=sys.stderr)
        return 2
    sha_in = sha256_file(a.input)
    if sha_in != EXPECTED_SHA256:
        print(f"ERRO: sha256 {sha_in} != esperado {EXPECTED_SHA256}", file=sys.stderr)
        return 3
    try:
        tool = find_apktool()
    except PatchError as e:
        print(f"ERRO: {e}", file=sys.stderr)
        return 4

    manifest = {
        "tool": "rom/patch_can_bc56.py", "input": str(a.input), "sha256_in": sha_in,
        "flag_key": a.flag_key, "dry_run": a.dry_run, "target_smali": TARGET_SMALI,
        "signing": "none (META-INF original, INVALIDO para o dex novo)",
        "install_warning": "NAO instalar na central: sharedUserId=android.uid.system + chave de plataforma NWD ausente; ver docs/research/CAN_BC56_PATCH_20261216.md",
    }
    with tempfile.TemporaryDirectory(prefix="bc56_") as td:
        work = Path(td) / "d"
        run(tool + ["d", "-f", "-r", "-o", str(work), str(a.input)])
        cands = list(work.glob(f"smali*/{TARGET_SMALI}"))
        if len(cands) != 1:
            print(f"ERRO: {TARGET_SMALI} encontrado {len(cands)}x", file=sys.stderr)
            return 5
        smali = cands[0]
        dex_name = "classes.dex" if smali.parent.name == "smali" else smali.relative_to(work).parts[0].replace("smali_", "") + ".dex"
        text = smali.read_text(encoding="utf-8")
        try:
            new, diff = patch_smali_text(text, a.flag_key)
        except PatchError as e:
            print(f"ERRO: {e}", file=sys.stderr)
            return 6
        manifest["smali_diff"] = diff
        manifest["dex"] = dex_name
        if a.dry_run:
            manifest["result"] = "dry-run: ancora unica encontrada, patch aplicavel; nada gravado"
            print(json.dumps({k: v for k, v in manifest.items() if k != "smali_diff"}, indent=2, ensure_ascii=False))
            print(diff)
            return 0
        smali.write_text(new, encoding="utf-8", newline="\n")
        built = Path(td) / "built.apk"
        run(tool + ["b", "-o", str(built), str(work)])
        with zipfile.ZipFile(built) as z:
            dex_bytes = z.read(dex_name)
        a.output.parent.mkdir(parents=True, exist_ok=True)
        replace_dex_in_zip(a.input, a.output, dex_name, dex_bytes)
    if a.keystore:
        js = shutil.which("jarsigner")
        if not js or not a.key_alias:
            print("ERRO: --keystore exige jarsigner no PATH e --key-alias", file=sys.stderr)
            return 7
        run([js, "-keystore", str(a.keystore), "-sigalg", "SHA1withRSA", "-digestalg", "SHA1", str(a.output), a.key_alias])
        manifest["signing"] = f"jarsigner com {a.keystore.name} (NAO e a chave de plataforma NWD)"
    manifest["output"] = str(a.output)
    manifest["sha256_out"] = sha256_file(a.output)
    mp = a.manifest or a.output.with_suffix(a.output.suffix + ".manifest.json")
    mp.write_text(json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"ok: {a.output} sha256={manifest['sha256_out']} manifesto={mp}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
