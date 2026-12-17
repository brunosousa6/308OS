# 308 OS · ROM 1.1.0 "Conectada"

Base auditada: `brunosousa6/308OS` em `524b748` (17/12/2026), ROM 1.0.0-native com o APK vc103 já instalada no carro.

## O que esta versão entrega

| Novo no carro | Onda | Precisa de ROM nova? |
|---|---|---|
| Calibração e Caixa-preta fáceis de achar, ao vivo, com Aplicar e Desfazer | 1 | Não, só APK |
| Cartão do WhatsApp na Home, com Ouvir e respostas prontas | 2 | Não, só APK |
| Bateria do celular e aviso de celular esquecido | 2 | Não, só APK |
| Chamada com nome e foto | 3 | Não, só APK |
| Faixas, hora de chegada e distância total na navegação | 3 | Não, só APK |
| Aviso de radar sem internet | 4 | Não, só APK |
| Diário de manutenção e custo por km | 4 | Não, só APK |
| Tudo isso gravado no sistema | 5 | Sim, uma única gravação |

**Por isso a ordem muda:** cada onda chega ao carro como APK sobre a ROM 1.0. A ROM 1.1 é gravada uma vez, no fim, com tudo já provado. Menos gravações, menos risco.

## Comece por aqui

1. **Hoje, em casa, sem o carro:** `TESTES/PROVA_DE_MESA.md`, cerca de 20 minutos. Ela diz se o cartão do WhatsApp funciona com o seu celular.
2. Responda as 4 decisões de `04_PESQUISA_E_DECISOES.md`.
3. Copie esta pasta para `C:\308OS\docs\esteira\` e cole `PROMPT_CURTO.txt` no Claude Code.
4. A onda 1 pode andar em paralelo: não depende da prova de mesa.

## Mapa

| Arquivo | Para quê |
|---|---|
| `01_PROMPT_MESTRE.md` | Como o agente trabalha |
| `02_CONTRATO_DE_RELEASE.md` | O que precisa ser verdade para chamar de 1.1 |
| `03_ENTREGA_E_VOLTA.md` | Como entregar cada onda e como desfazer |
| `04_PESQUISA_E_DECISOES.md` | O que achei, o que descartei, fontes e decisões |
| `05_BACKLOG.csv` · `CARDS/` | 28 cards, prontos para executar |
| `DECISOES/` | 3 ADRs em rascunho |
| `CODIGO_REFERENCIA/` | Ponte, mensagens, chamadas e radares em Java, com testes |
| `TESTES/` | Prova de mesa e matriz de campo |
| `UX/` | Maquetes em 1024x600 |
| `VALIDAR_PACOTE.py` | Confere integridade e caminhos contra o repositório |
