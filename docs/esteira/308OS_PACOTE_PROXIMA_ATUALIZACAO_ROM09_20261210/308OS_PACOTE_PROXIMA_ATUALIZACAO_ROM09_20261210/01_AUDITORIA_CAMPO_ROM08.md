# 01 — Auditoria de campo ROM08

## Fontes analisadas
- `/mnt/data/campo_20261210_rom08_unzipped/logcat_20261210_1808_rom08.txt`
- `/mnt/data/campo_20261210_rom08_unzipped/campo_20261210_rom08/periodico/*.txt`
- `/mnt/data/campo_20261210_rom08_unzipped/campo_20261210_rom08/periodico/*.png`
- imagens enviadas pelo usuário nesta conversa.

## Achados principais

### 1) OBD está vivo e útil
No log existem **centenas de respostas OBD** (`308os.obdraw`), incluindo:
- `010C` (RPM)
- `010D` (velocidade)
- `010B` (MAP)
- `0105` (arrefecimento)
- `0111` (borboleta / carga equivalente)
- `010F` (temperatura de admissão)
- `0106`, `0107`, `010E`, `0104`, `0101` etc.

Conclusão: **a base OBD está sólida o suficiente para seguir como fallback e fonte principal de vários cards.**

### 2) A central nativa está enxergando CAN
No log aparecem linhas do processo `Can` como:
- `FD087D...`
- `FD0E3300...`
- chamadas de `GpsSpeedParser`
- registros de distribuição em `DataHandler`

Isso mostra que **há tráfego CAN nativo acessível no ambiente da central**.

### 3) Forte indício de que `0x7D` representa velocidade
Amostras observadas:
- `FD087D0324130000...`  → valor bruto ~4900
- `FD087D0388130000...`  → valor bruto ~5000
- `FD087D0350140000...`  → valor bruto ~5200
- `FD087D03B4140000...`  → valor bruto ~5300

No mesmo intervalo, o GPS registrou aproximadamente:
- 47 km/h
- 48 km/h
- 50 km/h
- 52 km/h

Conclusão operacional: **tratar `0x7D` como candidato forte a velocidade, com escala provável `raw / 100.0`.**

### 4) O dado existe, mas a cadeia de publicação ainda parece incompleta
Mesmo com tráfego presente, o log nativo também mostrou:
- `mInstantanSpeed=0`
- `mComSpeed=0`

Ou seja: **não basta existir o frame; é preciso garantir que o app 308OS realmente receba, normalize, publique e use esse dado.**

### 5) O indicador ECO/Home está incoerente
Nas capturas:
- Home mostra `SEM REFERÊNCIA` / `AGUARDANDO DADOS`.
- Em outra tela há **histórico de 7 dias**, média e barras diárias.

Conclusão: **há desacoplamento entre a engine analítica do módulo de viagens e a regra do card ECO na Home**.

### 6) A tela de gráficos melhorou, mas segue carregada
Pontos observados:
- muitos botões na faixa superior;
- redundância de filtros/tabs;
- pouco respiro visual;
- textos pequenos;
- conceito bom, execução ainda “apertada”.

### 7) Há evidência de performance “ok, mas não premium”
Amostras periódicas mostraram:
- jank ~15,25% → 11,66%
- p95 de 28 a 38 ms
- muitos slow draw commands e slow UI thread

Conclusão: o app está utilizável, mas **convém simplificar composição e evitar excesso de cards/overdraw**.

## Leitura consolidada
A situação real parece ser:

- **OBD ok**;
- **CAN presente no ambiente**;
- **app ainda precisa fechar a integração**;
- **Home precisa amadurecer**;
- **UI precisa ajuste fino para 1024x600**.
