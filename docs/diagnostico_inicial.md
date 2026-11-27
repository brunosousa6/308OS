# 308 OS — Diagnóstico inicial

**Data:** 2026-11-26
**Veículo:** Peugeot 308 2015 (central multimídia Android de reposição)
**IP atual da central (tela de Status):** **10.218.76.34**
(O endereço anterior, de outra rede, foi descartado e não deve mais ser usado.)

> Escopo: apenas verificações de leitura e conexão ADB pela porta TCP 5555.
> Nenhuma alteração foi feita na central nem no computador: nada instalado, removido,
> gravado, remontado ou reiniciado. Identificadores únicos (número de série, MAC,
> Android ID, SSID, VIN, IMEI) não foram coletados; propriedades com esse perfil foram
> filtradas e redigidas antes de qualquer registro.

---

## Resumo executivo

- **ADB conectado e autorizado** (`device`) via Wi-Fi em 10.218.76.34:5555.
- Central **Allwinner T3** (`sun8iw11p1`), quad-core **ARMv7 32 bits**, **2 GB de RAM**, tela **1024×600 @160 dpi**.
- **Android 7.1.1** (API 25), patch de segurança de **2017-03-05**, firmware de 2023 do integrador **NWD**.
- Build `user`, porém assinada com **test-keys**, `ro.debuggable=1` e **o shell ADB já roda como root (`uid=0`)**.
- O fabricante expõe vários apps/serviços próprios (`com.nwd.*`), incluindo **CAN** (`com.nwd.can.*`), **MCU** (`sys.nwd.mcu.state`), áudio (`com.nwd.audioset`) e rádio.
- Já existem instalados: **Spotify**, **Google Maps**, **Headunit Reloaded** (receptor Android Auto), **ViPER4Android**, apps OBD (**Torque**, **TouchScan**).
- Wi-Fi da central: chip **XRadio XR829**.

---

## 1. Computador e pasta do projeto

| Item | Resultado |
|---|---|
| Sistema operacional | Microsoft Windows 11 Pro 10.0.26200 |
| PowerShell | 7.7.0 |
| Pasta atual | `C:\308OS` |
| Conteúdo | `.git` (repositório inicializado, branch `master`, **sem commits**) e este relatório |
| `adb` | Instalado e no PATH — `...\AppData\Local\Android\Sdk\platform-tools\adb.exe` |
| Versão do adb | Android Debug Bridge 1.0.41, platform-tools 37.0.1 |
| Interface ativa | **Wi-Fi** (Intel Wi-Fi 6 AX203) |
| IPv4 do PC | **10.218.76.82 / 255.255.255.0** (gateway apenas IPv6 link-local, típico de hotspot) |
| Rota para 10.218.76.34 | **Direta** — `Find-NetRoute`: prefixo `10.218.76.0/24` na interface Wi-Fi |
| Mesma sub-rede? | **Sim** (confirmado pela tabela de rotas) |

## 2. Rede e ADB (IP 10.218.76.34)

| Camada | Estado | Evidência |
|---|---|---|
| Aparelho responde na rede | ✅ Sim | `Test-Connection` 4/4; latência variável (7–287 ms entre tentativas) |
| Porta ADB 5555 acessível | ✅ Sim | `Test-NetConnection -Port 5555` → `TcpTestSucceeded True` |
| Aparelho autorizado | ✅ Sim | Nenhum `unauthorized`; estado final `device` |
| Conexão ADB estabelecida | ✅ Sim (na 2ª tentativa nesta rede) | `adb connect` → `connected to 10.218.76.34:5555`; `adb devices -l` → `device` |

Histórico: a conexão ficou `offline` em várias tentativas (nesta e na rede anterior) e
funcionou quando a latência estava baixa. **A conexão ADB por Wi-Fi é intermitente** —
provavelmente pelo sinal/Wi-Fi da própria central. Para trabalho contínuo, convém melhorar
o sinal ou usar cabo USB.

## 3. Identificação da central

| Item | Valor |
|---|---|
| Fabricante / marca (`ro.product.manufacturer/brand`) | Allwinner / Allwinner |
| Modelo (`ro.product.model`) | QUAD-CORE T3 k2001-nwd |
| Dispositivo (`ro.product.device`) | t3-k2001-nwd |
| Placa (`ro.product.board`) | exdroid |
| Plataforma (`ro.board.platform`) | t3 |
| Hardware (`ro.hardware`) | sun8iw11p1 (Allwinner T3) |
| `ro.soc.model` | (vazio — propriedade inexistente no Android 7) |
| ABI | armeabi-v7a, armeabi (**somente 32 bits**) |
| Android | **7.1.1**, SDK **25** |
| Build | `K2001N_LTDZ_S212101.20230220.092923` |
| Tipo de build | `user` |
| Fingerprint | `Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys` |
| Patch de segurança | 2017-03-05 |
| `ro.debuggable` | **1** |
| `ro.secure` | 1 |
| `ro.boot.flash.locked` | (vazio — não informado pelo bootloader) |
| Usuário do `adb shell` (`id`) | **uid=0(root)** — grupos input, log, adb, sdcard_rw, net_bt, inet, readproc… |
| Tela (`wm size` / `wm density`) | **1024×600**, **160 dpi** (mdpi) |
| RAM (`MemTotal`) | **2 GB** (2 097 152 kB); `MemAvailable` não existe neste kernel |
| `/data` | 25 GB, 8,3 GB usados, 17 GB livres (34%) |
| `/system` | 1,9 GB, 1,2 GB usados, 686 MB livres (66%) |
| `/vendor` | Não é partição separada (o `df` repetiu `/system`) |
| Wi-Fi (`wlan.hardware.info`) | xradio:xr829 |

### Propriedades de MCU / CAN / veículo (filtradas, sem identificadores)

```text
[sys.nwd.mcu.state]: [1]
[ro.recovery.mode]: [mcu]
[sys.nwd.support.carplay]: [false]
[sys.nwd.support.hicar]: [false]
[persist.sys.backcar.di.enable]: [0]
[ro.nwd.internal.path]: [/mnt/media_rw/sdcard]
[ro.nwd.mapcard.path]: [/mnt/media_rw/mapcard]
[ro.nwd.mediacard.path]: [/mnt/media_rw/card]
[wlan.hardware.info]: [xradio:xr829]
```
Nenhuma propriedade com perfil de identificador apareceu no filtro (o filtro redigiria automaticamente).

## 4. Launcher e aplicativos

**Launcher padrão (HOME):** `com.android.launcher/com.android.launcher2.Launcher` (Launcher2 do AOSP, `isDefault=true`).

**Apps de terceiros (`pm list packages -3`):**

| Pacote | Observação |
|---|---|
| `com.spotify.music` | Spotify |
| `com.google.android.apps.maps` | Google Maps |
| `gb.xxy.hr` | Headunit Reloaded — receptor Android Auto |
| `com.pittvandewitt.viperfx` | ViPER4Android (efeitos de áudio) |
| `org.prowl.torque` | Torque (OBD-II) |
| `OCTech.Mobile.Applications.TouchScan` | TouchScan (OBD-II) |
| `ai.metaverselabs.obdandroid` | App OBD |
| `com.nng.igoprimoisr2013march24.javaclient` | iGO Primo (navegação) |
| `com.didi365.miudrive.navi` | MiuDrive (navegação) |
| `com.google.android.apps.youtube.music` | YouTube Music |
| `com.netflix.mediaclient` | Netflix |
| `com.hbo.hbonow` | HBO |
| `com.tvcast.brazil.direct` | App de TV |
| `com.google.android.googlequicksearchbox` | Google |
| `com.google.android.apps.googleassistant` | Google Assistente |
| `com.google.android.verifier` | Verificador Google |
| `com.apkmirror.helper.prod` | APKMirror Installer |

**Apps de sistema do fabricante relevantes (`pm list packages -s`, filtrado):**
`com.nwd.kernel`, `com.nwd.mycar`, `com.nwd.can.setting`, `com.nwd.can.help`,
`com.nwd.carstore.service`, `com.nwd.carad.service`, `com.nwd.audioset`,
`com.nwd.radio`, `com.nwd.radio.service`, `com.nwd.bt.music`, `com.nwd.android.phone`,
`com.bt.bc03`, `com.nwd.backcar`, `com.nwd.dvr.front`, `com.nwd.auxin`,
`com.nwd.auxin.rear`, `com.nwd.setting.service`, `com.nwd.factory.setting`,
`com.nwd.whole.machine`, `com.nwd.voice.analyze`, `com.nwd.android.music.ui`,
`com.nwd.android.video.ui`, `com.nwd.media.scanner`, `com.nwd.filemanager`,
`com.nwd.guidebookskin`, `com.android.car.setting`.

## 5. O que está confirmado x desconhecido

**Confirmado**
- Acesso ADB por rede funciona e o PC está autorizado (conexão intermitente).
- O shell ADB roda como **root** sem nenhuma ação adicional; build com **test-keys** e `ro.debuggable=1`.
- SoC Allwinner T3, 32 bits, 2 GB RAM, Android 7.1.1 (API 25), tela 1024×600 mdpi.
- Launcher atual é o Launcher2 do AOSP (substituível por padrão no Android).
- Firmware NWD com serviços próprios para CAN, MCU, áudio, rádio, Bluetooth e câmera de ré.
- CarPlay e HiCar marcados como não suportados (`sys.nwd.support.* = false`).
- Já há receptor Android Auto de terceiros (Headunit Reloaded), Spotify e Maps instalados.

**Hipóteses (não confirmadas)**
- O XR829 é um chip Wi-Fi **apenas 2,4 GHz**; Android Auto sem fio oficial usa Wi-Fi 5 GHz,
  então AA sem fio nativo tende a ser limitado/instável (Headunit Reloaded tem modos alternativos).
- Os dados do carro (computador de bordo, portas, ar) chegam pelo MCU/caixa CAN e são
  repassados aos apps `com.nwd.can.*` / `com.nwd.mycar` — possivelmente via broadcasts,
  serviço ou arquivo de dispositivo serial; o formato é desconhecido.
- `ro.recovery.mode=mcu` sugere que a recuperação/atualização passa pelo MCU (ex.: arquivo de
  atualização em pendrive/cartão), mas o procedimento não foi verificado.
- Ajustes de áudio do sistema (EQ/fader) parecem estar em `com.nwd.audioset`, controlando o MCU/amplificador.

**Desconhecido**
- Se existe firmware oficial/backup deste modelo para recuperação em caso de falha.
- Protocolo e API de comunicação com MCU/CAN.
- Se o MCU ou o firmware NWD forçam o launcher do fabricante em algum cenário (ex.: após ré).
- Qual caixa CAN está instalada e quais dados do 308 ela fornece.

## 6. Avaliação inicial das possibilidades

| Caminho | Viabilidade | Fatos | Hipóteses / riscos |
|---|---|---|---|
| **App Android próprio** (painel, mídia, navegação) | **Alta** | API 25, ARMv7, 2 GB RAM, ADB funcional | Desempenho do T3 é modesto: UI deve ser leve (sem animações pesadas, 1024×600 mdpi). |
| **Launcher "308 OS"** | **Alta** | HOME atual é Launcher2 AOSP, padrão Android | Verificar se ré/câmera e botões do volante continuam funcionando com outro HOME. |
| **Spotify / navegação** | **Alta** | Spotify, Maps, iGO já instalados | Integração do launcher com eles por intents/atalhos é rotina. |
| **Android Auto sem fio** | **Média/baixa** | Headunit Reloaded instalado; CarPlay/HiCar desativados | Wi-Fi XR829 só 2,4 GHz (hipótese) e CPU fraca para decodificar vídeo AA. AA **com fio** via HUR tende a ser mais estável. |
| **Computador de bordo** | **Incerta, promissora** | Existem `com.nwd.can.*`, `com.nwd.mycar`, MCU ativo; apps OBD instalados | Opção A: ler dados que o firmware NWD já publica (precisa investigação só leitura). Opção B: adaptador OBD-II Bluetooth (independente da central). |
| **Ajustes de áudio** | **Média** | `com.nwd.audioset` e ViPER4Android presentes | Controle do EQ/fader do MCU depende da API NWD; efeitos via ViPER são possíveis em software. |
| **Modificação do sistema/firmware** | **Tecnicamente acessível, alto risco** | Shell root, test-keys, debuggable | Sem backup/firmware de recuperação confirmado, um erro em `/system` ou no boot pode inutilizar a central. **Não recomendado antes de garantir recuperação.** |

## 7. Próximos passos (em ordem, nada executado)

1. **Estabilizar a conexão ADB**: melhorar sinal Wi-Fi da central ou usar cabo USB, para não
   perder sessões durante o desenvolvimento.
2. **Decidir o primeiro alvo**: recomendação — um **launcher/app "308 OS" comum** (instalado
   como app normal, sem root, removível), com atalhos para Spotify, Maps/iGO, HUR e configurações NWD.
3. **Investigar a API NWD em modo leitura**: ver atividades/serviços/broadcasts exportados de
   `com.nwd.can.setting`, `com.nwd.mycar`, `com.nwd.audioset` (`dumpsys package`), para descobrir
   como obter dados do carro e áudio sem modificar o sistema.
4. **Confirmar o Wi-Fi da central** (2,4 vs 5 GHz) antes de investir em Android Auto sem fio;
   testar AA com fio no HUR como base.
5. **Antes de qualquer modificação de sistema**: obter firmware oficial do modelo
   `K2001N_LTDZ_S212101`, entender o procedimento de recuperação (MCU/pendrive) e só então
   considerar backup das partições.
6. Primeiro commit do repositório com este relatório (quando você autorizar).

## 8. Comandos executados (resultados úteis, sem dados privados)

```text
# Computador
(Get-CimInstance Win32_OperatingSystem)          → Windows 11 Pro 10.0.26200
$PSVersionTable.PSVersion                         → 7.7.0
Get-ChildItem -Force / git status                 → C:\308OS, .git sem commits
Get-Command adb / adb version                     → platform-tools 37.0.1, adb 1.0.41
ipconfig / Get-NetAdapter                         → Wi-Fi 10.218.76.82/24
Find-NetRoute -RemoteIPAddress 10.218.76.34       → rota direta 10.218.76.0/24 via Wi-Fi

# Rede / ADB
Test-Connection 10.218.76.34 -Count 4             → 4/4 Success
Test-NetConnection 10.218.76.34 -Port 5555        → TcpTestSucceeded True
adb connect 10.218.76.34:5555 (1ª)                → failed to connect → offline
adb disconnect + adb connect (2ª)                 → connected to 10.218.76.34:5555
adb devices -l                                    → device product:K2001N_LTDZ_S212101
                                                    model:QUAD_CORE_T3_k2001_nwd device:t3-k2001-nwd

# Central (somente leitura)
getprop ro.product.manufacturer/brand             → Allwinner / Allwinner
getprop ro.product.model/device/board             → QUAD-CORE T3 k2001-nwd / t3-k2001-nwd / exdroid
getprop ro.board.platform / ro.hardware           → t3 / sun8iw11p1
getprop ro.soc.model                              → (vazio)
getprop ro.build.version.release / sdk            → 7.1.1 / 25
getprop ro.build.display.id                       → K2001N_LTDZ_S212101.20230220.092923
getprop ro.build.type / fingerprint               → user / ...:user/test-keys
getprop ro.debuggable / ro.boot.flash.locked      → 1 / (vazio)
id                                                → uid=0(root) gid=0(root)
getprop | Select-String 'mcu|canbus|fyt|radio|vehicle|car'  → ver seção 3 (filtrado/redigido)
wm size / wm density                              → 1024x600 / 160
cat /proc/meminfo (MemTotal|MemAvailable)         → MemTotal 2097152 kB; MemAvailable ausente
df -h /data /system /vendor                       → /data 25G (17G livres); /system 1.9G (686M livres); /vendor não separado
pm list packages -3                               → ver seção 4
pm list packages -s (filtrado)                    → pacotes com.nwd.* (seção 4)
cmd package resolve-activity ... HOME             → com.android.launcher/com.android.launcher2.Launcher
```
