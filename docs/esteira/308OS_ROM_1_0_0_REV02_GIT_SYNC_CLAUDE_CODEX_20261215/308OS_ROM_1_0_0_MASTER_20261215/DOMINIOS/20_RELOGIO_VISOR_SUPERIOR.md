> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Relogio do visor superior OEM Peugeot — investigacao CAN

### Achado de engenharia reversa
`docs/research/P2_14_PAINEL_VOLANTE.md`: outra variante `peugeot.raise.CanProtocalUtil` gera quadro de tipo 0xA6 com ano, mes, dia, hora, minuto para caixa Raise. O carro observado usa `peugeot_3008.raise` / perfil `carversion_peugeot_308_2012_12_15_keep`, para o qual o emissor de hora NAO foi localizado. O quadro nao foi validado no Peugeot fisico. Nao mudar `can_carversion_key` para `_no_keep` como atalho: poderia alterar visor/re/portas.

### Entregas
Criar diagnostico `[NOVO] vehicle/clock/OemClockResearch.java` com deteccao do modelo `_keep` e log de estado; capture foto da tela superior e hora NWD antes/depois de sincronismo manual; comparar emissor 0xA6 e rotas de ida. Se protocolo real funcionar, habilitar `SYNC_CLOCK_ON_ACC` de maneira opt-in e 1x por ciclo ou por delta >2min. Registrar comando e checksum e resposta/efeito observavel; nao enviar ciclicamente.

### Interface
Config > Carro > 'Relogio do carro': hora Android, hora exibida no visor e origem; 'Sincronizar agora' so ativa apos validacao de compatibilidade e parada. Sem prova: tutorial 'Ajuste pelo menu original do carro' e link OEM correspondente.

### Regras de campo
Relojo e nao componente critico; testar com carro parado, sem re, sem outras TX; proibir qualquer alteracao de cartype. Possibilidade de drift apos bateria/ACC OFF documentada. O projeto nao deve forcar painel superior a aceitar frames desconhecidos.
