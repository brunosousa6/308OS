> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Wheel Learn e telemetria de teclas

### Layout 1024x600
Topo: 'VOLANTE — PRINCIPAL / MODO APRENDER / DIAGNOSTICO'. Coluna esquerda mostra desenho esquematico do comando do Peugeot com estados (nao inventar fisica exata sem foto). Centro: tabela de teclas `Nome`, `Codigo/Tipo`, `NWD`, `308OS`, `Destino`, `Status`. Direita: ultimos 10 eventos `hora mono`, `acao`, `origem`, `motivo ignorado`.

### Wizard
1. Selecionar botao a aprender; cronometro 10s; pressionar uma vez, observar efeitos OEM; capturar evento(s). 2. Repetir rapidamente duas vezes, registrar se NWD suprimiu toque. 3. Pressionar longo, comparar com flag MCU se houve captura nativa. 4. Confirmar acoes seguras por fonte. 5. Salvar perfil de bindings com versao, familia NWD e hash, backup previo, reset padrao sem destruir originais.

### Regras de interacao
Apenas parado (velocidade live <=3 km/h), se desconhecida mostrar 'atividade de ajuste indisponivel'. Atalhos de volume permanecem NWD, mudo tambem. Um botao pode mapear por fonte (AA next, FM seek, local next), mas o comando fisico tem uma unica execucao. Voltar a mapear original com um clique. Um perfil de carro diferente nao reutiliza mapeamento automaticamente.

### Diagnostico exportavel
JSON Lines de `KeyEventExport` com origem FIELD/REPLAY e efeito nativo `nativeEffect` manual; sem fake FIELD. Acrescentar decisao final `ROUTE_TO_AA`/`LEFT_TO_NWD`/`DROPPED_DUPLICATE`/`BLOCKED_CALL`, latencia por etapa e id de correlacao no novo schema de BlackBox. Testar `KEY_DOWN_UP` sintetico, tres rotas do mesmo clique, dois cliques da mesma rota e troca de foco entre eles.
