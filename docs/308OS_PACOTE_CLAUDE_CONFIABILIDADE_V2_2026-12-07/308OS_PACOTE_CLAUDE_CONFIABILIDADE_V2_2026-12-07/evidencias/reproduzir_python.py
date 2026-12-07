"""Probes sintéticos somente leitura; exit 0 significa execução, não aceite."""
from pathlib import Path
import argparse
import json
import sys
import tempfile

sys.dont_write_bytecode = True
p = argparse.ArgumentParser(description=__doc__)
p.add_argument("--repo", required=True, type=Path)
p.add_argument("--output", type=Path)
a = p.parse_args()
sys.path.insert(0, str(a.repo.resolve() / "tools"))
import canlat_report as c  # noqa: E402
import obd_goals as g  # noqa: E402
import field_timeline as ft  # noqa: E402

lat = [
    "12-07 08:00:00.000 D/308os.canlat(100): canlat sum "
    "cb_gap=n10/1000/1000/1000 read_gap_t2b=n10/1000/1000/1000",
    "12-07 08:00:00.000 D/308os.canlat(100): canlat sum "
    "t0_t1=n10/1/1/1 t0_t2_slow=n10/800/800/800 t0_t3_slow=n10/900/900/900",
]
result = {
    "proveniencia": "sintetico",
    "base_esperada": "217f1d7076547bdbd39627090b6eeed24275be79",
    "hardware": False,
    "canlat": [c.summarize(*c.parse([line])) for line in lat],
}

fixture = (a.repo / "tests/fixtures/obd_goals_aprovado.txt").read_text(encoding="utf-8")
seen = 0
lines = []
for line in fixture.splitlines():
    if "ATDPN" in line:
        seen += 1
        if seen > 1:
            continue
    lines.append(line)
with tempfile.TemporaryDirectory(prefix="308os_probe_python_") as d:
    f = Path(d) / "synthetic_only_one_protocol.txt"
    f.write_text("\n".join(lines) + "\n", encoding="utf-8")
    r = g.evaluate([f])
    result["obd_only_one_protocol"] = {
        "connections": r["connections"],
        "per_connection_A5": [x["metrics"]["ATDPN_A5"] for x in r["per_connection"]],
        "summary_A5": r["summary"]["ATDPN_A5"],
        "original_simulated_field": r["simulated"],
    }

def event(t, cmd, cls):
    return ft.Event(float(t), "tx", cmd=cmd, cls=cls, detail="synthetic")

events = [event(0, "ATZ", "OTHER"), event(1, "010D", "DATA"), event(2, "010D", "DATA")]
events += [event(t, "010D", "NO_DATA") for t in range(3, 60)]
events += [event(60, "010C", "DATA")]
r = g.evaluate_conn({"start": 0.0, "tx": events, "reinits": 0})
result["obd_terminal_loss"] = {
    "window_s": 60, "valid_010D_at_s": [1, 2],
    "reported_rate_010D": r["metrics"]["rate_010D"],
}
events = [event(0, "ATZ", "OTHER")]
events += [event(t, "010C", "DATA") for t in range(1, 60)]
events += [event(60, "0105", "DATA")]
r = g.evaluate_conn({"start": 0.0, "tx": events, "reinits": 0})
result["obd_late_first_0105"] = {
    "window_s": 60, "first_0105_at_s": 60,
    "reported_gap_0105": r["metrics"]["gap_0105"],
}
out = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
print(out, end="")
if a.output:
    a.output.write_text(out, encoding="utf-8")
