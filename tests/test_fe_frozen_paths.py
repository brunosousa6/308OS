"""Congelamento do frontend: caminhos de motor/veículo/áudio/versão não podem mudar desde 3ee5c86."""
import os
import re
import subprocess
import unittest
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
# ATENÇÃO: BASE fixa só vale durante a onda de frontend offline (2026-12). O próximo bump de versão ou a próxima
# correção de veículo (V7) alteram estes caminhos de propósito: nesse momento, mova BASE para o HEAD que fechar a onda
# de frontend ou aposente este teste (registrado em docs/ui/offline-2026-12/DECISOES_UI.md, UD-08).
# movida em 2026-12-15 (ROM 0.9, R09-00): 0.14.8-alpha vc50 no campo. Entre 5a4af52 e 6530044 o único caminho congelado
# alterado foi android/version.properties (bumps vc49 bd4c88e e vc50 186a82f, ambos instalados na central).
BASE = "6530044"
J = "android/app/src/main/java/br/os308/shell/"

DIRETORIOS = ["android/aaengine/", "android/audiodsp/", "android/nwdsim/"]
ARQUIVOS = ["android/version.properties"] + [J + p for p in (
    "audio/AudioEngine.java", "audio/AudioPolicy.java", "media/NwdMediaGuard.java",
    "vehicle/BoardFeed.java", "vehicle/ElmSession.java", "vehicle/MemoryTripRepository.java",
    "vehicle/NwdTripFrame.java", "vehicle/NwdTxGuard.java", "vehicle/ObdGuard.java",
    "vehicle/ObdScheduler.java", "vehicle/RaiseConfidence.java", "vehicle/RaiseTrip.java",
    "vehicle/SqliteTripRepository.java", "vehicle/TripDbSchema.java", "vehicle/TripRepository.java",
    "vehicle/VehicleApi.java", "widget/RaiseNote.java",
    # regras de segurança da apresentação: ré, sobreposição, modo condução, gate do AA, persistência de preferências
    "core/DriveMode.java", "core/OverlayPolicy.java", "core/Prefs.java", "widget/AaModeGate.java")] + [
    "android/app/src/main/AndroidManifest.xml"]
GRADLE = "android/app/build.gradle"
PADRAO_GRADLE = re.compile(r"signingConfig|storeFile|versionCode")


def git(*args):
    return subprocess.run(["git", *args], cwd=RAIZ, capture_output=True, text=True)


class CaminhosCongelados(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if git("cat-file", "-e", BASE + "^{commit}").returncode != 0:
            if os.environ.get("CI"):   # no CI o checkout usa fetch-depth 0: a ausência é falha, não pulo
                raise AssertionError("commit %s ausente no CI: a verificação de congelamento não pode ser pulada" % BASE)
            raise unittest.SkipTest("commit %s ausente (clone raso?): verificação ignorada" % BASE)

    def test_arquivos_existem(self):
        for p in ARQUIVOS:
            self.assertTrue((RAIZ / p).exists(), "caminho congelado não existe mais: " + p)

    def test_caminhos_congelados_sem_alteracao(self):
        r = git("diff", "--name-only", BASE, "--", *ARQUIVOS, *DIRETORIOS)
        self.assertEqual(r.returncode, 0, r.stderr)
        alterados = [l for l in r.stdout.splitlines() if l.strip()]
        self.assertEqual(alterados, [], "Caminhos congelados alterados desde %s: %s" % (BASE, alterados))

    def test_gradle_assinatura_e_versao(self):
        r = git("diff", "-U0", BASE, "--", GRADLE)
        self.assertEqual(r.returncode, 0, r.stderr)
        mudou = [l for l in r.stdout.splitlines()
                 if l[:1] in "+-" and not l.startswith(("+++", "---")) and PADRAO_GRADLE.search(l)]
        self.assertEqual(mudou, [], "Linhas de assinatura/versionCode alteradas em build.gradle: %s" % mudou)


if __name__ == "__main__":
    unittest.main()
