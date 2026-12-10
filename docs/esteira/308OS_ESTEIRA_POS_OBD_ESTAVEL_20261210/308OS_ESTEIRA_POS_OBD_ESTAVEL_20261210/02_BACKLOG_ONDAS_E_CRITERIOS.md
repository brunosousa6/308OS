# Esteira executável — ondas e dependências

**Prioridade:** P0 bloqueia candidato; P1 habilita função importante; P2 melhora UX sem desviar da confiabilidade. Não chamar `PASSOU_CAMPO` para código que só rodou na JVM, AVD ou WSL. Ao completar cada ID: escrever teste, evidência, commit pequeno, atualizar PROGRESSO e NEXT_TASK. Máximo dois subagentes Claude simultâneos, arquivos disjuntos.

| ID | P | Onda | Esforço recomendado | Trabalho concreto | Critério para concluído offline |
|---|---|---|---|---|---|
| C00 | P0 | 0 | Haiku Low | Inventário HEAD, dirty worktree, binários locais, CI e checkpoints | Estado registrado com SHA e caminhos existentes, sem destruir alterações |
| C01 | P0 | 0 | Sonnet Medium | Corrigir CI Python, `CanProfile.java` ausente, conflitos de vc>=35 | 3 jobs CI verde, testes pertinentes sem skip acidental |
| C02 | P0 | 1 | Sonnet Medium | Corrigir relógio misto do `BoardModel.localReading()` | teste antes/depois reproduz 499126h e fica correto, cobre RTC/reboot |
| C03 | P0 | 1 | Sonnet Medium | Preservar OBD estável, mapa de capacidades ECU baseado em bitmasks | fixtures, matriz por PID e nenhuma consulta não autorizada |
| C04 | P1 | 1 | Haiku Low | Auditoria de diagnósticos e experiência 100%/NO DATA | taxa com denominadores explícitos e estados sem ambiguidade |
| C05 | P1 | 2 | Sonnet Medium | Consumo MAP Speed Density e perfil real do veículo | fórmulas, hipóteses, cobertura e incerteza expostas; testes cruzados |
| C06 | P1 | 2 | Sonnet Medium | Viagens/ACC e fechamento correto em interrupção | teste offline 30min parado, perda ACC, reboot e concorrência; BD preservado |
| C07 | P1 | 3 | Sonnet Medium | Raise Trip A/B em observação, sem CAN TX | replay real, validação de origem/idade/checksum, sem invenção de valores |
| C08 | P1 | 3 | Haiku Low | Config Info Car inventário passivo de perfil | configuração lida e exportável, SEM gravação de CAN |
| C09 | P1 | 4 | Sonnet Medium | Áudio, rádio, telefone, teclas volante: integração somente superfícies seguras | testes contratos, estado sem duplicar volume/teclas, Bypass seguro |
| C10 | P1 | 4 | Sonnet Medium | Melhorias UI 1024×600 (contraste, idades, origem, listas, data gaps) | AVD + screenshots legíveis + zero dados simulados apresentados como real |
| C11 | P2 | 4 | Haiku Low | Mapa offline e importação segura do .map | instrução e teste de ausência de arquivo, sem aumentar system.img desnecessariamente |
| C12 | P0 | 5 | Sonnet Medium | Compilar app vc>=35 e preparar receita ROM 0.5 | APK medido/assinado/manifesto minSdk25, features permitidas, orig intacta |
| C13 | P0 | 5 | Sonnet Medium | Construir system.img 0.5, validações e negativos | FSCK, SHA por arquivo, allowlist, content=OK, APROVAVEL=SIM, imagem diferente de 0.4 |
| C14 | P0 | 5 | Opus High *somente revisão* | Auditar OTA, backup/rollback e risco físico | verify/install/restore assinados e hashes; SEM declarar flash seguro sem recuperação provada |
| C15 | P0 | 6 | Sonnet Medium | Empacotar USB + runbook de campo | manifest de release com hashes, gates, checklist e verificação após reinserção |
| C16 | P0 | 6 | Haiku Low | Relatório de continuidade e push | git clean/push dos fontes, status fidedigno e NEXT_TASK exato |

## Sequenciamento e paralelismo

**Onda 0 (C00–C01):** única prioridade antes do restante: não programar sobre árvore divergente e não entregar CI vermelho. Principal integra; Haiku pode auditar documentação em paralelo.

**Onda 1 (C02–C04):** iniciar imediatamente P0 relógio. Após teste verde, em paralelo subagente 1 (Sonnet) faz capacidades OBD, subagente 2 (Haiku) prepara matriz de observação/UI; principal revisa alterações e integra em série.

**Onda 2 (C05–C06):** consumo e viagens são acoplados; dividir entre duas classes/testes disjuntos, sem dois agentes editarem `BoardModel` simultaneamente. Principal faz merge.

**Onda 3 (C07–C08):** Raise passivo e leitura de perfil CAN. Sem 0x8F, sem UART concorrente, sem mudar `com.nwd.can.setting`/partição `carconfig`.

**Onda 4 (C09–C11):** áudio e UI independentes em agentes diferentes, teste de regressão no final. Mapa P2 só após P0/P1.

**Onda 5/6 (C12–C16):** construir única imagem final a partir do original, gerar ZIPs, autenticar, registrar. Sem flash. Se falhar, corrigir e repetir a construção em novo nome, nunca sobrescrever candidato que já tem hash registrado.

## Ordem de segurança (invariantes de todos os commits)

1. Nenhum envio novo via `NwdTxGuard`, `ttyS4`, comando de UART/MCU, CAN config, I²C ou `ACTION_KEY_VALUE`/mute/volume por broadcast sem ADR e teste supervisionado.
2. Nenhum `adb install` na central: usuário quer **ROM**, APK apenas intermediário de build.
3. Sem inventar PIDs/valores e sem adquirir dados OEM ausentes com truques que alterem funcionamento do carro.
4. Sem remover rádio, câmera de ré, GOC Bluetooth, telefone e serviços OEM; preservação verificada por allowlist e manifesto.
5. Sem limpar viagens existentes, apagar DTC, resetar parâmetros, alterar emissões/segurança, nem publicar VIN/MAC nos logs versionados.
6. Backup original/ROM 0.4 imutáveis, certificados e em mídia independente; restauração em bootloop permanece bloqueio para novo flash.

## Critério de término da sessão

Se **ROM 0.5** não pronta, relatar `CANDIDATA_NAO_GERADA` (ou `GERADA_NAO_AUTORIZADA_PARA_FLASH`) e o próximo passo exato. Teste parcial não autoriza release. Nunca descrever como feita uma medição que depende da visita à central.
