"""Guarda estática da ROM 0.5: o que ela acrescenta ao app só lê. Nenhum envio, escrita de configuração, bind ou processo."""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / "android/app/src/main/java/br/os308/shell"
NOVOS = ["core/RomFeatures.java", "core/RomInfo.java", "screens/RomScreen.java", "vehicle/ObdPipeline.java",
         "vehicle/SystemObserver.java", "vehicle/NwdSystemState.java", "vehicle/CanProfile.java"]
PROIBIDO = re.compile(r"sendBroadcast|sendOrderedBroadcast|startService|bindService|startActivity|\.transact\(|Settings\.\w+\.put|"
                      r"getOutputStream|FileOutputStream|FileWriter|Runtime\.getRuntime|ProcessBuilder|setprop|createRfcomm|createBond|"
                      r"\.insert\(|\.update\(|\.delete\(|/dev/|i2c-")
ESCRITA_NWD = re.compile(r'"com\.nwd\.action\.(ACTION_SET_MUTE|ACTION_REQUEST_SET_SYSTEM_VOLUME)"')
EMITE_TECLA = re.compile(r'new Intent\([^)]*ACTION_KEY_VALUE')


def sem_comentario(s):
    return re.sub(r"//[^\n]*", "", re.sub(r"/\*.*?\*/", "", s, flags=re.S))


class SoLeitura(unittest.TestCase):
    def test_classes_novas_nao_escrevem(self):
        for n in NOVOS:
            with self.subTest(n):
                s = sem_comentario((J / n).read_text(encoding="utf-8"))
                self.assertIsNone(PROIBIDO.search(s), PROIBIDO.search(s))

    def test_app_nao_comanda_volume_mudo_nem_emite_teclas(self):
        # ADR-022 (2026-12-16): unico atuador de volume permitido = Smart Audio (NwdMasterVolumeSink),
        # ligado so com smart_volume_mode != OFF. Qualquer outro arquivo continua proibido.
        atuador = J / "audio" / "NwdMasterVolumeSink.java"
        for f in (ROOT / "android").glob("*/src/main/java/**/*.java"):
            s = sem_comentario(f.read_text(encoding="utf-8"))
            if f.resolve() != atuador.resolve():
                self.assertIsNone(ESCRITA_NWD.search(s), f)
            self.assertIsNone(EMITE_TECLA.search(s), f)

    def test_flags_da_rom_nao_ligam_recurso_travado(self):
        d = json.loads((ROOT / "rom/overlay/308os_rom_features.json").read_text(encoding="utf-8"))
        travados = re.findall(r'^\s+[A-Z0-9_]+\("([a-z0-9_]+)", "[^"]*[:]', (J / "core/RomFeatures.java").read_text(encoding="utf-8"), re.M)
        self.assertEqual(6, len(travados), travados)
        for k in travados:
            self.assertEqual("off", d["features"].get(k), k)

    def test_lista_de_classes_novas_existe(self):
        faltando = [n for n in NOVOS if not (J / n).is_file()]
        self.assertEqual([], faltando, "classe listada como nova da ROM 0.5 não existe no fonte")

    def test_receita_05_exige_vc35(self):
        src = (ROOT / "rom/make_recipe_05.py").read_text(encoding="utf-8")
        m = re.search(r"^MIN_VC = (\d+)", src, re.M)
        self.assertIsNotNone(m)
        self.assertGreaterEqual(int(m.group(1)), 35)

    def test_padroes_detectam_o_que_proibem(self):
        for ruim in ("c.sendBroadcast(i)", "Settings.System.putInt(r,k,1)", "b.transact(1,p,r,0)", 'new File("/dev/ttyS3")'):
            self.assertIsNotNone(PROIBIDO.search(ruim), ruim)


if __name__ == "__main__":
    unittest.main()
