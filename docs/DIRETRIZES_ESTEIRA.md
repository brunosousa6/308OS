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
