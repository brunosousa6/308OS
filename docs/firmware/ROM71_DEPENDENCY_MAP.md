# ROM 7.1 — mapa de dependências (B2 inicial)

**Leitura estática, nada executado, nada aplicado.** Base: `firmware/extracted/S212101/{system,carconfig}` (66 APKs; `aapt dump badging`), o código do Shell (`android/app/src/main`, busca por nomes de pacote) e a guarda do toolkit (`toolkit/fwlib/required.py`, 28 pacotes NWD + `android`). Perfis de configuração correspondentes: `rom/profiles/leve.json` e `minimo.json` (`applied: false`).

## Regras de classificação
- **ESSENCIAL:** plataforma Android 7.1 ou componente NWD protegido pela guarda do toolkit. Nunca entra em perfil.
- **NECESSÁRIO AO 308 OS:** referenciado por nome no código do Shell (evidência: grep em `android/app/src/main`, **confirmado** que o nome aparece; que a função quebre sem ele: **provável**) ou exigido pelo usuário (Play, Android Auto, música BT, rádio).
- **OPCIONAL COM EVIDÊNCIA:** só com declaração de uso do usuário **e** medição. Hoje: Chrome e YouTube.
- **DESCONHECIDO:** todo o resto. Não se mexe sem análise de bind/intents e teste na central.
Precedência: ESSENCIAL > NECESSÁRIO > OPCIONAL > DESCONHECIDO (um pacote, uma classe; a coluna "308 OS" registra o uso pelo Shell).
O toolkit trata os 28 pacotes NWD coletados como obrigatórios (`REQUIRED_PACKAGES`); isso é mais conservador que "necessário ao 308 OS" e prevalece.

## Mapa (uma classe por pacote; coluna "308 OS" = referenciado no código do Shell)
| Classe | Pacotes | 308 OS | Evidência |
|---|---|---|---|
| ESSENCIAL (plataforma) | `android` (framework-res), `systemui`, `settings`, `providers.settings/media/contacts/downloads/telephony`, `externalstorage`, `defcontainer`, `packageinstaller`, `shell`, `keychain`, `inputdevices`, `location.fused`, `storagemanager`, `com.android.phone` (TeleService), `server.telecom`, `webview`, `bluetooth` | não verificado | papel no AOSP 7.1; `docs/ANDROID_OPTIMIZATION_PLAN.md` manda preservar o "Core Android" |
| ESSENCIAL (NWD, guarda do toolkit) usado pelo Shell | `com.nwd.radio.service`, `setting.service`, `kernel`, `can.setting`, `bt.music`, `audioset`, `android.phone`, `mycar`, `com.bt.bc03`, `com.android.car.setting`, `com.android.launcher` (reserva de HOME) | **sim** (nomes no código: confirmado; quebra sem eles: provável) | `required.py` (28 coletados no S212101) + grep em `android/app/src/main` |
| ESSENCIAL (NWD, guarda do toolkit) sem referência no Shell | `com.nwd.backcar` (ré), `can.help`, `media.scanner`, `radio`, `android.music.ui`, `android.video.ui`, `auxin`, `auxin.rear`, `dvr.front`, `filemanager`, `voice.analyze`, `factory.setting`, `whole.machine`, `carad.service`, `carstore.service`, `guidebookskin` | não | só a guarda do toolkit; função/dependência real: não verificada (carad, carstore, guidebookskin são hipóteses do lote 3, bloqueadas pela guarda) |
| NECESSÁRIO AO 308 OS (não-NWD) | `com.google.android.gms`, `gsf`, `gsf.login`, `com.android.vending`, `com.google.android.inputmethod.latin` | por decisão do usuário | "usa só Play, Android Auto, música BT e rádio" (spec 2026-12-02); Android Auto depende de GMS (provável) |
| OPCIONAL COM EVIDÊNCIA | `com.android.chrome`, `com.google.android.youtube` | não | usuário não usa; ~241 MB RSS somado, medido em 2026-11-29. Só **desativação reversível** na central primeiro |
| DESCONHECIDO | `com.nwd.dvd`, `com.nwd.tv`, `com.nwd.preview360`, `com.nwd.hdback.catchpic`, `com.android.setting.gps.monitor`, `provision`, `managedprovisioning`, `statementservice`, `proxyhandler`, `vpndialogs`, `certinstaller`, `captiveportallogin`, `bluetoothmidiservice` | não | sem leitura de bind/intents nem medição; `Provision` pode ser necessário ao primeiro boot (não verificado). dvd/tv/preview360 são hipóteses do lote 3 (`minimo.json`) |

`com.google.android.apps.maps` e `apps.youtube.music` aparecem no código como alvos opcionais e não estão na ROM.

## Grafo de dependência (o que está confirmado)
`br.os308.shell` → (binder/intents, lendo o código) `com.nwd.setting.service`, `com.nwd.radio.service`, `com.nwd.kernel`, `com.nwd.can.setting` (CanService), `com.bt.bc03`, `com.nwd.bt.music`, `com.nwd.audioset`, `com.nwd.android.phone`, `com.nwd.mycar`. Vetores concretos: `ACTION_SETTING_SERVICE`, `ACTION_RADIO_SERVICE`, `ACTION_CAN_SERVICE`, `ACTION_REQUEST_CHANGE_SOURCE`, `ACTION_ILL_STATE_CHANGE`, `ACTION_CAN_DOOR_STATE_CHANGE`. A relação entre esses serviços e o MCU/CAN **não** foi reconstruída aqui (não inventar protocolo).
**Feito (B2, 2026-12-06):** grafo completo e inverso em [`NWD_DEPENDENCY_GRAPH.md`](NWD_DEPENDENCY_GRAPH.md) (`python -m toolkit nwd-deps`, 497 nós / 2111 arestas; manifestos e fontes jadx dos 28 APKs NWD + Shell + init.rc do boot/rd e system/etc/init). Ver "Mudanças na classificação" abaixo.

## Próximos passos (B2)
1. Para cada DESCONHECIDO, extrair `<service>/<receiver>/<provider>` exportados e `sharedUserId`/`persistent` dos manifestos (aapt) e cruzar com `nwd_catalog.json`.
2. Medir RSS/CPU por pacote na central (plano 2026-12-02, itens 9–10) antes de promover qualquer um a OPCIONAL.
3. Qualquer remoção em imagem real exige ADR novo, lista aprovada e ajuste auditado da guarda; até lá os perfis ficam só como configuração.

## Mudanças na classificação (B2, grafo estático)
Ferramenta: `toolkit/nwddeps.py` (testes `tests/test_nwddeps.py`). Detalhe, evidência `arquivo:linha` e arestas inversas: [`NWD_DEPENDENCY_GRAPH.md`](NWD_DEPENDENCY_GRAPH.md). Vale a regra: desconhecido ⇒ preservar; nada aqui autoriza remoção em imagem (exige ADR e ajuste auditado da guarda).
- **Novo achado (confirmado no código, não na unidade):** `FactorySettingManager.saveUnInstallConfig` (NWD) grava `/cache/Carkit_Uninstall.ini` com pacotes que o próprio fabricante exclui conforme `FEATURE_SWITCH` (dvd, tv, auxin, dvr.front, hdback.catchpic, preview360, e com `key_google_disable` também chrome/gms/vending/tts). O valor de `FEATURE_SWITCH` desta central não foi coletado.
- **DESCONHECIDO -> candidato a desativar (provável, só desativação reversível, teste na central):** `com.nwd.dvd`, `com.nwd.tv`, `com.nwd.preview360`, `com.nwd.hdback.catchpic` (só referências fracas: constantes de fonte em `SourceConstant` e a lista de desinstalação; nenhum bind/broadcast/iface/componente explícito).
- **OPCIONAL COM EVIDÊNCIA -> candidato (provável):** `com.android.chrome` (também na lista do fabricante), `com.google.android.youtube` (único elo: `can.setting` pergunta se o YouTube está no topo, `DeviceManager.java:151/274/523`; sem ele o ramo não dispara; efeito não verificado).
- **Sem mudança (continuam protegidos):** `auxin`, `dvr.front` (guarda do toolkit, ainda que o fabricante possa excluí-los por feature); `com.android.launcher` (HOME de contingência, nunca remover) e `br.os308.shell`.
- **Desconhecidos que permanecem desconhecidos (preservar):** `provision`, `managedprovisioning`, `com.nwd.360perview` (nome de pasta; o pacote real é não verificado), `com.android.setting.gps.monitor` (guarda), Google gms/gsf/vending (necessários: Play/Android Auto).
- **Lacunas:** só 28 APKs NWD + Shell têm manifesto/fontes; demais pacotes entram por nome. 4 bibliotecas nativas (`libxy`, `libdce-1.1.17-mfr`, `libfmjni`, `libnwdfmjni`) são carregadas mas não existem em `system/lib` (não verificado se embutidas). Elo MCU/CAN limita-se a `libserial_port_nwd.so` carregada por 7 APKs (arestas loads-lib); protocolo não reconstruído.
