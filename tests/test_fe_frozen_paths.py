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
# movida em 2026-12-15 (ROM 0.9 NATIVEEXP): NwdMediaGuard tx 7 somente leitura (ADR-020) + bump 0.16.0-alpha vc52 (d3d6169) (UD-08m).
# movida em 2026-12-15 (vc53): BoardFeed/BoardModel alimentam a calibração da Trip A (T08a) + fix volante AA/A2DP (3458efa) (UD-08n).
# movida em 2026-12-16 (vc103): REV03 via OpenCode (C19 NwdTripFrame 0x33) + bump vc103 (59ffe51).
# movida em 2026-12-15 (vc54): NwdCarInfoParser/NwdCanBinderLink aceitam o CarInfo do CanAllInOne v26.10.30A (d190daa) (UD-08o).
# movida em 2026-12-16 (ROM 1.0.0): AIDL do aaengine só por acréscimo (T04, cb85ce1) + ligações BlackBox/SmartVolume/volante inertes (8eaa4f5) (UD-08p).
# movida em 2026-12-16 (1.0.0-rc1 vc100, a672a22) (UD-08q).
# movida em 2026-12-16 (vc101 + rótulo nativo 1.0 em RomFeatures, ab90ff1) (UD-08r).
# movida em 2026-12-16 (UD-08s volante + vc102, 98a5d71) (UD-08t).
# movida em 2026-12-16 noite para 96ce057 (REV03: volante integrado, Smart Audio, SpeedVolume do aaengine).
# movida em 2026-12-17 (esteira 1.1.0 REV02): C08/C09 gravam janelas e aplicam o fator VE em BoardFeed (40d3882, 85dae31).
# movida em 2026-12-17 (esteira 1.1.0 REV02): C29 apaga histórico em TripRepository/Memory/OwnerGuarded (6c51194).
# movida em 2026-12-18: ajustes C29 (trechos só de viagens fechadas, 16c951f) e C09 (pilha do Desfazer, b9833e0).
# movida em 2026-12-18: APK 1.1.0-onda1 vc104 (08c871e) + C36 tanque em BoardFeed (dcf61d6) + C39 (aa665ad).
# movida em 2026-12-18: chaves de C36/C39 em Prefs/RaiseObservation (d77bac4).
# movida em 2026-12-18: C24 (17f38ae, 971ba93) e C18 PhoneStatus no aaengine, AIDL v8 por acréscimo (5c45186).
# movida em 2026-12-19: bump vc106 (64d410d) e NOTICE do C21 (813baa5).
# movida em 2026-12-19 (rodada autônoma): C11–C17, C22, C23, C38, C41, interruptor TESTE e bump vc107.
# movida em 2026-12-22 (vc113): espera curta do ELM em ElmSession/ElmTransport (2272fe9), com volta automática.
# movida em 2026-12-23 (vc118): chave driving_enabled em Prefs e bump de versão (376c3dc); VehicleApi e BoardFeed não mudaram.
# movida em 2026-12-23 (vc119): só o bump de versão.
# movida em 2026-12-24 (K09): VehicleApi.readCan e tanque do kit em BoardFeed (fa12159).
# movida em 2026-12-24 (vc120): só o bump de versão.
# movida em 2026-12-24 (auditoria da vc120): DriveMode bloqueia Manutenção e Perfis; BoardFeed não alimenta a lista antiga
# depois da migração; SqliteTripRepository encerra o aviso de falha quando a escrita volta (7857f6f).
# movida em 2026-12-24: só um comentário em SqliteTripRepository (2d552cc).
# movida em 2026-12-25 (limites da auditoria): DriveMode bloqueia Calibração; comentário em SqliteTripRepository (5c9d272).
# movida em 2026-12-25: VehicleApi pausa o OBD Bluetooth em toda chamada, sem opção (efe96bf).
# movida em 2026-12-25: VehicleApi liga o aviso antecipado de chamada, CallLogWatch (7aa6de4).
# movida em 2026-12-25 (vc121): manifesto (ShellApp e configChanges), VehicleApi com contexto do app, fim do modo condução no zero, textos (3e9f1d1).
# movida em 2026-12-26 (vc122): layout 26.12.26A no NwdCarInfoParser e bump de versão (f0ae8d4).
BASE = "f0ae8d4"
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
