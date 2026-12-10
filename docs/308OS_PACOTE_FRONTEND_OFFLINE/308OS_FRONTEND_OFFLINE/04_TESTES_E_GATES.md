# Plano de testes e gates — 100% offline

## Gate 0 — Base reproduzível

1. `git status --short`, `git rev-parse HEAD`, `android/version.properties` e hash do APK Eval; salvar no relatório.
2. Executar testes antes de mudar qualquer código; capturar saídas curtas e erros em arquivos.
3. Instalar somente Eval no **emulador** API 25; registrar resolução, densidade, versão, ABI e tag SIMULADO.
4. Capturar screenshots de Home, Carro, AA desconectado, AA sintético (quando já houver fixture), Música, Rádio, Apps, Ajustes, tema dia/noite.
5. Declarar itens que não funcionam no AVD (FM/BT NWD/AA real) como 'não testáveis offline', nunca 'passou'.

## Comandos do projeto — verificar scripts locais antes de usar

```bash
python -m unittest discover -s tests
# Windows/PowerShell 7:
pwsh tests/test_scripts.ps1
# Android: executar de dentro de android/
./gradlew testEvalDebugUnitTest testLauncherDebugUnitTest :aaengine:testDebugUnitTest :audiodsp:testDebugUnitTest
./gradlew lintEvalDebug lintLauncherDebug
./gradlew assembleEvalDebug assembleLauncherDebug
```

Usar os comandos oficiais do repo (inclusive jobs adicionais de `nwdsim` previstos em `.github/workflows/ci.yml`). `-Pemu` é somente para imagens de laboratório e **nunca** para a central.

## Matriz visual mínima

| Caso | Contexto | O que verificar |
|---|---|---|
| UI-01 | Home sem dados | Traços e motivos, nada marcado como real; sem sobreposição |
| UI-02 | Home dados simulados | Fonte/selo SIMULADO em todas as métricas relevantes |
| UI-03 | Home com alertas/porta | Alertas legíveis, botões com toque e layout sem deslocar ações críticas |
| UI-04 | Home strings longas | Perfil longo, rótulos truncados com critério; nenhum controle encoberto |
| UI-05 | Carro LIVE/STALE/MISSING | Origem, estado, idade e unidade coerentes com contrato |
| UI-06 | Viagens vazias/com dados | Estado vazio claro, cartões sem cortes, acesso ao histórico |
| UI-07 | AA desconectado | Ação e causa da indisponibilidade explícitas |
| UI-08 | AA sintético minimizado | Status correto; não assume conexão real |
| UI-09 | AA split/full sintético | Proporções e toques; nenhum teste de vídeo real alegado |
| UI-10 | Mídia/rádio sem hardware | Botões não simulam sucesso nem invocam NWD pelo Eval |
| UI-11 | Rádio favoritos | Criar/editar/reordenar/remover por fixture; área de toque >=48 |
| UI-12 | Apps vazio/carregando/muitos | Tiles em grade estável; nenhum congelamento da main thread |
| UI-13 | Ajustes | 6 categorias, scroll, salvar/carregar e voltar sem perder estado |
| UI-14 | Notificações/ré simulada | Painel fecha pela regra existente; jamais cobrir conteúdo de segurança |
| UI-15 | Tema dia/noite/escala | Contraste e tamanhos, barras e botões dentro da tela |
| UI-16 | 20 alternâncias de abas | Sem listeners/timers duplicados e sem erro de ciclo de vida |
| UI-17 | Eval vs Launcher | Simulação só no Eval; ausência de escrita global no Eval |

## Geração de evidências

Salvar em `docs/ui/offline-2026-12/` **relatórios textuais e manifestos**; PNGs podem ficar em `diagnostics/ui_offline/` (respeitar `.gitignore`) com índice e hashes versionados:

```text
UI-01_home_empty_before.png
UI-01_home_empty_after.png
UI-05_bordo_stale_after.png
UI-09_aa_split_sim_after.png
UI-13_settings_after.png
UI-15_dark_after.png
manifest.json  # cenário, commit, APK sha, API, resolução, densidade, data, screenshot sha
```

Se o repo não tiver infraestrutura para algum cenário, documentar 'BLOQUEADO_OFFLINE' e criar fixture isolada de Eval; nunca habilitar hardware virtual fingindo que passou em campo.

## Gate final obrigatório

- [ ] Sem alterações em firmware, NWD Binder/CAN, OBD ou motores de áudio/projeção.
- [ ] Todos os testes Python e PowerShell relevantes aprovados.
- [ ] JVM Eval e Launcher, `aaengine`, `audiodsp` e `nwdsim` aprovados.
- [ ] Lint em ambos flavors sem erros novos.
- [ ] APKs Eval e Launcher compilam com API 25/ARMv7 preservados.
- [ ] Capturas antes/depois, manifesto, análise de overflow e checklist de navegação completos.
- [ ] Back/menus/ré/chamada/AA e bloqueio de configurações revisados.
- [ ] CI verde no commit final de frontend (não apenas em commit anterior).
- [ ] Relatório diz explicitamente: 'APROVADO_OFFLINE; CAMPO NÃO VALIDADO'.

## Critério de performance

Medir antes/depois no **mesmo AVD**, cenário e toolchain. Reportar duração de abertura de telas, frames lentos, consumo de memória e eventuais travamentos quando mensurável. **Não** prometer 30 FPS na central a partir do AVD nem fixar metas sem baseline. Para defeitos de renderização, corrigir primeiro a causa observada, preferindo caches de views, remoção de listeners e atualizações parciais.

## Falhas que encerram uma onda

- Crash/ANR, tela vazia, conteúdo essencial fora dos limites, regressão de navegação, informação simulada sem selo.
- Novo controle que efetua gravação no sistema do carro no modo Eval.
- Mudança de comportamento na câmera de ré, AA, rádio, bluetooth ou banco de viagens.
- Testes/lint falhando após alteração.
