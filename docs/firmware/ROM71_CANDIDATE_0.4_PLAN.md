# ROM 7.1 candidata 0.4 — plano de perfis (mínimo / conservador / experimental)

> **HISTÓRICO (2026-12-09).** Estado atual: a imagem `0.4-minimo` vc33 (`4d3c356a…`) está PASSOU_OFFLINE / NÃO_TESTADO_CARRO / BLOQUEADO_FLASH, e a `conservador` vc23 (`c9ab8118…`) foi REPROVADA. Fonte única: [APPROVAL_OFFLINE](../reviews/APPROVAL_OFFLINE_0.4-minimo.md) e [auditoria](../reviews/ROM_AUDIT_REAL_2026-12-09.md). Os valores abaixo (vc19/vc23, "imagem não gerada") estão desatualizados.


**CANDIDATA OFFLINE — NENHUMA INSTALAÇÃO AUTORIZADA, NENHUMA IMAGEM GERADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.**
Marco D parcial, Frente B, 2026-12-06. Só planejamento: receitas JSON + relatório. Nada foi aplicado, removido ou desativado; nenhum APK foi tocado; nenhuma conexão com a central.
Ferramenta: `python -m toolkit rom-profiles [--write] [--md|--json] [--strict-weak]` (**a geração sempre grava `rom/overlay/hosts_308os-0.4`**, artefato textual determinístico do dry-run; `--write` grava o resto) (`toolkit/romprofiles.py`, testes `tests/test_romprofiles.py`, 21 casos). Saída determinística (mesmos hashes em duas execuções).
Artefatos: `rom/308os-7.1-0.4-{minimo,conservador,experimental}.json`, `rom/overlay/hosts_308os-0.4`, `rom/profiles/rom71_0.4_profiles.json` (relatório completo com evidência por item).

## Método e regra dura
Insumos cruzados: lista do fabricante (`Carkit_Uninstall.ini`), grafo estático (`NWD_DEPENDENCY_GRAPH.md`; regenerado em memória com os mesmos parâmetros: 497 nós / 2111 arestas, idêntico), índice real dos APKs de `firmware/extracted/S212101/system/{app,priv-app}` (manifestos via `apkinspect`), guarda do toolkit (`REQUIRED_PACKAGES` + `rombuilder.PROTECTED`).
- **Essencial** = CAN/canprovider (`can.setting`, `can.help`, `mycar`), MCU (`kernel`, `setting.service`), BT GOC (`bc03`, `bt.music`, `android.phone`), rádio, câmera de ré (`backcar`, `auxin.rear`, `dvr.front`), `com.nwd.update`, launcher de contingência (`com.android.launcher`), SystemUI, plataforma, Shell e tudo que a guarda protege.
- **Regra dura (testada):** pacote que é dependência (direta **ou indireta**, fecho transitivo reverso) de essencial **nunca** entra em `conservador`. Arestas `hard` (bind/start/iface/lib/sharedUserId) -> **excluído**; `soft` (broadcast/referência fora do catálogo) -> no máximo `experimental`. A lista do fabricante só gera candidatos; **não autoriza**.
- **Referência de catálogo** (aresta `references-package`/`vendor-uninstall-list` cuja evidência está em `FactorySettingManager.java`/`SourceConstant.java`, código do fabricante copiado em cada APK NWD) **não é dependência funcional**, mas é registrada. Com `--strict-weak` ela também tira o item do conservador (**decisão para o arquiteto**, abaixo).
- Conservador exige ainda: declaração de não-uso pelo usuário **e** risco baixo no grafo **e** presença na ROM **e** plano de reversão.

## Fontes e comparação das listas do fabricante
| Fonte | Resultado | Grau |
|---|---|---|
| `diagnostics/session_20261127_175531/vendor_files/nwdappconfig/app/Carkit_Uninstall.ini` (remoto `/nwdappconfig/app/`; GBK; sha256 `1639713c…d1bb` em `inputs_sha256.carkit_uninstall_ini`) | 17 linhas úteis (:2-:18), 15 pacotes únicos (`hdback.catchpic` :15 e :18, `preview360` :16 e :17 repetidos): usb.ipod, ipod, tv2, dvr, dvr.nomal, dvr.service, movon.fcw, tpms, tmpsservice, **update**, radarservice, estrongs, **dvr.front**, hdback.catchpic, preview360 | confirmado |
| Cópia coletada de `/cache/Carkit_Uninstall.ini` | **não existe** em nenhuma `diagnostics/session_2026*` (Glob por nome e Grep por conteúdo). Comparação impossível. `/cache` é gerado em execução por `saveUnInstallConfig` (`FactorySettingManager.java:268,2873`) a partir de FEATURE_SWITCH; a de `/nwdappconfig` é o padrão de fábrica (`isDefaultDisableGoogle` lê `/system/config/app/...`, :3023) | confirmado (ausência) |
| `FEATURE_SWITCH` | **não coletado** em nenhum diagnóstico (Grep sem ocorrência). Dica não verificada: `FactoryRuleConfig.xml:10` `feature_settings=110105` é a máscara de **exibição** de itens do menu de fábrica, não o valor do FEATURE_SWITCH; não foi usada para decidir nada | não verificado |
| Serviços em execução / RAM | `diagnostics/session_20261129_122525/nwd/ps.txt` (175 linhas): `com.android.chrome` :167 RSS 83392 kB + `:sandboxed_process1` :121 44520 kB; `com.google.android.youtube` :135 RSS 120008 kB (soma 247920 kB ≈ 242 MB; bate com o ~241 MB de `ROM71_DEPENDENCY_MAP.md:20`). **Nenhum** processo de dvd/tv/preview360/hdback.catchpic. `meminfo`: não encontrado nos diagnósticos | confirmado (captura única) |

Na ROM S212101 **faltam** (nada a fazer): ipod, usb.ipod, tv2, dvr, dvr.nomal, dvr.service, movon.fcw, tpms, tmpsservice, radarservice, estrongs e **`com.nwd.update`** (não está em `system/app` nem `priv-app`; localização real não verificada). Está na lista do fabricante mas é essencial: excluído de qualquer perfil.

### WebView (verificado offline em 2026-12-06 — dependência dura que o grafo não vê)
`framework-res.apk!res/xml/config_webview_packages.xml` (AXML decodificado com `apkinspect.parse_axml`) declara **um único** `webviewprovider`: `packageName=com.android.webview`, `availableByDefault=true`. O APK `system/app/webview/webview.apk` é `com.android.webview` 52.0.2743.100 (**não** `com.google.android.webview`, nome usado por `nwddeps.PLATFORM`: o conjunto de essenciais do grafo tem o nome errado; `romprofiles` trata `com.android.webview` como essencial). Não há overlay em `system/vendor/overlay` (diretório inexistente). **Conclusão (confirmado, offline): o Chrome não é provedor de WebView**; remover o Chrome não afeta o WebView do sistema. Se o Chrome constasse como provedor, `read_webview_providers` o tornaria essencial e o excluiria (teste `test_provedor_de_webview_e_essencial`).

## Perfis
| Perfil | Operações (receita) | Construível hoje por `rom/inject.sh`? |
|---|---|---|
| **minimo** | `add_app` Shell (APK provisório vc 19 `0.5.6-alpha`, sha `23aa1e25…cae`; assinante `7b38b249…eb681` **medido** com `apksigner verify --print-certs` (build-tools 36.0.0, 2026-12-06), igual ao do vc 16; trocar pelo 0.5.7 consolidado e remedir) + `set_prop persist.nwd.launcher.default=br.os308.shell` + `ro.308os.rom=7.1-0.4-minimo` | sim (só `add_app`/`set_prop`) |
| **conservador** | minimo + `remove_app com.android.chrome` (`mode: disable`) + `add_file system/etc/hosts` (privacidade, **opcional**) | não (`remove_app`/`add_file` -> `inject.sh` recusa) |
| **experimental** | conservador + `remove_app` de youtube, dvd, preview360, hdback.catchpic | não |

### Tabela de itens (universo = lista do fabricante ∪ declarados pelo usuário ∪ candidatos do grafo)
Dependentes = diretos/indiretos no grafo; "ess. d/s/c" = essenciais atingidos por aresta dura / suave / de catálogo. Evidência por item (fonte+linha) em `rom/profiles/rom71_0.4_profiles.json`.
| Pacote | Perfil | Risco | Dep. dir/ind; ess. d/s/c | Motivo | Reversão |
|---|---|---|---|---|---|
| `com.android.chrome` | **conservador** | baixo | 4/4; 0/0/8 | usuário não usa (`ROM71_DEPENDENCY_MAP.md:20`); ps.txt:167,:121; **não é provedor de WebView** (ver abaixo); só referência de catálogo (`FactorySettingManager.java:743,744,761,865,979` nos jadx de bc03/radio.service/backcar/can.setting) | ver Rollback; antes, `pm disable-user`/`pm enable` na central (Tipo B) |
| `com.google.android.youtube` | experimental | médio | 1/7; 0/8/0 | declarado não usado; mas `can.setting` pergunta se está no topo (`CanConstant.java:41`; `DeviceManager.java:151/274/523`) = referência **não-catálogo** de essencial; efeito não verificado | idem |
| `com.nwd.dvd` | experimental | médio | 7/1; 0/0/8 | só lista do fabricante (sem declaração do usuário); FEATURE_SWITCH não coletado; `SourceConstant` (fontes) | idem |
| `com.nwd.preview360` (pasta `com.nwd.360perview`) | experimental | médio | 6/2; 0/0/8 | lista do fabricante `Carkit_Uninstall.ini:16-17`; sem processo em ps.txt; 360 pode se relacionar à ré (não verificado) | idem |
| `com.nwd.hdback.catchpic` (pasta `…360back.switch.catchpic`) | experimental | médio | 4/4; 0/0/8 | idem; nome sugere captura da câmera HD de ré — **NÃO mexer sem teste da ré** | idem |
| `com.nwd.tv` | **excluído** | alto | 7/1; 0/8/0 | `sharedUserId=android.uid.systemui` (apkinspect do APK da ROM) = mesmo UID do SystemUI; referências não-catálogo em `FeatureSettingUtil`/`NwdMultiWindowManager` | — |
| `com.nwd.dvr.front`, `backcar`, `auxin`, `voice.analyze`, `update` | **excluído** | crítico | — | essencial/guarda; a lista do fabricante não autoriza | — |
| `com.google.android.gms/gsf`, `com.android.vending` | **excluído** | alto/crítico | — | necessários (Play, Android Auto) por decisão do usuário; entram na lista só com `key_google_disable` (:2992) | — |
| ipod, tv2, dvr*, tpms, movon.fcw, radarservice, estrongs… | excluído (n/a) | n/a | — | ausentes da ROM | — |

## Privacidade (perfil conservador; achado de `docs/research/NWD_CANSETTING_RE_2.md`)
Item de **privacidade**, não de remoção: o app de CAN (`com.nwd.can.setting`) e o `can.help` são **essenciais e ficam**.
| Id | Host | Comportamento (código estático; execução não observada) | Grau |
|---|---|---|---|
| `privacy:nwdcloud` | `www.nwdcloud.com` (HTTP, sem TLS) | ALog do can.setting: `LogInitProvider` -> `NetWorkHelper.startUpload` (+60 s do início do processo) -> `UploadTask` (:56,273), >24 h, envia log com `DeviceId` = CID do eMMC (`DevicesUtils.java:21-24`). SDK `netapp` com o domínio também em audioset, can.help, carad, carstore e mycar | confirmado (código) / provável (execução) |
| `privacy:nowada` | `www.nowada.com:8100` (HTTP) | `can.help` (`NetConst.java:19`): consulta o servidor; `ExecFunction` trata comandos recebidos (**envio de log, instalação de APK, reinício**); receiver `ACTION_OPEN_CLOSE_FEEDBACK` exportado sem permissão | confirmado (código) / provável (só age com feedback aberto) |

Opção na ROM: `rom/overlay/hosts_308os-0.4` = `/system/etc/hosts` original (2 linhas) + `0.0.0.0` para os dois hosts (a receita traz `add_file ... optional: true`, sha256 do overlay e do original). Efeito esperado: a resolução do nome falha, então upload e comandos remotos não saem; o bionic/netd lê `/system/etc/hosts` (**provável**, comportamento AOSP; testar com `ping`/`getprop` na central, Tipo B). Limites: não protege contra IP literal, DNS próprio do app ou o receiver exportado (esse continua aceitando intents locais); desliga também funções online da NWD (nenhuma usada pelo usuário; `com.nwd.update` está ausente). Reversão: restaurar o `hosts` original. Decisão do arquiteto: manter como opção ou só documentar (alternativa sem ROM: firewall do roteador/DNS do hotspot do celular).

## Rollback
| Nível | Como | Estado |
|---|---|---|
| R0 — antes de qualquer imagem | teste em tempo de execução, item a item: `pm disable-user --user 0 <pkg>` / `pm enable <pkg>` (Tipo B, só com a central ligada e autorização; nada disso foi executado) | proposto |
| R1 — APK do Shell | `adb uninstall br.os308.shell` volta à cópia do `/system` (ver Pesquisa; apaga dados do app); `install -r -d` com vc menor que o do system **não sobrevive ao reboot** (ver `ROM71_CANDIDATE_0.3.md`) | provável |
| R2 — imagem | regravar `system.img` original (sha `ed8562d8…bda49`) ou a 0.3 pelo recovery; `remove_app mode=disable` **preserva** o APK dentro da imagem; hosts: restaurar original | recuperação física **não comprovada** (`RECOVERY_CHECKLIST.md`) |
Nenhuma etapa deste plano grava, apaga ou formata partição.

## Pesquisa: PackageManager (API 25) com app em /system/app e versão maior em /data
Fonte: conhecimento do AOSP 7.1.x (`services/core/java/com/android/server/pm/PackageManagerService.java` e `Settings.java`). **O código-fonte não foi consultado offline nem confrontado com o aparelho; tudo abaixo é "provável"** e deve ser conferido com `dumpsys package <pkg>` (seção "Hidden system packages" e flag `UPDATED_SYSTEM_APP`) na central, somente leitura. Nomes de método citados de memória; números de linha deliberadamente omitidos.
1. **Atualização de app de sistema** (`installPackageLI` -> `replaceSystemPackageLIF`): a cópia nova vai para `/data/app`; o `PackageSetting` do system é movido para a lista de "pacotes de sistema desabilitados" (`Settings.disableSystemPackageLPw`) e o app recebe `FLAG_UPDATED_SYSTEM_APP`. A assinatura precisa coincidir com a da cópia do system (`checkDowngrade`/`compareSignatures`); chave diferente = `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. (provável)
2. **Boot seguinte** (`scanPackageLI`/`scanPackageDirtyLI`, em `PackageManagerService`): o scan de `/system/app` encontra o APK e vê `updatedPkg = Settings.getDisabledSystemPkgLPr(...)`. Se o `versionCode` do system for **menor** que o do `/data`, a cópia do system é ignorada com o aviso "Package … at … ignored: updated version N better than this M" e vale a de `/data`. Se for **maior**, o PM "volta para a partição de sistema": remove a cópia de `/data` (`removePackageLI` + `cleanUpResourcesLI`), reabilita o system (`Settings.enableSystemPackageLPw`) e registra aviso. Nesse caminho o diretório de **dados não é apagado** (provável). **Versão IGUAL: não verificado** — a comparação é `<` ou `<=` conforme a release do AOSP, então com vc igual a cópia vencedora pode ser a do system ou a de `/data`; a 0.3 só diz que, com vc igual, "o app não mudava" (compatível com os dois casos, pois a versão é a mesma). Conferir com `dumpsys package` na central antes de depender disso. (provável)
3. **Downgrade**: `adb install -r` com vc menor que o instalado -> `INSTALL_FAILED_VERSION_DOWNGRADE`; `-d` só vale se o build for debuggable (`Build.IS_DEBUGGABLE`) **ou** o app tiver `FLAG_DEBUGGABLE` (checagem presente no N, de memória). Mesmo permitido, um vc abaixo do do system é descartado no boot seguinte (item 2). Coerente com a regra de piso de versionCode da 0.3. (provável)
4. **Remover a atualização de `/data`** (`pm uninstall <pkg>` num app de sistema atualizado = `deletePackageLIF` -> `deleteSystemPackageLIF`): apaga a cópia de `/data`, reabilita e reescaneia a cópia do system (volta ao "de fábrica"), e **apaga os dados do usuário** (sem `DELETE_KEEP_DATA`). Concessões de permissão **de runtime** do app (perigosas) deixam de valer; permissões de instalação são reconcedidas pelo manifesto. O Shell tem `targetSdk 34` (`android/app/build.gradle:57`), logo está no modelo de permissões de runtime do API 25: após a volta ao system pode ser preciso reconceder (ex.: localização/telefone) — `pm grant` ou pela UI. (provável; efeito exato nas concessões: não verificado)
5. **Reset de permissões ao gravar a ROM**: a receita mantém `ro.build.fingerprint` (o rombuilder recusa alterá-lo), então o PM não deve tratar o boot como "upgrade de plataforma" e `DefaultPermissionGrantPolicy` não deve rodar de novo (provável); concessões de runtime existentes devem permanecer enquanto o pacote e o UID forem os mesmos. Não verificado.
6. **Remover um APK do `/system` que tem atualização em `/data`** (caso Chrome/YouTube se foram atualizados pela Play): no construtor do PM, apps "possivelmente removidos por OTA" têm a entrada de sistema desabilitada apagada e, se a atualização existir, ela **continua instalada como app comum** ("revoking system privileges" — `FLAG_SYSTEM` removido); se não existir, o app e seus dados são limpos ("no longer exists; removing its data"). **Consequência prática:** `remove_app` de Chrome/YouTube pode **não** remover o app se houver cópia em `/data` — checar `pm path com.android.chrome` (duas linhas = há atualização) antes. (provável)
7. **Onde conferir sem escrever nada**: `dumpsys package br.os308.shell | grep -E "flags=|versionCode|codePath|Hidden system"`; `pm path <pkg>`; `pm list packages -s -f`. Todos Tipo B (somente leitura, central ligada).

## O que falta (nada disso foi feito)
1. **APK 0.5.7 consolidado** (a receita aponta o vc 19 como provisório; o vc do system vira o piso: o próximo precisa ser maior que o da `/data` do carro, hoje vc 19 instalada ou pendente conforme `STATUS.md`); regenerar com `--shell-apk` e atualizar hashes. **Imagem só depois.**
2. Ler `FEATURE_SWITCH` e `/cache/Carkit_Uninstall.ini` na central (Tipo B) — é o que promove dvd/preview360/hdback para conservador (ou os exclui).
3. `pm path` de Chrome/YouTube (cópia em `/data`?) e a conferência do item 7 acima.
4. Estender `rom/inject.sh` para `remove_app`/`add_file` **sob ADR** (hoje ele recusa); definir se `mode: disable` do rombuilder (mover para `/system/.308os-removed`) é o mecanismo aceito.
5. Teste em tempo de execução reversível (R0) de cada item com CAN, rádio, BT, ré e MCU conferidos; ensaio de recuperação (R2/R3) antes de qualquer gravação.
6. ~~Acrescentar `com.nwd.update` a `rombuilder.PROTECTED`~~ — **feito** (já consta em `PROTECTED`; coberto por `essential_checklist`, ver `ROM71_CANDIDATE_0.4.md`).

## Decisões para o arquiteto (Opus)
1. Referência de **catálogo** do fabricante conta como dependência? Padrão atual: não (senão todos os candidatos caem para experimental/excluído e o conservador fica só com a privacidade). `--strict-weak` mostra o efeito oposto.
2. Chrome no conservador: aceitar. O WebView ficou resolvido offline (Chrome não é provedor; confirmado); resta o item 6 da pesquisa (cópia em `/data` por atualização da Play; `pm path`, Tipo B).
3. Privacidade por hosts: incluir na ROM (opcional) ou só documentar.
4. Ajuste da guarda (`com.nwd.update`) e ADR para estender o construtor (itens 4 e 6 de "O que falta").
5. Dica de FEATURE_SWITCH (`FactoryRuleConfig.xml:10`): tratar como informação, nunca como autorização.

Status: **candidata offline, nenhuma instalação autorizada.**
