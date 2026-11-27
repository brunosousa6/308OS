"""Confere, pelos transcripts locais do Claude Code, qual modelo cada subagente realmente usou.

Fonte de verdade: o campo `model` das mensagens `assistant` em
~/.claude/projects/<projeto>/<sessão>/subagents/agent-*.jsonl (e o `.meta.json` ao lado).
Não confia no que o subagente diz sobre si. Somente leitura; stdlib.

Uso: python tools/agent_models.py [--session <id>] [--json]
"""
import argparse, collections, glob, json, os, sys

EXPECTED = {  # roteamento do CLAUDE.md
    "research-assistant": "haiku", "log-analyzer": "haiku", "test-runner": "haiku",
    "firmware-engineer": "sonnet", "android-developer": "sonnet", "reverse-engineer": "sonnet",
    "toolkit-developer": "sonnet", "code-reviewer": "sonnet",
}


def project_dir(root):
    slug = os.path.abspath(root).replace(":", "-").replace("\\", "-").replace("/", "-")
    return os.path.join(os.path.expanduser("~"), ".claude", "projects", slug)


def scan_jsonl(path):
    models, usage, seen = collections.Counter(), collections.Counter(), set()
    with open(path, encoding="utf-8", errors="replace") as fh:
        for line in fh:
            try:
                d = json.loads(line)
            except ValueError:
                continue
            m = d.get("message")
            if d.get("type") != "assistant" or not isinstance(m, dict) or not m.get("model"):
                continue
            mid = m.get("id") or d.get("requestId") or d.get("uuid")
            if mid in seen:  # uma linha por bloco de conteúdo repete o mesmo usage
                continue
            seen.add(mid)
            if m["model"] == "<synthetic>":
                continue
            models[m["model"]] += 1
            for k, v in (m.get("usage") or {}).items():
                if isinstance(v, int):
                    usage[k] += v
    return models, usage


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=os.path.join(os.path.dirname(__file__), ".."))
    ap.add_argument("--session")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    pdir = project_dir(a.root)
    sessions = [a.session] if a.session else sorted(
        os.path.basename(p) for p in glob.glob(os.path.join(pdir, "*")) if os.path.isdir(os.path.join(p, "subagents")))
    rows, ok = [], True
    for s in sessions:
        main_models, main_usage = scan_jsonl(os.path.join(pdir, s + ".jsonl")) if os.path.exists(os.path.join(pdir, s + ".jsonl")) else ({}, {})
        rows.append({"session": s, "agent": "(sessão principal)", "meta_model": None, "models": dict(main_models),
                     "usage": dict(main_usage), "expected": "opus", "ok": all("opus" in m for m in main_models)})
        for meta in sorted(glob.glob(os.path.join(pdir, s, "subagents", "*.meta.json"))):
            info = json.load(open(meta, encoding="utf-8"))
            models, usage = scan_jsonl(meta.replace(".meta.json", ".jsonl"))
            agent = info.get("agentType", "?")
            exp = EXPECTED.get(agent)
            good = exp is None or (bool(models) and all(exp in m for m in models))
            ok &= good
            rows.append({"session": s, "agent": agent, "meta_model": info.get("model"), "models": dict(models),
                         "usage": dict(usage), "expected": exp, "ok": good})
    if a.json:
        json.dump(rows, sys.stdout, indent=1)
        return 0 if ok else 1
    tot = collections.defaultdict(collections.Counter)
    print(f"{'sessão':10} {'agente':22} {'esperado':8} {'modelo(s) nas respostas':34} {'saída tok':>9}  ok")
    for r in rows:
        out = r["usage"].get("output_tokens", 0)
        for m in r["models"]:
            tot[m]["output_tokens"] += out if len(r["models"]) == 1 else 0
            tot[m]["input_total"] += sum(r["usage"].get(k, 0) for k in ("input_tokens", "cache_read_input_tokens", "cache_creation_input_tokens")) if len(r["models"]) == 1 else 0
        print(f"{r['session'][:8]:10} {r['agent'][:22]:22} {str(r['expected']):8} {', '.join(r['models'])[:34]:34} {out:9}  {'✔' if r['ok'] else '✘'}")
    print("\nDistribuição por modelo (tokens):")
    for m, c in sorted(tot.items()):
        print(f"  {m:24} saída={c['output_tokens']:>8}  entrada(incl. cache)={c['input_total']:>10}")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
