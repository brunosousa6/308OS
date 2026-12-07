# V4-05 — Revisão visual e correções

Comparação em `diagnostics/ui_v4/2cbad96/baseline-v4/` e `diagnostics/ui_v4/2cbad96/after/`. Os PNGs são do Shell Eval executado no AVD, com fixtures sintéticas. Ambiente e reprodução em [V4-04](V4-04_CAPTURAS.md).

## Correções verificadas por PNG

| Cenários | Observado antes | Correção aplicada |
| --- | --- | --- |
| UI-01, UI-02, UI-09, UI-20 | O estado do AA terminava em `Nenhum telef…` ou `minimiz…`. Em UI-09 a metade inferior de `parcial` também ficava fora do cartão. Os controles de mídia compactos apareciam com cerca de 38 px de altura visível. | O subtítulo do AA ocupa duas linhas quando necessário. A Home dá espaço à cobertura com largura ajustada à métrica e altura que acompanha a escala. A mídia compacta ganha altura útil com menos margem interna. Os controles nas imagens finais de UI-01 e UI-02 têm cerca de 50 px de altura visível. |
| UI-07, UI-08, UI-13 | Categorias de Ajustes visíveis com conteúdo em branco. | Peso na orientação vertical devolve largura ao painel e altura às colunas roláveis. |
| UI-03, UI-04, UI-10, UI-11 | Em fonte 1,2, o valor competia com o rótulo `Consumo médio`. A nota da retenção incluía um sufixo cortado. | A coluna Minha viagem mantém as três métricas em fonte proporcional e usa uma nota de retenção sem o sufixo redundante. |
| UI-06 | A viagem atual mostrava distância e consumo parcial sem a parcela de distância retida, disponível no detalhe histórico e no AA dividido. | A viagem atual identifica a retenção em linha própria quando há valor. |

## Revisão por cenário

| ID | Evidência observada |
| --- | --- |
| UI-01 | Dia. Identidade, navegação, fonte Rádio e atalhos visíveis. Média `10,0~ km/L`, `Estimado` e `Cobertura completa`. |
| UI-02 | Noite. Mesmos valores e hierarquia de UI-01, com contraste legível. |
| UI-03 | Dia. Surface sintética identificada, proporção da projeção e três métricas. `Inverter`, `Expandir` e `Minimizar` visíveis. |
| UI-04 | Noite. Divisão normal, métricas e ações com contraste legível. |
| UI-05 | Data, quilometragem, duração e média ou ausência em três entradas. Cobertura completa, parcial e legado migrado distinguíveis. |
| UI-06 | Noite 1,2. `12,0 km`, `20 min`, `8,0~*`, base estimada, cobertura parcial e `+1,2 km retidos (estimado)` em linha própria. |
| UI-07 | Dia. Seis categorias com conteúdo de Aparência e retorno à Home visível. |
| UI-08 | Noite. Seis categorias, seleção e conteúdo com contraste. |
| UI-09 | Noite 1,2. AA `conectado · minimizado` inteiro, cobertura parcial e média `8,0~* km/L`. |
| UI-10 | Noite 1,2. Divisão normal, `Consumo médio`, cobertura parcial e `+1,2 km retidos (estimado)` legíveis. |
| UI-11 | Noite 1,2. Mesmos textos e controles de UI-10, com coluna à esquerda e Surface à direita. |
| UI-12 | Dia 1,2. Legado migrado, cobertura desconhecida e `Média indisponível`. |
| UI-13 | Dia 1,2. Conteúdo rolável de Conexões com rótulos longos em várias linhas. A instrumentação confirmou a recusa de Ajustes no modo condução e abriu a categoria após desativá-lo. |
| UI-14 | Dia 1,2, FM e Bluetooth. Fonte atual `EM USO`, indicação `SEM DSP`, texto da rota e botão `Som da central` visíveis. A origem fica destacada após rolar a lista. |
| UI-15 | Noite 1,2. Controles flutuantes de 64 dp visíveis. Toques sintéticos na Surface chegaram ao motor de teste, e um toque cancelado no controle do Shell ficou fora desse motor. |
| UI-16 | Noite. Chamada e ré capturadas em PNGs separados. Cada motivo aparece em linha própria e o estado indica o AA conectado e minimizado. |
| UI-17 | Noite. Histórico ilegível, gravação de laboratório recusada e aviso de armazenamento. A tela distingue erro de histórico vazio. |
| UI-18 | Dia. Trip A do computador original (Raise), com idade `vencido há 2 min` e origem simulada nas leituras. |
| UI-19 | Dia 1,2. Trip B sem quadro, e variante incompleta com distância 271 e campos consumo e velocidade ausentes. A tela distingue ausência de quadro de valor inválido. |
| UI-20 | Dia. Tema Âmbar, ordem das abas e quatro atalhos personalizados. O atalho longo `Manutenção` usa reticências. |

Limites observados. Os detalhes adicionais de mensagens extensas de USB ainda usam reticências na Home. Ajustes pode desenhar uma moldura vazia na coluna sem opções para a categoria selecionada. A borda de um cartão no topo das listas roladas de Som e de Conexões fica parcialmente fora do viewport. UI-06 comprova a apresentação do estado e da retenção, com a configuração de preço e encerramento automático fora da captura desse cenário. Os PNGs do AA mostram uma área de projeção sintética.
