"""Copia um backup do 308 OS para outro destino e verifica cada imagem pelo SHA-256 do manifesto.

Uso: python tools/copy_backup.py <pasta_do_backup> <pasta_destino>
Só leitura na origem. Nunca apaga nada. Recusa destino que já tenha arquivo com o mesmo nome e hash diferente.
Gera no destino: SHA256SUMS (formato sha256sum) e COPY_VERIFY.json.
"""
import hashlib
import json
import os
import shutil
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from toolkit.fwlib import pathguard  # noqa: E402  (guarda única de saída; destino externo: sem restrição de raiz, demais recusas valem)

CHUNK = 4 * 1024 * 1024


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            b = f.read(CHUNK)
            if not b:
                return h.hexdigest()
            h.update(b)


def main(src, dst):
    with open(os.path.join(src, "manifest.json"), encoding="utf-8") as mf:
        manifest = json.load(mf)
    need = sum(os.path.getsize(os.path.join(src, n + ".img")) for n in manifest["items"] if os.path.isfile(os.path.join(src, n + ".img")))
    pathguard.check_output(dst, need_bytes=need, roots=pathguard.ANY_ROOT, input_path=src)
    os.makedirs(dst, exist_ok=True)
    results, sums, ok = [], [], True
    for name, item in sorted(manifest["items"].items()):
        expected = item.get("sha256")
        fname = name + ".img"
        s, d = os.path.join(src, fname), os.path.join(dst, fname)
        if not expected or not os.path.isfile(s):
            results.append({"name": name, "verdict": "SEM_IMAGEM"})
            continue
        if os.path.exists(d) and sha256(d) == expected:
            verdict = "OK (já existia)"
        else:
            if os.path.exists(d):
                results.append({"name": name, "verdict": "CONFLITO: destino com hash diferente; não sobrescrito"})
                ok = False
                continue
            shutil.copyfile(s, d + ".part")
            got = sha256(d + ".part")
            if got != expected:
                results.append({"name": name, "verdict": "FALHA: hash difere", "got": got})
                ok = False
                continue
            os.replace(d + ".part", d)
            verdict = "OK"
        sums.append(f"{expected}  {fname}")
        results.append({"name": name, "size": os.path.getsize(d), "sha256": expected, "verdict": verdict})
        print(f"{name:12s} {verdict}", flush=True)
    for extra in ("manifest.json", "verify.json"):
        shutil.copyfile(os.path.join(src, extra), os.path.join(dst, extra))
    with open(os.path.join(dst, "SHA256SUMS"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(sums) + "\n")
    report = {"source": src, "dest": dst, "checked": time.strftime("%Y-%m-%dT%H:%M:%S"),
              "map_hash": manifest.get("map_hash"), "all_ok": ok, "items": results}
    json.dump(report, open(os.path.join(dst, "COPY_VERIFY.json"), "w", encoding="utf-8"), indent=1, ensure_ascii=False)
    print("RESULTADO:", "ÍNTEGRO" if ok else "COM FALHAS", f"({sum(r['verdict'].startswith('OK') for r in results)}/{len(results)})")
    return 0 if ok else 1


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2]))
