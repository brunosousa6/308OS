# 308 OS — Auditoria profunda da ROM e plano de avanço OFFLINE

**Data:** 2026-12-09  |  **Repositório:** https://github.com/brunosousa6/308OS  |  **Referência auditada:** `bc34366d0e9f1bdf51bc51a7678ea70996e870f6` (`main`, 2026-12-09)

> Escopo: auditoria estática independente do código GitHub + leitura dos relatórios de build publicados. Não recebi os bytes dos `system.img`, APKs e backups locais, portanto NÃO reexecutei os gates sobre a imagem real. Não há autorização de flash, OTA, bootloader, MCU, abertura de serial em concorrência ou escrita para a caixa Raise. Um relatório `APROVADO_OFFLINE` não significa que a imagem inicia na central.

## 0. Veredito executivo

1. **ROM 0.4-minimo vc33 = APROVADO_OFFLINE pelo relatório do Claude**, não por inspeção binária independente minha. `system_308os-7.1-0.4-minimo.img`, **2.147.483.648 bytes**, SHA-256 `4d3c356ab3dcbfcb18c6bdefc9b18063b1222d8e6dd4e3c8416cf5c3896fdffc`. Fonte: `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md` e commit `bc34366`.
2. Build de origem `backups/session_20261127_175531/system.img`, SHA-256 `ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49` (consta em manifest/receitas); é a **mesma central**. APK do Shell **vc33** `1ab4e749d71c44c0414a81fa86ed1b900198bb8ba1979b9a1e4c715ea03e7fe6`, certificado SHA-256 `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681` (Android Debug; NÃO substituir chave inadvertidamente).
3. Diferencial da ROM mínima: adicionar `/app/Os308Shell/Os308Shell.apk`, definir `persist.nwd.launcher.default=br.os308.shell` e `ro.308os.rom=7.1-0.4-minimo`. **Não há integração nova com a Raise, debloat, otimização comprovada de kernel/serviços ou garantia de melhora OBD**.
4. `rom/fsck_gate.sh`, `rom/inject.sh`, `rom/check_images.sh` e testes e2e em WSL receberam correções P0 na `main` em `7992a5a` e `bc34366`: validação `e2fsck` 0/4, destino restrito, limpeza `.part`, manifesto e allowlist; controle negativo exit 6; em 2 GiB houve +2 entradas, 0 removidas, 1 arquivo alterado (`build.prop`), xattr_diff=0.
5. **Candidato conservador vc23** (SHA `c9ab8118…`) = **REPROVADO_OFFLINE**, por APK antigo, ausência de manifesto de build e debloat não testado. **Não substituir o mínimo pelo conservador.**
6. **USB F:** SHA-256 divergente na 1ª leitura (`128901a6…`) e correto nas 2ª/3ª leituras. Não presumir estabilidade. Executar cópia nova, ejetar, reconectar e recalcular SHA-256 em outra sessão; se qualquer divergência, trocar mídia; nunca usar como instalador.
7. **R2 e R3 NÃO COMPROVADOS**. Não existe caminho de restauração demonstrado na K2001N; nenhuma gravação está autorizada. O USB presente é STAGING INERTE, não update.zip.

## 1. Arquitetura REAL e linha de corte

| Camada | Como funciona | O que NÃO mudar no primeiro flash |
|---|---|---|
| BootROM Allwinner/R40 | Busca boot0; modo FEL da família via USB OTG | BootROM é máscara, não gravável |
| eMMC antes da primeira partição | Boot0 + TOC1 com U-Boot 2014.07 NWD + DTB | Boot0/TOC1/DRAM/PMIC/U-Boot |
| `boot` | Kernel original Linux 3.10.65, ramdisk NWD, DTB via U-Boot | `boot.img` e drivers/HAL |
| `recovery` | Recovery NWD independente, com adbd/console; retorna ao Android em poucos segundos sem operação | `recovery.img`, init e scripts que o possam regravar |
| `system` (ext4, 2 GiB) | Android 7.1.1/API25, GMS, WebView, apps e serviços NWD, Shell injetado | framework/SystemUI, radio, áudio, GOC, USB/AA, câmera, CAN/MCU |
| `carconfig` | `/nwdappconfig`; contém APK ativo `CanAllInOne.apk` da NWD assinado por chave da plataforma | **Não tocar.** ROM `/system` não substitui este serviço. |
| `/data` | Atualizações e dados do Shell, histórico, aplicativo de projeção | Preservar se possível; histórico de viagens antigas é dispensável por autorização do usuário, **não** backups firmware |

**Não confundir:** Android 10/11 em `rom/a10` é uma PESQUISA distinta. O QEMU `BOOT_OK` resulta de kernel 6.12 + initramfs Linux sintético num emulador, não do Android 10 na K2001N e nem da ROM 7.1 vc33 iniciada. Não gastar esforço com A10 agora.

## 2. Auditoria dos arquivos da esteira

**Analisados:**
- `rom/308os-7.1-0.4-{minimo,conservador,experimental}.json`;
- `rom/inject.sh`, `rom/inject_plan.py`, `rom/check_images.sh`, `rom/fsck_gate.sh`;
- `toolkit/rombuilder.py`, `toolkit/romprofiles.py`, `toolkit/recovery_lab.py`, `toolkit/fwlib/pathguard.py`;
- `tests/test_rom_e2e_wsl.py`, `tests/test_rom_inject_plan.py`, `tests/test_rom04_checklist.py`;
- `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`, documentos NWD/boot/recovery e logs de campo.

### O que melhorou, CONFIRMADO no código da main

- Cópia do `system.img` original; usa `debugfs -w` **somente na cópia**, não reconstrói ext4 a partir de árvore extraída pelo 7-Zip.
- SHA-256 do insumo comparado com manifesto, SHA-256 do APK de entrada, saída com `.manifest.json` e `.sha256`.
- Gates de `e2fsck -fn`: código 0 limpo, 4 tolerado só quando os problemas estão na linha de base. Códigos inesperados não são tratados como sucesso.
- `INJECT_OUT_ROOT` para testes e caminho real restrito a `firmware/builds`; validação de symlink/hardlink e `trap` para `.part`.
- `check_images.sh --recipe` falha se caminhos externos à receita aparecem/desaparecem ou se mudanças de `build.prop` escapam dos valores autorizados. Controle negativo real testado.

### Ainda é possível aprimorar OFFLINE (novas constatações)

**P0-A — Integridade de CONTEÚDO inalterado.** O `check_images.sh` compara árvore (modo, UID, GID, tamanho, inode), xattrs, build.prop e os blocos divergentes (estatística, sem mapa de pertencimento dos blocos a arquivos). Não há hash criptográfico de *todos* os arquivos não autorizados. Uma biblioteca existente alterada **com o mesmo tamanho, mesmo inode e mesmos metadados** pode escapar da allowlist atual. **Implementar manifesto por caminho de SHA-256 de conteúdo**, usando `debugfs`/dump (preservar links e arquivos especiais); exigir igualdade dos hashes de todos os arquivos fora da allowlist. Adicionar teste negativo alterando bytes de um arquivo in-place, preservando comprimento e modo; deve falhar. Importante: isso é um risco da cobertura do validador, NÃO evidência de alteração indevida na imagem vc33.

**P0-B — Metadados do APK têm de ser medidos.** O manifesto do `inject.sh` preenche `versionCode`, `versionName` e `signer_sha256` com os campos JSON da **receita**. O script confere o SHA do APK, mas não exige `apksigner`/parser de manifesto na etapa de geração para verificar que a identidade declarada coincide com **o APK efetivo**. Adicionar gate real (`apksigner verify --print-certs` + inspeção de `AndroidManifest` por aapt/apkinspect), comparando pacote, minSdk, versionCode, assinatura e flavor HOME da vc33. Testar receita com metadado deliberadamente falso e SHA correto.

**P1-C — Propriedades do Android.** `rom/inject_plan.py` recusa um subconjunto `BAD_PROPS`, mas não exige allowlist estrita. Para primeiro firmware, aceitar somente `persist.nwd.launcher.default` e `ro.308os.rom`, com tipos/valores válidos; rejeitar `ro.secure`, `persist.sys.*`, mudanças de Bluetooth/GPS/HAL e propriedades de identidade.

**P1-D — Falha silenciosa de dependências.** `rom/inject_plan.py` tenta importar `romprofiles.essential_set([])` e engole `Exception` com `pass`. Isso preserva a lista base PROTECTED mas pode omitir uma guarda adicional da análise. Mudar para falha fechada ou aviso/gate explícito que impeça promoção.

**P1-E — Build/reports e documentação.** `docs/firmware/ROM71_CANDIDATE_0.4.md` e `ROM71_CANDIDATE_0.4_PLAN.md` continuam informando "imagem não gerada"/vc19; confrontar com `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`. Gerar documentação a partir do manifesto ao invés de manter valores manuscritos. Fechar a suíte PowerShell que terminou por falta de memória; dividir por grupo sem alterar testes e registrar resultados.

**P1-F — Uso indevido do modo "sem receita".** `check_images.sh` sem `--recipe` é intencionalmente INFORMATIVO para a allowlist e pode retornar 0. Para promover imagem, o script de build CI deve exigir SEMPRE `--recipe`; teste que uma aprovação nunca foi emitida por verificação sem receita.

**P1-G — USB staging e segurança de cópia.** Corrigir/reprovar a unidade F em leitura inconsistente, hash após ejetar/remontar, confirmar arquivos de atualização ausentes (`update.zip`, `nwd_update_param.xml`, `recovery.nwd` ou argumentos de wipe). Staging não é instalador.

**Não otimizar cegamente o número de bytes alterados**, porque operações ext4 via debugfs podem alterar metadados/blocos. O critério é preservação de caminho/conteúdo/metadado de itens não permitidos, não quantidade de blocos físicos.

## 3. Vehicle Bridge — caminho para o objetivo mais importante

### O que os logs e o código já provam

- A Raise conversa com `com.nwd.can.setting` em **`/dev/ttyS4` a 38400**, exclusiva do serviço NWD. O 308 OS já recebe parte dos dados via AIDL (CarInfo, abertura, etc.); **não abrir ttyS4 concorrente**.
- O APK ativo da NWD é `carconfig/app/.app/CanAllInOne.apk` (SHA `351d63fc…`) assinado pela plataforma NWD. `TripInfo` é repassado só a callbacks *dentro do processo*; a AIDL externa não publica Trip A/B completo. Root/priv-app ou modificação de `/system` não criam essa API automaticamente.
- Existem quadros da Raise na UART **formato FD**, tipos `0x33` instantâneo/autonomia, `0x34` Trip A, `0x35` Trip B (NÃO confundir com IDs CAN PSA reais). A NWD envia consulta `FD048F33C6`, `FD048F34C7`, `FD048F35C8` ao abrir a tela de viagens. `0x34` foi visto espontaneamente; `0x33/0x35` sob pedido nas capturas disponíveis. A emissão pelo nosso app permanece proibida até ADR/autorização específicos.
- Há código existente `NwdTripFrame`, `NwdTripLog`, `NwdTripStore`, `RaiseTrip`, `RaiseConfidence` e correlação Python `toolkit/raisecorr.py`.
- O parser de campos FD possui evidências de 2026-12-06 (`RAISE_CAPTURE_ANALYSIS.md`). Alguns campos/unidades têm evidência mais forte, mas nunca extrapolar para dados sem validação ou para atualização contínua.
- A leitura via logcat exige `READ_LOGS` e `canapp_debug=1` lido no início do serviço; ativar a chave pode aumentar logs e acionar upload/telemetria NWD. Não usar como fonte 24/7 sem viabilidade e consentimento avaliados; manter offline o trabalho atual.

### Trabalho que pode ser concluído agora, sem o carro

1. Construir **Vehicle Bridge v1 em modo estritamente passivo** a partir de gravações reais e simuladas já existentes, não dependente de uma nova ROM: entradas AIDL CarInfo e logcat Raise, saídas tipadas por sinal com `{valor, unidade, origem, timestamp, TTL, validade, grauDeConfianca}`.
2. Reutilizar `NwdTripFrame` e `RaiseConfidence` sem inventar comando CAN. Integrar aos modelos de cockpit/Trip A/B/consumo/autonomia com dados faltantes exibidos como indisponíveis, nunca zero fictício.
3. Testes automáticos: checksum inválido, frame truncado, ordem invertida, duplicado, `0xFFFF` e `0x1999`, data civil alterada, leitura com atraso, sessão antiga, ACC/reinício, sem resposta, escala/unidade, 0x34 espontâneo, 0x33/0x35 ausentes, gocsdk indisponível.
4. Registrar **viabilidade dos canais de captura**: AIDL CarInfo = parcial; `canapp_debug` = pesquisa/temporário; acesso ao arquivo de log NWD = hipótese a verificar; hook binário no APK assinado / patch da NWD = **não implementar na primeira ROM**. Não criar dependência arquitetural de dados que dependam de TX ou logs permanentes.
5. Gerar demo reprodutível no AVD/API25 com reproduções de capturas reais e informação de proveniência visível. Teste em simulador NÃO significa testado no carro.

**Entrega:** API e parser com testes reproduzíveis, matriz por sinal (medido/provável/indisponível), relatório de lacunas e ADR de alternativas futuras. Não adicionar serviço à ROM 0.5 até comprovar que o canal definitivo atende o uso.

## 4. Estabilidade do OBD sem trocar ROM

- O adaptador antigo ELM327 v2.1 apresentou ~38% das respostas `010C` com dados, lacuna máxima 79 s, 6 reinits em ~5 min, e o protocolo auto após resposta real `A5` = ISO 14230-4 KWP fast init. Não fixar `ATSP6` (CAN) por engano.
- Encontramos em campo um **processo vc27 órfão** que concorreu ao ELM e manteve o SQLite de viagens. Isso pode explicar uma parte da disputa de recursos, embora NÃO prove a causa de todos os NO DATA.
- Classes em uso: `BluetoothTransport`, `TimedConnect`, `GocSppGate`, `ObdLink`, `MyTripService`, `NwdTripLog` — manter single-flight. Um singleton Java dentro de processo NÃO protege contra processo duplicado.

**Tarefas offline:**
1. Auditar criação de processos/flavors/activity/service, deploy (`PrepareUpdateReceiver`/`14_deploy_apk.ps1`) e travamento de banco; implementar **um único proprietário cross-process** dos recursos OBD, NWD logcat e viagem com trava interprocesso adequada/IPC e testes de morte e retomada; não interromper serviço NWD.
2. Criar Digital Twin com adaptadores ELM bons/ruins, falhas de prompt, NO DATA em burst, KWP, AUTH_FAIL SPP, socket que retorna tarde, ACC, chamada/reverso, AA e concorrência de dois processos.
3. Instrumentar métricas comparáveis para o próximo teste físico com o segundo adaptador: % DATA RPM, latência, maior lacuna, reconexões, socket abandonado, impacto em HFP/A2DP.
4. Não mudar a pilha BT proprietária GOC, nem afirmar que a ROM resolverá por si só a instabilidade. Teste A/B real depende do carro.

## 5. Desempenho e qualidade sonora: o que pode/ não pode agora

- Um snapshot antigo mediu Chrome+YouTube em ~242 MiB **RSS**, não PSS nem ganho real de memória: RSS inclui páginas compartilhadas e pode superestimar poupança. Android WebView do fabricante = `com.android.webview`, distinto do Chrome, mas dependências dinâmicas não estão totalmente testadas. **Não promover `conservador`/`experimental` sem ensaio reversível no carro**.
- Suspeita de thread GPS consumindo ~200% CPU no `system_server`; investigar logs e HAL antes de alterar driver/propriedade ou desativar serviço.
- Android Auto som passou parcialmente em campo no vc33 sem falhas importantes; rádio FM, BT, player e A/B DSP ainda não foram ouvidos/testados. **Não mexer em HAL, sample-rate ou GOC** enquanto não houver medições.
- Offline: preparar scripts de perfil CPU/PSS/USS/IO, boot até HOME, ACC sleep/resume e áudio underrun, sem execução física; criar alvos de comparação vs firmware original. Confirmar compatibilidade com API25/ARMv7.

## 6. Boot e recuperação — requisitos físicos e trabalhos preparatórios offline

**Cadeia documentada:** BootROM Allwinner → `eGON.BT0` (boot0 em offsets eMMC 8 KiB/128 KiB) → TOC1 com U-Boot NWD 2014.07 e DTB → `boot` com kernel 3.10 → Android. Imagens de boot0/TOC1/DTB foram coletadas em `backups/boot_regions_20261130_175057` (segundo `K2001N_HARDWARE_MATRIX.md`), apesar de checklists antigos ainda dizerem que faltam. Reconciliar hashes locais e atualizar estado; não refazer por hábito.

- **R0:** os arquivos de backup foram verificados em relatórios; reconciliar status D1/segunda cópia (há divergência entre `ADR-010`, `RECOVERY_CHECKLIST.md` e `ROM_BUILD_PLAN.md`).
- **R1:** rollback do aplicativo conhecido para falha em `/data`, insuficiente para `/system` corrompido.
- **R2:** recovery NWD independente, MAS jamais foi comprovado com conexão de restauração USB/console; sem argumentos ele pode reiniciar após segundos. Preparar checagem de BCB `/misc`, `/cache/recovery/command`, `update.zip`, teclas ADC, mapas OTG, retorno sem escrita, plano de restauração e cancelamento.
- **R3:** FEL existe na família Allwinner via OTG (`1f3a:efe8`), porta física da nossa placa não identificada. Não usar cabo USB-A para USB-A host↔host; nada de tocar bootloader/MCU.
- **OTA:** `system.img` em pendrive não é `update.zip`. `sideload` NÃO ignora assinatura: chaves do recovery `/res/keys` precisam corresponder à chave privada OTA. `test-keys` no fingerprint da NWD e chave Debug do APK não provam a chave OTA. Investigar *offline* chaves/certificados e existência de pacote original compatível; sem chave/método validado, reportar BLOQUEADO.
- A saída imediata é **dois artefatos separados**: ROM `STAGING` inerte + um roteiro de RECOVERY, não pendrive instalador.

## 7. Fila de execução offline (autonomia de Claude Code)

| ID | Prioridade | Ação | Gate/entrega |
|---|---|---|---|
| O-00 | P0 | Congelar baseline `bc34366`, comparar working tree, inventariar hashes locais de ROM, original, USB F | `OFFLINE_BASELINE.md`, manifesto reconciliado; nenhuma escrita no carro |
| O-01 | P0 | Checar USB F após reinserção e novo hash; gerar 2ª cópia confiável | `STAGING_VERIFY.txt`; qualquer divergência = BLOQUEADO para uso |
| O-02 | P0 | Criar gate por SHA-256 de conteúdo de todo arquivo não alterável no `check_images.sh` | fixture *same-size tamper* precisa falhar; test real e2e em 2 GiB |
| O-03 | P0 | Conferir `apksigner`/`aapt` vs APK real e manifesto gerado | teste negativo assinatura/metadado falso falha |
| O-04 | P0 | Fortalecer allowlist de propriedades, checagem fail-closed das dependências | tests negativos `ro.secure`, `persist.sys.*`, grafo indisponível |
| O-05 | P0 | Fechar suíte de testes PowerShell por partes, sem matar PC por RAM | relatório com total, skips e falhas; sem falso verde |
| O-06 | P0 | Congelar `0.4-minimo vc33` imutável; não sobrescrever e não promover `conservador` | `APPROVAL_OFFLINE.md` com limites claros |
| O-07 | P1 | Construir Vehicle Bridge passiva replay-first no app, com fixtures Raise reais | teste de 0x33–0x35, TTL/unidade/confiança/proveniência; zero TX |
| O-08 | P1 | Corrigir recurso OBD/viagem para owner único entre processos e no deploy | teste de concorrência e crash/restart; nenhuma telemetria falsa |
| O-09 | P1 | Preparar plano de medição CPU/PSS, áudio, GPS, AA-FM-BT | comandos apenas leitura e gates para próximo campo |
| O-10 | P1 | Auditar recuperação/OTA/assinatura offline e reconciliar os backups de boot | `RECOVERY_READINESS.md` com questões a validar fisicamente |
| O-11 | P1 | Gerar 0.5 candidato OFFLINE somente se componentes P1 comprovados, mantendo sistema NWD original | diff allowlist novo, API25/AVD, rollback, hashes, zero flash |
| O-12 | P1 | Atualizar `STATUS`, `SESSION_HANDOFF`, `STATE_MATRIX`, docs ROM 0.4 desatualizadas | fonte única de verdade e lista da próxima visita |

**Ordem de execução:** O-00/01/02/03/04/05/06 antes de considerar uma nova imagem; O-07/08/09/10 em paralelo sob máximo 2 agentes; O-11 somente após critérios; O-12 no fechamento. Não recriar a 0.4 que já está aprovada; preservar SHA e binários originais.

### Regras de eficiência para o Claude

- Claude Code = arquiteto, aprovador e integrador. Codex = executor preferencial em agentes; selecionar modelo barato para tarefas mecânicas e mais capaz para engenharia reversa; **máximo 2 agentes simultâneos**.
- Usar RTK, Caveman, Graphify, Superpowers quando instalados e pertinentes; não gerar overhead se a ferramenta não estiver disponível. Instruir agentes a ler só arquivos necessários, passar *findings + diff + testes*, não reproduzir logs inteiros.
- Conservar commits pequenos e coesos, não misturar ROM e UI; sem push prematuro de imagens/backups/logs sensíveis; jamais versionar o binário `system.img` do fabricante.
- Fonte única: `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`, commit `bc34366`, receitas regeneradas, manifestos locais. Atualizar documentos legados ou marcá-los HISTÓRICO para evitar conflitos.
- Veredictos estritos: `PASSOU_OFFLINE` / `PASSOU_AVD` / `NÃO_TESTADO_CARRO` / `BLOQUEADO_FLASH`. Nenhum relatório declara `PASSOU_CAMPO` sem carro.

## 8. Critério de visita — o que precisa sobrar de trabalho físico

| Físico necessário | Pré-condição preparada offline | O que medir/comprovar |
|---|---|---|
| Recuperação R2 e USB OTG | Roteiro seguro BCB/cache/teclas/USB, mapa board | Entrar, comunicar, voltar e demonstrar rota de restauração sem arriscar a única placa |
| Eventual FEL R3 | Cabos/pontos revisados e plano não destrutivo | ID USB `1f3a:efe8` e acessibilidade da porta; não gravar eMMC |
| Adaptador OBD novo | Twin, logging, app novo com single-owner | DATA RPM, maior gap, AUTH_FAIL, reconexões e coexistência com telefone |
| CAN Raise e painel | Parser/replay e matrizes de unidade já prontos | 0x33/0x34/0x35, espontaneidade, unidade, Trip A/B, consumo e autonomia |
| Desativação Chrome/YouTube | Baseline PSS e passos reversíveis | Efeito em rádio, ré, AA e desempenho real; ativar novamente ao menor problema |
| Áudio/GPS/ACC | instrumentos read-only | A/B AA-FM-BT, CPU GPS, boot, sleep/wake, HUR, câmera de ré |

**Regra de liberação:** firmware somente com R0 confiável, R2 efetivo validado para falha em `/system` (e rota de contingência adequada ao nível de risco), imagens origem/candidata com SHA conferido em mídia estável, método de instalação confirmado para esta K2001N e autorização separada do usuário. *Uma imagem offline aprovada não equivale a um pacote instalável.*

## 9. Comando orientador a colar para Claude Code

> Use este arquivo como especificação executiva e auditoria técnica. Leia primeiro `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`, `SESSION_HANDOFF.md`, `rom/{inject,check_images,fsck_gate,inject_plan}.sh` (corrigir extensão: `inject_plan.py`), `toolkit/romprofiles.py` e os testes de ROM. Identifique a revisão atual do workspace e reconcilie com `bc34366`. Faça O-00 a O-06 com autonomia; depois avance O-07 a O-10 usando no máximo 2 agentes com Codex como executor preferencial, mínima saída de tokens, RTK/Caveman/Graphify/Superpowers onde instalados e pertinentes. Priorize RESULTADO e testes adversariais reais. Não reinstale/flash nada na central, não escreva na UART, não monte `update.zip` autoexecutável e não mude MCU/boot/recovery/GOC/NWD. Preserve 0.4-minimo vc33 (SHA `4d3c356a...`) como baseline de laboratório. Só gere candidato 0.5 depois dos gates. Entregue README de estado, hashes, diffs, evidências, riscos e roteiro da visita; não confunda QEMU do Android 10 com boot real da ROM 7.1.

## Fontes auditadas

- https://github.com/brunosousa6/308OS/blob/main/docs/reviews/ROM_AUDIT_REAL_2026-12-09.md
- https://github.com/brunosousa6/308OS/blob/main/docs/firmware/BOOTCHAIN_PRESERVATION.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_CANSETTING_RE_2.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/RAISE_CAPTURE_ANALYSIS.md
- https://github.com/brunosousa6/308OS/blob/main/docs/recovery/RECOVERY_CHECKLIST.md
- https://github.com/brunosousa6/308OS/blob/main/docs/recovery/CACHE_UPDATE_ZIP_RE.md
- https://github.com/brunosousa6/308OS/blob/main/rom/inject.sh
- https://github.com/brunosousa6/308OS/blob/main/rom/check_images.sh
- https://github.com/brunosousa6/308OS/blob/main/rom/inject_plan.py
- https://github.com/brunosousa6/308OS/blob/main/tests/test_rom_e2e_wsl.py
- https://source.android.com/docs/core/ota/sign_builds
- https://docs.u-boot.org/en/v2024.07/board/allwinner/sunxi.html

**Importante:** se a `main` avançou após `bc34366`, rever deltas antes de aplicar correções; nunca presumir que o checkout atual coincide com esta auditoria.
