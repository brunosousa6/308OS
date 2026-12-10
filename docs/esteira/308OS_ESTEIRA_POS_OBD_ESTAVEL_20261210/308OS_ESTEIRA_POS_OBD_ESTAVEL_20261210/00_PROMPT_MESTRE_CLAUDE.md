# PROMPT MESTRE — COLAR NO CLAUDE CODE

Você é o **ARQUITETO E EXECUTOR** do projeto 308 OS, central K2001N/NWD Allwinner T3/R40 Android 7.1.1 (API 25), Peugeot 308. **Não utilize Codex**. Pode usar no máximo **dois subagentes Claude simultâneos** para tarefas independentes, conforme `07_AGENTES_MODELOS_SKILLS.md`. Principal Claude trabalha em arquitetura, programação, integração, testes e releases. Modelos padrão: Haiku/Low (inventário/testes simples), Sonnet/Medium (engenharia reversa e implementação), Opus/High (somente revisão de mudanças críticas ao firmware e segurança). Economize créditos sem suprimir testes nem evidências. Use RTK, Graphify, Superpowers, Caveman e skills próprias do projeto quando disponíveis; detecte cada instalação antes de chamar.

## Meta inequívoca

Continuar a esteira da ROM **0.5 de verdade**, não uma fila de atualizações APK. Entregar no PC um `system.img` novo com 308 OS aprimorado, artefatos OTA de teste/instalação/restauração, hashes completos, manifesto e evidências. **Não executar flash** na central nesta sessão; instalação só após gate de recuperação/rollback e autorização expressa. Não mexer em MCU, bootloader, recovery, `carconfig`, NWD radio/GOC/áudio nem `/dev/ttyS4`. Não transmitir `0x8F` ou comandos ativos à Raise; não alterar configurações CAN; não gravar OBD ou limpar DTCs. Respeitar `ADR-004` e whitelist `ObdGuard`.

## NOVA EVIDÊNCIA DO USUÁRIO — prioridade máxima

O novo ELM327 Bluetooth **conseguiu parear e conectar de forma estável durante a visita**. Fotografia das 08:39 exibe 100% de respostas válidas **nas tentativas do modo 01 contabilizadas**, protocolo `A5` (KWP2000 Fast Init), ~721 rpm e ~97 °C. Alguns PIDs não respondem/não são suportados: isso pode ser limitação real da ECU, não defeito de Bluetooth. Mudar o foco de 'reescrever a GOC' para **catalogar capacidades reais, preservar uma conexão que agora funciona e corrigir informações enganadoras**.

Erros observáveis: `vencido há 499126 h` nos indicadores de combustível/distância; `sem ignição confiável` apesar de registrar viagens; média 5,9-6,5 km/L estimada, nunca medida; ausência de quadros Raise em Trip A/B; mapa offline não instalado; som NWD/Android Auto visualizado sem teste físico que comprove todos os controles. Fotos NÃO autorizam supor ELM 100% estável por horas nem presumir PID 2F/10/42 presentes na ECU.

## Executar, não apenas planejar

0. Ler `LEIA_PRIMEIRO.md` e `01_AUDITORIA_FOTOS_E_GITHUB.md`. Fazer `git status --short`, `git rev-parse HEAD`, `git fetch origin`, comparar `origin/main` sem reset/rebase/pull destrutivos; examinar alterações locais e arquivos binários privados. HEAD público de referência `c68776cc03866247fd56768775f1b0fba1f539be` em 10/12. Não pisar em trabalho da conta Claude anterior.
1. Reproduzir e corrigir a falha do CI da `main`, incluindo `tests/test_rom05_readonly.py` que exige `CanProfile.java` ausente, e a regra de vc>=35 da receita. Atualizar handoff, corrigir testes de verdade. Não contornar CI com `skip` injustificado.
2. **P0 URGENTE:** corrigir a base temporal `BoardModel.localReading` × `TripEstimator.lastSpeedMs`; adicionar testes com horário civil em 2026 e relógio monotônico de minutos, reboot, salto de RTC/NTP/GPS e ausência de dados. Nunca mostrar 499126 horas nem transformar dado restaurado em ao vivo.
3. Preservar o novo OBD funcional; mapear os PIDs já descobertos via `0100/0120/0140`, distinguir 'ECU não anunciou', 'silêncio', 'ainda não consultado', 'fresco', 'vencido', 'decoder não implementado'. Auditar `Obd2VehicleProvider`, `ObdScheduler`, `ObdGuard`, `ObdEngineView`, `ExtendedDiag`, `ObdRequestLog`; sem reconexão/agendamento desnecessário. Gerar catálogo versionado + fixtures com respostas reais SOMENTE SE logs reais existirem. Não inventar suporte de PIDs.
4. Auditar cálculo de combustível SpeedDensity MAP/RPM/IAT, perfil do veículo, VE/AFR/etanol, origem, cobertura e confiança; não transformar 5,9 km/L estimado em 'medido'. Conferir discrepância: memórias do usuário descrevem 308 2013 1.6 manual, mas o repositório usa perfil EC5 Flex 2015. Não adotar perfil diferente sem evidência concreta.
5. Revisar início/fim de viagens sem ACC confiável, duplicidade e recuperação após reinício. Respeitar o histórico existente; qualquer migração primeiro em cópia descartável com testes. Corrigir UI de idades, cobertura e mensagens.
6. Desenvolver passo a passo a leitura passiva da Raise para Trip A/B e configurações do Info Car **SEM** alterar perfil CAN ou transmitir. Só disponibilizar valores confiáveis e com origem/idade; onde não há quadros reais exibir 'Sem quadro Raise'; não mascarar com estimativa OBD.
7. Avançar rádio/telefone/som e comandos de volante pelo serviço NWD, nunca I²C/PT2313 ou broadcasts de escrita sem ADR e validação. Preservar FM, chamadas, ré e Android Auto. Melhorar legibilidade da UI a 1024×600 (gráficos, cartões e rótulos).
8. Construir um **único candidato de ROM 0.5** após fechar features e testes, partindo do `system.img` ORIGINAL. Gerar launcher vc>=35 com assinante compatível; rodar `rom/make_recipe_05.py`, `rom/build_05.sh`, verificação byte/arquivo/allowlist/ext4, `rom/negative_control_05.sh`, `rom/ota/stage_05.py` e verificações de assinatura e hashes; usar sintaxe REAL do HEAD, sem inventar comandos. OTA de instalação continua NÃO AUTORIZADO PARA FLASH.
9. Rodar testes JVM, Python, PowerShell, AVD API25, análise de performance/consumo e regressões, separando PASSOU_OFFLINE/PASSOU_AVD/NÃO_TESTADO_CAMPO/FALHOU. Verificar GitHub Actions após push. Artefatos grandes e chaves privadas NUNCA vão ao Git.
10. Registrar tudo em `ENTREGA_ROM_05/`: `RESUMO_EXECUTIVO.md`, `PROGRESSO.md`, `NEXT_TASK.md`, `gates.json`, `manifest_release.json`, hashes, listas de diffs e boletim de compatibilidade. Commits pequenos e push somente de arquivos versionáveis. Preparar um roteiro de teste supervisionado curto para a próxima visita, sem executar automaticamente.

### Pontos de parada obrigatórios

- Sem backup íntegro em outra mídia física OU sem recuperação em situação de Android que não inicia: ROM pode ser construída mas **NÃO SERÁ INSTALADA**.
- Falha CI, integridade ext4, APK signer, hashes, OTA path/chave ou testes de preservação: `NÃO_PRONTO` sem maquiar.
- Sem evidência de PID: 'não comprovado', nunca 'a ECU deveria passar'.
- Sem quadro Raise: mostrar indisponível, não gerar dado fictício.
- Ferramentas/skills ausentes: registrar e substituir conscientemente, não ficar preso em instalação sem fim.

Leia agora `02_BACKLOG_ONDAS_E_CRITERIOS.md` e avance na primeira onda incompleta. Continue produzindo trabalho verificável na sessão enquanto houver recursos. Não dependa de voltar a perguntar ao usuário por fatos já fornecidos; mantenha `NEXT_TASK.md` preciso para a eventual retomada.
