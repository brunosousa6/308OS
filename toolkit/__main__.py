"""308 OS Toolkit — CLI.

  python -m toolkit [--simulate] serve [--port 8308] [--no-browser]
  python -m toolkit [--simulate] device            # identificação
  python -m toolkit [--simulate] inspect [parte]   # partitions|kernel|apps|libraries|security|full
  python -m toolkit apk <arquivo.apk> [--json]     # inspeção estática de APK (NWD RE)
  python -m toolkit fw identify|extract|tree|android|compare <caminho> [outro]
  python -m toolkit backups [verify <nome>]
  python -m toolkit recovery                      # instruções de recuperação (sem flash)
  python -m toolkit recovery lab-check <dir_backup> [--candidate DIR] [--copy DIR ...] [--json]   # R0-R4, SOMENTE LEITURA
  python -m toolkit rom validate|plan|apply <receita.json>
  python -m toolkit vehicle [--count N]
  python -m toolkit --obd-replay simulation/obd/happy_path.txt vehicle   # OBD-II ELM327 via transcrição SIMULADA
  python -m toolkit --obd-host 192.168.0.10 [--obd-port 35000] vehicle   # ELM327 Wi-Fi REAL — NÃO TESTADO EM HARDWARE
"""
from __future__ import annotations

import argparse
import json
import sys
import time
from pathlib import Path

from . import apkinspect, backup, firmware, inspector, recovery, rombuilder
from .device import DeviceManager, make_backend
from .vehicle import SimulatedProvider


def _print(obj) -> None:
    print(json.dumps(obj, indent=2, ensure_ascii=False, default=str))


def main(argv: list[str] | None = None) -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    ap = argparse.ArgumentParser(prog="toolkit", description="308 OS Toolkit")
    ap.add_argument("--simulate", action="store_true", help="usa o dispositivo simulado (fixtures)")
    ap.add_argument("--serial", help="serial ADB / ip:porta")
    ap.add_argument("--obd-replay", metavar="ARQUIVO", help="provider OBD-II (ELM327) lendo transcrição simulada (simulation/obd/*.txt)")
    ap.add_argument("--obd-host", metavar="HOST", help="provider OBD-II (ELM327) via TCP real; NÃO TESTADO EM HARDWARE; só com flag explícita")
    ap.add_argument("--obd-port", type=int, default=35000, help="porta do ELM327 Wi-Fi (padrão 35000)")
    sub = ap.add_subparsers(dest="cmd")
    s = sub.add_parser("serve"); s.add_argument("--port", type=int, default=8308); s.add_argument("--no-browser", action="store_true")
    sub.add_parser("device")
    s = sub.add_parser("inspect"); s.add_argument("part", nargs="?", default="full")
    s = sub.add_parser("apk"); s.add_argument("path"); s.add_argument("--json", action="store_true")
    s = sub.add_parser("nwd-re", help="relatório em lote dos APKs NWD extraídos")
    s.add_argument("apk_dir"); s.add_argument("--out", default=None, help="padrão: diagnostics/nwd_re/<sessão> (ignorado pelo Git)")
    s.add_argument("--jadx", action="store_true", help="decompila com tools/bin/jadx.cmd e varre o código")
    s.add_argument("--timeout", type=float, default=600, help="tempo limite por APK em segundos (jadx e varredura); padrão 600")
    s.add_argument("--resume", action="store_true", help="reaproveita <out>/progress.json: pula APK/etapa já concluída (mesmo sha256)")
    s.add_argument("--only", nargs="+", metavar="APK", help="processa só estes APKs (nome com ou sem .apk)")
    s.add_argument("--session", default=None, help="packages.json (ou pasta da sessão) para cruzar SHA-1/SHA-256; padrão: <apk_dir>/../packages.json")
    s.add_argument("--so-dir", default=None, help="também analisa .so soltos (ex.: vendor_files) sob esta pasta")
    s.add_argument("--no-readelf", action="store_true", help="não usa llvm-readelf (só o parser ELF stdlib)")
    s = sub.add_parser("raise-correlate", help="correlaciona quadros Raise 0x33/0x34/0x35 do logcat com anotações do painel (offline)")
    s.add_argument("logcat", help="logcat bruto (texto) gravado no PC")
    s.add_argument("--annotations", metavar="ARQ", help="CSV/JSON: timestamp,campo,valor,unidade,origem[,nota]")
    s.add_argument("--out", default=None, help="pasta de saída (padrão: diagnostics/raise_correlate/<nome>, ignorada pelo Git)")
    s.add_argument("--offset", type=float, default=0.0, help="segundos somados à hora do painel para alinhar ao relógio da central")
    s.add_argument("--window", type=float, default=15.0, help="janela ± em segundos para casar anotação e quadro (padrão 15)")
    s.add_argument("--year", type=int, default=None, help="ano do log (logcat -v time não traz ano); padrão: o das anotações")
    s.add_argument("--json", action="store_true", help="imprime o JSON sanitizado no stdout")
    s = sub.add_parser("raise-unknown", help="agrupa/conta/correlaciona quadros Raise FD de tipo desconhecido (0x02/0x36/0x38/0x7D...) sem atribuir significado (offline)")
    s.add_argument("logcat", help="logcat bruto (texto) gravado no PC")
    s.add_argument("--events", metavar="ARQ", help="CSV/JSON: timestamp,evento[,nota] (porta, faróis, tela original, abastecimento...)")
    s.add_argument("--out", default=None, help="pasta de saída (padrão: diagnostics/raise_unknown/<nome>, ignorada pelo Git)")
    s.add_argument("--window", type=float, default=5.0, help="janela ± em segundos em torno de cada evento (padrão 5)")
    s.add_argument("--year", type=int, default=None, help="ano do log (logcat -v time não traz ano); padrão: o dos eventos")
    s.add_argument("--json", action="store_true", help="imprime o JSON sanitizado no stdout")
    s = sub.add_parser("nwd-deps", help="grafo de dependências dos apps/serviços NWD (estático, offline)")
    s.add_argument("--jadx-root", action="append", default=[], help="pasta com <pacote>/resources/AndroidManifest.xml + sources (repetível)")
    s.add_argument("--tree", action="append", default=[], help="árvore de app com AndroidManifest.xml + java/ (ex.: android/app/src/main)")
    s.add_argument("--init-rc", action="append", default=[], help="diretório com *.rc")
    s.add_argument("--lib-dir", action="append", default=[], help="diretório com lib*.so da ROM")
    s.add_argument("--known", action="append", default=[], help="nome de pacote extra a procurar nas referências")
    s.add_argument("--out-json", default=None); s.add_argument("--out-md", default=None)
    s = sub.add_parser("rom-profiles", help="perfis de otimização da ROM 7.1 (minimo/conservador/experimental) a partir de evidências (offline; não gera imagem)")
    s.add_argument("--write", action="store_true", help="grava rom/308os-7.1-0.4-*.json, rom/overlay/hosts_308os-0.4 e rom/profiles/rom71_0.4_profiles.json")
    s.add_argument("--shell-apk", default=None, help="APK do Shell (padrão: romprofiles.SHELL_APK_DEFAULT = vc33)")
    s.add_argument("--strict-weak", action="store_true", help="referência de catálogo por essencial também tira o item do conservador")
    s.add_argument("--json", action="store_true", help="relatório JSON no stdout")
    s.add_argument("--md", action="store_true", help="tabela Markdown de itens no stdout")
    s = sub.add_parser("dram-params", help="extrai/compara dram_para do boot0 e do DTB do boot_package (somente leitura, offline)")
    s.add_argument("image", help="imagem com boot0 (eGON.BT0) e/ou TOC1 (ex.: mmcblk0_head_64MiB.img)")
    s.add_argument("--json", action="store_true")
    s = sub.add_parser("fw"); s.add_argument("action", choices=["identify", "extract", "tree", "android", "apks", "compare", "compare-libs", "compare-images"])
    s.add_argument("path"); s.add_argument("other", nargs="?")
    s = sub.add_parser("backups"); s.add_argument("action", nargs="?", default="list"); s.add_argument("name", nargs="?")
    s = sub.add_parser("recovery")
    s.add_argument("action", nargs="?", default="instructions", choices=["instructions", "lab-check"])
    s.add_argument("backup_dir", nargs="?", help="lab-check: pasta do backup (backups/<sessão>)")
    s.add_argument("--candidate", default=None, help="lab-check: pasta da candidata (padrão firmware/builds/308os-7.1-0.2)")
    s.add_argument("--copy", action="append", default=[], metavar="DIR", help="lab-check: cópia adicional do backup (repetível)")
    s.add_argument("--json", action="store_true", help="lab-check: saída JSON")
    s = sub.add_parser("rom"); s.add_argument("action", choices=["validate", "plan", "apply"]); s.add_argument("recipe")
    s = sub.add_parser("vehicle"); s.add_argument("--count", type=int, default=5)
    a = ap.parse_args(argv)
    from .obd_elm import ObdError, make_obd_provider
    try:
        obd = make_obd_provider(a.obd_replay, a.obd_host, a.obd_port)
    except ObdError as ex:
        ap.error(str(ex))
    if obd is not None and a.obd_host:
        print("AVISO: --obd-host abre conexão REAL com um adaptador ELM327; leitura somente (modo 01); NÃO TESTADO EM HARDWARE.", file=sys.stderr)

    if a.cmd in (None, "serve"):
        from .server import serve
        serve(a.simulate, getattr(a, "port", 8308), a.serial, not getattr(a, "no_browser", False), vehicle=obd)
        return 0
    if a.cmd == "device":
        _print(DeviceManager(make_backend(a.simulate, a.serial)).identify())
    elif a.cmd == "inspect":
        b = make_backend(a.simulate, a.serial)
        _print(getattr(inspector, a.part)(b))
    elif a.cmd == "apk":
        r = apkinspect.inspect_apk(a.path)
        print(json.dumps(r, indent=2, ensure_ascii=False) if a.json else apkinspect.format_report(r))
    elif a.cmd == "nwd-re":
        from . import nwdre
        out = a.out or str(nwdre.ROOT / "diagnostics" / "nwd_re" / Path(a.apk_dir).resolve().parent.name)
        r = nwdre.analyze_dir(a.apk_dir, out, a.jadx, timeout=a.timeout, resume=a.resume, only=a.only, session=a.session,
                              so_dir=a.so_dir, use_readelf=not a.no_readelf, log=lambda m: print(m, flush=True))
        print(f"encontrados {r['found']} | processados {r['count']} | completos {r['complete']} | parciais {r['partial']} | falhos {r['failed']}")
        print(f"-> {r['report']}")
        print(f"-> {r['catalog']}")
    elif a.cmd == "nwd-deps":
        from . import nwddeps
        g, rows = nwddeps.run(a.jadx_root, a.tree, a.init_rc, a.lib_dir, a.known)
        sm = nwddeps.summary(g)
        if a.out_json:
            Path(a.out_json).parent.mkdir(parents=True, exist_ok=True)
            Path(a.out_json).write_text(json.dumps(nwddeps.to_json(g, rows), indent=1, ensure_ascii=False), encoding="utf-8")
        if a.out_md:
            Path(a.out_md).parent.mkdir(parents=True, exist_ok=True)
            Path(a.out_md).write_text(nwddeps.to_markdown(g, rows), encoding="utf-8")
        print(f"nós {sm['nodes']} | arestas {sm['edges']} | pacotes {len(rows)}")
    elif a.cmd == "rom-profiles":
        from . import romprofiles
        res = romprofiles.generate(shell_apk=a.shell_apk or romprofiles.SHELL_APK_DEFAULT, strict_weak=a.strict_weak)
        if a.write:
            for f in romprofiles.write_all(res):
                print(f"-> {f}", file=sys.stderr)
        if a.json:
            _print({k: v for k, v in res["report"].items() if k != "hosts_overlay_text"})
        elif a.md:
            print(romprofiles.to_markdown(res["report"]))
        else:
            print(romprofiles.summary_text(res))
    elif a.cmd == "dram-params":
        from .fwlib import dramparams
        an = dramparams.analyze_image(Path(a.image).read_bytes())
        print(json.dumps({**an, "diffs": dramparams.compare(an)}, indent=1) if a.json else dramparams.format_report(an))
    elif a.cmd == "raise-correlate":
        from . import raisecorr
        from .fwlib.pathguard import PathGuardError
        try:
            rep = raisecorr.analyze(a.logcat, a.annotations, a.offset, a.window, a.year)
            paths = raisecorr.write_report(rep, a.out or raisecorr.default_out(a.logcat), a.logcat)
        except (OSError, ValueError, PathGuardError) as ex:
            print(f"raise-correlate: {raisecorr.sanitize(str(ex))}", file=sys.stderr)
            return 2
        if a.json:
            _print(rep)
        else:
            print(("[SIMULADO] " if rep["simulated"] else "") + f"quadros íntegros {rep['quadros']['validos']} {rep['quadros']['por_tipo']} | rejeitados {rep['quadros']['rejeitados'] or 0}")
            for k, c in rep["campos"].items():
                print(f"  {k:22s} {c['grau']:15s} {(c.get('melhor') or {}).get('hipotese', c.get('motivo', ''))}")
        print(f"-> {paths['md']}", file=sys.stderr if a.json else sys.stdout)
        print(f"-> {paths['json']}", file=sys.stderr if a.json else sys.stdout)
    elif a.cmd == "raise-unknown":
        from . import raise_unknown_audit as ru
        from . import raisecorr
        from .fwlib.pathguard import PathGuardError
        try:
            rep = ru.analyze(a.logcat, a.events, a.window, a.year)
            paths = ru.write_report(rep, a.out or ru.default_out(a.logcat), a.logcat)
        except (OSError, ValueError, PathGuardError) as ex:
            print(f"raise-unknown: {raisecorr.sanitize(str(ex))}", file=sys.stderr)
            return 2
        if a.json:
            _print(rep)
        else:
            print(("[SIMULADO] " if rep["simulated"] else "") + f"FD: {rep['estatisticas'].get('envelope_ok', 0)} íntegros | desconhecidos presentes {rep['tipos_desconhecidos_presentes']} (todos não verificados)")
            for k, v in rep["tipos"].items():
                print(f"  {k}  {v['quadros']:5d} quadros  {v['classificacao']}")
        print(f"-> {paths['md']}", file=sys.stderr if a.json else sys.stdout)
        print(f"-> {paths['json']}", file=sys.stderr if a.json else sys.stdout)
    elif a.cmd == "fw":
        fn ={"identify": lambda: firmware.identify(a.path), "extract": lambda: firmware.extract(a.path, a.other),
              "tree": lambda: firmware.tree(a.path), "android": lambda: firmware.android_version(a.path),
              "apks": lambda: firmware.list_apks(a.path), "compare": lambda: firmware.compare_dirs(a.path, a.other),
              "compare-libs": lambda: firmware.compare_libs(a.path, a.other),
              "compare-images": lambda: firmware.compare_images(a.path, a.other)}[a.action]
        _print(fn())
    elif a.cmd == "backups":
        if a.action == "verify":
            r = backup.verify(backup.BACKUPS / a.name)
            _print(r)
            return 0 if r["all_ok"] else 1
        _print(backup.catalog())
    elif a.cmd == "recovery":
        if a.action == "lab-check":
            if not a.backup_dir:
                ap.error("recovery lab-check exige <dir_backup>")
            from . import recovery_lab
            r = recovery_lab.lab_check(a.backup_dir, a.candidate, a.copy)
            print(json.dumps(r, indent=2, ensure_ascii=False) if a.json else recovery_lab.format_text(r))
            return 0 if r["ok"] else 1
        print(recovery.instructions())
    elif a.cmd == "rom":
        rc = rombuilder.Recipe.load(a.recipe)
        _print({"validate": lambda: rombuilder.validate(rc), "plan": lambda: rombuilder.plan(rc),
                "apply": lambda: rombuilder.apply(rc)}[a.action]())
    elif a.cmd == "vehicle":
        if obd is not None:
            try:
                for i in range(a.count):
                    _print(obd.snapshot())
                    if not obd.simulated and i < a.count - 1:
                        time.sleep(1.0)
            finally:
                obd.close()
        else:
            p = SimulatedProvider(t0=time.time() - 60)
            for i in range(a.count):
                _print(p.snapshot(time.time() + i * 5))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
