# 308 OS — Esteira de continuidade após OBD estável

**Referência de análise:** 10/12/2026. **Repositório:** https://github.com/brunosousa6/308OS. **HEAD público auditado:** `c68776cc03866247fd56768775f1b0fba1f539be`. O Claude DEVE verificar a HEAD local/remota novamente antes de agir.

## O que mudou de verdade

- O usuário testou **um novo ELM327 Bluetooth** em 10/12, pareado pela interface OEM da central. Nas fotografias o painel mostra conexão OBD viva, resposta válida acumulada de 100% das tentativas contabilizadas e protocolo `ISO 14230-4 KWP2000 Fast Init (5)`, com RPM na faixa de 716–721, temperatura de motor ~96–97 °C, MAP 34 kPa e outros sinais. Isto é um **marco de conexão**, não prova de 100% dos PIDs disponíveis nem de estabilidade em longas viagens.
- PIDs como `0110` MAF, `012F` combustível no tanque, `0142` tensão, `015C` óleo mostram ausência/"não suportado" na interface: **não presumir que a ECU deva fornecer**. Consultar os mapas `0100`, `0120` e `0140` com a whitelist existente, distinguir cada estado e não tentar serviço proprietário sem autorização.
- `BoardModel.localReading` mistura `System.currentTimeMillis()` com `TripEstimator.lastSpeedMs()` monotônico, plausivelmente causando a etiqueta **"vencido há 499126 h"**. Corrigir com testes antes de qualquer mudança cosmética.
- Consumo de 5,9–6,5 km/L e custo de ~R$ 11,95 são **estimativas**; sem MAF a aplicação pode usar Speed Density (MAP + RPM + IAT + VE presumida). "Cobertura completa" não significa que o consumo é medido/calibrado.
- O 308 OS registra viagem **"sem ignição confiável"**, Trip A/B exibe **"sem quadro Raise"**, mapa offline ausente, enquanto o áudio/Android Auto aparece em operação. Essas são frentes reais e distintas.
- ROM `0.4-minimo vc33` foi instalada e inicializou; ROM `0.5` dispõe de ferramentas e código inicial, **não existe imagem 0.5 final comprovada no GitHub**. `android/version.properties` ainda marca vc34. CI da HEAD `c68776c` falhou; pelo menos `tests/test_rom05_readonly.py` referencia `vehicle/CanProfile.java` inexistente na HEAD. Tratar como falha aberta até reproduzir logs e corrigir.

## Missão exata

Claude Code **é arquiteto E executor**, sem Codex. Trabalhar em **C:\308OS** ou na pasta real do repositório; aproveitar o código existente, construir e provar **ROM 0.5** com novas funcionalidades testadas. **Não entregar somente APK**. Os APKs são artefatos intermediários para embutir no `system.img`, não atualizações avulsas no carro. Não gravar central/MCU, não transmitir comandos CAN/RAISE não aprovados, não remover serviços NWD essenciais e **não instalar ROM até validar recuperação sem boot do Android ou obter nova autorização baseada em risco explícito**.

## Leitura por ordem

1. `00_PROMPT_MESTRE_CLAUDE.md` (colar no Claude Code).
2. `01_AUDITORIA_FOTOS_E_GITHUB.md` (o que é evidência e o que falta).
3. `02_BACKLOG_ONDAS_E_CRITERIOS.md` (execução em ondas sem retrabalho).
4. `03_OBD_E_CATALOGO_DE_PIDS.md`, `04_RELOGIOS_VIAGENS_CONSUMO.md` e `05_RAISE_AUDIO_UI.md`.
5. `06_ROM_05_BUILD_OTA_E_RECUPERACAO.md`, `07_AGENTES_MODELOS_SKILLS.md`, `08_TESTES_E_GATE_RELEASE.md`, `09_CAMPO_PROXIMA_VISITA.md`.
6. `modelos/gates_template.json`, `modelos/NEXT_TASK_TEMPLATE.md`, `modelos/RESUMO_FINAL_TEMPLATE.md`; script `scripts/check_gates.py` faz verificação LOCAL e somente de relatórios, não instala nada.

## Regra de continuidade

Em cada onda: evidência → teste → commit pequeno → atualizar `ENTREGA_ROM_05/PROGRESSO.md`, `ENTREGA_ROM_05/NEXT_TASK.md`, `ENTREGA_ROM_05/gates.json`. Sem executar tarefas já comprovadas na mesma árvore. Verificar status/HEAD antes de qualquer pull para não sobrescrever trabalho da conta antiga. Se créditos ou ambiente interromperem, entregar estado real do trabalho e instrução de retomada; não declarar `PRONTO_PARA_FLASH` sem R2/R3.
