"""Compara as decisões de PreToolUse do RTK e do Context Mode para os mesmos comandos (simulação via stdin)."""
import json, os, subprocess, sys

CM = os.path.expanduser(r"~/.claude/plugins/cache/context-mode/context-mode/2.1.10/hook.mjs")
CWD = r"C:\308OS"
CMDS = [
    "git status", "git diff", "git log --oneline -5", "cat STATUS.md", "sed -n 1,40p STATUS.md",
    "head -20 TASKS.md", "grep -rn def toolkit", "ls -la", "find . -name '*.py'",
    "cd /c/308OS && git log -3", "curl -s https://example.com", "wget -q https://example.com",
    "adb devices", "adb -s 192.168.1.50:5555 shell getprop ro.build.fingerprint",
    "pwsh scripts/run_diagnostics.ps1 -Simulate", "pwsh tests/test_scripts.ps1",
    "python -m unittest discover -s tests", "rtk test python -m unittest discover -s tests",
    "cd android && ./gradlew testEvalDebugUnitTest", "python -m toolkit --simulate",
    "graphify query 'Vehicle API'", "npx skills find android",
]


def run(cmd_line, payload):
    p = subprocess.run(cmd_line, input=json.dumps(payload), capture_output=True, text=True,
                       encoding="utf-8", timeout=30, shell=False)
    return p.returncode, (p.stdout or "").strip()


def summarize(rc, out):
    if not out:
        return f"rc={rc} (passa inalterado)"
    try:
        d = json.loads(out)
    except Exception:
        return f"rc={rc} raw={out[:120]}"
    h = d.get("hookSpecificOutput", d)
    dec = h.get("permissionDecision")
    upd = (h.get("updatedInput") or {}).get("command")
    reason = h.get("permissionDecisionReason") or h.get("additionalContext") or ""
    s = []
    if dec: s.append(f"decision={dec}")
    if upd: s.append(f"rewrite='{upd}'")
    if reason: s.append(f"motivo='{reason[:110]}'")
    return f"rc={rc} " + " ".join(s) if s else f"rc={rc} {out[:120]}"


rows = []
for c in CMDS:
    ev = {"session_id": "compat-test", "hook_event_name": "PreToolUse", "tool_name": "Bash",
          "tool_input": {"command": c, "description": "teste"}, "cwd": CWD,
          "transcript_path": "", "permission_mode": "default"}
    r = summarize(*run(["rtk", "hook", "claude"], ev))
    m = summarize(*run(["node", CM, "--agent", "claude-code"], ev))
    rows.append((c, r, m))
    print(f"\n$ {c}\n  RTK: {r}\n  CM : {m}")
if len(sys.argv) > 1:
    json.dump(rows, open(sys.argv[1], "w", encoding="utf-8"), ensure_ascii=False, indent=1)
