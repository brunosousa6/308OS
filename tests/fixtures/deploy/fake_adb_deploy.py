"""Transporte FALSO de adb para os testes de scripts/14_deploy_apk.ps1. NUNCA fala com rede nem com a central.

Ativado por ADB308_ADB_PATH=<este diretorio>\\fake_adb_deploy.cmd; cenario em FAKE_DEPLOY_SCENARIO (JSON):
  props:    {"ro.product.device": "t3-k2001-nwd"}
  packages: {"br.os308.shell.eval": 32}          versionCode instalado (estado persistido em <cenario>.state.json)
  install:  {"mode": "success" | "success_novc" | "fail", "package": "<pkg>", "new_vc": N, "code": "INSTALL_FAILED_..."}
            success_novc imprime Success mas NAO muda o versionCode (testa a pos-verificacao)
Toda invocacao (argv) e anexada a <cenario>.calls.jsonl, para o teste afirmar exatamente o que o adb recebeu.
"""
import json
import os
import sys

SC = os.environ["FAKE_DEPLOY_SCENARIO"]
scn = json.load(open(SC, encoding="utf-8"))
ST = SC + ".state.json"
state = json.load(open(ST, encoding="utf-8")) if os.path.exists(ST) else {"packages": dict(scn.get("packages", {}))}
argv = sys.argv[1:]
with open(SC + ".calls.jsonl", "a", encoding="utf-8") as f:
    f.write(json.dumps(argv) + "\n")
a = argv[2:] if argv[:1] == ["-s"] else argv
if not a:
    sys.exit(2)
cmd = a[0]
if cmd in ("connect", "disconnect", "start-server", "version"):
    print("ok")
elif cmd == "get-state":
    print("device")
elif cmd == "shell":
    c = " ".join(a[1:])
    t = c.split()
    if t[:1] == ["getprop"] and len(t) == 2:
        print(scn.get("props", {}).get(t[1], ""))
    elif t[:2] == ["dumpsys", "package"] and len(t) == 3:
        vc = state["packages"].get(t[2])
        if vc is not None:
            print("Packages:\n  Package [%s] (fake):\n    versionCode=%d minSdk=25 targetSdk=25\n    versionName=FAKE" % (t[2], vc))
elif cmd == "install":
    ins = scn.get("install", {})
    mode = ins.get("mode", "success")
    if mode == "fail":
        print("Performing Streamed Install")
        sys.stderr.write("adb: failed to install fake.apk: Failure [%s: fake]\n" % ins.get("code", "INSTALL_FAILED_UPDATE_INCOMPATIBLE"))
        json.dump(state, open(ST, "w", encoding="utf-8"))
        sys.exit(1)
    if mode == "success":
        state["packages"][ins["package"]] = ins["new_vc"]
    print("Performing Streamed Install\nSuccess")
else:
    sys.stderr.write("fake_adb_deploy: subcomando nao suportado: %s\n" % cmd)
    json.dump(state, open(ST, "w", encoding="utf-8"))
    sys.exit(2)
json.dump(state, open(ST, "w", encoding="utf-8"))
