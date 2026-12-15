> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Saude eletrica e monitoramento 12V

### Meta
Mostrar tensao 12V e variacao durante partida, marcha lenta, motor ligado, ACC OFF, com fonte real e historico leve. Nao prometer leitura se ECU/BSI nao fornecem.

### Fontes candidatas
- PID OBD `0142` retornou NO DATA em campo, logo nao usar como real no baseline.
- Verificar `0142`, PID ECU especifico validado, sinais MCU/NWD e quadro CAN com correlacao a multimetro; `Settings.System` nao e sinonimo de tensao da bateria. So aprovar com fonte e unidades confirmadas.
- Se RX usa tensao da central e nao da bateria, rotular corretamente `Tensao alimentacao central`, sem chamar 'alternador' sem correlacao.

### Contrato de software
`VoltageObservation {volts, source, ageMs, quality, validRange, measuredAtMono}`; nunca inferir SOC ou capacidade de bateria por tensao com motor ligado. Niveis de alerta por threshold config e tempo sustentado, nao por 1 amostra. Gravar minimo/mximo por ciclo no BlackBox. Evitar polling agressivo do OBD.

### UI
Saude eletrica: 'SEM LEITURA' se ausente, cartao historico 12V, comparacao antes/depois partida, diferenca entre valor bruto e filtrado. Manutencao existente pode receber aviso se fonte valida, sem criar duplicata.

### Gates
Captura com multimetro (no carro parado), 2 modos ACC, 2 cargas eletricas, 20 amostras; tolerancia documentada e comparacao entre origens. Desabilitar alarmes se confidence baixa. Sem protecao falsa de bateria.
