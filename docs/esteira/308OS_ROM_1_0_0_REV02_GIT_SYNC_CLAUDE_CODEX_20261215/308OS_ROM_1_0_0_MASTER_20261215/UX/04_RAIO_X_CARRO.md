> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Raio-X, Saude eletrica, Relogio e Cockpit

Raio-X: topo resumo total, custo, marcha lenta e percentual OEM vs estimado; timeline com barras de fases e lacunas; ao selecionar trecho exibir distancia, litros, origem e qualidade. Apenas graficos de dados reais e estimados explicitamente identificados; offline sem mapa de localizacao por padrao.

Saude eletrica: card 'Tensao 12V' com fonte e idade, grafico simples de 30min e minima/maxima por ACC. Se `NO DATA`, mostrar mensagem de pesquisa sem grafico vazio ambiguo. O visor superior tem cartao 'Hora Android'/'Hora visor'/'Comando CAN suportado: sim/nao' com botao somente quando provado.

Cockpit: manter 3 colunas e carro central. Em rota, seta acima do carro e proxima instrucao, sem inventar radar. Com BT/OBD falhando, veiculo continua usavel e cartao discreto alerta com link para Conexoes/Blackbox. Manter fundo noturno, ECO com referencia do proprio usuario, nao gerenciar volume na Home.
