# Plano de 20 cenarios visuais - V4

A matriz original vem do pacote V3 (`10_MATRIZ_VISUAL.csv`); esta rodada **nao troca os cenarios**, apenas completa fixtures, captura e revisao. Versao reduzida executavel em `12_MATRIZ_VISUAL.csv`.

## Regras de aceite por imagem

- APK **Eval** construido do mesmo commit/versao; identificar hash, manifest, serial AVD, API25, 1024x600, 160 dpi, orientacao, tema, escala, fixture, estado e origem.
- Exigir visualizacao efetiva da tela Android real no emulador; mock HTML nao representa o app. XML/hierarquia/AssertTrue nao substituem imagem.
- Revisar cortes de palavras, sobreposicoes, botoes sem area de toque, contraste, ordenacao semantica, estados ausente/parcial/estimado, selo SIMULADO, modos AA, painel original separado da viagem.
- Para AA simulado, validar **somente o Shell, a coluna e os controles**, nunca video/codec/touch do telefone real.
- Para audio simulado, verificar rotulos e estado, nunca timbre/EQ acustico.
- Com escala 1.2 e cabecalhos longos, priorizar nao cortar consumo/qualidade/motivo de chamada/re.
- `UI-20` deve conservar personalizacao salva (abas, atalhos, cores). Depois de cleanup, reiniciar app Eval; nao limpar dados de usuario como atalho.
- Arquivos: `diagnostics/ui_v4/<sha_curto>/UI-XX.png` + `UI-XX.json` + `review.md`. Dados de laboratorio exclusivamente ficticios e rotulados.

## Agrupamento

- **UI-01/02/09/16/20:** Home, dia/noite, escala, qualidade, chamada/re, tema.
- **UI-03/04/10/11/15:** AA dividido/cheio, inversao, 3 indicadores, botoes e hierarquia.
- **UI-05/06/12/17:** Minha viagem, historico e resumos, partial/legado/erro.
- **UI-07/08/13/14:** ajustes, som e categorias.
- **UI-18/19:** computador original Raise com idade e valores ausentes.

`UI-01` a `UI-20` formam o conjunto obrigatorio. Nao reduzir a quantidade para que a matriz fique toda verde; capturas inexistentes viram `nao_executado` com motivo.
