"""Resumo determinístico do estado do 308 OS para retomada de sessão (sem IA).
Uso: python .claude/skills/308os-session-recovery/state.py
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")


def sh(*a):
    return subprocess.run(a, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace").stdout.strip()


print("== git")
print(sh("git", "status", "--short") or "(limpo)")
print(sh("git", "log", "--oneline", "-8"))
print("== tarefas abertas / parciais / bloqueadas")
for line in (ROOT / "TASKS.md").read_text(encoding="utf-8").splitlines():
    if re.match(r"^\s*- \[( |~|B)\]", line) or re.match(r"^\|\s*[HE]\d", line):
        print(line.strip())
ho = ROOT / "SESSION_HANDOFF.md"
if ho.exists():
    m = re.search(r"## Próxima ação\s*\n(.+?)(\n## |\Z)", ho.read_text(encoding="utf-8"), re.S)
    print("== próxima ação")
    print(m.group(1).strip() if m else "(ver SESSION_HANDOFF.md)")
