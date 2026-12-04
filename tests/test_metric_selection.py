"""Contrato metric_selection (vehicle-api/vehicle_api.json): coerência interna e paridade dos limiares com o Java
(BoardModel/TripEstimator/Consumption). O contrato antigo (signals/nwd_board/rules) continua intacto."""
import re
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit.vehicle import CONTRACT  # noqa: E402

VEH = ROOT / "android" / "app" / "src" / "main" / "java" / "br" / "os308" / "shell" / "vehicle"


def java_const(file, name):
    txt = (VEH / file).read_text(encoding="utf-8")
    m = re.search(r"\b" + re.escape(name) + r"\s*=\s*([-0-9_.]+)", txt)
    assert m, f"{name} não encontrado em {file}"
    return float(m.group(1).replace("_", ""))


def java_default(key):
    """Valor padrão de VehicleProfile.DEFAULTS.put("key", valor)."""
    txt = (VEH / "VehicleProfile.java").read_text(encoding="utf-8")
    m = re.search(r'DEFAULTS\.put\("' + re.escape(key) + r'",\s*([-0-9_.]+)\)', txt)
    assert m, f"{key} não encontrado em VehicleProfile.java"
    return float(m.group(1).replace("_", ""))


class TestMetricSelection(unittest.TestCase):
    MS = CONTRACT["metric_selection"]

    def test_contrato_antigo_intacto(self):
        self.assertEqual(CONTRACT["access"], "read-only")
        self.assertIn("nwd_board", CONTRACT)
        self.assertEqual(CONTRACT["rules"]["staleness_ms"], 3000)
        self.assertTrue(any(s["id"] == "speed_kmh" for s in CONTRACT["signals"]))

    def test_metricas_apontam_para_sinais_existentes(self):
        ids = {s["id"] for s in CONTRACT["signals"]} | set(CONTRACT["twin"]["extra_signals"])
        self.assertEqual(len(self.MS["metrics"]), 8)
        for m in self.MS["metrics"]:
            self.assertIn(m["signal"], ids, m["id"])
        # consumo em km/L; autonomia sem estimativa
        by = {m["id"]: m for m in self.MS["metrics"]}
        self.assertIsNone(by["range_km"]["estimate"])
        self.assertFalse(by["instant_consumption_kmpl"]["hold"])
        self.assertEqual(self.MS["consumption"]["unit"], "km/L")

    def test_prioridade_e_rotulos(self):
        self.assertEqual(self.MS["priority"][:3], ["can", "obd2", "estimated"])
        self.assertEqual(self.MS["origin_labels"]["simulated"], "SIMULADO")
        self.assertEqual(self.MS["origin_labels"]["estimated"], "Estimado")

    def test_frescor_paridade_com_o_contrato_e_o_java(self):
        fr = self.MS["freshness"]
        self.assertEqual(fr["snapshot_max_age_ms"], CONTRACT["rules"]["staleness_ms"])
        self.assertEqual(fr["can_stale_ms"], CONTRACT["nwd_board"]["stale_ms"])
        self.assertEqual(fr["snapshot_max_age_ms"], java_const("BoardModel.java", "SNAPSHOT_MAX_AGE_MS"))
        self.assertEqual(fr["hold_ms"], java_const("BoardModel.java", "HOLD_MS"))
        self.assertEqual(fr["can_stale_ms"], java_const("NwdCanProvider.java", "STALE_MS"))

    def test_consumo_e_estimativa_paridade_com_o_java(self):
        c, e = self.MS["consumption"], self.MS["estimation"]
        self.assertEqual(c["min_l100"], java_const("Consumption.java", "MIN_L100"))
        self.assertEqual(c["stopped_kmh"], java_const("Consumption.java", "STOPPED_KMH"))
        # AFR e densidade saíram do TripEstimator para o perfil do veículo (a89d6c4): premissa = gasolina A pura
        self.assertEqual(e["afr"], java_default("fuel.gasoline_a.afr"))
        self.assertEqual(e["fuel_density_g_per_l"], java_default("fuel.gasoline_a.density_g_per_l"))
        self.assertEqual(e["min_base_km"], java_const("TripEstimator.java", "MIN_BASE_KM"))
        self.assertEqual(e["max_gap_ms"], java_const("TripEstimator.java", "MAX_GAP_MS"))
        # mesma premissa do provider simulado Java e do Python (maf / 14.7 / 740 * 3600)
        self.assertIn("14.7 / 740", (VEH / "SimulatedVehicleProvider.java").read_text(encoding="utf-8"))
        self.assertIn("14.7 / 740", (ROOT / "toolkit" / "vehicle.py").read_text(encoding="utf-8"))

    def test_regras_declaram_bruto_simulado_e_km_l(self):
        txt = " ".join(self.MS["rules"])
        for needle in ("SIMULADO", "km/L", "bruto", "Estimado", "autonomia"):
            self.assertIn(needle, txt)


if __name__ == "__main__":
    unittest.main()
