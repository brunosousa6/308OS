"""Mede economia por comando (RTK) e custo fixo por sessão (Context Mode: schemas MCP + SessionStart)."""
import json, os, subprocess

ROOT = r"C:\308OS"
CMDS = ["git log -10", "cat STATUS.md", "cat docs/NEXT_CONNECTION.md" if os.path.exists(os.path.join(ROOT, "docs", "NEXT_CONNECTION.md")) else "cat NEXT_CONNECTION.md",
        "head -60 TASKS.md", "grep -rn def toolkit", "ls -la toolkit", "find . -name '*.java'", "wc -l toolkit/*.py",
        "python -m unittest discover -s tests"]
BASH = r"C:\Program Files\Git\bin\bash.exe"


def sh(c):
    p = subprocess.run([BASH, "-c", c], cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return p.stdout + p.stderr


tot_raw = tot_new = 0
print(f"{'comando':42} {'bruto':>7} {'hook':>7}  economia")
for c in CMDS:
    rw = subprocess.run(["rtk", "rewrite", c], capture_output=True, text=True)
    new_cmd = rw.stdout.strip() if rw.returncode in (0, 3) and rw.stdout.strip() else c
    if c.startswith("python -m unittest"):
        new_cmd = "rtk test " + c  # uso explícito documentado no CLAUDE.md
    raw, new = len(sh(c).encode()), len(sh(new_cmd).encode())
    tot_raw += raw; tot_new += new
    print(f"{c[:42]:42} {raw:7} {new:7}  {100*(raw-new)/raw if raw else 0:5.1f}%  -> {new_cmd[:40]}")
print(f"{'TOTAL':42} {tot_raw:7} {tot_new:7}  {100*(tot_raw-tot_new)/tot_raw:5.1f}%  (~{(tot_raw-tot_new)//4} tokens poupados)")

# custo fixo do Context Mode: lista de ferramentas MCP
srv = os.path.expanduser(r"~/.claude/plugins/cache/context-mode/context-mode/2.1.10/server.mjs")
msgs = [{"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "medicao", "version": "0"}}},
        {"jsonrpc": "2.0", "method": "notifications/initialized"},
        {"jsonrpc": "2.0", "id": 2, "method": "tools/list"}]
p = subprocess.Popen(["node", srv, "--agent", "claude-code"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, encoding="utf-8")
for m in msgs:
    p.stdin.write(json.dumps(m) + "\n"); p.stdin.flush()
tools = None
for _ in range(50):
    line = p.stdout.readline()
    if not line:
        break
    try:
        d = json.loads(line)
    except Exception:
        continue
    if d.get("id") == 2:
        tools = d["result"]["tools"]; break
p.kill()
if tools:
    b = len(json.dumps(tools).encode())
    print(f"\nContext Mode: {len(tools)} ferramentas MCP, schemas = {b} B (~{b//4} tokens) — "
          "carregados sob demanda se o Claude Code adiar ferramentas MCP (ToolSearch); senão, custo fixo por sessão")
    print("  ", ", ".join(t["name"] for t in tools))
print("SessionStart do Context Mode: 198 B (~50 tokens) por sessão")
