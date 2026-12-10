# 03 — Backlog noturno N00–N17: executar continuamente, sem inventar conclusão

**Regra:** cada item gera `TASKS.md` atualizado, código/documentação, testes locais direcionados, evidência com caminho/hash, commit pequeno e estado em `ENTREGA_ROM_05/PROGRESSO.md`. O Claude principal **faz** implementação quando adequado e pode delegar a **até dois** subagentes Claude apenas tarefas independentes. Modelos/esforços em `04_AGENTES_ESFORCO_SKILLS.md`.

Legenda: `P0` bloqueia release; `P1` objetivo funcional; `P2` otimização se não prejudicar P0/P1. Estados: `TODO / EM_ANDAMENTO / TESTADO_OFFLINE / TESTADO_AVD / BLOQUEADO_CAMPO / FALHOU / CONCLUIDO`. **Não marcar CONCLUIDO um objetivo físico sem teste físico.**

## Onda A — congelar o conhecido e organizar provas

### N00 — Sessão, baseline e segurança do workspace (P0)
- **Executor:** Claude principal (Haiku baixo para triagem opcional). **Dependências:** nenhuma.
- Confirmar HEAD, worktree, `android/version.properties`, ROM 0.4, APKs 33/34, dimensões e SHA da base original; verificar espaço em C:/F: e WSL, e disponibilidade de ferramentas sem downloads desnecessários.
- Não apagar cache ou pasta de outro usuário automaticamente; não reformatar pendrive. Se não houver espaço, preparar limpeza **apenas de temporários gerados pela própria esteira e confirmados como descartáveis**; nunca limpar originais.
- Rodar `scripts/verificar_repositorio.py` deste pacote; iniciar `ENTREGA_ROM_05/PROGRESSO.md` e `gates.json` com tudo PENDENTE.
- **Aceite:** baseline JSON e hashes presentes, nenhum arquivo original modificado; lista de faltantes. **Saída:** `baseline.json`, resumo paths. **Gate:** G00.

### N01 — Reconciliar contradições de status/recuperação (P0)
- **Executor:** Claude principal/Haiku baixo; paralelo a N02.
- Corrigir as referências após instalação 0.4: STATUS, RECOVERY_READINESS, STATE_MATRIX, SESSION_HANDOFF, fila de campo; manter histórico com datas. Separar rollback via Android ADB do recovery acessível após bootloop.
- **Aceite:** estado “ROM 0.4 instalada” comprovado, “recuperação sem Android não comprovada”; nenhuma alegação de R2/R3 aprovada sem teste.

### N02 — Inventário OEM dos quatro aplicativos + hardware (P1)
- **Executor:** Claude+subagente `reverse-engineer` Sonnet baixo/médio; paralelo a N01.
- Na árvore JADX de `firmware/extracted/S212101/`, mapear **nome real de pacote, Activity de entrada, Service, Provider, Binder, receiver, configurações persistidas** e as permissões de: Config Info Car, Info Car, Ferramentas/parear OBD e Telefone. Confirmar por manifest e chamadas reais; não deduzir pacote apenas pelo nome do ícone.
- Mapa: `com.nwd.can.setting`, `com.nwd.factory.setting`, `com.nwd.android.phone`, `com.bt.bc03` e outros descobertos. Catalogar onde está `FactoryConfig.ini`, perfis CAN, qual valor ativo, interfaces permitidas e restritas.
- **Aceite:** `docs/research/NWD_APPS_CONTROL_MATRIX.md` (com referências a arquivo:linha e grau de confiança); interface de pareamento e Info Car descritas sem segredo. **Gate:** G02.

## Onda B — funcionalidades de controle (sem tocar na central)

### N03 — Diagnóstico Bluetooth/GOC/OBD2 por camadas (P1, maior prioridade funcional)
- **Executor:** Claude principal Sonnet médio; `log-analyzer` Haiku baixo para classificar logs em paralelo. **Dep.:** N00.
- Reutilizar `BtPreflight`, `BluetoothTransport`, `ObdOwnership`, `Obd2VehicleProvider`, `TimedConnect`, `ObdCause`, `ObdLinkState`, `ELM_STABILITY_ANALYSIS`, `NWD_BT_SPP_OBD`.
- Criar pipeline de evidência separando: GOC ativo, adaptador enumerado/pareado, RFCOMM solicitado, socket estabelecido, ELM aceita `AT`, ECU responde a PIDs permitidos, monitoramento estável, desconexão por chamada/ACC. Cada estado recebe erro tipado, timing monotônico, eventos sem MAC, UI de diagnóstico.
- **NÃO** substituir GOC nem fazer `SppConnect()` Binder como falso sucesso; TouchScan provou encaminhamento RFCOMM para GOC e `HCI_ERROR_AUTH_FAIL` no adaptador anterior. Não ocultar erro inicial num `retry` infinito. Respeitar travamento `fail-closed` e prioridade HFP.
- Testar falha de `BluetoothAdapter.isEnabled()/bondState` inconsistentes, socket bloqueado, cancelamento durante telefone, packet framing ELM, `NO DATA`, `?`, `STOPPED`, timeout, reinits escalonados, retenção de processo.
- **Aceite:** testes JVM novos + AVD com fake GOC; UI mostra qual camada falhou; sem regressão da trava. **Limite:** não afirmar que o adaptador real está estável sem campo. **Gate:** G03.

### N04 — Serviço Bluetooth OEM e pareamento (P1 condicional)
- **Executor:** subagente `reverse-engineer` Sonnet médio em módulo isolado; **dep.: N02**.
- Analisar `com.bt.bc03` `BTFeature`, `BTManager`, `com.nwd.factory.obd.AbsBtMatchFragment`; mapear descoberta, PIN, pairing, conexão HFP, A2DP, SPP e o daemon XR829.
- Criar tela **de observação/estado e ações controladas**, com ação de parear **desativada** até contrato real comprovado. Não pedir acessos a agenda/contatos/SMS. Evitar gatilho `onBind()` com consultas AT# quando achado estritamente passivo for necessário.
- **Aceite:** chamadas suportadas em mocks e matriz TX vs RX com riscos. **Bloqueador:** sem teste físico, pareamento OEM programático fica atrás de feature flag OFF. **Gate:** G04.

### N05 — Info Car: Vehicle Bridge e Trip A/B (P1)
- **Executor:** Claude principal Sonnet médio; **dep.: N00**.
- Consolidar `VehicleBridge`, `NwdTripLog`, `NwdTripFrame`, `NwdTripStore`, `RaiseObservation`, `RaiseConfidence`; diferenciar `0x33/34/35` do protocolo Raise/NWD dos IDs CAN PSA. Usar capturas reais de 01/12, 04/12, 06/12 e 08/12 já existentes.
- Validar parser inteiro, checksums, sentinelas `0x1999/0xFFFF`, distância/unidade, contador, timestamps monotônicos, janela TTL, ACC, duplicate frames, origem e confiança. Apresentar no diagnóstico dados frescos e reais somente quando recebidos; replay do AVD com rótulo SIMULADO; **não promover automaticamente ao cockpit**.
- Abrir a tela OEM Info Car pode enviar `FD048F33C6`, etc. O 308 OS **não** gera tais quadros; sem `canapp_debug` permanente e sem segundo leitor de `ttyS4`.
- **Aceite:** replay reproduz resultados previstos, ZERO TX no código e no teste, sem dados fictícios. **Gate:** G05.

### N06 — Config Info Car: leitura/backup do perfil CAN (P1 condicional)
- **Executor:** `reverse-engineer` Sonnet médio; **dep.: N02**.
- Localizar preferências atuais da fábrica, carro escolhido, Raise/protocolo/canbox e tabela de resolução. Confirmar se são `Settings`, arquivo INI, Binder ou banco. Implementar **visualização read-only** na área de diagnóstico com export sanitizado; se não houver API pública, deixar painel “não acessível via app” e documento de estratégia.
- **Proibido** criar botões de alterar protocolo CAN nesta ROM. **Aceite:** leitura de configuração sem side effects em fixture/AVD, export não inclui dados pessoais; ou bloqueio honesto com evidência. **Gate:** G06.

### N07 — Rádio, volume e áudio NWD (P1)
- **Executor:** Claude principal Sonnet médio; paralelo N08 se módulos independentes.
- Reaproveitar `NwdMediaControl`, `NwdMediaGuard`, `NwdMediaBinderLink`, `NwdEqReference`, `NwdMediaMonitor`; estudar `openlauncher_custom` NWD AIDL e `VolumeController` **somente como referência para API33 Qualcomm**, confrontar com nosso firmware API25 T3.
- Investigar no próprio `com.nwd.setting.service` se existem os receivers de `ACTION_REQUEST_SET_SYSTEM_VOLUME` e `ACTION_SET_MUTE`. **Não ativar código específico da G5 no carro** sem confirmação de receiver/semântica e rota.
- Desenvolver diagnóstico de fonte/mute e confirmação de estado, rotina de transição AA→FM→BT→FM→AA no simulador, regressão de ré/chamada, capacidade de salvar referência de EQ e restaurar via API OEM quando conhecida.
- PT2313/QN8035 foram identificados, mas **nenhuma escrita I²C**, nenhuma manipulação direta de driver; `isArmDsp=false` deve manter controles indisponíveis quando impossível. **Aceite:** testes de media guard e source arbitration; comportamento indisponível honesto. **Gate:** G07.

### N08 — Volante, telefone e ciclo de energia (P1)
- **Executor:** Claude principal ou subagente `android-developer` Sonnet baixo/médio, com isolamento do módulo `keys`/`phone`; paralelo N07 apenas sem arquivos compartilhados.
- Validar o receptor `ACTION_KEY_VALUE` com `extra_key_value`; implementar modo *learn/read-only* sem duplicar ações enquanto a NWD nativa atende. Estados de chamada HFP/cancelamento OBD, readback da fonte e prioridade câmera de ré. Preparar simulações ACC off/on com release de recursos e boot receiver somente se comprovado compatível com API25.
- **Aceite:** zero comando de volante duplicado nos testes; nenhuma ação em ré/chamada que interrompa som vital; sessão de dados permanece íntegra. **Gate:** G08.

### N09 — Configuração da ROM e observabilidade integrada (P0)
- **Executor:** Claude principal Sonnet médio; **dep.: N03, N05, N07** (pode antecipar skeleton).
- Criar arquivo próprio **read-only** `rom/overlay/308os/rom_features.json` com defaults conservadores, parser validado e painel `ROM → serviços → origem → estado → erro → hash`, sem expor identificação do veículo. Integrar os adapters do 308 OS em único lugar; nenhum loop paralelo de leitura da UART/GOC.
- Política: ferramentas incompletas behind flag OFF; o app não pode se declarar plenamente independente da NWD. Se necessário um background service, implementar e provar AVD API25 e startup sem root/privileged UID. **Aceite:** service lida com reboot, falhas de Binder, coleta restrita sem dados pessoais; testes do parser de configuração. **Gate:** G09.

## Onda C — integrar, provar, gerar ROM física

### N10 — Testes dirigidos, AVD e correções (P0)
- **Executor:** Claude principal + `test-runner` Haiku baixo; **dep.: N03..N09 conforme prontidão**.
- Rodar testes direcionados por módulo após cada alteração. Ao integrar, rodar JVM, Python, PowerShell, `lint`, instrumentação API25, replay de OBD/Raise e áudio; inspecionar telas Diag, media, fonte, telefone. Comparar baseline sem prometer campo. Se AVD API25 falhar, não esconda; corrigir e retestar.
- **Aceite:** zero falha nova, artefatos/logs de testes apontados com caminhos, screenshots de AVD quando úteis; G03..G09 fundamentados. **Gate:** G10.

### N11 — Audit trail / auditoria de privacidade e licenças (P0)
- **Executor:** `code-reviewer` Claude Sonnet médio, independente; **dep.: N03..N09**.
- Revisar ausência de comandos CAN/MCU, broadcasts indevidos, dados pessoais, receptor exportado sem controle, risco de ACL Android7, permissões novas, compatibilidade da chave de assinatura APK, dependência de serviço OEM, gravações em disco; revisão de licenças das referências GitHub.
- **Aceite:** checklist com evidências e severidades; todas críticas corrigidas ou desabilitadas. **Gate:** G11.

### N12 — Incrementar versão e build APK **APENAS como insumo da ROM** (P0)
- **Executor:** Claude principal Sonnet baixo; **dep.: N10 e N11**.
- `android/version.properties`: incrementar para vc35 se HEAD está em vc34, ou próximo `versionCode` superior real. Atualizar changelog, compilar `assembleEvalDebug/assembleLauncherDebug` ARMv7. `eval` é para laboratório/contingência, mas **não instalar na central**.
- Medir com `apksigner`, `aapt`, `tools/apk_candidate_check.py`: packageId correto, versionCode maior, minSdk<=25, assinatura **igual à instalada** (`7b38b249…eb681`), sem `-Pemu`. Copiar APK launcher íntegro para staging local fora do Git e atualizar receita só após hash medido.
- **Aceite:** APK novo passou; **não contar isso como release** enquanto N14 não passar. **Gate:** G12.

### N13 — Receita estrita da nova ROM 0.5 (P0)
- **Executor:** Claude principal + `firmware-engineer` Sonnet médio somente em arquivos disjuntos; **dep.: N09,N12**.
- Criar `rom/308os-7.1-0.5-integrado.json` baseado no original NWD, **não** no arquivo modificado 0.4. Diferenças estritamente permitidas: novo APK assinado; `system/etc/308os/rom_features.json` (se o injetor e a verificação permitirem com segurança); `ro.308os.rom=7.1-0.5-integrado`; `persist.nwd.launcher.default` preservado ou explicitamente ajustado. Nenhuma remoção de pacote OEM.
- Atualizar allowlist do injetor/verificador apenas para operações documentadas; testes negativos detectam adição/exclusão e modificação de conteúdo fora da receita, symlinks maliciosos e SHA divergente.
- **Aceite:** plano de injeção inspecionado, alterações autorizadas e diff esperado produzido, sem tocar em original. **Gate:** G13.

### N14 — Gerar e verificar `system.img` 0.5 real (P0)
- **Executor:** Claude principal; **dep.: N13**.
- Rodar injetor existente em diretório novo `firmware/builds/308os-7.1-0.5-integrado` sem reuso do output 0.4. Validar filesystem `e2fsck` e políticas, SHA-256 de arquivo preservado, tamanho da partição, conteúdo instalado e caminhos, conferência independente e controle negativo.
- **Aceite:** `system_308os-7.1-0.5-integrado.img` (nome final definido no manifesto), ext4 íntegro, SHA novo diferente da 0.4 e da original, conteúdo esperado medido, diff comprovado e P0=0. Se falha: não assinar/empacotar OTA de instalação. **Gate:** G14.

### N15 — Assinar pacote NWD + preparar USB (P0)
- **Executor:** Claude principal + `toolkit-developer` Sonnet baixo se precisar; **dep.: N14**.
- Reutilizar **exatamente** `rom/ota/build_ota.py` e `update-binary.sh`, formato whole-file já exercitado. Gerar ZIP `1_TESTE_nao_grava_0.5.zip` (mode verify), `2_INSTALAR_rom_0.5.zip` (mode write nova imagem) e `3_RESTAURAR_original.zip` (mode write imagem original intacta); hashes de ZIP+IMG e revalidação local conforme recovery `res/keys`.
- Na pasta nova de staging com SHA e manifests; em F: apenas se houver mídia montada e espaço, **sem formatar, sem remover 0.4, sem sobrescrever arquivos**. Releer hash após copiar, e preferir rechecagem depois de reconexão física pelo usuário. Não executar pacote na central.
- **Aceite:** 3 ZIPs verificados offline, tamanho/paths aderentes ao `/usbhost` NWD e 2 imagens (nova/original) com hashes, testes negativos de mutação e parser. **Gate:** G15.

### N16 — Auditoria de release e veredito honesto (P0)
- **Executor:** `code-reviewer` Claude Sonnet médio + Claude principal crítico Opus somente se houver conflito; **dep.: N14/N15**.
- Verificar hashes com processo independente, execuções testes, integridade das imagens, conteúdo da ROM, não inclusão de chaves/dados, boot/recovery/carconfig intactos, distribuição dos pacotes, capacidade de read-back no recovery, relatório de risco de bootloop.
- **Estados possíveis:** `CANDIDATA_OFFLINE_PRONTA_PARA_ENSAIO_SUPERVISIONADO` se tudo offline passou mas recovery independente continua não comprovado; `CANDIDATA_OFFLINE_COM_BLOQUEIO` se algum gate falha; `NAO_GERADA` se build não concluiu. **Jamais marcar `FLASHEAVEL_SEM_RESTRICAO` só por passar offline.** **Gate:** G16.

### N17 — Entrega e continuidade (P0)
- **Executor:** Claude principal, Haiku baixo somente para sumarização; **dep.: N00..N16 conforme possível**.
- Gerar `ENTREGA_ROM_05/RESUMO_EXECUTIVO.md`, `gates.json`, `SHA256SUMS.txt`, `manifest_release.json`, `DIFERENCAS_ROM.md`, `RESULTADOS_TESTES.md`, `PLANO_VISITA.md`, `FALHAS_E_PROXIMOS.md`. Arquivos reais grandes no PC, fora do Git; links/paths locais explícitos; pacote de instruções versionado.
- Atualizar STATUS/STATE_MATRIX/TASKS/SESSION_HANDOFF e commit/push de código e docs aprovados, sem binário ou segredo. Se não concluiu, deixar `NEXT_TASK.md` com comando seguro e estado exato; recomeçar automaticamente onde houver trabalho independente e seguro, sem repetir testes em loop.
- **Aceite:** uma pessoa consegue dizer se a ROM pode ser instalada, o que há nela, por quê, como a recuperaria se o Android rodar e o que fica pendente. **Gate:** G17.

## P2 opcionais (somente após P0 saudável)

- Investigação de Chrome/YouTube, GPS alto CPU e processo duplicado pelo `ps`/PSS histórico, sem desativar serviços em ROM 0.5 sem experimento reversível em hardware.
- Nova UI de configuração CAN só leitura com busca e export, não alteração de protocolo.
- Ferramenta de detecção de controles de volume por `ContentObserver` conforme referência openlauncher_custom, sem comandos automáticos.
- Testar formatos de OTA/manifest reprodutíveis e otimização de tempo de hash, nunca omitindo verificação para ganhar velocidade.
