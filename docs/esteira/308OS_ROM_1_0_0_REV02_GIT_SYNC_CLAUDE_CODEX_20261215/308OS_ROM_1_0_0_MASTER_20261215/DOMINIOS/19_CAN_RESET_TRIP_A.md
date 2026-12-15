> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Reset Trip A via CAN — autorizacao experimental, descoberta obrigatoria

### Estado dos conhecimentos
`FD 04 8F 33 C6 / 34 C7 / 35 C8` sao **consultas**, nao reset. O usuario autorizou TX CAN, mas nao existe quadro de RESET comprovado no reposit. O botao original (haste limpa-parabrisa, >2s) reseta a viagem do computador; a caixa Raise pode apenas encaminhar estado a BSI, sem RX/TX correspondente. Nao assumir que toda funcao da haste pode ser reproduzida pela caixa.

### Plano de descoberta
Capturar simultaneamente `NwdTripLog`, servico `com.nwd.can.setting`, UART da caixa se disponivel em escuta segura, estado Trip A 0x34/Trip B 0x35, e video/foto do display. Repetir com Trip A selecionada e depois Trip B controle. Diferenciar quadro `evento haste` de comando `reset trip`: apenas RX nao prova TX. Encontrar caminho real de transmissao em APK `peugeot_3008.raise` da variante `_keep` usada nesta central e confirmar payload/checksum.

### Implementacao condicional
Apos confirmacao, inserir `[NOVO] vehicle/command/TripAResetCommand.java` + `TripAResetTransport.java` com uma unica allowlist para payload e perfil da caixa. `prepare` => camera/re false, carro parado com velocidade FRESH, ACC validada, sem outra TX, snapshot TripA/TripB. `sendOne` unico => esperar confirmacao de TripA km ~0, TripB inalterada; timeout => estado incerto, NAO retransmitir automaticamente. Agendar so no inicio de viagem se autorizado pelo usuario e carro parado; se iniciou em movimento, usar delta sem reset.

### Falta de compatibilidade
Caso hardware so aceite reset da haste, shipar Wizard 'Zere a Trip A no painel; agora comparar', automatizar o reconhecimento da queda do acumulado. Nao bloquear ROM final; rotular 'Reset automatico indisponivel neste perfil', nunca simular zeragem escrevendo somente numeros no 308OS.

### Testes
Provar que Trip B nao muda, que frames de consulta nao resetam, que TX falho nao repete, que restart nao dispara reset de novo, que long-press do volante nao aciona reset acidental. Guardar bytes e evidencia em `CONTRATOS/can_trip_a_reset_candidate.json` somente depois de provados.
