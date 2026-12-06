# Grafo de dependências NWD (B2)

Gerado por `python -m toolkit nwd-deps` (análise estática, somente leitura; nada executado na central). Sanitizado: só nomes de pacote/componente/ação e caminhos relativos `arquivo:linha`.
Graus: **confirmado** = literal/constante na mesma instrução ou declaração direta (manifesto/init.rc); **provável** = inferido por arquivo/nome; **não verificado** nunca vira aresta.

## Contagens
- Nós: **497**; arestas: **2111**.
- Nós por tipo: action=241, activity=47, activity-alias=14, binder-interface=10, init-service=93, native-lib=5, package=62, permission=2, provider=3, receiver=10, service=8, servicemanager=1, sharedUserId=1
- Arestas por tipo: binder-iface-dep=8, binds=3, binds-action=9, broadcast-to=236, declares=82, declares-permission=2, handles-action=59, implements-iface=1, listens-action=865, loads-lib=14, references-package=303, sends-broadcast=230, shares-uid=2, starts=9, starts-action=9, starts-activity=49, uses-iface=153, uses-service=1, vendor-uninstall-list=76

## Classificação por pacote
Regra: desconhecido ⇒ preservar. Candidato a desativar exige declaração do usuário e zero dependentes no grafo (e continua só *desativação reversível*; qualquer remoção em imagem exige ADR).

| Pacote | Categoria | Grau | Risco | Evidência |
|---|---|---|---|---|
| `android` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `br.os308.shell` | essencial | confirmado | crítico | HOME alternativo 308 OS |
| `com.android.bluetooth` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.car.setting` | função protegida | confirmado | alto | guarda do toolkit; função: configuração do veículo; dependentes: br.os308.shell, com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting… [references-package, sends-broadcast, starts-activity] |
| `com.android.chrome` | candidato a desativar | provável | baixo | usuário não usa; só desativação reversível; o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.bt.bc03, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.android.defcontainer` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.externalstorage` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.inputdevices` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.keychain` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.launcher` | essencial | confirmado | crítico | HOME de contingência NWD (NUNCA remover); dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package] |
| `com.android.location.fused` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.managedprovisioning` | desconhecido (preservar) | não verificado | não avaliado | sem manifesto/fontes analisados no grafo |
| `com.android.packageinstaller` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.phone` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código); dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package] |
| `com.android.providers.contacts` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.providers.downloads` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.providers.media` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.providers.settings` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.providers.telephony` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.provision` | desconhecido (preservar) | não verificado | não avaliado | sem manifesto/fontes analisados no grafo |
| `com.android.server.telecom` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.setting.gps.monitor` | função protegida | não verificado | médio | guarda do toolkit; função: GPS (monitor) |
| `com.android.settings` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código); dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package] |
| `com.android.shell` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.storagemanager` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.android.systemui` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código); dependentes: com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio [references-package, sends-broadcast, starts-activity] |
| `com.android.vending` | desconhecido (preservar) | provável | não avaliado | só referências fracas (nome em constante) e sem manifesto/fontes: preservar; dependentes: br.os308.shell, com.bt.bc03, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.bt.bc03` | função protegida | confirmado | alto | guarda do toolkit; função: Bluetooth (BC03); dependentes: br.os308.shell, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio.service [broadcast-to, references-package, sends-broadcast, starts] |
| `com.google.android.gms` | função protegida | provável | alto | guarda do toolkit; função: Google Play services (base do Android Auto); dependentes: com.bt.bc03, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.google.android.gsf` | desconhecido (preservar) | provável | não avaliado | só referências fracas (nome em constante) e sem manifesto/fontes: preservar; dependentes: com.bt.bc03, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.google.android.projection.gearhead` | função protegida | não verificado | médio | guarda do toolkit; função: Android Auto |
| `com.google.android.webview` | essencial | confirmado | alto | plataforma Android 7.1 (papel AOSP, não verificado no código) |
| `com.google.android.youtube` | candidato a desativar | provável | baixo | usuário não usa; só desativação reversível; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.nwd.can.setting [references-package] |
| `com.nwd.360perview` | desconhecido (preservar) | não verificado | não avaliado | sem manifesto/fontes analisados no grafo |
| `com.nwd.android.music.ui` | função protegida | confirmado | alto | guarda do toolkit; função: música/áudio; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package, starts-activity] |
| `com.nwd.android.phone` | função protegida | confirmado | alto | guarda do toolkit; função: Bluetooth (telefone); dependentes: br.os308.shell, com.bt.bc03, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [broadcast-to, references-package] |
| `com.nwd.android.video.ui` | função protegida | confirmado | alto | guarda do toolkit; função: vídeo; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package] |
| `com.nwd.audioset` | função protegida | confirmado | alto | guarda do toolkit; função: áudio; dependentes: br.os308.shell, com.nwd.radio [references-package, sends-broadcast, starts-activity] |
| `com.nwd.auxin` | função protegida | confirmado | alto | guarda do toolkit; função: entrada AUX; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package, vendor-uninstall-list]; fabricante pode excluir por FEATURE_SWITCH (valor nesta central: não verificado) |
| `com.nwd.auxin.rear` | função protegida | confirmado | alto | guarda do toolkit; função: câmera de ré/entrada AUX traseira; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package] |
| `com.nwd.backcar` | função protegida | confirmado | alto | guarda do toolkit; função: câmera de ré; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio, com.nwd.radio.service [broadcast-to, references-package, vendor-uninstall-list]; fabricante pode excluir por FEATURE_SWITCH (valor nesta central: não verificado) |
| `com.nwd.bt.music` | função protegida | confirmado | alto | guarda do toolkit; função: Bluetooth (música); dependentes: br.os308.shell, com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio… [broadcast-to, references-package, sends-broadcast, starts-activity] |
| `com.nwd.can.help` | função protegida | confirmado | alto | guarda do toolkit; função: CAN (ajuda); dependentes: com.nwd.can.setting [references-package, starts-activity] |
| `com.nwd.can.setting` | função protegida | confirmado | alto | guarda do toolkit; função: CAN / configuração do veículo; dependentes: br.os308.shell, com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.radio… [binder-iface-dep, binds, broadcast-to, references-package, starts-activity] |
| `com.nwd.carad.service` | função protegida | confirmado | médio | guarda do toolkit; função: propaganda/loja (hipótese) |
| `com.nwd.carstore.service` | função protegida | confirmado | alto | guarda do toolkit; função: loja (hipótese); dependentes: com.nwd.can.setting [references-package] |
| `com.nwd.dvd` | candidato a desativar | provável | médio | fonte DVD (FEATURE bit 4); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package, vendor-uninstall-list] |
| `com.nwd.dvr.front` | função protegida | confirmado | alto | guarda do toolkit; função: câmera frontal/DVR; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio, com.nwd.radio.service [references-package, vendor-uninstall-list]; fabricante pode excluir por FEATURE_SWITCH (valor nesta central: não verificado) |
| `com.nwd.factory.setting` | função protegida | confirmado | alto | guarda do toolkit; função: configuração de fábrica/ré; dependentes: com.nwd.backcar, com.nwd.can.setting [references-package, starts] |
| `com.nwd.filemanager` | função protegida | confirmado | médio | guarda do toolkit; função: arquivos |
| `com.nwd.guidebookskin` | função protegida | confirmado | alto | guarda do toolkit; função: manual (hipótese); dependentes: com.nwd.can.setting [references-package] |
| `com.nwd.hdback.catchpic` | candidato a desativar | provável | médio | câmera HD de ré/captura (excluído por FEATURE do fabricante); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.bt.bc03, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.nwd.kernel` | função protegida | confirmado | alto | guarda do toolkit; função: MCU / roteamento de fontes; dependentes: br.os308.shell, com.nwd.can.setting [binds, references-package, sends-broadcast] |
| `com.nwd.media.scanner` | função protegida | confirmado | médio | guarda do toolkit; função: mídia |
| `com.nwd.mycar` | função protegida | confirmado | alto | guarda do toolkit; função: configuração/estado do veículo; dependentes: br.os308.shell, com.nwd.can.setting [references-package, starts-activity] |
| `com.nwd.preview360` | candidato a desativar | provável | médio | 360 (excluído por FEATURE do fabricante); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio, com.nwd.radio.service [references-package, vendor-uninstall-list] |
| `com.nwd.radio` | função protegida | confirmado | alto | guarda do toolkit; função: rádio (UI); dependentes: br.os308.shell, com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting… [broadcast-to, references-package, sends-broadcast, starts-activity] |
| `com.nwd.radio.service` | função protegida | confirmado | alto | guarda do toolkit; função: rádio; dependentes: br.os308.shell, com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting… [broadcast-to, references-package, sends-broadcast] |
| `com.nwd.setting.service` | função protegida | confirmado | alto | guarda do toolkit; função: configuração do sistema / veículo; dependentes: br.os308.shell, com.nwd.backcar, com.nwd.can.setting, com.nwd.radio [binds, references-package] |
| `com.nwd.tv` | candidato a desativar | provável | médio | fonte TV (FEATURE_TV 8192); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit; dependentes: com.bt.bc03, com.nwd.android.phone, com.nwd.backcar, com.nwd.bt.music, com.nwd.can.setting, com.nwd.radio… [references-package, vendor-uninstall-list] |
| `com.nwd.voice.analyze` | função protegida | confirmado | alto | guarda do toolkit; função: voz; dependentes: com.nwd.android.phone, com.nwd.radio [references-package, vendor-uninstall-list]; fabricante pode excluir por FEATURE_SWITCH (valor nesta central: não verificado) |
| `com.nwd.whole.machine` | função protegida | confirmado | alto | guarda do toolkit; função: teste de fábrica; dependentes: com.nwd.can.setting, com.nwd.radio, com.nwd.radio.service [references-package] |

## Candidatos a desativar (resumo)
Só **desativação reversível** na central, nunca remoção de imagem sem ADR; todos exigem teste na central (não feito: fase offline).

| Pacote | Grau | Evidência principal |
|---|---|---|
| `com.android.chrome` | provável | usuário não usa; só desativação reversível; o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |
| `com.google.android.youtube` | provável | usuário não usa; só desativação reversível; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |
| `com.nwd.dvd` | provável | fonte DVD (FEATURE bit 4); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |
| `com.nwd.hdback.catchpic` | provável | câmera HD de ré/captura (excluído por FEATURE do fabricante); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |
| `com.nwd.preview360` | provável | 360 (excluído por FEATURE do fabricante); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |
| `com.nwd.tv` | provável | fonte TV (FEATURE_TV 8192); o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit |

## Funções protegidas por área
- Android Auto: `com.google.android.projection.gearhead`
- Bluetooth (BC03): `com.bt.bc03`
- Bluetooth (música): `com.nwd.bt.music`
- Bluetooth (telefone): `com.nwd.android.phone`
- CAN (ajuda): `com.nwd.can.help`
- CAN / configuração do veículo: `com.nwd.can.setting`
- GPS (monitor): `com.android.setting.gps.monitor`
- Google Play services (base do Android Auto): `com.google.android.gms`
- HOME alternativo 308 OS: `br.os308.shell`
- HOME de contingência NWD (NUNCA remover): `com.android.launcher`
- MCU / roteamento de fontes: `com.nwd.kernel`
- arquivos: `com.nwd.filemanager`
- configuração de fábrica/ré: `com.nwd.factory.setting`
- configuração do sistema / veículo: `com.nwd.setting.service`
- configuração do veículo: `com.android.car.setting`
- configuração/estado do veículo: `com.nwd.mycar`
- câmera de ré: `com.nwd.backcar`
- câmera de ré/entrada AUX traseira: `com.nwd.auxin.rear`
- câmera frontal/DVR: `com.nwd.dvr.front`
- entrada AUX: `com.nwd.auxin`
- loja (hipótese): `com.nwd.carstore.service`
- manual (hipótese): `com.nwd.guidebookskin`
- mídia: `com.nwd.media.scanner`
- música/áudio: `com.nwd.android.music.ui`
- propaganda/loja (hipótese): `com.nwd.carad.service`
- rádio: `com.nwd.radio.service`
- rádio (UI): `com.nwd.radio`
- teste de fábrica: `com.nwd.whole.machine`
- voz: `com.nwd.voice.analyze`
- vídeo: `com.nwd.android.video.ui`
- áudio: `com.nwd.audioset`

## Quem depende de X (arestas inversas, colapsadas ao pacote)
### `com.android.car.setting` — configuração do veículo
- `com.bt.bc03` — starts-activity (confirmado) — ex.: `jadx/com.bt.bc03/com/android/utils/utils/NewSettingsUtils.java:19`
- `com.nwd.android.phone` — starts-activity (confirmado) — ex.: `jadx/com.nwd.android.phone/com/android/utils/utils/NewSettingsUtils.java:20`
- `com.nwd.backcar` — starts-activity (confirmado) — ex.: `jadx/com.nwd.backcar/com/android/utils/utils/NewSettingsUtils.java:20`
- `com.nwd.bt.music` — starts-activity (confirmado) — ex.: `jadx/com.nwd.bt.music/com/android/utils/utils/NewSettingsUtils.java:20`
- `com.nwd.can.setting` — starts-activity (confirmado) x9 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/util/AppStartHelper.java:212`
- `com.nwd.can.setting` — sends-broadcast (confirmado) via `pacote explícito` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/util/AppStartHelper.java:246`
- `com.nwd.radio` — starts-activity (confirmado) x4 — ex.: `jadx/com.nwd.radio/com/android/utils/utils/NewSettingsUtils.java:20`
- `com.nwd.radio` — sends-broadcast (confirmado) via `pacote explícito` — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/BaseInterface.java:910`
- `com.nwd.radio.service` — starts-activity (confirmado) — ex.: `jadx/com.nwd.radio.service/com/android/utils/utils/NewSettingsUtils.java:20`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/core/Apps.java:26`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:119`
- `com.nwd.android.phone` — references-package (confirmado) x4 — ex.: `jadx/com.nwd.android.phone/com/android/utils/utils/NewSettingsUtils.java:18`
- … +5 relações (ver JSON)
### `com.android.chrome`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
### `com.android.launcher` — HOME de contingência NWD (NUNCA remover)
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:128`
- `com.nwd.android.phone` — references-package (confirmado) x5 — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:128`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:128`
- `com.nwd.bt.music` — references-package (confirmado) x5 — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:128`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:129`
- `com.nwd.radio` — references-package (confirmado) x5 — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:128`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:128`
### `com.android.phone`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:133`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:133`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:133`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:133`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:134`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:133`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:133`
### `com.android.settings`
- `com.bt.bc03` — references-package (confirmado) x3 — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:103`
- `com.nwd.android.phone` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:103`
- `com.nwd.backcar` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:103`
- `com.nwd.bt.music` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:103`
- `com.nwd.can.setting` — references-package (confirmado) x6 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/impl/carcase/originalscreen/tianyi/CanManager.java:201`
- `com.nwd.radio` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:103`
- `com.nwd.radio.service` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:103`
### `com.android.systemui`
- `com.nwd.backcar` — starts-activity (confirmado) x5 — ex.: `jadx/com.nwd.backcar/com/nwd/can/setting/util/AppStartHelper.java:55`
- `com.nwd.can.setting` — starts-activity (confirmado) x9 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/util/AppStartHelper.java:212`
- `com.nwd.can.setting` — sends-broadcast (confirmado) via `pacote explícito` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/util/AppStartHelper.java:246`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/visualframe/NwdMultiWindowManager.java:41`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/can/setting/util/AppStartHelper.java:130`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/visualframe/NwdMultiWindowManager.java:41`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/util/AppStartHelper.java:367`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/visualframe/NwdMultiWindowManager.java:41`
### `com.android.vending`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/screens/AppsScreen.java:56`
- `com.bt.bc03` — references-package (confirmado) x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:515`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.nwd.backcar` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:342`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.can.setting` — references-package (confirmado) x4 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:360`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.radio.service` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:516`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
### `com.bt.bc03` — Bluetooth (BC03)
- `br.os308.shell` — sends-broadcast (confirmado) via `pacote explícito` — ex.: `android/app/src/main/br/os308/shell/media/NwdRadioCommands.java:33`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:64`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:93`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:108`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:145`
- `com.nwd.backcar` — broadcast-to (provável) via `com.nwd.action.ACTION_BACKCAR_CONFIG_UPDATE` — ex.: `jadx/com.nwd.backcar/com/nwd/backcar/AutoCheckManager.java:387`
- `com.nwd.bt.music` — starts (provável) via `com.bt.ACTION_START_SERVICE` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/BootReceiver.java:21`
- `com.nwd.bt.music` — broadcast-to (confirmado) via `com.bt.ACTION_A2DP_MUTE` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/BTManager.java:290`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.bt.ACTION_A2DP_MUTE` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/BTManager.java:290`
- `com.nwd.bt.music` — broadcast-to (confirmado) via `com.bt.ACTION_A2DP_UNMUTE` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/BTManager.java:304`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.bt.ACTION_A2DP_UNMUTE` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/BTManager.java:304`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.resume.connect.a2dp` — ex.: `jadx/com.nwd.bt.music/com/bt/bc03/PlayerService.java:112`
- … +14 relações (ver JSON)
### `com.google.android.gms` — Google Play services (base do Android Auto)
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
### `com.google.android.gsf`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:743`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:761`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:865`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:744`
### `com.google.android.youtube`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/can/sdk/data/define/CanConstant.java:41`
### `com.nwd.android.music.ui` — música/áudio
- `com.nwd.bt.music` — starts-activity (confirmado) — ex.: `jadx/com.nwd.bt.music/com/visualframe/Playbtmusic/BaseInterface.java:379`
- `com.nwd.radio` — starts-activity (confirmado) x2 — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/LogicManager.java:693`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:131`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:131`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:131`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:131`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:132`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:131`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:131`
### `com.nwd.android.phone` — Bluetooth (telefone)
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:64`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:108`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:145`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_ESTABLISHED` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:22`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_RELEASE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:27`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_DISCOVER_FINISH` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:88`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_RELEASE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:103`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_MUSIC_PAUSE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:135`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_MUSIC_PLAY` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:140`
- `com.bt.bc03` — broadcast-to (provável) via `com.nwd.ACTION_BT_VOICE_AT_CAR` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:223`
- `com.bt.bc03` — broadcast-to (provável) via `com.nwd.ACTION_BT_VOICE_AT_PHONE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:228`
- … +45 relações (ver JSON)
### `com.nwd.android.video.ui` — vídeo
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:141`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:141`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:141`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:141`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:142`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:141`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:141`
### `com.nwd.audioset` — áudio
- `com.nwd.radio` — sends-broadcast (confirmado) via `pacote explícito` x5 — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/BaseInterface.java:889`
- `com.nwd.radio` — starts-activity (confirmado) x3 — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/BaseInterface.java:1365`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/core/Apps.java:24`
- `com.nwd.radio` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/BaseInterface.java:1363`
### `com.nwd.auxin` — entrada AUX
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:104`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:104`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:104`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:104`
- `com.nwd.can.setting` — references-package (confirmado) x9 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/sdk/data/define/CanConstant.java:37`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:760`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:104`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:104`
### `com.nwd.auxin.rear` — câmera de ré/entrada AUX traseira
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:105`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:105`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:105`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:105`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:106`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:105`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:105`
### `com.nwd.backcar` — câmera de ré
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:64`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:108`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:145`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_ESTABLISHED` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:98`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_RELEASE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:103`
- `com.bt.bc03` — broadcast-to (provável) via `com.android.action_update_backcar_setup` — ex.: `jadx/com.bt.bc03/com/nwd/factory/BackcarSettingUtil.java:238`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:64`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:93`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:108`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:145`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_ESTABLISHED` — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:98`
- … +33 relações (ver JSON)
### `com.nwd.bt.music` — Bluetooth (música)
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_MUTE` x2 — ex.: `jadx/com.bt.bc03/com/bt/bc03/BTManager.java:321`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_UNMUTE` — ex.: `jadx/com.bt.bc03/com/bt/bc03/BTManager.java:335`
- `com.bt.bc03` — broadcast-to (provável) via `com.resume.connect.a2dp` — ex.: `jadx/com.bt.bc03/com/bt/bc03/PlayerService.java:152`
- `com.bt.bc03` — broadcast-to (provável) via `com.resume.disconnect.a2dp` — ex.: `jadx/com.bt.bc03/com/bt/bc03/PlayerService.java:128`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:64`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:108`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:145`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_ESTABLISHED` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:22`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_A2DP_RELEASE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:27`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_MUSIC_PAUSE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:135`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_MUSIC_PLAY` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:140`
- … +35 relações (ver JSON)
### `com.nwd.can.help` — CAN (ajuda)
- `com.nwd.can.setting` — starts-activity (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/DataHandler.java:733`
- `com.nwd.can.setting` — references-package (confirmado) x9 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/DataHandler.java:726`
### `com.nwd.can.setting` — CAN / configuração do veículo
- `br.os308.shell` — binds (provável) via `com.nwd.can.service.ACTION_CAN_SERVICE` — ex.: `android/app/src/main/br/os308/shell/vehicle/NwdCanBinderLink.java:189`
- `com.bt.bc03` — broadcast-to (provável) via `com.nwd.ACTION_CARPLAY_CALL_OFF` x2 — ex.: `jadx/com.bt.bc03/com/bt/bc03/BTManager.java:411`
- `com.bt.bc03` — broadcast-to (provável) via `com.nwd.ACTION_CARPLAY_CALL_ON` — ex.: `jadx/com.bt.bc03/com/bt/bc03/BTManager.java:417`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:64`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_INCOMING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:108`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_OUTGOING_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:145`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_ESTABLISHED` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:98`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_HFP_RELEASE` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:103`
- `com.bt.bc03` — broadcast-to (confirmado) via `com.android.action.ACTION_NOTE_APP_FACTORY_RESET` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:1524`
- `com.bt.bc03` — broadcast-to (provável) via `com.android.action.ACTION_NOTE_APP_FACTORY_RESET` x3 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:1524`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_BEGIN_CALL_ONLINE` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:64`
- … +47 relações (ver JSON)
### `com.nwd.carstore.service` — loja (hipótese)
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/sdk/netapp/conts/AipConstant.java:49`
### `com.nwd.dvd`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:122`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:122`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/kernel/source/SourceConstant.java:122`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/nwd/kernel/source/SourceConstant.java:122`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/kernel/source/SourceConstant.java:123`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:757`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/kernel/source/SourceConstant.java:122`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/kernel/source/SourceConstant.java:122`
### `com.nwd.dvr.front` — câmera frontal/DVR
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:740`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:740`
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:713`
- `com.nwd.android.phone` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:713`
- `com.nwd.backcar` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.backcar/com/nwd/backcar/BackcarManager.java:3217`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:758`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:862`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:862`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:712`
- `com.nwd.radio` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:712`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:741`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:741`
### `com.nwd.factory.setting` — configuração de fábrica/ré
- `com.nwd.backcar` — starts (confirmado) via `componente explícito` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:1003`
- `com.nwd.can.setting` — starts (confirmado) via `componente explícito` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/setting/ui/common/view/CameraSettingView.java:437`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:1000`
- `com.nwd.can.setting` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/impl/carcase/originalscreen/tianyi/CanManager.java:201`
### `com.nwd.guidebookskin` — manual (hipótese)
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/impl/carcase/originalscreen/tianyi/CanManager.java:201`
### `com.nwd.hdback.catchpic`
- `com.bt.bc03` — references-package (confirmado) x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:659`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:659`
- `com.nwd.backcar` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:677`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:677`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:776`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:776`
- `com.nwd.radio.service` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:660`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:660`
### `com.nwd.kernel` — MCU / roteamento de fontes
- `br.os308.shell` — sends-broadcast (confirmado) via `pacote explícito` — ex.: `android/app/src/main/br/os308/shell/media/NwdRadioCommands.java:33`
- `com.nwd.can.setting` — binds (confirmado) via `componente explícito` — ex.: `jadx/com.nwd.can.setting/com/android/utils/uart/UartTransfer.java:182`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/media/NwdMediaGuard.java:44`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/android/utils/uart/UartTransfer.java:181`
### `com.nwd.mycar` — configuração/estado do veículo
- `com.nwd.can.setting` — starts-activity (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/can/setting/ui/app/canfactory/CanFactoryActivity.java:1188`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/core/Apps.java:25`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/sdk/netapp/conts/AipConstant.java:51`
### `com.nwd.preview360`
- `com.bt.bc03` — references-package (confirmado) x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:659`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:659`
- `com.nwd.android.phone` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:615`
- `com.nwd.android.phone` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x3 — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:615`
- `com.nwd.backcar` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:677`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:677`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:776`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:776`
- `com.nwd.radio` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:614`
- `com.nwd.radio` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x3 — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:614`
- `com.nwd.radio.service` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:660`
- `com.nwd.radio.service` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/service/FactorySettingManager.java:660`
### `com.nwd.radio` — rádio (UI)
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:93`
- `com.nwd.backcar` — broadcast-to (provável) via `com.nwd.action.ACTION_BACKCAR_CONFIG_UPDATE` — ex.: `jadx/com.nwd.backcar/com/nwd/backcar/AutoCheckManager.java:387`
- `com.nwd.bt.music` — starts-activity (confirmado) — ex.: `jadx/com.nwd.bt.music/com/visualframe/Playbtmusic/BaseInterface.java:370`
- `com.nwd.bt.music` — sends-broadcast (confirmado) via `pacote explícito` x3 — ex.: `jadx/com.nwd.bt.music/com/visualframe/Playbtmusic/BaseInterface.java:533`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.nwd.bt.music/com/bt/BTDefineSender.java:93`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.zhidao.media.action.BLUETOOTH_MUSIC_EXIT` — ex.: `jadx/com.nwd.bt.music/com/visualframe/Playbtmusic/BaseInterface.java:738`
- `com.nwd.can.setting` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.nwd.can.setting/com/bt/BTDefineSender.java:108`
- `com.nwd.radio.service` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.nwd.radio.service/com/bt/BTDefineSender.java:93`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/core/Apps.java:20`
- `com.bt.bc03` — references-package (confirmado) — ex.: `jadx/com.bt.bc03/com/nwd/kernel/source/SourceConstant.java:134`
- `com.nwd.android.phone` — references-package (confirmado) x5 — ex.: `jadx/com.nwd.android.phone/com/nwd/kernel/source/SourceConstant.java:134`
- … +4 relações (ver JSON)
### `com.nwd.radio.service` — rádio
- `br.os308.shell` — sends-broadcast (confirmado) via `pacote explícito` — ex.: `android/app/src/main/br/os308/shell/media/NwdRadioCommands.java:33`
- `com.bt.bc03` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.bt.bc03/com/bt/BTDefineSender.java:93`
- `com.nwd.android.phone` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` x2 — ex.: `jadx/com.nwd.android.phone/com/bt/BTDefineSender.java:93`
- `com.nwd.backcar` — broadcast-to (provável) via `com.nwd.action.ACTION_BACKCAR_CONFIG_UPDATE` — ex.: `jadx/com.nwd.backcar/com/nwd/backcar/AutoCheckManager.java:387`
- `com.nwd.bt.music` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.nwd.bt.music/com/bt/BTDefineSender.java:93`
- `com.nwd.can.setting` — broadcast-to (provável) via `com.bt.ACTION_BT_END_CALL` — ex.: `jadx/com.nwd.can.setting/com/bt/BTDefineSender.java:108`
- `br.os308.shell` — references-package (confirmado) x2 — ex.: `android/app/src/main/br/os308/shell/media/NwdMediaBinderLink.java:84`
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/radio/service/RadioService.java:347`
- `com.nwd.radio` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio/com/nwd/radio/service/RadioService.java:359`
### `com.nwd.setting.service` — configuração do sistema / veículo
- `com.nwd.can.setting` — binds (confirmado) via `componente explícito` — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/impl/manager/CanVolumeManager.java:226`
- `br.os308.shell` — references-package (confirmado) — ex.: `android/app/src/main/br/os308/shell/media/NwdMediaBinderLink.java:83`
- `com.nwd.backcar` — references-package (confirmado) — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:1002`
- `com.nwd.can.setting` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/can/service/impl/manager/CanVolumeManager.java:225`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/visualframe/Playradio/SettingController.java:265`
### `com.nwd.tv`
- `com.bt.bc03` — references-package (confirmado) x2 — ex.: `jadx/com.bt.bc03/com/nwd/factory/FeatureSettingUtil.java:66`
- `com.bt.bc03` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.bt.bc03/com/nwd/factory/service/FactorySettingManager.java:685`
- `com.nwd.android.phone` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/FeatureSettingUtil.java:64`
- `com.nwd.android.phone` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:649`
- `com.nwd.backcar` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.backcar/com/nwd/factory/FeatureSettingUtil.java:67`
- `com.nwd.backcar` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.backcar/com/nwd/factory/service/FactorySettingManager.java:703`
- `com.nwd.bt.music` — references-package (confirmado) — ex.: `jadx/com.nwd.bt.music/com/visualframe/NwdMultiWindowManager.java:75`
- `com.nwd.can.setting` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/FeatureSettingUtil.java:68`
- `com.nwd.can.setting` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` x2 — ex.: `jadx/com.nwd.can.setting/com/nwd/factory/service/FactorySettingManager.java:802`
- `com.nwd.radio` — references-package (confirmado) x3 — ex.: `jadx/com.nwd.radio/com/nwd/factory/FeatureSettingUtil.java:64`
- `com.nwd.radio` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:648`
- `com.nwd.radio.service` — references-package (confirmado) x2 — ex.: `jadx/com.nwd.radio.service/com/nwd/factory/FeatureSettingUtil.java:66`
- … +1 relações (ver JSON)
### `com.nwd.voice.analyze` — voz
- `com.nwd.android.phone` — references-package (confirmado) — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:710`
- `com.nwd.android.phone` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.android.phone/com/nwd/factory/service/FactorySettingManager.java:710`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:709`
- `com.nwd.radio` — vendor-uninstall-list (confirmado) via `saveUnInstallConfig -> /cache/Carkit_Uninstall.ini` — ex.: `jadx/com.nwd.radio/com/nwd/factory/service/FactorySettingManager.java:709`
### `com.nwd.whole.machine` — teste de fábrica
- `com.nwd.can.setting` — references-package (confirmado) — ex.: `jadx/com.nwd.can.setting/com/nwd/radio/arm/sprd/SprdRadioManager.java:138`
- `com.nwd.radio` — references-package (confirmado) — ex.: `jadx/com.nwd.radio/com/nwd/radio/arm/sprd/SprdRadioManager.java:116`
- `com.nwd.radio.service` — references-package (confirmado) — ex.: `jadx/com.nwd.radio.service/com/nwd/radio/arm/sprd/SprdRadioManager.java:149`

## Serviços exportados (manifestos analisados)
| Componente | Tipo | Ações |
|---|---|---|
| `com.bt.bc03/com.bt.bc03.BTService` | service | com.bt.ACTION_START_SERVICE |
| `com.bt.bc03/com.bt.bc03.BootReceiver` | receiver | android.intent.action.BOOT_COMPLETED, com.nwd.ACTION_LAUNCHER_CREATE |
| `com.bt.bc03/com.bt.bc03.BTA2dpBroadcastReceiver` | receiver | com.bt.ACTION_A2DP_MUTE, com.bt.ACTION_A2DP_ONLYMUTE, com.bt.ACTION_A2DP_UNMUTE |
| `com.bt.bc03/com.bt.PhoneBookContentProvider` | provider | — |
| `com.nwd.android.phone/com.nwd.android.phone.FloatBar` | service | — |
| `com.nwd.android.phone/com.visualframe.btphone.BtBroadcastReceiver` | service | com.nwd.btbroad.service.ACTION_START |
| `com.nwd.android.phone/com.visualframe.btphone.BootCompletedReceiver` | receiver | android.intent.action.BOOT_COMPLETED |
| `com.nwd.android.phone/com.visualframe.btphone.BluetoothDatabase` | provider | — |
| `com.nwd.backcar/com.nwd.backcar.BackcarService` | service | com.nwd.ACTION_START_BACKCAR_SERVICE |
| `com.nwd.backcar/com.nwd.backcar.BootReceiver` | receiver | android.intent.action.BOOT_COMPLETED |
| `com.nwd.bt.music/com.visualframe.Playbtmusic.GlobalBroadcastReceiver` | receiver | com.nwd.ACTION_BACKGROUND_MEDIA_PLAY |
| `com.nwd.can.setting/com.nwd.can.service.CanService` | service | com.nwd.can.service.ACTION_CAN_SERVICE, com.nwd.can.service.impl.carcase.ACTION_CAN_SERVICE |
| `com.nwd.can.setting/com.nwd.can.service.receiver.BootReceiver` | receiver | android.intent.action.BOOT_COMPLETED |
| `com.nwd.can.setting/com.nwd.can.service.receiver.ResetConfigReceiver` | receiver | com.android.action.ACTION_NOTE_APP_FACTORY_RESET, com.android.action.ACTION_TEST_FACTORY_RESET |
| `com.nwd.radio.service/com.nwd.radio.service.RadioService` | service | com.nwd.radio.service.ACTION_RADIO_SERVICE |
| `br.os308.shell/br.os308.shell.media.NotificationService` | service | android.service.notification.NotificationListenerService |

## sharedUserId
- `android.uid.system`: 2 pacotes — `com.nwd.backcar`, `com.nwd.can.setting`

## Bibliotecas nativas (System.loadLibrary)
| Lib | Presente na ROM | Carregada por |
|---|---|---|
| `libserial_port_nwd.so` | True | `com.bt.bc03`, `com.nwd.android.phone`, `com.nwd.backcar`, `com.nwd.bt.music`, `com.nwd.can.setting`, `com.nwd.radio`, `com.nwd.radio.service` |
| `libxy.so` | False | `com.nwd.android.phone` |
| `libdce-1.1.17-mfr.so` | False | `com.nwd.android.phone` |
| `libfmjni.so` | False | `com.nwd.can.setting`, `com.nwd.radio`, `com.nwd.radio.service` |
| `libnwdfmjni.so` | False | `com.nwd.radio.service` |

## Serviços init.rc (service/class/oneshot)
| Serviço | Binário | class | flags | Origem |
|---|---|---|---|---|
| `gps-daemon` | `/system/bin/glgps` | main | disabled | `boot/rd/init.common.rc` |
| `gps-daemon31` | `/system/bin/glgps_31` | main | disabled | `boot/rd/init.common.rc` |
| `startgps` | `/sbin/busybox` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `charger` | `/charger` | charger | — | `boot/rd/init.common.rc` |
| `logger_kernel` | `/system/bin/logger.sh` | — | oneshot,disabled | `boot/rd/init.common.rc` |
| `logger_android` | `/system/bin/logger.sh` | — | oneshot,disabled | `boot/rd/init.common.rc` |
| `logger_service` | `/system/bin/log_service` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `logger_private` | `/system/bin/log_service` | main | oneshot | `boot/rd/init.common.rc` |
| `shutdownanim` | `/system/bin/bootanimation` | core | oneshot,disabled | `boot/rd/init.common.rc` |
| `dhcpcd_wlan0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `dhcpcd_eth0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `dhcpcd_p2p` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `dhcpcd_bt-pan` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `iprenew_wlan0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `iprenew_eth0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `iprenew_p2p` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `iprenew_bt-pan` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `engsetmacaddr` | `/system/bin/setmacaddr` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `engsetbtmacaddr` | `/system/bin/setbtmacaddr` | main | oneshot,disabled | `boot/rd/init.common.rc` |
| `forcekillprocess` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.common.rc` |
| `touch_driver` | `/system/bin/sh` | main | oneshot,disabled | `boot/rd/init.rc` |
| `ueventd` | `/sbin/ueventd` | core | — | `boot/rd/init.rc` |
| `healthd` | `/sbin/healthd` | core | — | `boot/rd/init.rc` |
| `console` | `/system/bin/sh` | core | disabled | `boot/rd/init.rc` |
| `flash_recovery` | `/system/bin/install-recovery.sh` | main | oneshot | `boot/rd/init.rc` |
| `insmodlate` | `/system/bin/sh` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `gocsdk` | `/system/bin/gocsdk` | main | disabled | `boot/rd/init.sun8iw11p1.rc` |
| `gocsdk_xr829` | `/system/bin/gocsdk_xr829` | main | disabled | `boot/rd/init.sun8iw11p1.rc` |
| `checkGpsIc` | `/system/bin/checkGps` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `ril-daemon_SIM4G` | `/system/bin/rild` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `ril-daemon_mc919` | `/system/bin/rild` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `ril-daemon_3G` | `/system/bin/rild` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `ril-daemon_AW4G` | `/system/bin/rild` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `dhcpcd_lte0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `iprenew_lte0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `bpupdate` | `/system/bin/bpupdateservice` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `wpa_supplicant` | `/system/bin/wpa_supplicant` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `p2p_supplicant` | `/system/bin/wpa_supplicant` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `boot_init` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `update_config` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `rmsdcard` | `/sbin/busybox` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `outputkernellog` | `/sbin/busybox` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `outputlogcatlog` | `/sbin/busybox` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `ipod` | `/system/bin/ipod` | main | disabled | `boot/rd/init.sun8iw11p1.rc` |
| `dhcpcd_usb0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `iprenew_usb0` | `/system/bin/dhcpcd` | main | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `tvout_disable` | `/system/bin/tve_control` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `tvout_enable` | `/system/bin/tve_control` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `getdebuglog` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `cpdebuglog` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `deldebuglog` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `didisrv` | `/system/bin/didisrv` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `drop_caches` | `/sbin/busybox` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `hd_camera_d` | `/system/bin/hd_camera` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `createEasyF` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `cmdservice` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `memtester` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `iptables` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `copy_finsky` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `z-link` | `/system/bin/sh` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `mfi_det` | `/system/bin/mfi_det` | — | oneshot,disabled | `boot/rd/init.sun8iw11p1.rc` |
| `adbd` | `/sbin/adbd` | core | disabled | `boot/rd/init.usb.rc` |
| `zygote` | `/system/bin/app_process` | main | — | `boot/rd/init.zygote32.rc` |
| `boottrace` | `/system/bin/atrace` | — | oneshot,disabled | `system/etc/init/atrace.rc` |
| `audioserver` | `/system/bin/audioserver` | main | — | `system/etc/init/audioserver.rc` |
| `bootanim` | `/system/bin/bootanimation` | core | oneshot,disabled | `system/etc/init/bootanim.rc` |
| `cameraserver` | `/system/bin/cameraserver` | main | — | `system/etc/init/cameraserver.rc` |
| `debuggerd` | `/system/bin/debuggerd` | — | — | `system/etc/init/debuggerd.rc` |
| `drm` | `/system/bin/drmserver` | main | — | `system/etc/init/drmserver.rc` |
| `dumpstate` | `/system/bin/dumpstate` | main | oneshot,disabled | `system/etc/init/dumpstate.rc` |
| `dumpstatez` | `/system/bin/dumpstate` | main | oneshot,disabled | `system/etc/init/dumpstate.rc` |
| `bugreportplus` | `/system/bin/dumpstate` | main | oneshot,disabled | `system/etc/init/dumpstate.rc` |
| `bugreportremote` | `/system/bin/dumpstate` | main | oneshot,disabled | `system/etc/init/dumpstate.rc` |
| `bugreportwear` | `/system/bin/dumpstate` | main | oneshot,disabled | `system/etc/init/dumpstate.rc` |
| `installd` | `/system/bin/installd` | main | — | `system/etc/init/installd.rc` |
| `keystore` | `/system/bin/keystore` | main | — | `system/etc/init/keystore.rc` |
| `lmkd` | `/system/bin/lmkd` | core | — | `system/etc/init/lmkd.rc` |
| `logd` | `/system/bin/logd` | — | — | `system/etc/init/logd.rc` |
| `logd-reinit` | `/system/bin/logd` | — | oneshot,disabled | `system/etc/init/logd.rc` |
| `mdnsd` | `/system/bin/mdnsd` | main | oneshot,disabled | `system/etc/init/mdnsd.rc` |
| `mediacodec` | `/system/bin/mediacodec` | main | — | `system/etc/init/mediacodec.rc` |
| `mediadrm` | `/system/bin/mediadrmserver` | main | — | `system/etc/init/mediadrmserver.rc` |
| `mediaextractor` | `/system/bin/mediaextractor` | main | — | `system/etc/init/mediaextractor.rc` |
| `media` | `/system/bin/mediaserver` | main | — | `system/etc/init/mediaserver.rc` |
| `mtpd` | `/system/bin/mtpd` | main | oneshot,disabled | `system/etc/init/mtpd.rc` |
| `netd` | `/system/bin/netd` | main | — | `system/etc/init/netd.rc` |
| `racoon` | `/system/bin/racoon` | main | oneshot,disabled | `system/etc/init/racoon.rc` |
| `servicemanager` | `/system/bin/servicemanager` | core | — | `system/etc/init/servicemanager.rc` |
| `surfaceflinger` | `/system/bin/surfaceflinger` | core | — | `system/etc/init/surfaceflinger.rc` |
| `uncrypt` | `/system/bin/uncrypt` | main | oneshot,disabled | `system/etc/init/uncrypt.rc` |
| `setup-bcb` | `/system/bin/uncrypt` | main | oneshot,disabled | `system/etc/init/uncrypt.rc` |
| `clear-bcb` | `/system/bin/uncrypt` | main | oneshot,disabled | `system/etc/init/uncrypt.rc` |
| `vold` | `/system/bin/vold` | core | — | `system/etc/init/vold.rc` |

## Lacunas
- Android Auto (gearhead) não está na ROM nem nos manifestos analisados; a dependência de GMS é inferida do nome, não verificada.
- Binder: só interfaces AIDL (X.Stub) e ServiceManager por nome literal; transações e códigos não foram analisados.
- Ligação MCU/CAN: apenas bibliotecas/serviços nomeados (ex.: libserial_port_nwd.so); protocolo e formato dos quadros NÃO foram reconstruídos aqui.
- Nenhuma execução na central: comportamento em runtime (bind real, ordem de boot) não verificado.
- Referências por nome em strings de classes NWD compartilhadas (SourceConstant, FactorySettingManager) copiadas em cada APK são evidência FRACA (aresta references-package), não dependência funcional.
- System.loadLibrary sem .so nos diretórios de lib informados (podem estar embutidas no APK ou ser código morto; não verificado): libdce-1.1.17-mfr.so, libfmjni.so, libnwdfmjni.so, libxy.so
- Só os 28 APKs NWD (jadx) + o Shell têm manifesto/fontes no grafo; os demais pacotes da ROM (GMS, Play, Chrome, YouTube, dvd, tv, preview360, provision…) entram só como nós por nome (sem manifesto: AXML binário não é lido por esta ferramenta).
- Valor de FEATURE_SWITCH desta central (decide o que saveUnInstallConfig exclui) não foi coletado: a exclusão pelo fabricante é provável, não confirmada para esta unidade.
- init.rc: serviços nativos não são ligados a pacotes APK (nenhuma evidência estática de link; sockets/binários só listados)
