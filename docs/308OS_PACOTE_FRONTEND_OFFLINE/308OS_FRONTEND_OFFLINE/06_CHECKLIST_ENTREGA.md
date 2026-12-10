# Checklist de entrega — Frontend Offline 308 OS

## Preparação

- [ ] Conferir HEAD atual e divergências desde `3ee5c861`.
- [ ] Ler `CLAUDE.md`, `STATE_MATRIX`, `RELEASE` e regras de UI da versão atual.
- [ ] Registrar baseline das suítes, APK Eval e screenshots.
- [ ] Classificar visualmente as telas críticas sem inventar defeitos.

## Consistência visual

- [ ] Tokens centralizados; não alteram cores/escala de temas existentes.
- [ ] Dock principal coerente; rotas e botão Ajustes sempre acessíveis.
- [ ] A barra de abas contextual não rouba espaço quando não aplicável.
- [ ] Botões primários >=56 dp, todos os alvos tocáveis >=48 dp.
- [ ] Ícones com semântica e rótulo acessível.
- [ ] Modo claro e escuro validados com contraste.
- [ ] Textos longos, fontes ampliadas e estados desabilitados.

## Telas

- [ ] Home: informação principal clara, sem cortes; simulação explícita.
- [ ] Carro e Viagens: origem, idade, unidades e estados.
- [ ] Android Auto: minimizado/dividido/tela cheia sem alteração no motor.
- [ ] Música, Rádio e Player: fonte e controles consistentes.
- [ ] Ajustes: categorias legíveis, valores e permissões preservados.
- [ ] Apps: carregamento, tile, rótulos, fixação de atalhos.
- [ ] Painéis/menus: Back, toque externo, ré e pausa funcionais.

## Portões técnicos

- [ ] Nenhuma alteração no protocolo CAN, OBD, MCU, DSP, AA engine ou ROM.
- [ ] Python, PowerShell, JVM, `nwdsim`, `aaengine`, `audiodsp`, lint e build aprovados.
- [ ] 1024×600 API25 e Eval/Launcher verificados; fixtures apenas no Eval.
- [ ] Screenshot antes/depois e manifesto com SHA.
- [ ] Performance comparada no mesmo AVD, sem extrapolar para o carro.
- [ ] Revisão independente concluída, P0 zerados e CI verde no HEAD final.
- [ ] Relatório de bloqueios de campo sem alegação de homologação física.

## Formato do fechamento

| Campo | Valor obrigatório |
|---|---|
| HEAD / versão | Preencher com valores medidos |
| FE concluídos | Lista exata, com commit por mudança |
| FE parciais/bloqueados | Motivo e próximo teste |
| Capturas | Caminhos + SHA-256 + fixture + resolução |
| Testes | Comando + resultado + falhas/pulados |
| Alterações de produto | O que mudou, o que não mudou |
| Status | `APROVADO_OFFLINE` / `REPROVADO` / `INCONCLUSIVO` |
| Campo | Sempre `NÃO TESTADO NESTA ENTREGA` |
