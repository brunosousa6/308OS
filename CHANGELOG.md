# CHANGELOG

> Formato *Keep a Changelog*. Ao gerar um APK para a central: fechar `[Não lançado]` com versão, data e SHA-256 (ver `docs/RELEASE.md`).

## [Não lançado]

## [ROM 1.1.0-conectada] — 2026-12-25 · candidata, não gravada
- Leva o vc121 NORMAL, o CanAllInOne original e a correção de 2 bytes do `gocsdk_xr829` (ADR-031), que derrubava o Bluetooth em chamada com o OBD ligado.
- Imagem SHA-256 `8fd426cfdd05c91fe7aa01bc0d3de3a376aa7006b68490eb2d0a2f98f84f0321`.

## [1.1.0-onda2] — 2026-12-25 · versionCode 121 (interface nova e registro de fechamentos)
- Estabilidade: a tela não é recriada por orientação, modo de tela, toque ou rede; ouvinte repetido do Android Auto não vaza mais a tela; o modo condução termina quando o CAN silencia no zero.
- Todo fechamento do app fica em Caixa-preta, com versão, tela e pilha. A marca de sessão é regravada a cada troca de tela.
- Visual: painéis flutuantes e popups no lugar dos diálogos e avisos do Android; Ajustes com menu lateral; controles rápidos em blocos; Minimizar e Dividir opacos sobre o vídeo.
- Textos mais diretos em Diagnóstico, Android Auto, rádio e Manutenção ("Registre o último serviço").
- NORMAL `backups/apk/121_launcher_cc840780395a.apk` (sha256 `cc840780395a7f924752a4b8929b5f88bb992b772fe7ab1e2eee411d72f3cb86`). Não instalado.
- TESTE `backups/apk/121_launcher_TESTE_d873d84e4af7.apk` (sha256 `d873d84e4af7eab240d06fe26bd80f411e0fc0cfa9a32b3dfe2b476c107ce5c6`). Não instalado.

## [1.1.0-onda2] — 2026-12-24 · versionCode 120 (kit do carro, segunda parte, e revisão visual)
- **Corrigido:** abrir Viagens pelo cartão "Minha viagem" fechava o app. Reproduzido no emulador com a vc119, que está na central.
- Kit: um sinal por vez pode substituir a leitura de hoje, depois de comparado (K09). Motor pelo leitor (K10), desligado de fábrica nos dois APKs. Kit na Caixa-preta (K11). Distância e lado no estacionamento (K14). Aviso de carro chegando por trás (K15), desligado de fábrica nos dois APKs. Contagem do radar da frente, sem aviso (K16).
- O endereço do adaptador Wi-Fi deixou de aparecer na descrição e no erro de conexão.
- Visual: todas as telas revistas com peças comuns (interruptor, escolha, campo, selo, linha de dado, estado vazio e bloco recolhido). Laranja só para alerta; texto técnico recolhido.
- Elétrica, Saúde do motor, Freios, Pneus, Ar, Volante e Raio-X ganham as abas do Carro; antes não tinham saída na tela.
- Abas do Carro: Painel, Veículo, Computador, **Motor**, **Mais**. "Mais" é o menu, com Manutenção e Gráficos na frente; a Caixa CAN foi para ele e só aparece com a chave ligada.
- Texto claro e legível (4,5:1 ou mais) nos botões de destaque em Azul, Âmbar, Turquesa e Gelo. A escolha Dia/Noite some no Cockpit, onde não tinha efeito.
- **Auditoria independente:** nenhum achado crítico; cinco importantes, todos corrigidos. Depois de uma falha de escrita, apagar várias viagens volta a exigir a cópia. O aviso de histórico não salvo some quando a gravação volta. Lista de códigos sem resposta mostra "sem leitura", não "nenhum", e código vencido sai da tela. Freios sem verde antes de confirmar no carro.
- Auditoria, menores: Manutenção e Perfis bloqueados em movimento; SIMULADO sempre roxo; cartões do Início clássico sem texto cortado em 100% e 120%; lista de viagens em blocos de 60; backup das configurações gravado inteiro antes de ganhar o nome final; coleta da Caixa-preta não para com uma exceção.
- Limites da auditoria resolvidos: fechamento de viagem que não gravou é reenviado; retomada com leitura ruim não sobrescreve trechos; importar configurações pula o backup danificado e usa o anterior; apagar viagens limpa também a lista antiga em texto; Calibração bloqueada em movimento. Telefone continua abrindo em movimento, de propósito (atender e desligar).
- **Chamadas:** o OBD por Bluetooth agora sempre para durante a ligação; a opção de desligar isso saiu. Ela estava desligada na central, e o log de 14/12 mostra o Bluetooth caindo duas vezes na mesma chamada com o OBD ativo. Microfone mudo: causa provável é a mesma queda, a confirmar no carro.
- **Chamadas feitas por você:** o OBD agora é solto assim que o Bluetooth da NWD registra a discagem, sem esperar o aviso da NWD, que chega até 315 ms depois. A causa da queda é um erro no programa da NWD (`docs/research/BT_CHAMADA_OBD_20261225.md`).
- NORMAL `backups/apk/120_launcher_cd6c914c342d.apk` (sha256 `cd6c914c342dceb836f03d408ec32844f8a2a628e1d1879d7d41a55c03ce7d36`). Não instalado.
- TESTE `backups/apk/120_launcher_TESTE_19d6d88b7cf6.apk` (sha256 `19d6d88b7cf6453a6099e82e29b308517ea8522413b6bfff0bced2936eb5849a`). Não instalado.

## [1.1.0-onda2] — 2026-12-23 · versionCode 119
- OBD: o mapa de PIDs é lido já na primeira resposta depois de conectar, mesmo com o "OK" da busca de protocolo.
- Pneus: a edição some no modo condução; as quatro rodas continuam visíveis.
- NORMAL `backups/apk/119_launcher_ada8f9d694c5.apk` (sha256 `ada8f9d694c5d8cd4178cdff25050f44b154b2b9aaef2cc4ae5d9d2bb06f05fa`). Não instalado.
- TESTE `backups/apk/119_launcher_TESTE_5d73e678c655.apk` (sha256 `5d73e678c655f357fbd6892ac5c8b62f56f74f6af41b1f83092887195f67815f`).

## [1.1.0-onda2] — 2026-12-23 · versionCode 118 (kit do carro, primeira parte)
- OBD: `NO DATA` de dado que o carro não anuncia deixa de marcar a leitura como parcial (K02).
- Desempenho, marcha estimada e Saúde do motor, só com o que o OBD já lê (K03–K05). Escuta e tela do Kit do carro (K06–K08). Desligados de fábrica no NORMAL, ligados no TESTE.
- Telas Freios, Pneus e Ar do kit (K12, K13, K17), só com a chave do kit ligada.
- Folha ECO: ganha cor também em viagem com lacuna de OBD, se a cobertura for a mesma exigida pela média semanal (70%), com o aviso "parcial". A animação começa 0,7 s depois de a folha aparecer (antes, 4 s).
- NORMAL `backups/apk/118_launcher_1888ea3fb7a9.apk` (sha256 `1888ea3fb7a916696e8d0cf13969d57203a742346b30c1c45b63ea0990232c07`). Não instalado.
- TESTE `backups/apk/118_launcher_TESTE_611ba248b507.apk` (sha256 `611ba248b507d8290cbb246200141713ab2197b538b9729abe679d4df9081296`). Instalado em 23/12 às 17:42.

## [1.1.0-onda2] — 2026-12-19 · versionCode 107 (rodada autônoma)
- Novos, desligados de fábrica no NORMAL: radares Pardal (C22/C23), ponte com o celular e WhatsApp (C11–C17), leitura da BSI sem cabo (C38), botão Atualizar Trip e autonomia (C41, só FD 04 8F 33/34/35), eventos 0x20/0x3F na Caixa CAN (C46).
- NORMAL `backups/apk/107_launcher_36dfae0246c2.apk` (sha256 `36dfae0246c245dcfe5aed1b31789271ca412efdc8e916cd2cba0412d43226a3`).
- TESTE (`-Pteste308=true`, 1.1.0-onda2-teste, tudo ligado, PhoneStatus ligado) `backups/apk/107_launcher_TESTE_2bf83ca18ee4.apk` (sha256 `2bf83ca18ee468148ae160e1a43564ff1a4354985b0230c6141ac5896656d92b`). Mesma assinatura e vc; troca com `adb install -r`. Nenhum instalado.

## [1.1.0-onda2] — 2026-12-19 · versionCode 106
- C31 corrigido: troca de tela sem layout durante a animação (PREPARAR→ANIMAR→FINALIZAR, camada de hardware só na animação, troca direta com Android Auto ativo ou quadro > 32 ms). F18 segue REPROVADO até remedir no carro.
- APK `backups/apk/106_launcher_af59e6f541c2.apk` (sha256 `af59e6f541c2359d7b9e95b5459604cdad05cf7203b78b6a08142e00896a02a0`). Não instalado.
- Laboratório (fora do `main`): `backups/apk/106_launcher_LAB_phonestatus_9de494439370.apk` (sha256 `9de49443937087ef0eb1a12bec2cc186a36b8a173772ed29fadf0e90912f6278`), `PHONE_STATUS_ENABLED=true` só no build. Não instalado.

## [1.1.0-onda2] — 2026-12-18 · versionCode 105
- Inclui C36 tanque calculado, C39 Caixa CAN, C24 diário (todos desligados de fábrica, ligam em Ajustes), C18 PhoneStatus (desligado), C19 cartão de chamada, C20 faixas/chegada, C25 reconhece a ROM 1.1, C40/C42 (só leitura), C31–C35 (troca sem piscar, letra/toque maiores, orçamento de animação, Viagens única + Diagnóstico em menu, painel próprio).
- APK `backups/apk/105_launcher_04a29ec5ec1b.apk` (sha256 `04a29ec5ec1b7c039782cc3135b0c9c92bda5cdceea8f1227b95003b7356f2fc`), assinatura debug `7b38b249…eb681` (igual à vc103/104). Não instalado.
- Laboratório (fora do `main`): `backups/apk/105_launcher_LAB_phonestatus_270d62315cbe.apk` (sha256 `270d62315cbe0fbe399e20a6bf41139ac66d7b1136889fdadb95c0b3b431cc11`), `1.1.0-onda2-lab`, `PHONE_STATUS_ENABLED=true`. Mesmo vc105: troca com `adb install -r` nos dois sentidos. Não instalado.

## [1.1.0-onda1] — 2026-12-18 · versionCode 104
APK `backups/apk/104_launcher_22db2185aa8c.apk`, SHA-256 `22db2185aa8c237fc1393a8737b5273c54ed9e8babffb92ff7d2f1aa6c037e29`, assinatura debug local `7b38b249…eb681` (a mesma do vc103). Instalar sobre a ROM 1.0 pelo `scripts/14_deploy_apk.ps1`.
- **Volume inteligente** (C04): não sobe sozinho ao recriar a tela; desligar devolve à base; ajuste manual vence. Continua desligado de fábrica.
- **Calibração** (C06–C09): Calibração e Caixa-preta em Carro > Mais; painel ao vivo com o motivo de cada "—"; janelas gravadas entre partidas; Aplicar (só parado) e Desfazer, com desfazeres seguidos andando para trás.
- **Histórico de consumo** (C29): apagar marcadas, por período ou tudo, com cópia e Desfazer por 30 s; a viagem em andamento e os trechos dela nunca saem.
- **CI** (C03): testes de ROM rodam no GitHub Actions.

### Frontend offline (2026-12-08, sem versão nova)
- **Alvos de toque:** todos ≥48 dp em 1024×600; os controles de favoritos do Rádio passaram a 56 dp.
- **Corrigido:**
  - "Abrir app NWD" colapsado;
  - "Layout" do Dividido abaixo do mínimo;
  - status do AA e rótulos de atalho cortados.
- **Acessibilidade:** rótulo nos ícones da barra superior, da mídia e do Rádio.
- **Ferramentas:**
  - `tools/ui_probe_run.py` + `VisualProbe` (sonda de geometria no AVD);
  - RouteWalk;
  - `tests/test_fe_frozen_paths.py`.

## [0.13.0-alpha] vc39 — 2026-12-10 (ROM09 offline, não instalado)
- **CAN:** leitor Raise filtra `CAN:V` e `Can:V`; velocidade candidata do 0x7D (`RaiseSpeedFrame`, LE ÷100, provável) e `SpeedArbiter` (CAN>OBD>GPS) em modo sombra (`raise_speed_mode=SHADOW`, log `308os.speed`).
- **ECO:** card da Home usa a mesma referência da tela de 7 dias (`DailyEconomy.WeekRef` D-7..D-1, `EcoWeekly` 5 estados, ±3% com histerese 4/2%).
- **UI:** Home V2 (células iguais + CTA), Viagens com topo em 3 grupos e aba "Diário", gráfico com referência tracejada e dia sem combustível distinto, piso 13–14 sp.
- APK `39_launcher_*` (SHA-256 no STATUS); assinatura `7b38b249`.

## [0.8.3-alpha] — 2026-12-08 (versionCode 33) — candidato V6 offline, NÃO instalado
- **APK:** `backups/apk/33_SHA256SUMS.txt` (eval `bd1b8c05…00ff`, launcher `1ab4e749…7fe6`). Commit `05e3063`, assinante `7b38b249…eb681`. Retorno: vc27.
- **Roteiro:** `docs/testing/VISITA_0.8.3_V6.md`.
- **UI (U1):**
  - a coluna do AA e o Dividido mostram estado, fonte (Carro original/CAN/OBD/SIMULADO) e o grau de cada variável;
  - o valor retido sempre traz "retido";
  - a leitura envelhece na tela sem integrar a viagem.
- **CAN (C2):**
  - o consumo Raise com raw 0x1999 deixa de virar 655,3 L/100 km;
  - o ramo FD tem teto de 300 L/100 km.
- **Ferramentas:**
  - `tools/apk_candidate_check.py` recusa signer de CI, versionCode não crescente, ABI ≠ armeabi-v7a, minSdk ≠ 25 e falta de marca;
  - teste de restauração com a DDL real da vc27;
  - contrato estático de segurança (tx5, ttyS4, volante, Eval).

## [0.8.2-alpha] — 2026-12-08 (versionCode 32) — candidato V5 offline, NÃO instalado

APK: `backups/apk/32_SHA256SUMS.txt`. Hashes:
- eval `18979c93…346a`;
- launcher `fa445011…77dc`.

Commit `4ba07e4`, assinante `7b38b249…eb681`. Roteiro: `docs/testing/VISITA_0.8.2_V5.md`. Retorno: vc27.

- **Eval:**
  - a Home mostra a proveniência por métrica, com o estado primeiro;
  - os controles globais (Wi-Fi, BT, volume, brilho e EQ da sessão 0) ficam bloqueados na Eval;
  - a variante Launcher não muda.
- **UI:**
  - Ajustes › Aparência sem a moldura vazia;
  - o menu Opções não focável deixa de mostrar as barras do sistema;
  - Voltar fecha o menu, e o menu também fecha em pausa e em ré.
- **Snapshot legado (ferramenta de PC, fora do APK):**
  - recebeu as correções da revisão A6;
  - foi ensaiado no WSL e no AVD API25;
  - continua não autorizado em campo.

## [0.8.0-alpha] — 2026-12-07 (versionCode 30)

Candidata local arquivada no fechamento V3. A rodada V4 audita a mesma candidata e mantém a instalação bloqueada pelo backup legado vc27. [Hashes e assinatura](docs/plans/v4/V4-00_INVENTARIO.md).

## [0.7.1-alpha] — 2026-12-07 (versionCode 29) — candidato de confiabilidade V2, NÃO instalado
APK: `backups/apk/29_SHA256SUMS.txt` (launcher `bfab7557…49d3`, eval `a220e8b5…68c7`), commit `8df4afd`, assinante `7b38b249…eb681`. Roteiro: `docs/testing/VISITA_CONFIABILIDADE_0.7.1.md`. Substitui a 0.7.0 (vc 28, nunca instalada). Retorno: vc 27.
- **CAN/tempo (P2-01/02/03):** recepção ≠ evidência; replay após silêncio ou após rebind não renova velocidade; relógio ELAPSED; idade de TripInfo pela publicação; sonda v2 e relatório sem falso "sem lentidão"; `SpeedSample` para o OBD.
- **OBD (P2-04/05/06):** cancelar não espera close bloqueante; `obd_goals` com proveniência/janela/3 conexões; exportação limitada no Diagnóstico; reteste 010C pelo caminho comum; perfil de carga mínima existe mas está desligado.
- **Viagem (P2-07/08/09):** "parcial" e "legado" nunca viram "completa"; média pela distância registrada; retenção visível em todas as saídas; cauda parada fora do combustível (E11); CSV esquema 2.
- **Banco (P2-10):** histórico ilegível/gravação falha visíveis; corrupção em quarentena; backup consistente no PREPARE_UPDATE lido por campos (`tools/prepare_check.py`); retorno vc27 ensaiado no AVD API 25.
- **AA/áudio (P2-11/12/13):** PCM descartado durante suspensão com ACK mantido; ré/chamada reafirmadas por vínculo com geração; EQ: 1º ajuste só com referência gravada.
- **Painel/volante (P2-14/15):** "Hora da central (Android)"; fallback Android não se passa por painel NWD; exportação JSONL do volante (não ligada à UI); ADR-018 corrigida, continua PROPOSTA; nenhum TX novo.

## [0.7.0-alpha] — 2026-12-07 (versionCode 28) — candidato de estabilização, NÃO instalado
APK: `backups/apk/28_SHA256SUMS.txt` (launcher `c95aa942…0371`, eval `2c4691ee…c0e3`), commit `6ba7db5`. Roteiro: `docs/testing/VISITA_ESTABILIZACAO_0.7.0.md`.
- **Dados (DATA-01):** idade por sinal; callback de outro campo não rejuvenesce a velocidade; velocidade CAN vale 3 s para integrar (pendente de calibração); OBD recente vence CAN vencido; sem distância com velocidade vencida.
- **Viagem (TRIP-01):** lacuna de combustível por tempo e distância; parada sem combustível conhecido deixa a viagem parcial (antes podia sair "completa"); velocidade retida ≤30 s contabilizada à parte; colunas novas aditivas (schema continua 1, retorno à vc 27 possível).
- **Telas (UI-01/AA-01):** apresentação única de viagem em Home/Histórico/Dividido/coluna AA; Trip A/B e Minha viagem rotuladas e nunca trocadas; vencido/estimado/parcial/legado iguais em todas; modo AA agora × próxima conexão; motivo de bloqueio por ré/suspensão.
- **Painel original (NATIVE-01):** Ajustes → Configurações originais do carro (Hora e data, Menu do carro NWD CAN, Tela e ajustes da central NWD), com reserva declarada e sem abrir tela errada.
- **Mídia (AUDIO-01/MEDIA-01):** roteador único com origem/destino; chamada observada mesmo com OBD desligado e reenviada ao AA em rebind; referência de EQ nativa persistida; DSP preparado × PCM recente; logger passivo de teclas do volante (sem mapeamento).
- **OBD (OBD-01):** estados por camada; registro por requisição (64, VIN mascarado). **CAN (CAN-01):** sonda de latência desligada (arquivo-flag `canlat.on`).
- Ferramentas: `tools/obd_goals.py`, `tools/canlat_report.py`. ADR-018 (consulta ativa) só PROPOSTA.
- Home: "gravando desde HH:MM" também na viagem retomada (texto cabia cortado).

## [0.6.6-alpha] — 2026-12-07 manhã (versionCode 27) — INSTALADA 08:18
APK: `backups/apk/27_SHA256SUMS.txt`. Inclui 0.6.3–0.6.5. Validado em campo (carro rodando).
- **Home como no emulador aprovado (2026-12-06):** "Média viagem" (média de Minha viagem, "~" se estimada) no lugar de Combustível %; cartão **Minha viagem** (estado, km, duração, Detalhes → Carro › Viagens › Minha viagem › Viagem atual); com AA ativo o cartão de música sai (a mídia está no cartão do AA).
- **Minha viagem sobrevive à atualização do app:** PREPARE_UPDATE grava uma marca (relógio desde o boot); o processo novo retoma a viagem mesmo parado no trânsito, até 10 min. Campo: 0.6.4 dividiu a viagem às 08:09; 0.6.6 retomou (`reinício planejado: true`).
- 0.6.4/0.6.5: versões intermediárias do mesmo trabalho (instaladas 08:09 e 08:14).
- OBD (commit 26c7f72): UNABLE TO CONNECT logo após DATA recente reprova em 2 s (antes recuo até 10 s; blocos de ~22 s em movimento).
- +9 testes (1131 JVM).

## [0.6.3-alpha] — 2026-12-07 manhã (versionCode 24)
APK: hashes em `backups/apk/24_SHA256SUMS.txt` (launcher com pacote de marca). Não instalada (incluída na 0.6.6).
- Carro > Viagem: a distância e a média da Trip A do carro, mesmo vencidas, não são mais trocadas pela viagem local estimada (outra grandeza, persistida). Campo 2026-12-07: o cartão mostrou 92,1 km local no lugar dos 68 km do painel. +1 teste (1122 JVM).

## [0.6.2-alpha] — 2026-12-06 noite (versionCode 23)
APK: hashes em `backups/apk/23_SHA256SUMS.txt`. **Instalada em 2026-12-07 07:54** (build com marca `23_launcher_brand_17c90f94e729.apk`). Substitui a 0.6.1.
- Home volta ao layout aprovado pelo usuário (sem chips OBD); dados OBD extras ficam em Carro > Motor (OBD). Leão e foto real seguem do pacote de marca da central.

## [0.6.1-alpha] — 2026-12-06 noite (versionCode 22)
APK: hashes em `backups/apk/22_SHA256SUMS.txt`. **Não instalada.** Inclui 0.6.0.
- Mais dados OBD-II (pedido do usuário): tela Motor com 16 PIDs, adaptador/protocolo/taxa, gráfico rpm+carga, MIL/DTC; chips OBD na Home; alternância Bordo|Motor no dividido do AA.

## [0.6.0-alpha] — 2026-12-06 noite (versionCode 21)
APK: hashes em `backups/apk/21_SHA256SUMS.txt`. **Não instalada.** Inclui tudo da 0.5.7.
- Android Auto em 3 modos: **Minimizado (padrão)** — conecta sozinho sem tomar a tela, sessão sem Surface (foco NATIVE + supressão, sem decodificar), cartão de mídia e navegação na Home; **Dividido** 65% + computador de bordo (inverter/expandir); **Tela cheia**. Seletor na tela Auto; chaves `aa_mode`, `aa_min_focus`, `aa_split_fit`. Ré continua com prioridade.
- **Minha viagem:** viagens automáticas em SQLite (checkpoints, queda de energia, fim pela ignição; trânsito e OBD perdido não encerram), km÷L ponderado, delta Raise A/B com reset, telas atual/histórico/detalhe/resumos e CSV; Trip A/B originais intactas; histórico antigo migrado.

## [0.5.7-alpha] — 2026-12-06 (versionCode 20)
APK: hashes em `backups/apk/20_SHA256SUMS.txt` (preenchidos no STATUS). **Não instalada.**
- OBD: `mcu_state` nunca observado (≠0/1) não bloqueia mais a conexão para sempre (provável causa do OBD que não conectou na viagem de 2026-12-06).
- OBD: ATDPN só após o 1º DATA válido (antes devolvia A0 21/21); sem ATZ/ATSP0 repetidos com enlace saudável; protocolo fixo experimental atrás da chave `obd_fixed_proto` (padrão desligada).
- Chamada: aborto pegajoso do connect RFCOMM (chamada entre preflight e `connect()` não conecta mais), fechamento do socket fora do CallMonitor, religar a chave no meio da chamada fecha o socket, corrida do TimedConnect com aborto armado.
- UI: faixa Aberturas sem truncar, botões 48 dp, idade/grau do dado Raise, "OBD pausado (chamada)".

## [0.5.3-alpha] — 2026-12-05 noite (versionCode 16)
APK launcher `dad8ce6dfa85bd040340c653158197befb869d0f9815b1983bed0d4328e1da4b` · eval `788f17ad146e09d005c07ea128307bf2a77284ce9eb3b439393fc142af4eeb57` (`backups/apk/16_*`; `16_SHA256SUMS.txt`). Assinante `7b38b249…b681` (mesmo da 0.5.1). **Não instalada.**
### Mudado — OBD Bluetooth (P0, instrução mestra frente A1/A2)
- Máquina de estados `ObdLink` (STANDBY/WAITING_GOC/CONNECTING/VERIFYING_ELM/CONNECTED/CALL_ACTIVE/RECOVERING/BLOCKED) com geração e causas tipadas; CONNECTED só após resposta válida do adaptador.
- `TimedConnect` single-flight com worker persistente: nunca há connect/escrita por cima de uma operação pendente; BLOCKED sai por quarentena monotônica (30 s dobrando até 10 min) só depois que a pendente voltou.
- Holds para não prender a vaga SPP da GOC: reabertura 15/30/60 s, EOF = Broken pipe (15 s), herança do provedor com socket aberto (15 s), sem fallback inseguro após timeout/EOF.
- `ElmSession` com parser incremental; ressincronização só por drenagem até `>` (nunca CR vazio); ATZ isolado após 5 s de dessincronia, dentro do orçamento; resposta antiga nunca atualiza sinal novo.
- `ObdScheduler` com deadline por passada; métricas por PID (`ObdPidMetrics`, p50/p90/p99); replay de perfil de 30 min/8 h. ATAT0+ATST7D e lista fechada intactos. Mitigação HFP atrás de flag desligada.
### Mudado — Android Auto
- Ressincronização no VERSION_RESPONSE ao achar lixo de sessão velha (só USB, 1×/tentativa, ≤16 MiB, validado por parse); log `resync scanned/ms/found`. Caminho de sessão limpa inalterado.
- Preparação para atualização (`PrepareUpdateReceiver` não exportado, AIDL v4): ByeBye, libera USB/áudio/OBD, retenção da autoconexão com mensagem na tela, retomada por TTL/CANCEL e clique do usuário.
- Imersão reaplicada (foco, Surface, retorno de diálogos) com log de diagnóstico da sobreposição; detachSurface fora do lock do toque.
### Testes
- JVM 1853 (app eval+launcher 900 cada, `:aaengine` 53, `:audiodsp`), lint OK. Nada validado no carro.

## [0.5.2-alpha] — 2026-12-05 (versionCode 15)
APK launcher `912ad2087b17afc6f9948d9ce14ce2d265c370d9435099a2c57fa310dc6fd4ec` · eval `9b0c3c3eea81b51902055bd1cc82fbd4193555421ba9b3157fdee69e89f61cfb` (`backups/apk/15_*`; hashes exatos em `15_SHA256SUMS.txt`).
### Corrigido (campo 2026-12-05 14:30–14:45, dirigindo)
- **OBD: "UNABLE TO CONNECT" não disparava reinit do ELM.** O status `no_ecu` não contava para as 3 passadas sem dado; com o motor ligado o ELM ficou 2,5 min em `UNABLE TO CONNECT` e o primeiro ATZ trouxe os dados na hora. Agora conta como passada sem dado (mesmo cooldown de 60 s).
- **OBD: reconexão prematura após a GOC fechar o socket prendia a vaga SPP.** Às 14:41:13 o `gocsdk_xr829` da NWD caiu (SIGSEGV, `strlen(NULL)` na `spp_socket_thread`) no início de uma ligação HFP com o SPP do OBD aberto; reiniciou sozinho e só ficou pronto 8 s depois. O app reconectou 1 s após o `Broken pipe` (`sppAppInst == NULL`) e a vaga ficou presa (`all clients are connected`). Agora, depois de `Broken pipe`, a reconexão espera `GOC_RESTART_GRACE_MS` = 15 s (uma vez).

## [0.5.1-alpha] — 2026-12-05 (versionCode 14)
APK launcher `b7139b4f0dd76a548349f10576e1d4f30bdb02b01511b73d222ad2cc8c2b1180` · eval `9e9c6fe9a9bd8e7db52ac11903558525e5a77ac3cd305f9dd4ec36a2a212576e` (`backups/apk/14_*`, chave debug deste PC).
### Corrigido
- **OBD/GOC (campo 2026-12-05 10:06):** ao acordar do ACC a GOC reinicia; o app conectava antes do SPP dela ficar pronto (`sppAppInst == NULL`) e a vaga SPP ficava presa (`all clients are connected`) até o próximo reinício. Novo `GocSppGate`: fecha o transporte com `mcu_state` ≠ 1 e espera 20 s após acordar; vaga presa detectada (2 timeouts de escrita) com instrução e backoff ≥ 30 s.
- Revisão de código: idade/frescor do CarInfo por relógio monotônico (recuo do relógio congelava dados); BodyKick isolado; sinal vencido por idade no BoardModel; OBD (seq atômico, `Blocked` não derruba a passada, liberação herdada no reload, origem preservada no `miss`); player com 1 codec por vez; `:aa` sem teardown na thread principal; AudioTrackSink sem track liberado.
- CI: `SignalBank` no `compileShellPure` do nwdsim; testes e lint de `:aaengine`/`:audiodsp` no CI; baseline de lint do `:aaengine`.

## [0.5.0-alpha] — 2026-12-05 (versionCode 13; instalada 10:25, substituída pela 0.5.1)
APK launcher `3e2fa71b50663749041892b9f641ac38584b563f039e1de7295f112ba8ad14c2` · eval `b1354a179e147cd1138d422765234b99d79dfe4f92fe9500ed5bb7106fb7ae3e` (`backups/apk/13_*`).
### Adicionado (P0, 2026-12-05)
- Bordo: modelo por sinal com relógio monotônico; publicação por PID; agendador OBD rápido/médio/lento com orçamento; PIDs não suportados com reteste; CAN+OBD simultâneos; carroceria em estado triplo; ré imediata e alertas vivos durante o AA.
- Áudio: módulo `:audiodsp` (EQ 10 bandas, paramétrico, pré-amp, bass, HPF/LPF, limitador, presets, bypass bit-exato); DSP na mídia do Android Auto (AIDL v3); player local MediaCodec→DSP→AudioTrack; tela Audio Studio.
- AA: pedido de microfone na autoconexão; cartão da Home por estado do motor; ByeBye no encerramento e descarte estendido de sessão velha.
- Docs: `docs/research/AUDIO_DSP.md`, diretriz Complemento 3, runbook passo 3f.
### Alterado
- Reinit do ELM327 só por falha real (3 passadas sem dado ou com timeout), cooldown 60 s. EQ do framework não é mais aberto na sessão do player próprio.
### Removido
- OBD-II USB da esteira (usuário só tem ELM327 BT; parcial fora do Git).


## [0.2.0] — 2026-12-04 (versionCode 2) · launcher `10def7a411ae2762a5ee7ce5f9eed09f84f331a81d93bcca8d051c47d59c02ba` · eval `6fff5aae21b843b3a7bb3fd4c9070ae228445a43b9f5100ddb5c3702c5e2ec66`
### Adicionado
- `docs/DIRETRIZES_ESTEIRA.md` (diretriz vigente), `docs/STATE_MATRIX.md` (estado único, frentes A–G), `docs/RELEASE.md`.
- GitHub Actions (`.github/workflows/ci.yml`): Python, PowerShell, JVM, lint e APKs debug.
- Versionamento por `android/version.properties`, `BuildConfig.GIT_SHA`, assinatura de release por variáveis de ambiente.
- Pesquisas: Android Auto open source, matriz de sinais do veículo, GloDroid/Lima/memfd.
### Alterado
- Lint passa a falhar o build em problema novo (baseline versionada).
- TASKS.md reescrito como fila por frente; ROADMAP e SESSION_HANDOFF sem contradições.
### Corrigido
- `nwd-re`: redação do diretório home também em POSIX (teste falhava no Linux/CI).

## [0.1.0] — 2026-11-27 (versionCode 1; todos os APKs instalados até 2026-12-04)
### Adicionado
- Estrutura inicial do repositório, `.gitignore`, README, CLAUDE.md, TASKS.md, ROADMAP.md.
- P1 pesquisa de firmware/BSP/kernel, matriz Android, estratégias A/B/C/D.
- tools/setup_environment.ps1; apktool/jadx verificados por digest.
- scripts 01–09 + run_diagnostics + Adb308.psm1; fixtures de simulação; 54 testes PowerShell.
- 308 OS Toolkit (Python stdlib) com UI web, fwlib, APK inspector, nwd-re; 24 testes.
- App 308 OS Shell 0.1.0 (API 25) com 12 telas/painéis; Vehicle API Java/Python.
- Documentação obrigatória e NEXT_CONNECTION.md.
- Metodologia multiagente: agentes, skills, ADRs, AI_EFFICIENCY, SESSION_HANDOFF, Superpowers (projeto), Graphify local.
