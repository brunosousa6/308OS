# 308 OS — Diretrizes de evolução e entrega em modo esteira (2026-12-04)

> Documento **vigente** recebido do usuário em 2026-12-04. Substitui, onde houver conflito, `308OS_SHELL_PRIMEIRO_MODO_ESTEIRA.md`
> e `308_OS_FASE_1B_MODO_ESTEIRA.md` (mantidos como histórico). Estado das frentes: [STATE_MATRIX.md](STATE_MATRIX.md).
> Regras invioláveis do `CLAUDE.md` continuam valendo (gravação/flash/MCU/bootloader só com aprovação específica).

## 1. Missão
Plataforma multimídia própria, estável, leve, moderna e funcional para o Peugeot 308 2015 1.6 Flex. Duas entregas independentes:
- **308 OS 1.0:** Android 7.1 otimizado, interface própria e integração completa com o hardware existente.
- **308 OS 2.0:** Android 10+, condicionado à viabilidade técnica, com kernel e camada de hardware próprios.
A versão funcional atual não para por causa das dificuldades da nova ROM.

## 2. Metodologia e economia de tokens
- Modo esteira; Claude Code como arquiteto, planejador, gestor e revisor; execução distribuída entre agentes.
- Modelos: Haiku (pesquisa simples, inventário, documentação, testes, logs, pequenas correções) · Sonnet (desenvolvimento, engenharia reversa, integrações, refatoração) · Opus (arquitetura, decisões críticas, revisões que exijam). Sempre o mais econômico capaz.
- Esforço: começar pelo menor adequado; máximo só em casos excepcionais.
- Antes de cada etapa: objetivo → tarefas pequenas → dependências → critérios de aceitação → agente → modelo/esforço → paralelizar o independente → consolidar → testar → revisar e avançar.
- Escalonar Haiku → Sonnet → mais esforço → Opus; após resolver, devolver aos agentes econômicos. Não insistir em tentativas malsucedidas.
- Ferramentas: RTK, Caveman, Graphify, Superpowers, Context Mode, Find Skills, UI/UX Pro Max, skills próprias. Scripts locais para o determinístico. Autonomia para instalar ferramentas com benefício comprovável, dentro dos limites de segurança.
- Contexto: Graphify antes de buscas extensas; não reler arquivos grandes; documentação como memória; resumos com referência às evidências; commits pequenos e testes; nada concluído sem evidência. **Economia de tokens é prioridade permanente, sem comprometer qualidade, segurança ou resultado.**

## 3. Pesquisa externa obrigatória
- **3.1 Android Auto:** open-headunit (prioridade, alternativa ao HUR), openauto, openhu. Testar API 25, ARMv7, H.264 por hardware, áudio, microfone, USB, sem fio, memória, integração com o ProjectionHub. HUR é fallback até aprovação física.
- **3.2 Dados do veículo:** PSA-RE e OpenLEO explorer. Identificar a arquitetura PSA do 308 brasileiro; cruzar com Raise, NWD e OBD-II; matriz de sinais (descrição, unidade, origem, validade, prioridade, confiança, evidência, compatibilidade). Nunca enviar comandos/quadros ao veículo.
- **3.3 Android e firmware:** GloDroid (manifest/device; versões históricas para H3 ARM32), Mesa Lima, sunxi-tools, U-Boot sunxi, 4PDA, firmware K2001N S212909. Avaliar Lima, drm_hwcomposer, gralloc, HAL de áudio, USB, U-Boot, DT, build AOSP; memfd no AOSP 10 vs. ashmem/ION no kernel 6.12. Firmwares externos = material não confiável; não instalar firmwares de outras variantes.
- **3.4 Reaproveitamento:** antes de componente complexo, avaliar alternativas open source (compatibilidade, licença, maturidade, desempenho, dependências, adaptação, manutenção).

## 4. Consolidação imediata
Revisar STATUS, TASKS, ROADMAP, SESSION_HANDOFF, CLAUDE.md e ADRs; eliminar contradições; matriz única com estados *Não iniciado · Em desenvolvimento · Implementado · Testado em simulação · Validado em hardware · Bloqueado*. GitHub Actions (Java, Python, PowerShell, lint, APK). Lint não pode falhar silenciosamente. Versionamento incremental, assinatura de release, changelog e estratégia de reversão do APK.

## 5. Estabilidade e desempenho
Investigar a causa dos travamentos antes de funções caras. Medir PSS, CPU, temperatura, GPU, ANRs, renderização, processos em segundo plano, comportamento por fonte de áudio, inicialização e ciclos de ignição. Investigar concorrência Wi-Fi × música BT × SPP do OBD; avaliar OBD USB. Reconexão com timeout, backoff e liberação de recursos. Evitar animação contínua, polling, alocações frequentes e bloqueio da thread principal. Manter Java e Views nativas.

## 6. Computador de bordo
Integração CAN + OBD-II; validar 0x33/0x34/0x35 da Raise por observação autorizada; priorizar dados originais confiáveis; estimados por MAP marcados como estimados e calibrados por abastecimentos. Consumo instantâneo/médio, autonomia, Trip A/B, históricos de viagens e abastecimentos, custo/km, temperatura do motor, bateria, RPM, velocidade, tempo de funcionamento, manutenção, diagnóstico só leitura, histórico de falhas, gráficos. **Ausência de informação nunca vira zero válido.** Separar real, estimado, indisponível e simulado.

## 7. Multimídia
Rádio FM, música BT, player USB, telefone, equalizador/cenas, volante, Android Auto, perfis. Serviços NWD como camada de hardware (sem abrir suas interfaces). Não apresentar equalização ilustrativa como real. Preservar chamadas, ré, avisos e navegação nas trocas de fonte. Prioridade entre fontes, volume por fonte, ducking do GPS, retomada da música, reconexão do celular, motorista pelo BT, preferências por perfil.

## 8. Interface
Referência BYD; identidade própria; animações leves; 308 visual; dia/noite; personalização; atalhos; mapas offline; notificações; perfis; modo condução. Desempenho acima de efeito. UI/UX Pro Max nas revisões. Validar em 1024×600.

## 9. Arquitetura
VehicleProvider, RadioProvider, BluetoothProvider, AudioProvider, PowerProvider, CameraProvider, ProjectionBackend — implementações NWD, simuladas e futuramente nativas. UI independente do SO e dos serviços proprietários.

## 10. ROM Android 7.1
Versão enxuta preservando drivers/serviços essenciais; dependências antes de desativar; lotes reversíveis; não retirar Play, autenticação, câmera, CAN, áudio, energia sem validar. Imagem candidata offline verificada (integridade, permissões, metadados, tamanho, compatibilidade, assinaturas, dependências, diff). **Recuperação comprovada em bancada antes de qualquer gravação.**

## 11. Android 10+
Kernel compilado ≠ ROM. Marcos: 1 U-Boot/boot externo em bancada · 2 Linux com console e armazenamento · 3 LCD e touch · 4 Mali-400 · 5 USB/Wi-Fi/BT · 6 áudio e vídeo · 7 AOSP · 8 MCU/rádio/CAN/câmera · 9 ignição/suspensão/consumo · 10 Shell · 11 testes e recuperação. Comparar 10/11/12 por compatibilidade real. Avança em paralelo ao 7.1.

## 12. Critérios de aceitação
| Indicador | Meta |
|---|---|
| PSS do Shell em repouso | ≤ 80 MB |
| Resposta ao toque | ≤ 150 ms |
| Animações | 30 FPS estáveis |
| Funcionamento contínuo | 8 h |
| Crashes/ANRs no teste | 0 |
| Ciclos de ignição | 50 |
| Ciclos da câmera de ré | 50 |
| Reconexão BT e OBD | automática |
| Perda de configurações | 0 |
| Consumo em standby | sem regressão |
Além disso: rádio e música BT estáveis, Android Auto funcional, bordo confiável, sem interferência nas funções originais, reversão documentada. ROM própria: recuperação real validada em bancada.

## 13. Autonomia e limites
Tudo o que é offline sem pedir confirmação a cada etapa; bloqueio de hardware → seguir com outra frente. **Aprovação específica** para gravação de partições, flash, bootloader, MCU e mudanças irreversíveis. Não contornar guardas. Testes físicos com o carro parado ou em bancada; coletas em movimento só passivas. Não redistribuir firmwares, chaves ou bibliotecas proprietárias. Não simular hardware como real.

## 14. Frentes
| Frente | Objetivo |
|---|---|
| A | Estabilidade e desempenho |
| B | Interface e UX |
| C | CAN, OBD-II e computador de bordo |
| D | Áudio, Bluetooth e Android Auto |
| E | Android 7.1 otimizado |
| F | Android 10+ |
| G | Testes, documentação e recuperação |
Entrega de cada agente: objetivo, atividades, arquivos, testes, resultados, evidências, bloqueios, modelo/esforço.

## 15. Entrega final
APK estável e versionado; relatório de validação no hardware; ROM 7.1 candidata; procedimento de recuperação; matriz Android 10+; artefatos da nova plataforma; relatórios de testes; backlog; bloqueios restantes; relatório de aproveitamento open source; relatório de uso de agentes e tokens.

## 16. Diretriz final
Sistema automotivo moderno, estável, recuperável e adequado ao uso diário — não quantidade de código. Modelos caros só quando necessários.

---

# Complemento 1 (2026-12-04) — veículo identificado, PSA-RE, consumo e Android Auto próprio

> Recebido do usuário após os commits `983bc9a`, `d4d8019` e `d9241b6`. Complementa e, onde houver conflito, atualiza as seções acima.

**Veículo de referência** (documento oficial do proprietário: modelo, fabricação, ano/modelo, prefixo de VIN, potência e cilindrada; o resto por cruzamento de referências, com a confiança mantida): Peugeot 308 Active, Peugeot Argentina (El Palomar, provável), fabricação 2014, ano/modelo 2015, mercado Brasil/Mercosul. Geração **T7**, carroceria **T71** (hatch 5 portas), plataforma PF2. Motor **EC5 Flex** (NFN no VIN): 1587 cm³, 4 cilindros, 16 V, aspirado, injeção multiponto, compressão 12,5:1, 78,5 × 82 mm, 122 cv etanol / 115 cv gasolina, 16,4 / 15,5 kgfm. Câmbio provável manual 5 marchas. Tanque nominal 60 L. Arquitetura **AEE2004.ev** (PSA-RE `cars/T7.yml`: HS.IS, LS.CAR, LS.CONF, LIN.LIN2) — hipótese principal; T9/AEE2010 abandonado. ECU provável Bosch ME7.4.9 (família de diagnóstico ME749_EC5; variante ME7.4.9R possível); BSI candidata BSI04EV2 — confirmar por identificação só de leitura. **Fora do Git:** documento, CPF, placa, RENAVAM, nº do motor, VIN completo.

**Diretrizes novas (resumo; texto integral na conversa de 2026-12-04):**
- §5 PSA-RE: clone local, commit fixado, reaproveitar YAML/sinais/fatores/diag/DTC/DBC; resolver herança AEE2004.ev ↔ AEE2004.full; preservar Apache-2.0 e atribuição.
- §6 Perfil versionado `peugeot_308_t71_ec5_flex_br_2015` concentra motor, arquitetura, tanque, combustível, módulos, PIDs, sinais, unidades, fatores, limites, origem e confiança. 1587 cm³ no Speed Density; migrar sem sobrescrever ajustes do usuário; nada de parâmetro Peugeot espalhado pela UI.
- §7 Vehicle API: preservar CAN + OBD simultâneos; avaliar PsaDiagnosticProvider (experimental, só leitura), PsaCanDecoder (capturas passivas), Gps/Estimated/Simulated — sem providers redundantes. Cada métrica: valor, unidade, origem, timestamp, validade, qualidade, confiança, estado (real/estimado/simulado/indisponível). Dado velho não se passa por atual; simulado nunca contamina histórico real.
- §8–9 Sinais candidatos (motor, bordo, carroceria, diagnóstico) nunca publicados como confirmados sem evidência. Separar 5 origens: CAN PSA, quadros Raise, serviços NWD, OBD-II padrão, diagnóstico PSA. IDs Raise ≠ IDs CAN. Matriz de correlação. 0x33–0x35 seguem; o 308 OS **não envia 0x8F**; autorização do `canapp_debug` preservada.
- §10 Consumo, por preferência após validação: original do veículo → vazão da ECU → tempo de injeção calibrado → MAF → Speed Density (MAP, rpm, temperatura, 1587 cm³). Considerar flex/mistura, densidade, AFR, VE não constante, lenta, cut-off, temperatura, qualidade. Calibração por abastecimentos. L/h parado e km/L andando. Autonomia original ≠ estimada.
- §11 Diagnóstico PSA (ME749_EC5): inventário, matriz, decodificadores, fixtures, replay, validação, timeouts, frequência, respostas negativas. Só leitura explicitamente permitida; **expansão da guarda revisada e aprovada antes de teste real**. Proibido: varredura indiscriminada, atuadores, reset, telecodificação, desbloqueio, programação, limpeza de falhas.
- §12 Android Auto: AGPL-3.0 não obriga APK separado; uso pessoal, obrigações respeitadas. Etapa A `OpenHeadunitProjectionBackend` no ProjectionHub pela API de automação; Etapa B motor incorporado (USB, Wi-Fi, sessão, vídeo, áudio, mic, toque, render; SurfaceView × TextureView; processo único × separado). Sem mexer em certificados/autenticação. HUR fallback até validação. USB primeiro.
- §13 1.0 e 2.0 independentes; ausência de base pronta para o T3 não encerra a pesquisa; comparação técnica das versões antes da escolha.
- §14 Roteiro de validação física preparado offline (ECU, BSI, protocolo, PIDs, Raise, painel, consumo, autonomia, nível, volante, BT, AA USB, desempenho, coexistência AA+OBD+música). Interação só parado/bancada; em movimento só coleta passiva.
- §15 Agentes: PSA Research (Haiku), PSA Decoder / OBD / Android Auto / UI / Firmware (Sonnet), Test Runner e Documentation (Haiku), Architecture Reviewer (Opus).
- §16 Provar que lint novo derruba o pipeline; arquivar APKs com versão, hash e assinatura; preservar compatibilidade com o APK instalado; exportação/importação das configurações antes de qualquer troca de chave; não gerar chave definitiva nem desinstalar; push só com permissão e privacidade confirmadas.

---

# Complemento 2 (2026-12-04) — esteira contínua até a 0.9.0

> Etapas 01 (bordo, 0.3.0) → 02 (Android Auto próprio com motor Open Headunit, 0.4.0) → 03 (multimídia e interface completas + desempenho, 0.5.0) → 04 (integração, injeção de falhas, revisão, 0.9.0). Marcos internos; **só a 0.9.0 é instalada**, com assinatura compatível com a atual e APKs anteriores arquivados.
- Execução contínua e autônoma: implementar, compilar, testar, corrigir, commitar localmente e seguir, sem pedir aprovação de decisões rotineiras. Autorizações específicas seguem exigidas para operações físicas, irreversíveis e na eletrônica do veículo.
- Dependência de hardware: implementar tudo offline (decodificador, testes, UI, procedimento), marcar experimental/indisponível, registrar e seguir.
- Etapa 02: não basta atalho para outro app — buscar a integração mais profunda possível (motor de projeção dentro do 308 OS), respeitando AGPL-3.0 e a segurança do Android Auto; HUR fallback.
- Etapa 04: testar também falhas (perda de CAN/OBD/BT/Wi-Fi/AA, respostas inválidas, dado velho, reinício, troca de fonte, interrupções, falha de serviço, morte de processo); repetir até os critérios offline. Emulador não comprova desempenho da central.
- Pacote único da próxima visita: APK 0.9.0, eval, AA experimental (se separado), APK anterior, backup/preservação de Ajustes, scripts, testes, relatório de compatibilidade, galeria, changelog, hashes, instalação, reversão e roteiro de 24 itens.
- Fora do escopo desta esteira: instalar ROM, gravar partições, trocar firmware, Android 10+ completo, kernel e drivers (trabalho preservado).
- Fila e estado das ondas: `TASKS.md` (seção ESTEIRA 0.9.0).

# Complemento 3 (2026-12-05) — P0: computador de bordo/veículo e Audio DSP próprio

> Após o campo de 2026-12-04 (AA embutido OK; bordo, dados do veículo e OBD insatisfatórios). Ordem: 0.4.8 consolidada → fusão CAN+OBD e carroceria → ELM327 BT → mapa de áudio → biblioteca DSP → núcleo → AA + player → Audio Studio → testes integrados → APK de campo → correções → retomar até a 0.9.0. Bordo e áudio avançam em paralelo.
- **OBD-II só Bluetooth** (o usuário não tem adaptador USB): OBD USB sai da esteira (trabalho parcial guardado fora do Git em `C:/308OS_ext/parked_obd_usb_20261205`). Preservar o RFCOMM pela pilha GOC já validado; autoconexão, estabilidade, recuperação, coexistência com AA. Referências de estudo: AndrOBD (GPL-3: só leitura), obd-java-api e android-obd-reader (Apache-2.0). Guardas somente leitura mantidas.
- **Bordo (P0):** CAN e OBD sempre juntos, sem escolher fonte; providers independentes da tela aberta e ativos durante o AA; **timestamp por variável** (leitura, última válida, idade, origem, qualidade, ao vivo/vencido/indisponível) em relógio monotônico; um PID não renova o carimbo de outro; publicar cada PID ao chegar; níveis rápido/médio/lento por latência medida e orçamento de tempo por ciclo; sem reinit desnecessário. A correção da 0.4.8 (carimbo do snapshot inteiro) não basta.
- **Carroceria:** portas (4), porta-malas, capô, setas, iluminação, ré, ignição, odômetro, temp. externa validados à parte; estado triplo (aberto/fechado/desconhecido — desconhecido nunca vira fechado); leitura inicial só por chamadas já identificadas na engenharia reversa NWD.
- **Raise 0x33/0x34/0x35:** captura obrigatória na próxima conexão (runbook passo 7; rede local ADB mantida, internet da central cortada). Referência histórica (não atual): hodômetro 127324, autonomia 125, Trip A 125 km/5,2/17, Trip B 1444 km/6,0/21. Buscar caminho sustentável sem log de depuração. Nunca escrever quadros na Raise/CAN. Consumo original ≠ estimado.
- **Audio DSP (P0):** processamento real (não só UI). Módulo `:audiodsp` escrito do zero pelo cookbook RBJ (iir1/DSPFilters MIT como referência; JamesDSP/JDSP4Linux GPL-3 só leitura). EQ gráfico 10 bandas, paramétrico (f/ganho/Q), pré-amp, Bass Boost, HPF/LPF, limitador, anti-clipping, presets, perfis, bypass bit-exato, rampas sem estalos, zero alocação na thread de áudio; JNI só se o benchmark no T3 pedir. Sem Magisk/recovery/troca de bibliotecas do sistema.
- **Integração de áudio:** AA — DSP na via de mídia antes do mix (`AudioMixer`), sem efeitos em voz/chamada/navegação, um único limitador junto ao `MixerSoftClipper`. Player — `ownSessionId()` NO_SESSION; caminho com efeito comprovado = MediaExtractor→MediaCodec→DSP→AudioTrack (Equalizer do framework API 25 é limitado/ausente). FM e A2DP da NWD: provavelmente fora do mixer Android → conferir com `dumpsys media.audio_flinger` em campo; a UI só mostra DSP ativo em fonte que passa por ele.
- **Audio Studio** (UI/UX Pro Max, 1024×600): curva, f/ganho/Q, pré-amp, Bass Boost, loudness, balanço/fader (PT2313), limitador, presets, indicador de clipping, A/B, restaurar plano. Avançados (compressor, alinhamento temporal, FIR) depois, com desempenho comprovado.
- **AA sem regressão:** pendências de toque nas bordas, mic na autoconexão, Maps, dia/noite, ré, replug, boot frio, sessão velha (~50 s), cartão da Home. Sem fio fora de prioridade.
- **Aceite:** bordo (CAN+OBD simultâneos, origem/validade corretas, sem congelamento, sem dado fictício, reconexão, durante o AA, comparação com o painel, viagem persistente); DSP (senoides, sweep, impulso, ruído rosa, estéreo, perto do clipping; resposta, ganho, picos, latência, CPU, memória, underruns; A/B no carro com volume igualado — nunca afirmar melhoria só por haver controles); integração ≥ 30 min na central.
- Documentação: STATUS, STATE_MATRIX, TASKS, SESSION_HANDOFF, RUNBOOK_CENTRAL, CHANGELOG, `docs/research/AUDIO_DSP.md`.

# Complemento 4 (2026-12-05 noite) — Instrução mestra offline: três frentes
Texto integral fornecido pelo usuário na sessão de 2026-12-05 noite (não versionado). Resumo vigente:
- **Frente A — 308 OS 0.9.0 (prioridade de produto):** P0 = Bluetooth GOC/ELM (máquina de estados com dono único do socket e geração, deadlines monotônicos, single-flight real no connect, CONNECTED só após resposta válida, mitigação HFP atrás de flag desligada; ELM com parser incremental, ressincronização só por drenagem até `>`, orçamento global no scheduler, métricas por PID, replay de 30 min/8 h). Depois: bordo/Raise, AA, DSP, UI/performance, Digital Twin, 0.9.0 RC. Bridge (celular como ponte OBD) é POC pequena, desligada, condicionada a evidência de que a GOC é o gargalo.
- **Frente B — 308 OS 1.0 (ROM 7.1 otimizada):** candidata por injeção mínima (ADR-010) com o APK estável mais recente, checagens ext4/diff/rollback, debloat só por evidência (perfis mínimo/leve/performance em arquivo), laboratório de imagens e plano de recuperação R0–R4. Rótulo: IMAGEM CANDIDATA OFFLINE — NÃO INSTALADA, NÃO VALIDADA EM HARDWARE, FLASH BLOQUEADO.
- **Frente C — 308 OS 2.0 (kernel mainline e Android moderno):** Linux primeiro (U-Boot/SPL, initramfs, DTS, TCON, PWM R40, Goodix, AXP221s, USB, Lima, XR829 Wi-Fi/BT, Cedrus, PR2000, áudio, QN8035, GNSS, contratos MCU/CAN só leitura), Android depois (alvo por evidência, ADR-011; device tree, HALs, SELinux). AOSP completo só se houver disco/RAM. Rótulo: BOOT EXPERIMENTAL NÃO COMPROVADO NA K2001N.
- **Limites:** central indisponível (sem ADB/IP); imagens só como arquivo, nunca em `/dev/*`; sem flash/FEL/OTA; não contornar guardas, `BLOCKED_OPS`, TLS/assinaturas; diagnóstico PSA ampliado desligado; nada de blobs/imagens NWD publicados.
- **Estados da matriz de rastreabilidade:** Pesquisado · Implementado · Compilado · Testado em JVM/host · Testado em emulador · Bloqueado · Validado fisicamente.
- **Marcos:** M0 (feito em 2026-12-05) → M1 (A, P0 GOC/ELM) · M2 (B, candidata) · M3 (C, kernel/U-Boot/initramfs) · M4–M11 conforme a instrução.
- **Recursos (medidos em 2026-12-05):** 30 GB livres no C:, piso de 15 GB para trabalho pesado, `-j4`, um build pesado por vez, clones rasos.

# Complemento 5 (2026-12-06) — Continuidade autônoma offline, sem bancada

Diretriz do usuário (texto integral na conversa de 2026-12-06; resumo fiel):
- **Sem bancada, sem desmontar, sem segunda central, sem medição física.** Desenvolver tudo o que der com backups reais, firmware original,
  DTBs, boot0/bootloader originais, logs, RE, código público, emuladores, simuladores, testes e compilação cruzada.
  Autorização para desenvolvimento offline **não** é autorização para instalar firmware experimental na central.
- **DRAM:** tipo real segue não verificado; manter as variantes LPDDR3 e DDR3 sem escolher; investigar a detecção no boot0 original
  (strings `hw_ver DDR_type = …`, `auto scan dram type fail`, `hw_ver=0x40`); ferramenta de extração/comparação das estruturas DRAM.
- **PMIC AXP221s:** revisar os defconfigs; DCDC5=1500 não é universalmente seguro; não alterar tensão por tentativa; não habilitar regulador
  desconhecido; variantes atuais = artefatos só de desenvolvimento, com bloqueio explícito.
- **Backlight:** manter PWM0/PB2 e PWM1/PB3 como hipóteses, variantes de DT para ambos, backlight experimental desligado por padrão.
- **TCON:** série antiga = baseline; série 2026-11 preservada como experimental; compilar ambas com manifests independentes.
- **Prioridade C nova:** arquitetura que preserva BootROM → boot0 original → DRAM/PMIC originais → bootloader original (se possível) → kernel novo → Android novo. Só PoC local/simulada.
- **Laboratório virtual** (QEMU user/system, BusyBox, initramfs ARMv7 de diagnóstico só leitura, sem montar eMMC em escrita). QEMU genérico não comprova periféricos da K2001N.
- **XR829:** Wi-Fi mac80211 nativo como direção; revisar os 979 avisos; BT: ampliar simulador, testes do binário ARMv7 em qemu-user; nunca contra a UART real.
- **Drivers restantes** (Goodix, AXP, USB, Lima, display, Cedrus, PT2313, QN8035, PR2000, GNSS, MCU, Raise/CAN): revisar, adaptar, compilar ARMv7, testar, documentar, acesso físico desabilitado. Câmera de ré com prioridade e independência.
- **Frente B:** grafo de dependências NWD (B2), nova candidata parametrizada com o APK mais recente sem substituir a 0.2; unificar R0–R4; integridade ≠ recuperação física.
- **Frente A:** até a 0.9.0 RC "validada offline": falhas de campo → regressão, replay, 30 min/8 h simulados, injeção de falhas, ondas 4b/4c/5a/5b/5c.
- **Android moderno:** sem sync completo do AOSP; clones rasos; device tree/BoardConfig/HALs/VINTF/SELinux; comparar 10 × 12/13 para ARMv7+Mali-400. Piso de 15 GB livres.
- **Agentes:** máx. 3 (A app, B ROM, C kernel/boot/drivers); **nenhum contorno de guarda** (scripts auxiliares, downloads alternativos).

## Política de bloqueios (vale para todo registro a partir de 2026-12-06)
| Tipo | Significado | Ação |
|---|---|---|
| **A** | Resolúvel offline | Executar já |
| **B** | Incerteza de hardware | Preservar hipóteses, variantes e testes; seguir |
| **C** | Validação física obrigatória | Registrar na fila única `docs/PHYSICAL_VALIDATION_QUEUE.md`; não parar a esteira |
| **D** | Risco irreversível | Operação bloqueada |

Limites: não conectar à central; não flash; não modificar partições; não boot experimental no carro; não alterar MCU; não experimentar tensões;
não contornar guardas; não declarar ROM pronta sem recuperação comprovada. Hipótese nunca vira fato.
