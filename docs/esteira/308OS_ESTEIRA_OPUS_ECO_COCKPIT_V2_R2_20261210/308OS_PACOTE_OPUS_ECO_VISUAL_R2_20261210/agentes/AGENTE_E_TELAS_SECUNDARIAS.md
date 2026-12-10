# AGENTE E — Viagens, Carro, Motor, Mídia e coerência de Ajustes

- **Modelo:** Claude **Sonnet**, esforço **MÉDIO**.
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029` + SHA integrado depois de D e C, fornecido por Opus.
- **Onda:** 4, em paralelo com H (sem arquivos comuns).
- **Ownership:** `screens/TripCostScreen.java`, `TripScreen.java`, `ObdScreen.java`, `MusicScreen.java`, e `SettingsScreen.java` **só após B terminar e Opus liberar**, testes dessas telas. Não editar `HomeScreen`, `TripCostModel`, `ThemeSpec`, `MainActivity`, `aaengine` ou `audiodsp`.

## Tarefas

1. Viagens e Custos: novo **gráfico diário de barras + linha média** acima dos seis anteriores; cards semana e ECO; filtros/detalhe/export; não colocar 6 gráficos comprimidos como único painel.
2. Carro/Motor: separar sensores reais OEM/CAN/OBD, leitura fresca/vencida, navegação fácil. Não criar novos PIDs ou afirmar tanque/etanol que não existem.
3. Mídia: estética coerente com Cockpit V2, mantendo callbacks FM/BT/AA e status verdadeiros.
4. Ajustes: se tocar, integrar apenas estilo e acesso claro ao preço/tema, sem sobrescrever correção de B.
5. Garantir que Viagens e Custos esteja acessível em 1–2 toques pela Home/Carro/dock, pendência do design original. Rotas MainActivity ficam com Opus.
6. Diferenciar estado simulado, indisponível, custo parcial e sem referência; em tela de direção não criar alertas intrusivos.

## Aceite

Capturas das telas com dados demo, painéis dia/noite, texto >=12sp, alvos >=48dp, sem cortes 1024×600, regressão AA/rádio/som/OBD, comparação de componentes antes/depois. Não mudar motor de cálculo.

## Saída

Diff, screenshots/roteiro, testes, arquivos alterados, pendências; sem commit/push.
