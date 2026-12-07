"""Compila probes com fontes reais, stubs e fakes; não valida Android/hardware."""
from pathlib import Path
import argparse
import shutil
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument("--repo", required=True, type=Path)
p.add_argument("--java", default=shutil.which("java"))
p.add_argument("--output", type=Path)
a = p.parse_args()
if not a.java:
    p.error("Informe --java com Java 17+ e módulo jdk.compiler disponível.")
root = a.repo.resolve() / "android/app/src/main/java/br/os308/shell"
here = Path(__file__).resolve().parent / "jvm"
groups = [
    ("trips", "br.os308.shell.vehicle.TripAudit", [here / "TripAudit.java"],
     ["core/KeyValueStore.java"] + ["vehicle/" + n + ".java" for n in
      ("Consumption", "TripHistory", "MyTrip", "TripCsv", "TripSummaries")]),
    ("obd", "TimedConnectReview", [here / "TimedConnectReview.java"],
     ["vehicle/" + n + ".java" for n in ("TimedConnect", "ObdCause", "ObdException")]),
    ("aa_audio", "AaReview", [here / "AaReview.java"] + sorted((here / "stubs").rglob("*.java")),
     ["projection/" + n + ".java" for n in ("EmbeddedAaProjection", "BaseProjection", "ProjectionBackend",
      "AaModeController", "AaMode", "AaAutoConnect", "AaUpdateHold", "UsbPhone")] +
     ["vehicle/" + n + ".java" for n in ("CallState", "CallGuard", "MonoClock")] +
     ["media/" + n + ".java" for n in ("CallStateHub", "MediaCommand", "MediaCommandRouter",
      "NwdEqReference", "NwdEqBaseline", "NwdMediaGuard")]),
]
outputs = ["PROVENIENCIA=sintetico; BASE=217f1d7076547bdbd39627090b6eeed24275be79; HARDWARE=false\n"]
with tempfile.TemporaryDirectory(prefix="308os_probe_jvm_") as d:
    for label, main, helper, prod in groups:
        dest = Path(d) / label
        dest.mkdir()
        cmd = [a.java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "8", "-target", "8", "-d", str(dest)]
        cmd += [str(x) for x in helper] + [str(root / x) for x in prod]
        subprocess.run(cmd, check=True, timeout=60)
        r = subprocess.run([a.java, "-cp", str(dest), main], check=True, capture_output=True, text=True, timeout=20)
        outputs.append("\n[" + label + "]\n" + r.stdout)
out = "".join(outputs)
print(out, end="")
if a.output:
    a.output.write_text(out, encoding="utf-8")
