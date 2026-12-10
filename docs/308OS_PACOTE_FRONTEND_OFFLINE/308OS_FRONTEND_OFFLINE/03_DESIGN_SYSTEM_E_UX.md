# Especificação de UI/UX para a central 1024×600

## Princípios

1. **Função antes de decoração**: o usuário deve reconhecer a ação em um olhar.
2. **Condução primeiro**: dados e controles de alto valor em locais estáveis; edição e configurações avançadas fora do fluxo principal.
3. **Informação honesta**: unidade, fonte, estado e frescor visíveis quando relevantes. Nada de '0' para um sensor indisponível.
4. **Toque confiável**: controles principais 56–64 dp; nunca menos de 48×48 dp de área tocável.
5. **Performance realista**: UI Java Android 7.1, GPU Mali-400, 2 GB; evitar efeitos custosos e conteúdo on-line.

## Tokens sugeridos (valores iniciais, ajustar com screenshot)

| Token | Valor sugerido | Uso |
|---|---:|---|
| `spacing.xs` | 4 dp | Separação interna mínima |
| `spacing.sm` | 8 dp | Entre textos do mesmo bloco |
| `spacing.md` | 12 dp | Entre elementos associados |
| `spacing.lg` | 16 dp | Padding de cartões |
| `spacing.xl` | 24 dp | Separação de seções |
| `touch.min` | 48 dp | Mínimo absoluto |
| `touch.primary` | 56–64 dp | Controles frequentes |
| `radius.card` | 14–18 dp | Cartões e painéis |
| `font.secondary` | 14–16 sp | Descrições com boa legibilidade |
| `font.body` | 16–18 sp | Botões e texto normal |
| `font.cardTitle` | 18–22 sp | Títulos de cartões |
| `font.metric` | 30–36 sp | Métricas importantes |
| `font.clock` | 26–30 sp | Relógio |

Não trocar todos os tamanhos por busca e substituição. Alguns componentes (tags secundárias, seção crítica, gauges) exigem adaptação individual. `ThemeSpec.fontScale` já existe e deve permanecer funcional.

## Estados de informação

- **LIVE:** valor + unidade + fonte; evitar chamar de 'confirmado' se a origem/grade for provável.
- **STALE/RETIDO:** valor com identificação clara ('vencido', 'retido'); idade quando disponível; nunca parecer live.
- **MISSING:** traço '—' + motivo curto; nunca transformar falta de leitura em zero.
- **SIMULADO:** selo persistente, legível e sem ambiguidade no Eval; não expor `ManualSimSource` em Launcher.
- **INDISPONÍVEL:** controle desabilitado acompanhado de explicação; não dar feedback falso de sucesso.
- **CARREGANDO:** indicador discreto, evitar animação permanente; sempre ter timeout/estado alternativo na UI.

## Hierarquia por tela

**Home:** 1) status do carro/aberturas e alerta, 2) velocidade e métricas principais, 3) AA/música contextual, 4) atalhos. Preservar temas e perfis já existentes. Evitar colocar três botões equivalentes de 'abrir AA' em um mesmo quadro.

**Carro:** separar 'Agora' (indicadores), 'Computador' (Trip A/B / origem), 'Viagens' (histórico) e 'Mais' (diagnóstico, gráficos). Não apresentar valores estimados com a mesma prioridade visual de medições originais.

**Android Auto:** estados de conexão óbvios; botões Abrir/Dividir/Minimizar só quando pertinentes; manter cálculo e superfície do motor intactos; botão Voltar nunca encerra a sessão silenciosamente.

**Música/rádio:** fonte atual no topo; 2–3 controles dominantes e favoritos abaixo. Ações de remover/editar com confirmação, rótulos completos e alvos grandes. Não modificar media binder nem roteamento.

**Ajustes:** categorias claramente nomeadas, um objetivo por bloco; explicar diferenças entre '308 OS', 'Android' e 'Configurações originais do carro'. Manter bloqueios por estado do veículo.

**Aplicativos:** ícones centrados com largura, altura e alinhamento constantes; título em até duas linhas; carregar em background sem congelar a tela; clicar/segurar mantém comportamento atual.

## Acessibilidade e segurança

- Contraste recomendado: >=4.5:1 para textos comuns e >=3:1 para texto grande, considerando o fundo renderizado. Não presumir contraste por cor isolada se houver transparência.
- `contentDescription` nos ícones acionáveis, foco/estado selecionado e toque testável. Botões somente de ícone precisam de legenda acessível.
- Evitar ícones ambíguos como triângulos pequenos sem descrição no Rádio.
- Nunca esconder uma ação importante atrás apenas de long press; oferecer via menu visível.
- Não renderizar popups sobre ré. Não alterar `OverlayPolicy`, `AaModeGate` e `DriveMode` para facilitar layout.
- Animar entrada uma vez; não provocar invalidates constantes enquanto a tela está fora de foco.

## Layout e regressão

- **Principal:** AVD Android 7.1 / API 25, 1024×600, densidade 160, orientação landscape.
- **Extras:** 800×480 e 1280×720 como ensaio de adaptabilidade, se emuladores disponíveis. Não elevar regressão física por esses testes.
- Sem texto cortado, sobreposição, áreas clicáveis fora da tela, barras sem sentido ou valores sem origem nos cenários relevantes.
- Modo noturno e diurno, escala de fonte padrão e aumentada (ex.: 1.15), dados reais representados por fixture com selo SIMULADO.
- **Não** fazer screenshot de uma interface inventada e apresentá-lo como captura do APK; usar emulador real ou mockups explicitamente rotulados.
