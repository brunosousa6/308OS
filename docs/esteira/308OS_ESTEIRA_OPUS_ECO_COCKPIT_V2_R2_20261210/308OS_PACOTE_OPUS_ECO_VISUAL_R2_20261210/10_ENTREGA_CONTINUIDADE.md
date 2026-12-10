# 10 — Plano de integração e entrega final

## Checkpoint por onda

A cada onda Opus deverá:

1. Conferir `git status`, arquivos tocados pelos dois agentes, diff de cada um; rejeitar alterações fora de ownership.
2. Rodar testes direcionados do módulo, revisão e compatibilidade com API25.
3. Criar commit pequeno com paths nomeados e mensagem `feat(eco): ...`, `feat(ui): ...`, `test(visual): ...` etc.
4. Atualizar `STATUS.md` e `TASKS.md` com estado REAL; não declarar um gate como concluído sem evidência.
5. Planejar próxima onda com resumo curto (fez/agentes/modelos/esforço/testes/pontos abertos). Sem consumir tokens com transcrição de logs longos.

## Commit e main

- Trabalhar na branch de integração até R00–R11 verificados. Só então revisar `BASE_EXECUCAO..HEAD`, verificar conflitos com `origin/main`, integrar limpo e `git push` via procedimento da empresa já documentado em `CLAUDE.md`.
- Evitar segredos em comandos output, logs no Git, commits de imagens grandes, firmware ou dados pessoais.
- No final: SHA de `main`, resultado CI da própria SHA, link do build/evidência (sem inventar caminhos inexistentes), checklist de funcionalidades, falhas e próximos ensaios.
- Se a main avançar, reconciliar diffs e testar novamente; jamais sobrescrever trabalho não integrado.

## O que considerar "entrega concluída"

1. Barras consumo diário com média semanal (não média ingênua).
2. Indicador ECO honesto com estados de indisponibilidade, tolerâncias e testes.
3. V2 visualmente distinto do Clássico e aberto por padrão quando não havia escolha explícita; Clássico acessível.
4. Bloco DESDE A PARTIDA visível/preenchido no APK real do emulador; fotos side-by-side.
5. CSV schema 3 compatível e Settings sem custo fake; custo parcial honesto.
6. CMD02 e VehicleFacts read-only, sem TX.
7. Viagens/Carro/Motor/Mídia/Ajustes com nova linguagem visual onde há navegação; sem regredir ré, AA, rádio, BT, OBD, CAN, volante.
8. Testes local/CI, AVD e relatório comparativo com evidências.

Se houver erro em periférico que dependa exclusivamente do carro, marcar `NAO_TESTADO_CARRO`, não desqualificar os demais itens offline; apresentar roteiro curto de campo. Se uma funcionalidade essencial não tiver prova no AVD, marcar Rxx `PENDENTE` e NÃO chamar a rodada inteira de concluída.

## Próxima fase (fora deste pacote)

- Conferir integridade das mídias/backup conforme decisões do proprietário, quando conveniente.
- Ensaios do V2 **na central**: Mali-400, temperatura, toques, AA, rádio FM/BT, volante, ré, viagem real, estabilidade OBD.
- Avaliar captura CAN externa listen-only, identificação ECU/BSI para combustível e etanol, consulta Raise em campo com autorização por comando e sessão.
- Risco G12 (recuperação com Android que não inicia) registrado, porém NÃO é bloqueio para a rodada offline por escolha do usuário. Este ZIP não autoriza flash.

## Forma do relatório final

Usar `modelos/RELATORIO_FINAL_R2.md`; apontar diferenças com screenshots (não só prometer). Dizer explicitamente se V2 ficou diferente visualmente do Clássico, se a média semanal foi confiável, se o modo demo está isolado e se todos os agentes respeitaram modelo/esforço e ownership. Fechar com uma fila curta e objetiva.
