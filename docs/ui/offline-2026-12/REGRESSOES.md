# Riscos, bloqueios e itens inconclusivos

## Decisões pendentes do usuário
- **R-01 (contraste):** `textDim` sobre o fundo no modo dia dá 4,28:1 em todos os presets, e `accentText` sobre o acento Grafite no modo dia dá 4,37:1. A recomendação WCAG para texto comum é 4,5:1. Corrigir exige escurecer `text_dim` no modo dia, o que muda a identidade do tema. O teste mede e trava o mínimo em 3,0. Não está corrigido.
- **R-02 (dock sugerido):** a navegação D1 (Início, Carro, AA, Música, Apps) mudaria o padrão de abas. Não foi aplicada; a personalização atual continua.

## Revisão independente (`docs/reviews/FE_OFFLINE_REVIEW.md`)
- **Severidade:** 0 crítico, 2 importantes (ambos corrigidos em `137c2c7`) e 6 menores.
- **Menores abertos:**
  - atalho da Home com `fontScale` 1.2 pode quebrar em 2 linhas;
  - o cabeçalho do Dividido tirou 6 dp dos cartões;
  - "Renomear" no Rádio com 1.2x pode cortar (já acontecia antes);
  - o comentário do `ThemeContrastTest` cita `@Ignore` que não existe.
- **Casos já cobertos:** UI-06/09/10/11/12/13/14/15/19 rodam com `fontScale` 1.2 e não acusaram corte depois da mudança.

- **Atalhos da Home:** rótulos com mais de 9 caracteres ("Estacionar", "Manutenção") usam 13 sp e os demais 16 sp, o que deixa a fileira desigual. Uma alternativa futura é medir a largura do texto em vez de contar caracteres.
- **Teste de congelamento:** `BASE=3ee5c86` é temporária (UD-08).

## Não testável offline
- Rádio e BT da NWD, AA real com telefone, ré física e chamadas reais. No AVD esses fluxos aparecem como indisponíveis, nunca como "passou".
- Desempenho na T3/Mali-400. O AVD x86 não vale como medida da central, e o FE-20 não teve medição de quadros.

## Limites das provas
- **RouteWalk:**
  - o Back na Home não foi testado (no Eval ele sai por desenho);
  - timers e Handlers de tela não têm contador; foram medidos só os listeners do `VehicleApi` (2→2) e as threads (21→20).
- **Sonda:** ignora o conteúdo de ScrollView no critério "fora da tela".
- **Campo:** NÃO TESTADO NESTA ENTREGA.
