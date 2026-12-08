# V5 — Capturas de UI (A3, AVD API 25)

Ambiente: AVD `os308_t3_71`, `emulator-5554`, API 25 x86_64, 1024x600@160 (`ro.kernel.qemu=1`). Central física não contatada (`adb kill-server` antes; só serial `emulator-*`). APKs Eval/Launcher debug gerados localmente, sem `lib/` ARM e reassinados com a chave debug (cópia de laboratório, em `diagnostics/ui_v5/_apk/`). PNGs em `diagnostics/ui_v5/` (fora do Git). Todos os valores de veículo nas imagens são **SIMULADO** (faixa "SIMULAÇÃO"); nenhum dado real.

| PNG | Cenário | O que prova |
|---|---|---|
| `eval_home.png` | Home Eval, noite | proveniência por métrica (SIMULADO); faixa 92 dp |
| `eval_rapidas.png` | Rápidas Eval | Wi-Fi/BT "(bloqueado)", motivo exibido, sliders "somente leitura" |
| `eval_rapidas_after_taps.png` | Rápidas Eval após tocar Wi-Fi, BT e sliders | painel inalterado |
| `eval_ajustes_aparencia.png` | Ajustes › Aparência, noite | sem moldura vazia à direita |
| `eval_ajustes_aparencia_dia.png` / `_dia_fonte12.png` | idem, dia, e dia com `font_scale` 1,2 | sem moldura vazia; layout legível |
| `eval_opcoes_aberto_ANTES.png` | Painel › Opções, build SEM correção | barra de status do Android sobre o topo do Shell (defeito reproduzido) |
| `eval_opcoes_aberto.png` | Painel › Opções, com correção | sem barras; menu opaco |
| `eval_opcoes_apos_fechar_toque_fora.png` | após fechar tocando fora | sem barras |
| `eval_opcoes_apos_voltar.png` | após Voltar | Início, sem barras |
| `eval_opcoes_voltar_fecha.png` | Voltar com o menu aberto | menu fecha e a tela continua no Painel |
| `launcher_home.png` | Home Launcher | layout original de 76 dp, sem linha de proveniência |
| `launcher_rapidas.png` | Rápidas Launcher (só abrir, sem tocar) | controles habilitados como antes |

Lacuna: não há PNG "ANTES" da moldura vazia em Aparência (o defeito foi corrigido por leitura do código antes da primeira captura; causa: o `CategoryLayout` da coluna direita, vazio na categoria Aparência, mantinha fundo e padding de 14 dp, ou seja ~28 px de altura).

## Prova P0-2 na Eval (AVD, `p0_2_before.txt` / `p0_2_after.txt`)

Antes e depois de tocar Wi-Fi, Bluetooth, volume (2 toques) e brilho (toque + arrasto):

`wifi_on=1 bt_on=1 bright=102 music_vol=Current: 40000000 (default): 11` nos dois momentos (`cmp` idêntico).

## Correções

- Aparência: `SettingsScreen.CategoryLayout.showCategory` oculta o próprio layout quando nenhum filho pertence à categoria.
- Opções: `PopupMenu` (janela focável) tirava o foco da Activity e o sistema reexibia as barras no modo imersivo. Novo `widget/ImmersiveMenu` (PopupWindow não focável, opaco, fecha por item/toque fora/`onHide`). Verificado no AVD: abrir, fechar por toque fora, Voltar, trocar de aba e escolher item; `dumpsys window` com 0 `PopupWindow` restante e foco na Activity.
- Home: faixa 92 dp e linhas de proveniência só na Eval (`BuildConfig.IS_LAUNCHER` ? 76 dp sem linhas).
- EQ global: `AudioPolicy.eqMode(own, experimental, globalAllowed)`; `AudioEngine` bloqueia a sessão 0 e não grava a preferência na Eval.
- Raise: `HeroProvenance` usa o grau por variável (`RaiseConfidence`), a mesma regra do `RaiseNote` (Carro/Painel).

## Alterações que alcançam o Launcher (intencionais) e decisões pendentes

- `CategoryLayout` (Ajustes) e `ImmersiveMenu`/Painel › Opções valem nas duas variantes (correções de defeito, sem gate). A Home e os controles globais têm gate Eval.
- Voltar com menu aberto (RESOLVIDO): `ImmersiveMenu` guarda o menu aberto (referência fraca) e `MainActivity.onBackPressed` chama `ImmersiveMenu.dismissOpen()` primeiro e consome o evento. AVD: Voltar fecha só o menu e fica no Painel (`eval_opcoes_voltar_fecha.png`); 2º Voltar navega para Início. Teste JVM `ImmersiveMenuTest` (2).
- `AaTripColumn` agora usa `ImmersiveMenu` (mesma lógica de escolha); compila, mas não foi exercitado com projeção AA no AVD.
- Rótulo Raise: Painel/Carro mostram `Carro (original)` (`RaiseTrip.ORIGIN`) + estado + grau (`RaiseNote`: confirmado sem sufixo, `• provável`, `• não verificado`). A Home agora usa o mesmo texto e o mesmo grau por variável (média A confirmada = sem ressalva; autonomia/distância A = PROVÁVEL; instantâneo = NÃO VERIF.). Isso alinha pela rubrica, não rebaixa nada: o "lado conservador" literal exigiria rebaixar o Painel (`RaiseNote`, que alcança o Launcher). A coluna do AA (`TripPresenter.board`) não mostra origem nem grau para leitura Raise ao vivo: lacuna a decidir.
- EQ global: o gate cobre `AudioEngine`, único criador de `Equalizer`/`BassBoost` em `src/main`, hoje sem chamadores.
- Não testados: ré simulada com o menu aberto, popup em tema dia.

## Revisão A6 (V5A-02/03/04/05/09), sem AVD

- V5A-03: etiqueta com estado PRIMEIRO (`retido · vencido · <fonte> — <grau>`), até 2 linhas na Eval, faixa Eval 104 dp (Launcher segue 76 dp); teste `everyTagFitsAndKeepsStateFirst` (limite 50 caracteres). A faixa de 104 dp e as 2 linhas precisam de captura no AVD (pendente).
- V5A-04: `ImmersiveMenu.dismissOpen()` em `MainActivity.onPause`, `onDestroy`, ré confirmada (`onReverseState`) e `show(key)` (troca de tela); `AaTripColumn` fecha o menu ao desanexar a coluna.
- V5A-05: `show()` chama `dismissOpen()` antes de registrar.
- V5A-09: não aplicável como descrito: o `CategoryLayout` fica dentro de um `ScrollView` com peso fixo; ocultar o filho não muda a largura da coluna (visto em `eval_ajustes_aparencia.png`).
- V5A-02 (código inalterado): capturas pendentes no Launcher, 1024x600: Ajustes › Aparência (noite/dia/fonte 1,2) e uma categoria com os dois lados (ex.: Avançado); Painel › Opções aberto, fechado por toque fora e por Voltar (1º Voltar fecha só o menu, 2º vai ao Início); menu de conteúdo da coluna AA com projeção sintética; ré simulada com menu aberto; Home Launcher (76 dp) após a mudança da faixa Eval.

## Rodada final vc32 (0.8.2-alpha)

AVD `emulator-5554`; `dumpsys package` confirma `versionCode=32`, `versionName=0.8.2-alpha` para `br.os308.shell.eval` e `br.os308.shell` (Launcher). Dados da Eval SIMULADO. O Launcher do AVD mostra o chip "SIMULAÇÃO" por preferência antiga da instalação; sem leitura real.

| PNG | Cenário | Resultado |
|---|---|---|
| `v32_eval_home_104dp.png` | Home Eval, faixa 104 dp | etiquetas curtas em 1 linha ("SIMULADO"); layout sem sobreposição |
| `v32_eval_home_stale.png` | Home Eval com "Dados stale" do painel de simulação | "vencido · SIMULADO" visível (estado primeiro) |
| `v32_launcher_home_76dp.png` | Home Launcher | faixa 76 dp, sem linhas de proveniência |
| `v32_launcher_ajustes_aparencia.png` | Launcher, Ajustes › Aparência | sem moldura vazia |
| `v32_launcher_opcoes_aberto.png` | Launcher, Painel › Opções aberto | menu aberto (0 PopupWindow depois do Voltar) |
| `v32_launcher_voltar_fecha_menu.png` | Launcher, após 1 Voltar | menu fechado, continua no Painel |

Não testados: texto "retido" (histerese de 2 s não capturada); etiqueta em 2 linhas (nenhuma combinação do simulador estourou a 1ª linha); menu aberto + ré (o simulador só liga a ré em outra tela, e trocar de tela já fecha o menu; o gancho de `onReverseState` não foi exercitado no AVD); menu de conteúdo da `AaTripColumn` (exige projeção AA, inalcançável sem telefone).
