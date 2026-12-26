## 2026-12-26 18:40 — vc122 pronta, NÃO instalada; ROM 1.1.0 do pendrive está DESATUALIZADA (LER PRIMEIRO)
- A central (`10.131.212.34:5555`) tem o CanAllInOne 26.12.26A e a vc121, que recusa os dados dele. Instalar parado: `backups/apk/122_launcher_TESTE_23613f02add3.apk`, depois `cmd package compile -m speed` e reabrir. Conferir que `carinfo rejeitado` sumiu e testar o toque duplo na chave de bordo.
- **Não gravar a 1.1.0 que está no pendrive.** Refazer com o CanAllInOne 26.12.26A (`backups/canallinone_26122617/`; `CAI_SRC` e `CAI_SHA` em `rom/recipe_guard_09.py`, ADR-028) e a vc122 NORMAL, depois copiar e conferir de novo.
- Microfone da chamada: análise do daemon em andamento; o resultado decide se entra algo na ROM.

## 2026-12-26 (noite) — vc121 TESTE na central; ROM 1.1.0 no pendrive, NÃO gravada
- Central `10.131.212.34:5555`. Volta do app: `adb install -r -d backups/apk/119_launcher_TESTE_5d73e678c655.apk`. Log: `diagnostics/drive_20261226_1811/logcat.txt`.
- Feito do `docs/field/ROTEIRO_ROM_110.md`: A1 a A4, abrir Viagens (A5) e uma chamada feita com Android Auto (A7), sem queda.
- Falta: resto do A5, Trip (A6; `canapp_debug` já está em 1), chamada recebida e chamadas sem Android Auto.
- **Microfone abafado e cortando, causa não provada.** A ROM 1.1.0 não mexe nisso. Próximo teste: repetir sem o cabo do Android Auto.
- Volta de ROM: a 1.0.0 gravada é a de `usb_ROM_100` (`ba0b0234…`, vc103), não a `usb_ROM_100_vc102`.
- Gravar a 1.1.0 ainda exige autorização específica do Bruno, com o risco dito antes.

## 2026-12-25 (noite) — ROM 1.1.0 pronta, NÃO gravada
- Na central: ROM 1.0.0 e vc119 TESTE. Nada foi instalado nem gravado.
- Próximo passo: `docs/field/ROTEIRO_ROM_110.md`. Parte A é o app vc121 TESTE; a parte B (gravar) exige autorização específica do Bruno.
- Imagem: `firmware/builds/308os-7.1-1.1.0-conectada/`, SHA-256 `8fd426cfdd05c91fe7aa01bc0d3de3a376aa7006b68490eb2d0a2f98f84f0321`. Pacote: `firmware/builds/usb_ROM_110/308OS_STAGING/ROM_110_CONECTADA`; conferir com `python rom/ota/stage_110.py verify --dir <pasta>`.
- Refazer: `rom/make_recipe_110.py`, `rom/build_110.sh` (WSL em 8 GB) e `rom/ota/stage_110.py`.
- Sem decisão do Bruno: gravar a ROM; `canapp_debug=1` permanente.
- OpenCode Go sem cota mensal em 25/12.

## 2026-12-25 18:20 — vc121 pronta, NÃO instalada
- Na central segue a vc119 TESTE. Nada foi instalado nesta etapa.
- Feito: interface nova, popups e registro de fechamentos (3e9f1d1), mais os ajustes de texto e a marca de sessão por tela no `CrashLog`.
- Testes em 25/12: Python 1168 OK (8 ignorados), PowerShell 264/264. JVM 3242 OK.
- `Vc121Instrumentation` passou no AVD `os308_t3_71` (7 OK). Para repetir: APK eval sem `lib/`, assinado com a chave de debug por `java -jar apksigner.jar` e instalado com `-g`; sem o `-g`, o pedido de microfone cobre a tela.
- APK para a visita: `backups/apk/121_launcher_TESTE_d873d84e4af7.apk`, mesma assinatura; substitui a vc120 em todos os passos abaixo.
- Falta: push para `origin/main` se `git status -sb` mostrar commits à frente; depois a visita com a central ligada.
- Fora do commit, sem decisão do Bruno: `cards/`, `docs/308OS_KIT_DO_CARRO_20261223/`, `MEMORIA-WSL-ANTES-DA-ROM.md` e `wsl-memoria.ps1`.
- Consumo do Claude: `claude -p "/usage"` no PowerShell (no Git Bash o caminho é convertido). O Bruno pediu para parar e documentar antes de 98%.
- O teste de chamada e o roteiro da visita, na seção abaixo, continuam valendo.

## 2026-12-24 — vc120, substituída pela vc121
- Na central segue a vc119 TESTE, que **fecha ao abrir Viagens pelo Início**. A vc120 corrige: `backups/apk/120_launcher_TESTE_19d6d88b7cf6.apk`, mesma assinatura.
- **Teste de chamada (prioridade), com logcat gravando:** (1) receber uma ligação e fazer outra, 1 min cada, com o OBD conectado e o Android Auto desconectado; (2) repetir com o Android Auto por USB. Esperado: `chamada avisada pelo registro da NWD` na chamada feita, `chamada ativa: OBD liberado`, nenhum `Fatal signal 11` em `spp_socket_thre`, a outra pessoa ouve, OBD volta 10 s depois. Se o microfone falhar sem queda, a causa é outra: olhar ganho do microfone na NWD e o microfone do Android Auto.
- Causa exata das quedas em `docs/research/BT_CHAMADA_OBD_20261225.md`. A correção de 2 bytes no daemon (ADR-031) espera o Bruno; não compilar a ROM sem ele confirmar.
- Próxima visita: `docs/RUNBOOK_CENTRAL.md`; guardar backup antes, instalar parado, abrir Viagens pelo cartão, olhar as telas novas a 70 cm e medir a fluidez.
- Kit: K09, K10, K11, K14, K15 e K16 só com simulador. As peças ainda não existem. Lista em `NEXT_CONNECTION.md`; decisões no ADR-030.
- Limites conhecidos: sem as aberturas da NWD, a porta do kit fica em "comparando"; se a NWD não publicar ACC=0 ao desligar, `KIT_STALE` pode disparar a cada desligamento.
- Fator de consumo 1,000: o Bruno confirmou em 25/12 que desfez a calibração de propósito (23/12, 17:58). Não refazer nem perguntar de novo. A troca da aba Caixa CAN por Motor já foi feita.
- Capturas: o flavor eval aceita `--es screen <chave>` e `--es sim "base,speed=62"` no emulador; o APK precisa sair sem `lib/` para instalar no AVD x86_64.

## 2026-12-23 18:09 — vc119 TESTE na central (instalada às 18:09)
- Central `10.90.252.34:5555`. Resultados em `docs/field/ROTEIRO_VC118.md`. Conferir a versão com `dumpsys package br.os308.shell`.
- Volta: `adb install -r -d backups/apk/118_launcher_TESTE_611ba248b507.apk`; depois de instalar, mandar o intent HOME.
- Falta: uma viagem em Saúde do motor depois de desligar e religar; "Portas e mala: ok" (a CAN não mandou as aberturas); os botões de Ajustes › Viagens.
- A calibração do consumo foi desfeita na tela às 17:58 (fator 1,098 para 1,000); foi de propósito (confirmado em 25/12).
- Visita encerrada às 18:15. Falta medir a fluidez depois do `speed` (antes: 63% de quadros lentos) e conferir se `animator_duration_scale` segue em 1.0. Instalar de novo volta o app a `interpret-only`: repetir `cmd package compile -m speed -f br.os308.shell` e reiniciar o app, parado.
- K09, K10, K11, K14, K15 e K16 não começaram.

## 2026-12-23 17:20 — vc118 TESTE compilada, NÃO instalada
- Na central segue a vc117 TESTE. APK novo em `backups/apk/118_launcher_TESTE_611ba248b507.apk`, mesma assinatura.
- Próximo: `docs/field/ROTEIRO_VC118.md` (backup, instalar parado, roteiro). O kit não tem peças: só a tela vazia e o interruptor.
- A vc118 foi refeita às 17:29: inclui Freios, Pneus e Ar (K12, K13, K17) e a correção da folha ECO. K09, K10, K11, K14, K15 e K16 não começaram.

## 2026-12-23 08:04 — ABS: roda NÃO identificada; adaptador não alcança a rede (LER PRIMEIRO)
- Central `10.90.252.34:5555`, **vc117 TESTE** (`backups/apk/117_launcher_TESTE_aa4098a31969.apk`), backup `backups/app_20261223_pre_vc117/`.
- A trava da sonda foi corrigida (ADR-029, revisão 23/12) e a leitura rodou em duas paradas, 08:02:12 e 08:03:04: `0100` a 500 kbps nos pinos 6/14 = `CAN ERROR`; escuta vazia e sem `>`. O ABS não chegou a ser perguntado.
- **Não insistir no app com este cabo.** Falta o cabo do C37 (3→6, 8→14; `docs/field/ROTEIRO_VISITA_2B.md`) ou um scanner PSA. Não separado: rede ausente em 6/14 ou CAN defeituoso no clone do ELM. Antes de usar o cabo, rever a exigência de ouvir quadros.
- O OBD do motor voltou sozinho depois de cada leitura. Log: `diagnostics/drive_20261223_0746/logcat.txt` (gravador encerrado às 08:09 a pedido do Bruno; de 08:04 a 08:09, 1196 respostas do OBD sem TIMEOUT nem erro com `ATST19`).

## 2026-12-22 18:22 — ABS: NENHUM código lido ainda, vc116 TESTE instalada (LER PRIMEIRO)
- Pedido do Bruno: luz do ABS acesa, achar a roda e depois fazer a tela de diagnóstico. Código: `AbsProbe` (ADR-029), `tools/abs_leitura.py` (notebook; o pareamento com o ELM falhou).
- Pedir a leitura: `am broadcast -n br.os308.shell/.ObdReleaseReceiver -a br.os308.shell.action.ABS_READ`. Resultado no logcat: `abs RESULTADO`. O pedido some se o app reiniciar.
- Tentativas: 18:15 (vc114) o clone emendou `SEARCHING... UNABLE TO CONNECT` depois do OK; 18:19 (vc115) a escuta não registrou quadros nem encerrou; vc116 não disparou.
- **Corrigir antes da próxima visita:** a trava exige velocidade CAN = 0, mas depois de reiniciar o app com o carro parado a caixa não publica velocidade (`can=- gate=sem`). Por isso a vc116 ficou parada sem ler.
- Hipótese (não provada): este ELM não alcança o CAN do ABS em 6/14; seria preciso cabo para 3/8 ou scanner PSA.
- Testes: só as suítes OBD/ELM/BSI/ABS; a suíte completa não rodou. Backup: `backups/app_20261222_pre_vc114/`. Log: `diagnostics/abs/`.

## 2026-12-22 08:36 — vc113 TESTE INSTALADA, carro desligado (LER PRIMEIRO)
- Central `10.90.252.34:5555`, **vc113 TESTE**, `backups/apk/113_launcher_TESTE_*.apk`. Não há vc110–113 NORMAL.
- F18 (transição) **concluído** por decisão do Bruno; não retomar.
- OBD rápido (`ATST19`) ligado no TESTE: conferir em viagem longa e partida a frio (`python diagnostics/drive_20261222_0812/obdlat.py HH:MM`, log `tempo do adaptador`). Se ficar estável, ligar no NORMAL.
- Parado, na próxima visita: conferir "Portas e mala: ok" e Ajustes › Viagens sem botão vazio; depois os botões de custo, preço e 13/12 parcial, 3B e a foto do CAN TYPE SET (`ROTEIRO_VISITA_2B.md`).
- Não usar `atrace` na central (prendeu um núcleo por 6 min).

## 2026-12-21 18:5x — PC desligado a pedido do Bruno (LER PRIMEIRO)
- A central caiu do adb (offline) por volta de 18:45; logger encerrado. Último log: `diagnostics/drive_20261221_1808/logcat/`.
- Na central: **vc109 TESTE**. Em `main` depois da vc109 (ainda sem APK): c3d37bb, formulário com o combustível do tanque.
- F18, alívio do `onShow`/desenho: **interrompido**, no ramo `wip/f18-onshow` (não compilado, não testado). Revisar, testar e levar ao main.
- Vistos na central (Ajustes › Viagens, `f18/viagens_*.png`): seletor de combustível, aviso de conta que não fecha, botão do 13/12, "Usar o preço do último abastecimento (R$ 4,79)". Há um botão **sem texto** na lista de lançamentos/calibração: investigar (`viagens_3.png`).
- Pendente: pergunta do C37 (pedir 1–2 blocos depois do FF?), retestar o 3B parado, botões de Ajustes › Viagens com o Bruno.

## 2026-12-21 noite — Visita 2B, vc109 TESTE INSTALADO (LER PRIMEIRO)
- Central em `10.90.252.34:5555`, app **vc109 `1.1.0-onda2-teste`**. Pasta `diagnostics/drive_20261221_1808/`; o logger roda em segundo plano nesta sessão. Backups `app_inicio.tar` e `app_pre_vc109.tar`.
- Bruno autorizou adb, instalar, manipular a tela e medir com o carro andando (21/12). Ajustes e o botão da Trip são recusados pelo app em movimento: não burlar.
- Próxima parada: `docs/field/ROTEIRO_VISITA_2B.md`, seção "Com a vc109" (3B de novo, botões de Ajustes › Viagens, F18 parado, aba Carro).
- Entrega e retorno: `docs/field/ENTREGA_VC109.md`. Decisões pendentes: fonte da velocidade (STATUS) e NO DATA fora do bitmap no OBD.

## 2026-12-21 tarde — vc109 em preparo, offline (LER PRIMEIRO)
- Fila aprovada no topo do `TASKS.md`. Feito: preço do combustível (código e testes) e checagem do tanque (60 L, mantido). Próximo: F18, telas montadas.
- Logger da central parado; PC não foi desligado (o Bruno cancelou).
- Depois de instalar a vc109, com o carro parado, em Ajustes › Viagens: primeiro "Corrigir o custo de N viagens…" (2 toques), depois "Usar o preço do último abastecimento".
- Na mesma tela, tocar no lançamento "13/12 · 20,0 L" para marcar como parcial.
- Os botões novos ainda não foram vistos em tela: conferir no emulador antes de entregar a vc109.

## 2026-12-21 12:40 — Visita 2 em andamento, vc108 TESTE INSTALADO (LER PRIMEIRO)
- Central em **10.90.252.34:5555** (o hotspot mudou de faixa). ROM 1.0.0-native, app **vc108 `1.1.0-onda2-teste`** em /data. Backups: `backups/app_20261221_pre_vc107/` e `backups/app_20261221_pre_vc108/`.
- Bruno autorizou instalar, manipular a tela e medir com ele dirigindo (21/12). Ajustes e o botão da Trip são recusados pelo app em movimento: não burlar.
- F18 segue REPROVADO: 20 trocas p99 44–48 ms no vc108 (42–81 no vc107). Causa provável: primeiro desenho da tela nova. Próxima tentativa: manter as telas presas ao conteúdo e alternar a visibilidade (cuidar de onShow/onHide e memória).
- vc107 NORMAL não volta por cima do vc108 (versionCode menor); não há vc108 NORMAL.
- Logger em `diagnostics/drive_20261221_1218/logcat/`; medições em `f18/gfx.txt`.
- PC desligado a pedido do Bruno em 21/12, com o carro andando: logger encerrado. Botão da Trip (3B) NÃO executado; `canapp_debug` já estava em 1. Ao voltar: reconectar e reabrir o logger.
- Falta, com o carro parado: passos 1a, 1b, F17, F21, 3B, 3, 4, 5 do `docs/field/ROTEIRO_VISITA_2.md`.

## 2026-12-19 noite — Rodada autônoma REV02 concluída (LER PRIMEIRO)
- APKs vc107 não instalados: NORMAL `backups/apk/107_launcher_36dfae0246c2.apk`, TESTE `107_launcher_TESTE_2bf83ca18ee4.apk` (`-Pteste308=true`). Entrega `docs/field/ENTREGA_VC107.md`; roteiro `docs/field/ROTEIRO_VISITA_2.md`.
- Placar e bloqueios no STATUS (2026-12-19 — Rodada autônoma). Decisões em `docs/decisions/DECISOES_RODADA_AUTONOMA_20261219.md`.
- Próximo: visita 2 (Bruno avalia o TESTE no carro). C28 é do Bruno. Botão Trip real exige canapp_debug=1 (RX observável) e NWD 26.10.30A/26.01.27A.

## 2026-12-19 — Rodada offline REV02 concluída (LER PRIMEIRO)
- Feitos: F18 REPROVADO/C30 FEITO_CAMPO (28e912e), C31 corrigido (546da70), C21 BLOQUEADO sem fonte OHU/rede (a692aef), C46 gatilho `FD 04 02 20 26` (2c5cd17), C44 parte 2 (f78c851), C45 referência só leitura (a26799b), vc106 (64d410d), roteiro da visita 2.
- APKs não instalados: `backups/apk/106_launcher_af59e6f541c2.apk` e `106_launcher_LAB_phonestatus_9de494439370.apk`.
- Decisões pendentes do Bruno: plano (b) do C44 (ADR + guarda/inject/check_images; dono system:system 0777); reclonar Open Headunit (C21); whitelist do Spotify via `whitelist_packagename` (C46, exige ADR de escrita).
- Próximo: visita 2 seguindo `docs/field/ROTEIRO_VISITA_2.md`.

## 2026-12-18 noite — vc105 LAB INSTALADO, volta gravada (LER PRIMEIRO)
- Central: APK `1.1.0-onda2-lab` vc105 em /data sobre a ROM 1.0.0-native. Backup pré: `backups/app_20261218_pre_vc105/`.
- Medições F18 e achados em STATUS (2026-12-18 noite). C31 reprova (p99 61 ms nas 20 trocas); Mídia tocando redesenha ~7 qps.
- C44 parte 1 coletada (`backups/canallinone_26.10.30A/`). Capa: fonte BT/NWD não traz capa; NWD mata Spotify em segundo plano.

## 2026-12-18 fim da tarde — onda 5 feita, APK vc105 onda 2 + LAB (LER PRIMEIRO)
- C30 PARCIAL, C31–C35 FEITO_TESTE (campo F18). APKs não instalados: `backups/apk/105_launcher_04a29ec5ec1b.apk` e `105_launcher_LAB_phonestatus_270d62315cbe.apk`.
- C44 BLOQUEADO: quando o Bruno disser "estou no carro", conduzir a coleta somente leitura do card C44.
- Cota semanal do OpenCode Go esgotada (18/12): usar agentes Claude Sonnet ou modelo grátis do OpenCode até renovar.

## 2026-12-18 tarde — C20, C19, C42, C40 FEITO_TESTE (LER PRIMEIRO)
- Commits ca72ba5 (C20), 26c26db (C19), dd74ea1 (C42+C40); BASE congelada → dd74ea1. Executor OpenCode `glm-5.3` via `cards/run_oc.ps1 -PromptFile`.
- Próximo offline: cartão de staging 1.1 (`stage_110.py`), depois C27. C21 e C30 dependem da central. Onda 2/C22/C26/C38/C41 aguardam decisões D1–D6.
- Cuidado: matar o cliente `opencode run` não para a sessão no `opencode serve` (o C25 fez commit+push sozinho).

## 2026-12-18 — C25 FEITO_TESTE: pipeline e app conhecem a ROM 7.1-1.1.0-conectada
- Nome novo `ro.308os.rom=7.1-1.1.0-conectada` (perfil "1.1", pasta USB `ROM_110_CONECTADA`, versão 1.1.0). App: `RomFeatures.NATIVE110_ROM`/`isNativeGocRom` + flags da imagem em `rom/overlay110/conectada/308os_rom_features.json` (mesmas features da 1.0, só o rótulo).
- Receita 1.1 = receita 1.0 + APK novo: `rom/make_recipe_110.py` (importa `make_recipe_100`, muda só identificação/flags), `rom/build_110.sh` → `build_09.sh --profile 1.1`. Nenhum binário muda (op gocsdk de 30 bytes herdada da 1.0). 3 arquivos fora da lista do cartão, declarados: `nativeexp_approval.LABELS` (check_images/provenance), case 1.1 do `build_09.sh`, overlay110.
- Testes: `test_rom110_pipeline` 16/16; rom100_pipeline 20 · rom100_delta 21 · rom09_nativeexp 27 · rom09_recipes 52 (136/136, Git Bash; WSL fora). Gradle não rodou (regra do cartão): `RomFeatures110Test` roda no próximo marco.
- Pendências: staging 1.1 sem cartão (`stage_09.approved_recipe` exige flags `overlay100/` para perfil ≠ 0.9; sem `stage_110.py` o C28 não entrega o pendrive) — abrir cartão antes do C27/C28. Frozen-paths vermelho só pelo aaengine não commitado (C20/C42, outra sessão).
- Próximos da esteira: C21 (aaengine), C19/C20 (dependem do C18), C26 (D4), C27 (candidata; C25 ✓).


## 2026-12-17 08:24 · ROM 1.0.0-native vc103 INSTALADA (LER PRIMEIRO)
- Central `ro.308os.rom=7.1-1.0.0-native`, APK 1.0.0-rc1 vc103 em /system (sem update em /data), HOME = 308 OS. Hotspot 10.170.112.34:5555.
- Backup do app pré-instalação: `backups/app_20261217_pre_rom100/`. Retorno: `3_RESTAURAR_original.zip` no pendrive (`/usbhost/308OS_STAGING/ROM_100_NATIVE/`).
- Próximo: testes de campo da matriz RC1 (C12, C20, C16, WH-22, chamada, FM, ré, áudio 5 boots). Crash NWD `com.nwd.can.setting` visto 1x no 1º boot.
- Lição: Git Bash converte `/data/...` e `/usbhost/...` em adb → usar `MSYS_NO_PATHCONV=1`. Central não tem `sha256sum` (usar md5sum).

## 2026-12-16 noite · ROM 1.0 vc103 NO PENDRIVE D: (LER PRIMEIRO)
- REV03 concluído via OpenCode Go (`cards/run_oc.ps1`, monitor `python cards/monitor.py` → :8309): C12, C14b, C15, C16, C19, C20 (commits 7f7ce2c, 4388cfb, 3b6c9ea).
- APK vc103 `backups/apk/103_launcher_d74d5edf9e0c.apk`; imagem `ba0b0234…` APROVAVEL=SIM; pendrive `D:\308OS_STAGING\ROM_100_NATIVE` verificado. NÃO instalada.
- Próximo: "central ligada" → runbook (backup, 1_TESTE, 2_INSTALAR). Campo: C12 broadcast NWD, C20 recuperação OBD, C16 visual, WH-22.
- OpenCode: `opencode run` precisa de stdin vazio; matar o cliente NÃO para a sessão no `opencode serve`.

## 2026-12-16 madrugada · REV03 corretivo em andamento (LER PRIMEIRO)
- Método: Claude divide em cartões, Codex (`cards/run_card.sh`) ou agy (`cards/run_agy.sh`) executam, Claude audita/testa/commita. Sem agentes Claude.
- Feito: cartões C01–C11c, C13, C14a, C17, C18 (ver STATUS). Commits 96ce057, 05aae93.
- Bloqueio: Codex sem créditos; agy cota (reset ~142 h). Próximos cartões prontos: C14b, C15 (parcial em `cards/wip/C15_partial.patch`), C19 (parcial `cards/wip/C19_partial.patch`), C12; a escrever: C16 UX, C20 mitigação HFP/OBD, matriz, APK vc103, ROM, pendrive novo em `D:` (conferir conteúdo antes).

## 2026-12-16 noite · ROM 1.0 vc102 no staging (LER PRIMEIRO)
- Imagem ROM 1.0 vc102 gerada: `firmware/builds/308os-7.1-1.0.0-native/system_308os-7.1-1.0.0-native.img`, sha256 `9ac702fc0d449f2ee26c26a7fe85aa0c840a2c11561b4c26b92ad7666926ad5f`. APROVAVEL=SIM. NÃO instalada.
- Pasta de staging: `firmware/builds/usb_ROM_100/308OS_STAGING/ROM_100_NATIVE` (6 arquivos conferem; 1_TESTE, 2_INSTALAR, 3_RESTAURAR).
- Próximo: copiar o staging ao pendrive; no campo, dizer "central ligada" e seguir o runbook: backup, 1_TESTE, 2_INSTALAR.
- Pendente de campo: WH-22 (captura com carro parado: NEXT/PREV repetem ao segurar?).
- APK 1.0.0-rc1 vc102 `backups/apk/102_launcher_a037cf421536.apk` (commit 98a5d71). Não instalado.

## 2026-12-16 tarde · ROM 1.0.0-rc1 offline
- APK 1.0.0-rc1 **vc101** `backups/apk/101_launcher_8c402e16770b.apk` pronto (não instalado). vc100 descartado (rótulo nativo).
- Imagem ROM 1.0 para vc101 NÃO gerada: build morto por falta de RAM. Repetir com memória livre: `docs/releases/1.0.0/RC1.md`.
- Estado dos gates e pendências de campo em `docs/releases/1.0.0/RC1.md`. Codex não é mais usado (agentes Claude).
- Drive: `G:\Meu Drive\308OS_arquivo_PC` (manifestos `docs/releases/1.0.0/DRIVE_OFFLOAD_lote*.tsv`).

## 2026-12-15 noite — ROM 0.9 NATIVE-EXP pronta no pendrive (não instalada)

- Pacote em `F:\308OS_STAGING\ROM_09_NATIVEEXP` (imagem `656fffa54a8d…`, gocsdk `13d84141…`, APK vc52). Pendente: `python rom/ota/stage_09.py verify --dir F:\308OS_STAGING\ROM_09_NATIVEEXP` após reinserir o pendrive.
- Próximo: campo com "central ligada" — `docs/esteira/308OS_ROM09_NATIVEEXP_BT_AUDIO_TRIPCAL_20261215/.../08_CAMPO_RELEASE.md` F-01..F-10 (backup, 1_TESTE, 2_INSTALAR, hash do gocsdk no carro, 20 ciclos BT/OBD, 5 boots áudio, tx 7, captura do reset da haste). Rollback: `3_RESTAURAR_original` ou ROM 0.8.
- Status: BT_PENDENTE · RESET_CAN_PENDENTE · tx 7 sem resposta de campo.

# SESSION_HANDOFF
## 2026-12-15 19:30 · ROM 0.9 NATIVE-EXP INSTALADA + APK vc54 (LER PRIMEIRO)
- Central: `ro.308os.rom=7.1-0.9-nativeexp` (gocsdk 6bb9240c = candidato), APK **vc54 0.16.2-alpha** (`backups/apk/54_launcher_21556f99….apk`, via `adb install -r` sobre o da ROM). Hotspot 10.170.112.34:5555.
- Campo: `docs/field/CAMPO_20261215_ROM09_NATIVEEXP.md`. BT: 1 ciclo; HFP→`nwdbt_main exit,restarting` é causa ANTIGA de queda do OBD (pré-patch); BT_PENDENTE.
- Usuário trocou o app CAN (CanAllInOne v26.10.30A, `..._all_m`): CarInfo ganhou `B:mEngineOil` (143 campos) → vc54 aceita os 2 layouts. Quadros FD 0x34/0x35 no logcat seguem iguais.
- vc53: volante AA + A2DP conectado pulava 2 faixas (NWD manda a2dp_Next + Shell mandava AA=87) → Shell não reenvia NEXT/PREV com A2DP conectado. Confirmar no carro.
- Pacote ROM 1.0.0 REV02: T01, T05a/b, T03a, T08a feitos (Codex luna/sol low, testados aqui). T03a: 2 toques <350 ms = 1 ação (pendente captura com carro parado).
- Pendente: usuário disse Trip A "3, 6 e 14" vs decodificado 5 km/15,0 L/100/17 km/h — perguntar o que é cada número; testes pós-instalação (chamada, FM, ré, áudio 5 boots, reset Trip A); próximos cartões T07, T02, T04, T06, T09, T10, T11.

## 2026-12-15 tarde · ROM 0.9 offline (LER PRIMEIRO)
- Branch `feat/rom09-native-integration-bt-audio` (não mesclada). Plano: `docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/`; tarefas em `MODELOS/TAREFAS.csv`.
- Feito: R09-00/01 (CI, baseline, inventário), R09-02/03 parcial (causa BT confirmada estaticamente, `BT_PENDENTE`), R09-04 (mapa de áudio), R09-05 (presenter), R09-09 (op de builder só validação).
- Em curso: R09-06 (tela Conexões) e RE da mitigação no app (fechar o OBD limpo antes do SPP do celular).
- Próximo: R09-07/08 (308 Audio), regressão, receitas 0.9 `compat`. Nada vai à central sem autorização; `native` só com patch provado em campo.

## 2026-12-15 08:01 · vc50 INSTALADA (LER PRIMEIRO)
- 0.14.8-alpha vc50 em /data (49 → 50). Som ao ligar corrigido na vc49 e confirmado com reboot. Ver topo do Diário.
- **OBD travado desde 07:39:57** (SPP preso na `nwdbt`/ELM); app falha por tempo esgotado. Tentar: pausar áudio BT + reiniciar app; senão religar o adaptador OBD.
- Conferir em campo: cartão da Home seguindo a fonte; botão "Android Auto" no dock (corte do rótulo).

## 2026-12-13 10:38 · vc48 INSTALADA (LER PRIMEIRO)
- 0.14.6-alpha em /data (vc47 → 48), processo único, OBD e AA ok. Backup e logs em `diagnostics/session_20261213_vc48/`.
- **Som testado 10:46: restauração parcial.** O app envia o agudo antes do `init audio` da NWD e ele se perde no hardware (`Settings` mostra 10, último envio 7). Corrigir na vc49 (`NativeAudioBootPolicy`); detalhes no Diário.
- Próximo em campo: som com reinício (`docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md`, restauração começa desligada) e seta com rota real (`logcat -s 308os.nav`). Corrigir o corte da 2ª linha do cartão Aberturas na Home.

## 2026-12-12 · vc48 pronta (instalada em 2026-12-13)
- Branch `feat/vc48-native-audio-boot-mini-navigation`, juntada em `main` em 2026-12-12 com aprovação do usuário. APK `backups/apk/48_launcher_6c6c9bb3d621.apk` (0.14.6-alpha).
- Em campo: conferir processo único (O-08), seguir `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md` (som) e `docs/research/NAV_WAZE_LIMITES_VC48.md` (seta, `logcat -s 308os.nav`).
- Emulador: `avd_clickable.ps1 -Port 5554` (a porta padrão 5676 não é vista pelo adb). Pouca RAM no PC: gradle com `--no-daemon --max-workers=2`, em partes.

## 2026-12-11 18:21 · vc47 INSTALADA (LER PRIMEIRO)
- 0.14.5-alpha: AA dividido 75% com coluna compacta e topo para o AA; buraco da SurfaceView recortado. Pendentes: cortes de texto (`docs/field/VC43_CORTES_TEXTO_20261211.md`), checagem de processo duplicado no `14_deploy_apk.ps1`.

## 2026-12-11 17:50 · vc45 INSTALADA (LER PRIMEIRO)
- 0.14.3-alpha: dock Navegação abre AA dividido quando a sessão AA está viva. Confirmar em campo. Cortes de texto (`docs/field/VC43_CORTES_TEXTO_20261211.md`) pendentes.

## 2026-12-11 17:43 · vc44 INSTALADA (LER PRIMEIRO)
- 0.14.2-alpha vc44 = vc43 + fix do velocímetro V3 (2+ dígitos). Próximo: corrigir cortes de `docs/field/VC43_CORTES_TEXTO_20261211.md` (vc45).

## 2026-12-11 17:36 · vc43 INSTALADA (LER PRIMEIRO)
- 0.14.1-alpha vc43 em /data (vc39 → 43); backup PREPARE em `diagnostics/session_20261211_173620/`. Próximo: validar G3/G5/G6/G7 do Cockpit V3 em campo.

## 2026-12-11 noite (2) · vc43 Cockpit V3 pronta, NÃO instalada — LER PRIMEIRO
- APK `backups/apk/43_launcher_9c8a18db690b.apk` (0.14.1-alpha). Instalar com carro parado pelo fluxo PREPARE_UPDATE → `14_deploy_apk.ps1`. Validar G3/G5/G6/G7 em campo (ver topo do Diário no STATUS.md).

## 2026-12-11 noite · vc42 pronta (auditoria vc41 executada) — LER PRIMEIRO
- Resumo e hashes no topo do Diário do STATUS.md. APK vc42 NÃO instalado; instalar só com autorização do usuário. Book: `diagnostics/ui_offline/book_vc42/BOOK_book_vc42.pdf`.
- Próximo: usuário avalia o book vc42 / autoriza instalação; corrigir toques < 48 dp (Navegação, Sensores, Bluetooth).


## 2026-12-11 tarde · vc41 pronta, NÃO instalada (LER PRIMEIRO)
- Instalar `backups/apk/41_launcher_c48a664128ca.apk` com o carro parado: PREPARE_UPDATE → pull do backup → `prepare_check gate` → `14_deploy_apk.ps1`. Conferir que o tema migrou para o cockpit escuro.
- Usuário avalia `diagnostics/ui_offline/book_vc41/BOOK_book_vc41.pdf` e manda correções.

## 2026-12-11 manhã · vc39 INSTALADA (LER PRIMEIRO)
- 0.13.0-alpha vc39 em /data sobre a vc38 da ROM 0.8; backup PREPARE em `diagnostics/session_20261211_080509/`. CAN 0x7D chega ao app (tag Can ok); `canlat.on` apagado. Analisar `logcat_rom09_speed.txt` (CAN×OBD) antes de decidir `raise_speed_mode=ON`.

## 2026-12-10 noite (4) · ROM09 offline → vc39 (LER PRIMEIRO)
- Pacote `docs/esteira/308OS_PACOTE_PROXIMA_ATUALIZACAO_ROM09_20261210/` executado na branch `feat/rom09-can-home-layout` (mesclada em `main`). APK `backups/apk/39_launcher_e994b4e6c911.apk`, NÃO instalado.
- Próximo em campo: instalar vc39; conferir `308os.speed` (can × obd) e que `logcat -s CAN:V Can:V` funciona; prints Home V2/Viagens em 1024×600 (Gates 3/4); gfxinfo (Gate 6). Apagar `canlat.on` (ver abaixo).
- Decisões do usuário: `raise_speed_mode=ON` + velocidade CAN na UI; nome "Diário" da aba de barras. ECO: referência semanal mistura origens (sem selo próprio).
- Gate 3 offline: AVD `os308_t3_71` boota (kill-server + cold boot, APK `-Pemu`); captura parou por falta de RAM — repetir.

## 2026-12-10 noite (3) · ROM 0.8 INSTALADA na central (vc38, relida idêntica, boot ok) — LER PRIMEIRO
- Resumo: `ENTREGA_ROM_08/RESUMO_EXECUTIVO.md`. Receita CAN/OBD2 R1–R8 feita offline; R9/R10 só análise (`docs/research/R9_*`, `docs/field/R10_*`).
- Instalada 2026-12-10 18:00 via recovery (pacote 1 TESTE OK, pacote 2 relido idêntico). Próximo: uso em campo (E01 baseline OBD, Cockpit V2/Mali-400, reboot a frio). Volta: `3_RESTAURAR_original.zip` no pendrive; 0.4-minimo em `D:\BKP F`.
- **Campo 18:00–18:30 (ROM 0.8):** diagnóstico em `docs/field/CAMPO_20261210_ROM08_CAN.md`. Evidências em `diagnostics/campo_20261210_rom08/` (66 arquivos, 11M; logcat contínuo, pacote p01 com dumpsys/settings/prefs/banco, amostras de 2 min, prints) + `diagnostics/logcat_20261210_1808_rom08.txt`. Fora do Git.
- **Próximo offline (vc39):** (1) `NwdTripLog.CMD` filtrar `CAN:V` **e** `Can:V` (a NWD hoje loga `Can`); (2) velocidade candidata do Raise 0x7D (`FD 08 7D 03 LL HH ..`, LE ÷ 100 km/h); (3) analisar o pacote de campo (gfxinfo do V2, áudio, AA). Passos V-02/som/volante/AA ficaram sem execução guiada.
- **Pendência na central:** o arquivo-flag `/sdcard/Android/data/br.os308.shell/files/canlat.on` ficou criado (sonda CAN, resumo a cada 30 s). Apagar na próxima conexão: `adb shell rm /sdcard/Android/data/br.os308.shell/files/canlat.on`. Tema salvo agora tem `layout=cockpit_v2` (backup em `backups/prefs/os308_antes_v2_20261210.xml`).
- Pendentes: ligar `SignalPrecedence` ao BoardModel só após captura; chave/UI do LOW_LOAD (decisão); A/B ATAT1 (E02); teste direto do ramo DECODER_ERROR em `softRetest010C`.

## 2026-12-10 noite (2) · R2 (ECO, barras diárias, Cockpit V2 visual) concluída offline — LER PRIMEIRO
- Relatório `docs/r2/RELATORIO_FINAL_R2.md`; gates `docs/r2/GATES_R2.json` (R09 desempenho real, R10 CI e R12 pendentes até CI verde). Capturas `diagnostics/avd_r2_fixtures/` (reproduzir: `sh scripts/avd_r2_fixtures.sh build|boot|run|compose|stop`).
- Próximo: medir Mali-400/AA/ré na central, decidir gancho de simulação para ECO, combustível na comparabilidade ECO.

## 2026-12-10 noite · ROM 0.6 candidata GERADA (vc36), não autorizada para flash — LER PRIMEIRO
- Esteira revisada CAN/controles/cockpit/viagens: TRIP01-03, CAN01, CMD01, UI01-03 e ROM01 feitos offline. Resumo e decisões: `ENTREGA_ROM_06/RESUMO_EXECUTIVO.md`; gates: `ENTREGA_ROM_06/gates.json`; próxima: `ENTREGA_ROM_06/NEXT_TASK.md`.
- Imagem `e45fd9c1…` (base NWD original), APK `backups/apk/36_launcher_8911e3385e64.apk`; staging em `firmware/builds/usb_ROM_06` e `F:\308OS_STAGING\ROM_06` (conferido; falta reconectar).
- BASE dos caminhos congelados: `6904e4c` (UD-08d). Pendentes: CMD02, VehicleFacts, FIELD01/02, decisões 1–6 do resumo.

## 2026-12-10 · ROM 0.5 candidata GERADA, não autorizada para flash — LER PRIMEIRO
- Esteira `docs/esteira/308OS_ESTEIRA_POS_OBD_ESTAVEL_20261210/` executada C00–C16. Estado e evidências: `ENTREGA_ROM_05/` (RESUMO_EXECUTIVO, gates.json, NEXT_TASK).
- App 0.9.0 vc35 (APK `backups/apk/35_launcher_8ec317e21dab.apk`, de `6833f55`) → `firmware/builds/308os-7.1-0.5-integrado/` `95571a49…` APROVAVEL=SIM; OTA em `firmware/builds/usb_ROM_05/` e copiado para `F:\308OS_STAGING\ROM_05`.
- **Retomar daqui:** (1) usuário ejeta/reconecta F: → `python rom/ota/stage_05.py verify --dir F:\308OS_STAGING\ROM_05` → G13; (2) segunda mídia física; (3) G14 (recuperação sem Android) continua bloqueando qualquer flash.
- Dryrun antigo de 09/12 guardado em `firmware/builds/308os-7.1-0.5-dryrun_20261209_antigo` (2 GiB; apagar só com o usuário).

## 2026-12-09 noite (2) · vc34 pronto para ensaio — LER PRIMEIRO
- Relatório: `docs/reviews/RELATORIO_DECISOES_ARQUITETURA_2026-12-09.md`.
- Pacote: `docs/field/PACOTE_APP_VC34.md`; cópia em `F:\308OS_STAGING\app_vc34\`.
- Ensaios: `docs/field/FILA_ENSAIOS_CAMPO.md`, começando por E-01/E-02 (instalação vc34 e rollback).
- Primeiro sinal a olhar no carro: `logcat -s 308os.owner`. Se aparecer `UNAVAILABLE`, é o SELinux negando a trava: com fail-closed, o carro fica sem OBD e sem gravação de viagem. Nesse caso, rollback para vc33.
- Feitos: O-01 aprovado (hashes do F: conferem depois da reinserção) e cópia única `C:\\308OS_BACKUP_COPIA1` verificada (108 arquivos).

## 2026-12-09 noite · Roteiro profundo O-00…O-12 executado — LER PRIMEIRO
- Mapa por item: `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md` (seção final). ROM 0.4-minimo vc33 `4d3c356a…` = PASSOU_OFFLINE, content gate OK, imagem somente leitura.
- **Pendente do usuário:**
  - O-01: ejetar e reinserir o F: e recalcular o SHA-256;
  - decidir a 2ª cópia de backup (as cópias C:/D: não existem);
  - decidir o fail-open do O-08;
  - decidir a integração da bridge ao cockpit.
- APKs eval/launcher montados com O-08 e O-07, mas **não instalados**. O versionCode não mudou: subir antes de qualquer deploy.

## 2026-12-09 · Auditoria ROM 0.4 real: imagem conservador REPROVADO_OFFLINE; P0 corrigidos
- Relatório: `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md`. Injetor e verificador endurecidos (`rom/fsck_gate.sh`, allowlist `--recipe`, manifesto). As receitas 0.4 agora usam o vc33.
- **Feito:** `minimo` vc33 gerada (`4d3c356a…fdffc`), allowlist OK, controle negativo exit 6, cópia em `F:\308OS_STAGING\308os-7.1-0.4-minimo\`. A 1ª leitura do hash no F: divergiu: reconferir antes de usar. Flash segue bloqueado (boot/R2). Pendente: `pwsh tests/test_scripts.ps1`.
- P1 (etapas separadas): instância única do Shell; R0 `pm disable-user` do Chrome; GPS ~200% CPU; chave Android Debug no APK de sistema.

## 2026-12-08 noite · CAMPO som+bordo: vc33 INSTALADO na central — LER PRIMEIRO
- **Estado físico:** Launcher `br.os308.shell` 0.8.3-alpha **vc33** (HOME) e Eval vc33. Assinatura `7b38b249…eb681`. Retorno: `scripts/14_deploy_apk.ps1 -Rollback` com `backups/apk/27_launcher_50171e1f71b2.apk` / `31_eval_bfcb16763b7c.apk` (não testado).
- **Instalar/atualizar:** sempre `PrepareUpdateReceiver` → `scripts/14_deploy_apk.ps1` (só `install -r`, auditado em `deploy.jsonl`). Log contínuo: `scripts/15_field_logger.ps1` (+ `-Snapshot <rótulo>` por fonte de áudio).
- **Órfão confirmado:** a vc27 deixava um 2º processo `br.os308.shell` que sobrevive ao `install -r` e grava viagens em dobro. Encerrado com autorização. **Código a fazer:** trava de instância única e fechamento da viagem fantasma (`c2c92cd8…`, aberta desde 17:27:29).
- **Bordo:** CAN×OBD de velocidade bate (média +1,3 km/h). RPM e temperatura do motor reais. OBD instável (~38% DATA, intervalo de 79 s, 6 reinits/5 min).
- **Som:** AA estável, sem EQ duplo, DSP padrão plano+limitador. `isArmDsp=false`, então os ajustes NWD pelo 308 OS ficam indisponíveis.
- **Próxima visita (carro PARADO, proprietário ouvindo):** Audio Studio/telemetria; A/B no AA; ciclo AA→FM→BT→FM→AA com navegação e ré; player local; EQ nativo NWD; Trip A × app; consumo/autonomia.
- Detalhes: `docs/field/AUDIO_BORDO_2026-12-08.md`.

## 2026-12-08 · Frontend offline (pacote `308OS_FRONTEND_OFFLINE`): APROVADO_OFFLINE, central NÃO tocada
- **Correções:** a sonda de geometria (`VisualProbe`) achou 6 defeitos reais, todos corrigidos:
  - "Abrir app NWD" estava com 4 dp;
  - "Layout" do Dividido tinha 44 dp;
  - status do AA e atalhos eram cortados;
  - ícones não tinham rótulo acessível;
  - gerenciamento do Rádio tinha 46 dp.
- **Provas:**
  - RouteWalk 25/25;
  - teste de caminhos congelados (CAN/OBD/áudio/AA/DB/versão/ré intactos).
- **Sem candidato novo:** a versão continua vc33.
- **Decisões pendentes:** contraste `text_dim` no modo dia (4,28:1) e dock sugerido. Ver `docs/ui/offline-2026-12/`.

## 2026-12-08 · V6 esteira OFFLINE concluída — LER PRIMEIRO
- **Central:** não foi tocada. Último estado físico: vc27 HOME + vc31 Eval.
- **Candidato:** 0.8.3-alpha vc33 (`backups/apk/33_*`, `GIT_SHA=05e3063`, mesmo assinante). NÃO instalado. Manifestos em `docs/plans/v6/V6_CANDIDATO_vc33_*.json`.
- **Correções:**
  - U1: AA e Dividido mostram estado, fonte e grau, com tique só de apresentação;
  - C2: o sentinela 0x1999 no consumo virava 655,3 L/100 km; agora é rejeitado, e o ramo FD tem teto de 300.
- **Provas adicionadas:**
  - OBD, volante e teste estático de segurança;
  - verificador de candidato (`tools/apk_candidate_check.py`);
  - restauração com a DDL real da vc27.
- **Relatórios:** [V6_RELATORIO_FINAL](docs/plans/v6/V6_RELATORIO_FINAL.md) · [V6_GATES.json](docs/plans/v6/V6_GATES.json) · roteiro [VISITA_0.8.3_V6](docs/testing/VISITA_0.8.3_V6.md) (não executado).
- **Bloqueado no carro:** snapshot, troca de HOME, tx5/ADR-018 e mapa do volante.

## 2026-12-08 · V5 OFFLINE concluída — LER PRIMEIRO
- **Central:** não foi tocada nesta sessão. O último estado físico segue: vc27 é o HOME e a vc31 Eval coexiste. O IP histórico não deve ser usado.
- **Candidato local:** 0.8.2-alpha vc32 (`backups/apk/32_*`, `GIT_SHA=4ba07e4`, mesmo assinante da vc27/31). Ainda NÃO instalado.
- **Feito:**
  - Eval com rótulo por métrica e Rápidas globais bloqueadas;
  - P1 de UI: moldura vazia, popup e Voltar;
  - snapshot SIGSTOP revisado (A6) e corrigido;
  - ensaios do snapshot: LAB-APROVADO em PC/WSL, AVD API25 com escritor sintético.
- **Relatórios:** [V5_RELATORIO_FINAL](docs/plans/v4/V5_RELATORIO_FINAL.md) · [A6 snapshot](docs/reviews/V5_A6_SNAPSHOT_REVIEW.md) · [A6 Android](docs/reviews/V5_A6_ANDROID_REVIEW.md) · [A5 logs](docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md).
- **Próxima visita:** [VISITA_0.8.2_V5](docs/testing/VISITA_0.8.2_V5.md), começando só por leitura.
- **Bloqueado no carro:** snapshot e troca de HOME. A guarda `Adb308.psm1` foi mantida e só uma autorização específica libera.

## 2026-12-08 · fim de sessão (Claude Code) — LER PRIMEIRO
- **Central:** vc27 launcher continua HOME. **vc31 Eval instalada** (`backups/apk/31_eval_bfcb16763b7c.apk`, 0.8.1-alpha) e testada no carro: Home, Carro, Viagens, Histórico, Ajustes, tema e bloqueio em condução OK. AA, OBD e áudio não testados no Eval. Achados 1–5 no [relatório V4](docs/plans/v4/RELATORIO_FINAL.md) (CAMPO 2).
- Depois do teste, o ADB Wi-Fi caiu. Ao religar, a porta 5555 fica fechada: o usuário precisa reativar o ADB Wi-Fi nos Ajustes de fábrica da NWD.
- **Backup legado (bloqueia a troca do launcher):** mecanismo SIGSTOP com resultado parcial positivo no PC. A4 travou. Retomar por [V4-13](docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md) § "Falta antes do carro" (AVD, guarda/autorização, revisão A6).
- Na próxima "central ligada": coletar `packages.list` e o dono de `/data/data/br.os308.shell` (causa do `run-as` "corrupt installation"). Snapshot só após o V4-13 completo.
- Pendentes: A3 (achados da Home mista, cartão vazio, barra do sistema), A5 (OBD, relaunch, AA), A6 revisão, A7 candidato launcher vc31.

## 2026-12-07 · pausa segura V4 a pedido do usuário

- Interface e regressões dirigidas publicadas na linha `main`. O SQLite passou pelo teste comparativo API25 com código vc31. A vc30 local permanece arquivada.
- Central permaneceu na vc27. O WAL ativo mudou durante a cópia e a instalação continuou bloqueada. Coleta encerrada, transporte ADB desconectado e AVD desligado.
- Retomar a partir do [relatório V4](docs/plans/v4/RELATORIO_FINAL.md). Gates integrais, revisão A6 e candidato rastreável A7 pendentes.

## 2026-12-07 · retomada V4 com diagnóstico físico

- Central `t3-k2001-nwd` API 25. Launcher instalado e HOME 0.6.6-alpha vc27, com SHA-1 correspondente ao APK arquivado.
- Backup de viagens rejeitado na amostra de leitura por mudança no WAL. A instalação segue bloqueada. Áudio AA, respostas OBD e crash de relaunch na vc27 documentados no [relatório V4](docs/plans/v4/RELATORIO_FINAL.md).
- AVD e backup sintético seguem em execução independente. Evidência privada de campo na sessão local de 17h58.

## 2026-12-07 · checkpoint V4 offline

- Base `6817078` e CI verde confirmados; candidata vc30 arquivada, com hash e assinatura conferidos. Último registro físico vc27. Instalação bloqueada pelo backup legado; nenhuma ação na central.
- Retomar com as fixtures de viagem e AA em `android/app/src/androidTest/`, runner `Visual25Instrumentation` e wrapper `scripts/avd_rom_sim.ps1`. Fechar captura, backup, gates, revisão independente e roteiro.
- [Inventário](docs/plans/v4/V4-00_INVENTARIO.md) · [Relatório V4](docs/plans/v4/RELATORIO_FINAL.md).

## 2026-12-07 noite (offline) — PACOTE V3 INTERFACE E FECHAMENTO EM INTEGRAÇÃO
- Commit local `663cf88` contém V3-03/05/06/07-08/09/10-11, V3-12 e relatório V3-14. Push falhou porque não há credencial Git local; integração GitHub conectada tem leitura sem escopo Git Data write. Aguardar relogin ou acesso de escrita antes de publicar.
- Preservei a árvore iniciada pela sessão anterior: V3-03/05 com correções CAN/EQ já pendentes; V3-06/07-08/09/10-11 integrados; V3-12 captura binária revisada e validação adicional API25. Runner V3-13 compila no AndroidTest, mas não tem fixtures completas e nenhuma tela foi aprovada/capturada.
- Correções da revisão independente V3-14: mapeamento de rótulo/valor no Motor AA, aba pai `music` para Som (`eq`), fonte de dados do veículo em Conexões. Conjunto JVM dirigido passou após as correções.
- Modelo/esforço disponível/aplicado: coordenador GPT-6 (sem seletor nesta sessão); execução simples via `gpt-6-luna/low`, Android via `gpt-6-luna/medium`, revisão delimitada `gpt-6-luna/high`. RTK local usado; Graphify/Caveman/Superpowers indisponíveis. PowerShell 7 shim inacessível; PowerShell 5.1 incompatível com o módulo de testes.
- Versão avançada pelo task para 0.8.0-alpha vc30. Próxima ação: completar fixtures, capturas/revisão visual, gates completos, APK candidato e roteiro. O candidato foi arquivado no fechamento V3.
- Central segue fora de escopo da rodada offline. V3-02 instalação permanece bloqueada até passar o gate de backup/snapshot.

## 2026-12-07 noite (offline) — PACOTE CONFIABILIDADE V2 EXECUTADO — LER PRIMEIRO
- **Candidato pronto, NÃO instalado: 0.7.1-alpha vc 29** (`8df4afd`) `backups/apk/29_launcher_bfab75576968.apk` (`29_SHA256SUMS.txt`), mesmo assinante; **a 0.7.0 vc 28 fica superada**. Retorno: vc 27 com `-r -d`.
- Próxima "central ligada": runbook + **`docs/testing/VISITA_CONFIABILIDADE_0.7.1.md`** (backup por campos com `tools/prepare_check.py` antes de instalar; nada de `su -c cp`).
- Estado por tarefa: `docs/plans/CONFIABILIDADE_APP_ETAPA2_2026-12-07.md`. Notas por agente: `docs/plans/A1…A6B_NOTAS.md`.
- Perfil OBD LOW_LOAD e exportação do volante existem no código, mas **não estão ligados**. ADR-018 continua PROPOSTA; NwdTxGuard intacto.

## 2026-12-07 tarde (offline) — PACOTE DE ESTABILIZAÇÃO EXECUTADO — LER PRIMEIRO
- **Candidato pronto, NÃO instalado: 0.7.0-alpha vc 28** (`6ba7db5`) `backups/apk/28_launcher_c95aa9420799.apk` (`28_SHA256SUMS.txt`). Instalada: 0.6.6 vc 27 (confirmar). Mesmo assinante → `install -r`; retorno à vc 27 com `-r -d` (schema SQLite continua 1, colunas aditivas; validar no aparelho).
- Próxima "central ligada": runbook + **`docs/testing/VISITA_ESTABILIZACAO_0.7.0.md`** (V-01…V-05 + trajeto passivo). ROM fora.
- Feito: STAB-00, DATA-01, TRIP-01, UI-01, NATIVE-01, AUDIO-01, MEDIA-01, OBD-01, CAN-01 (sonda), AA-01 — corrigidos e testados offline; revisão independente `docs/reviews/REVIEW_20261207_ESTABILIZACAO.md` (0 críticos; 3 importantes corrigidos). Acompanhamento: `docs/plans/ESTABILIZACAO_APP_2026-12-07.md`.
- Bloqueio por decisão: CAN-02/ADR-018 (consulta 0x8F). `NwdTxGuard` intacto.
- Hipóteses abertas: causa dos 92,1 × 68 km (rejuvenescimento de velocidade é risco demonstrado, não causa provada); limite de 3 s da velocidade CAN; tick de 1 s do VehicleApi como fonte de lentidão.

## 2026-12-07 08:20 (campo) — LER PRIMEIRO
- Central agora na **0.6.6-alpha (vc 27)**: `backups/apk/27_launcher_50171e1f71b2.apk` (com marca). Rollback: `23_launcher_brand_17c90f94e729.apk` (0.6.2; o `23_launcher_482694394cbf.apk` não tem `assets/marca`). Home segue o emulador aprovado; decisão pendente: abas do Carro como no emulador?
- Feito: C-00d parcial (`mcu_state=1` motor ligado), C-00e 1/3 (A5), C-00f/C-00g parciais. Pendentes: ACC→1º DATA, chamada com OBD (C-00b), AA aberto/dividido, km/L × Trip A. Achado a investigar offline: distância "trip local" 92,1 km × Trip A 68 km. Detalhes: `diagnostics/session_20261207_field062/RESULTADOS.md`.

## 2026-12-06 noite (offline) — LER PRIMEIRO
- Central: continua **0.5.5 (vc 18)**. **Pronta para instalar: 0.6.2-alpha (vc 23)** `backups/apk/23_launcher_482694394cbf.apk` (`23_SHA256SUMS.txt`), que substitui 0.5.6/0.5.7/0.6.0/0.6.1 (todas não instaladas). Na próxima "central ligada": runbook + fila `docs/PHYSICAL_VALIDATION_QUEUE.md` **C-00d primeiro** (OBD: `mcu_state` real, ACC→1º DATA, logcat `obd2`), depois C-00b/e/f/g.
- OBD: provável causa do "não conectou" = `GocSppGate` bloqueava qualquer `mcu_state` ≠ 1 (só 0/1 vistos); corrigido. ATDPN após 1º DATA; `obd_fixed_proto` desligado.
- UI aprovada pelo usuário no emulador `tools/ui_emulator/index.html` (Home sem chips OBD; dados OBD extras só em Carro > Motor; leão + foto real do pacote local `assets_local/marca`). AA: Minimizado padrão / Dividido 65% / Tela cheia. Minha viagem em SQLite.
- ROM 7.1-0.4: imagem conservador gerada (cópia, fora do Git) `firmware/builds/system_308os-7.1-0.4-conservador.img` sha `c9ab8118…2a2e`; gravação só após recuperação física comprovada (C-00i).
- ROM moderna: Grupo 1 verificado, kernel regenerado (`firmware/builds/a10-kernel-drivers1`), QEMU BOOT_OK, Wi-Fi XR829 só em variante lab, BT XR829 simulado, avaliação Android 10 (PROVÁVEL, fontes não consultadas).
- Decisões pendentes do usuário: alvo Android 10 (sem suporte de segurança) × outro; GSI de terceiros; layout de partições; ligar `obd_fixed_proto` após C-00e.
- Worktrees antigos `.claude/worktrees/agent-*`: auditados, nenhum arquivo exclusivo (só versões antigas); mantidos.
- Próximos offline: 0.9.0 RC (consolidação), Bridge POC (contingência OBD), DSP, verificação de fontes do Android moderno, HCI XR829 real.

## 2026-12-06 tarde (offline) — SESSÃO INTERROMPIDA PELO USUÁRIO (desligar PC) — LER PRIMEIRO
- Central: continua **0.5.5 (vc 18)** instalada; **0.5.6 (vc 19)** pronta não instalada. **0.5.7 NÃO gerada ainda.**
- Commitado em `main`: `8de8593` (ELM timeline/fixtures Raise/RE can.setting), `d1a3ebc` (Marco B QEMU lab: BOOT_OK, bpim2u máx 1 GiB, XR829 194 verificações), `d4c810b` (CallState/CallGuard/CallMonitor + ciclo de vida Raise; 1004 testes OK), `8d23ace` (perfis ROM 7.1-0.4 + `com.nwd.update` protegido).
- **Trabalho parcial NÃO verificado** (agentes parados no meio) no branch **`wip/2026-12-06-tarde`** (push feito, não mesclado):
  - Correções da revisão de `d4c810b` em `vehicle/` (achado 1 IMPORTANTE P0: cancelamento não pegajoso — chamada entre preflight e `sock.connect()` ainda conecta o RFCOMM; 2: `NwdTripLog.close()` bloqueia UI até 2 s; 3: cancelamento na thread do CallMonitor; 5: `beginSession` antes de checar `stop`; 6: carimbo×leitura no CallGuard; 7: religar chave no meio da chamada; 8: relógios/polling). Lista completa em `docs/reviews/REVIEW_20261206_CALLSTATE.md`.
  - Correções visuais 0.5.7 (`screens/`, `widget/MetricCard`, novos `ObdPause`, `RaiseNote`): faixa Aberturas, botões 48dp, idade/grau do Raise, "OBD pausado (chamada)".
  - Drivers Grupo 1 (`rom/a10/kernel/`: dts K2001N, variantes PWM PB2/PB3, `k2001n_drivers.config`, dts de lab) — sem `check_k2001n_dts.py` nem `DRIVERS_GROUP1.md`.
- **Retomar:** `git checkout wip/2026-12-06-tarde` → `gradlew testEvalDebugUnitTest` → terminar achado 1 com teste usando BluetoothTransport real + conector falso → revisar UI → mesclar em main → `bumpVersionCode` → **0.5.7 (vc 20)** → arquivar `backups/apk/20_*` → runbook. Depois: drivers Grupo 1 (checker D-01 + doc), Digital Twin ELM (modelos de clone + variante H1 `ATDPN` após 1º DATA atrás de chave), Bridge, DSP, ondas 4c/5a–5c, Android moderno.
- **1ª pendência de segurança da próxima visita:** NWD envia `nwdLog` + CID do eMMC a www.nwdcloud.com (>24 h, independente de `canapp_debug`); `com.nwd.can.help` aceita comandos de www.nowada.com:8100. Rever `canapp_debug`, medir `files/nwdLog`; coletar (só leitura) `/cache/Carkit_Uninstall.ini`, FEATURE_SWITCH, `pm path` Chrome/YouTube.
- Decisão do arquiteto (revisável): campos Raise PROVÁVEIS (N=1, casados com o painel) promovem sobre estimativa; NÃO VERIFICADOS não.

## 2026-12-06 11:10 — FIM DA VISITA (CENTRAL LIGADA 192.168.15.14) — LER PRIMEIRO
- **Instalada na central: 0.5.5-alpha (vc 18)** `backups/apk/18_*`. **0.5.6 (vc 19) `backups/apk/19_launcher_23aa1e2542c1.apk` NÃO instalada** (ADB caiu no meio). Próxima "central ligada": instalar a 0.5.6 primeiro (`PREPARE_UPDATE` + `adb install -r`) e fazer o teste de chamada curta com OBD aberto → conferir `308os.obd` "chamada ativa: OBD liberado", **nenhum tombstone novo do gocsdk_xr829**, OBD volta 10 s após o fim.
- **`canapp_debug=1` LIGADO por decisão do usuário** (computador de bordo original via log); `READ_LOGS` concedida. Medir crescimento de `/sdcard/Logcat` (base 2924 KB) e `/sdcard/Android/data/com.nwd.can.setting` (base 4388 KB) na próxima visita. Desfazer: `settings delete system canapp_debug` + reiniciar.
- Feito em campo: rádio corrigido (0.5.4, confirmado), km/L, Raise 0x33–0x35 decodificado (8/8) e exibido como "Carro (original)" (0.5.5, visto na aba Carro), recovery entra/volta sozinho. Pendentes: OBD cai em blocos de 1–2 min (0.5.5 encurta; medir), faixa "Aberturas" ainda trunca "INDISPONÍVEL na fonte…", autonomia só após abrir a tela de viagem da NWD, AA (toque/Maps/voz/resync) não testado.
- Offline desta sessão: Complemento 5 + fila `docs/PHYSICAL_VALIDATION_QUEUE.md`; DRAM_PMIC_REPORT (DDR3 provável; SPL desligaria 6 trilhos → D-01); BOOTCHAIN_PRESERVATION (caminho (a)); NWD_DEPENDENCY_GRAPH; ROM 7.1-0.3; FaultInjectionHarness; onda 4b. Próximas ondas offline: laboratório QEMU bpim2u + initramfs BusyBox ARMv7, XR829 (avisos W=1, simulador BT em qemu-arm), drivers restantes, Android moderno, ondas 4c/5a–5c.

## 2026-12-05 noite — 0.5.3 PRONTA PARA CAMPO — LER PRIMEIRO
- Próxima "central ligada": runbook **passo 3g** (instalar `backups/apk/16_launcher_dad8ce6dfa85.apk`, OBD estados novos, Raise obrigatório com `logcat -v time`, AA resync/sobreposição, 30 min de integração).
- Offline seguintes: B2 (grafo inverso de bind dos serviços NWD), C (initramfs de bancada, Goodix/AXP/USB, Lima/Mesa), A (4b UI, 4c desempenho, 5a Digital Twin, Bridge POC só com evidência).
- Decisões pendentes do usuário: tipo da DRAM (só bancada), canal do backlight PB2×PB3, migrar para a série TCON 2026-11, tensões do AXP no SPL.

## 2026-12-05 noite (offline) — INSTRUÇÃO MESTRA A/B/C — LER PRIMEIRO
- Missão: esteira offline nas frentes A (app 0.9.0), B (ROM 7.1 otimizada) e C (port mainline/Android moderno). Central indisponível: não conectar.
- M0 concluído (STATUS, Diário). Em execução: A1+A2 (máquina de estados GOC/ELM, TDD), B1 (candidata `system_308os-7.1-0.2.img`), C2/C3 (U-Boot K2001N, PWM R40, TCON).
- Disco é a restrição: 30 GB livres; piso de 15 GB para trabalho pesado. AOSP completo bloqueado por disco.
- Ao retomar: ver o Diário do STATUS; integrar o que os worktrees dos agentes deixaram (`git worktree list`), testar, commit + push.

## Campo 2026-12-05 14:30–14:50 (dirigindo) — LER PRIMEIRO
- Pronta e NÃO instalada: **0.5.2-alpha vc 15** `backups/apk/15_launcher_912ad2087b17.apk` (OBD: reinit em UNABLE TO CONNECT; graça 15 s após Broken pipe). Instalar com o carro parado (`adb install -r`), depois retomar o 3f passos 2–8.
- Crash do `gocsdk_xr829` da NWD numa ligação HFP com SPP aberto (tombstone em `diagnostics/session_20261205_field050b/`). Vaga SPP presa desde 14:41 → libera com ciclo de ignição.
- Conferir botões de navegação do Android visíveis sobre o AA (canto superior esquerdo).

## Campo 2026-12-05 10:10–10:45 (conta nova)
- Instalada **0.5.1-alpha vc 14** (`backups/apk/14_launcher_b7139b4f0dd7.apk`); rollback 0.4.7 = `11_launcher_e5998b4f9d8a.apk` (conferido), 0.5.0 = `13_launcher_3e2fa71b5066.apk`.
- CI verde; revisão feita e corrigida. Evidências: `diagnostics/session_20261205_field050/` (logcat contínuo, telas, patches).
- OBD: vaga SPP da GOC presa desde o acordar de 10:06 (causa no STATUS). Liberta só com reinício da GOC (ciclo de ignição/BT). 0.5.1 tem `GocSppGate` → validar no próximo liga.
- Pendente do 3f: passos 2–8 (bordo medido, carroceria, Raise, rotas de áudio, DSP A/B, AA, integração 30 min).

## 2026-12-05 (offline) — P0 bordo + Audio DSP — LER PRIMEIRO
- Diretriz vigente: `docs/DIRETRIZES_ESTEIRA.md` **Complemento 3** (P0: bordo/veículo e Audio DSP; OBD só Bluetooth). Fila: `TASKS.md` seção P0.
- Feito e commitado (testes completos OK): bordo por sinal + agendador + CAN/OBD juntos + carroceria + ré imediata; `:audiodsp`; DSP no AA e no player; Audio Studio; correções AA. Detalhes no topo do Diário do `STATUS.md`.
- **Retomar daqui (em ordem):** (1) rodar `code-reviewer` (Sonnet) no diff `bb90a09..HEAD -- android/` (foco: thread de áudio, PlaybackSession/AudioTrack, SignalBank/ObdScheduler/VehicleApi, BodyKick, onDestroy 600 ms do `:aa`) e corrigir críticos/importantes; (2) `gradlew bumpVersionCode -Ppart=minor` → **0.5.0-alpha** (v13); (3) `assembleEvalDebug assembleLauncherDebug` + testes + lint; (4) arquivar APKs em `backups/apk/13_*` com `13_SHA256SUMS.txt`, preencher hashes no runbook **3f** e no CHANGELOG; (5) commit + push; (6) seguir a esteira (4b UI, 4c desempenho, 5a–5c até a 0.9.0).
- **Central instalada:** ainda **0.4.7-alpha** (v11). A 0.4.8 nunca foi instalada (superada pela 0.5.0). Na próxima "central ligada": runbook **passo 3f** (inclui Raise 0x33–0x35 obrigatório com dados móveis do celular desligados, `dumpsys media.audio_flinger` por fonte, A/B do DSP, 30 min de integração).
- Decisões tomadas pelo arquiteto (revisáveis): validade 5/15/45 s e orçamento 2,2 s (simulação); escolher OBD liga o CAN junto (desvio do ADR-006, pedido do usuário "sem escolher fonte"); DSP do AA em bypass até o usuário mexer; capô "não monitorado".

## Campo 2026-12-04 noite (CENTRAL LIGADA, 17:20–18:27) — LER PRIMEIRO
**Instalado e HOME padrão na central:** `br.os308.shell` **0.4.7-alpha** (versionCode 11, SHA-256 `E5998B4F9D8A…`, cópia `backups/apk/11_launcher_e5998b4f9d8a.apk`).
Eval e HUR desinstalados (HUR a pedido do usuário; APK em `backups/apk/hur_9.0.1/`). `canapp_debug` nunca ligado. Reversão total: `adb install -r -d backups/apk/1_launcher_instalado_a78f6b3f76e5.apk` (era 0.1.0/v1, não 0.2.0).
Evidências (fora do Git): `diagnostics/session_20261204_field040/` — `RESULTADOS.md`, `acoes_reversiveis.txt`, `estado_final.txt`, logcats 1–3, prints 01–19.

**Validado no T3:** AA embutido completo (AOA, TLS, discovery, H.264 por hardware ~30 fps sem perdas, áudio, toque, Waze) em tela cheia 1024×600; autoconexão ao abrir o Shell/plugar USB; Shell imersivo (sem barra do Android, pedido do usuário); leão e foto do carro; OBD BT lendo após `ATAT0`+`ATST7D` (o ELM desistia em ~200 ms → NO DATA).
**Corrigido em campo (0.4.1→0.4.7):** tela preta (VideoFocus ao entrar em RUNNING); imagem reduzida (margens provisórias antes do discovery + recorte 1:1 1280×720→1024×600); cartão da Home abria o HUR; APK sem pacote de marca; dois handshakes simultâneos no USB.

**Pronta offline, NÃO instalada: 0.4.8-alpha** (v12; launcher `69847B0CA713…` em `backups/apk/12_launcher_69847b0ca713.apk`, eval `EBC4529CDFB8…`): fusão CAN+OBD — o snapshot OBD era carimbado no início do ciclo de ~5 s e o BoardModel exigia ≤3 s, então o OBD nunca entrava (rpm/temp. motor/consumo "vencido"). Agora carimbo no fim da coleta e validade de 10 s para OBD. Causa por leitura de código: **validar no carro** (Carro com "OBD-II • ao vivo"/"Estimado"; Home "Motor" com °C). Instalar primeiro na próxima sessão.
**Pendentes no carro (parado):** precisão do toque nas bordas em tela cheia, Google Maps, voz/microfone (autoconexão não pede RECORD_AUDIO), dia/noite, ré com AA, replug do cabo, ligar o carro com celular plugado (boot frio → autoconexão), PSS/CPU após 30 min.
**Captura Raise 0x33/0x34/0x35 (passo 7) NÃO feita:** a central pega internet pelo mesmo Wi-Fi do ADB → pedir ao usuário para desligar os **dados móveis** do celular-roteador (Wi-Fi fica) antes de `canapp_debug 1` + reboot; desfazer no fim.
**Conhecido:** reiniciar o app no meio da sessão AA → telefone despeja vídeo velho e o handshake leva ~50 s (Invalid cleartext header); avaliar ByeBye/drain maior.

**Painel de referência (18:27, motor recém-desligado):** hodômetro 127324 km · autonomia 125 km · Trip A 125 km / 5,2 L/100 km / 17 km/h · Trip B 1444 km / 6,0 L/100 km / 21 km/h (comparar com 0x34/0x35 na captura).


> **2026-12-04 noite — PRIORIDADE NOVA:** 0.4.0 Alpha (Field Test) para teste físico do AA embutido e do bordo, antes das ondas 4b/4c. Checklist no topo do `TASKS.md`; roteiro na central = `docs/RUNBOOK_CENTRAL.md` passo 3e. 0.3.0 fechada (`v0.3.0`). Push: ver `CLAUDE.md` (conta brunosousa6 via `gh auth token --user`). Ondas 1a/2a/2b/2c/3a(1–2) concluídas; o bloco "INTERRUPÇÃO" abaixo está superado.

> **INTERRUPÇÃO 2026-12-04 ~15h (limite de uso; troca de conta):** as ondas **1a, 2a e 3a** pararam no meio. O trabalho parcial está **no disco, sem commit e sem revisão** (os agentes antigos não podem ser retomados de outra conta → refazer a partir do que existe, não do zero):
> - **1a PSA-RE** (toolkit-developer): `tools/psa_re_extract.py`, `tests/test_psa_re_extract.py`, `tests/fixtures/psa/`, `vehicle/` (raiz), `docs/research/PSA_AEE2004EV.md`. Clone em `C:/308OS_ext/PSA-RE`. Falta: rodar `python -m unittest discover -s tests`, conferir JSONs gerados e atribuição Apache-2.0.
> - **2a Bordo** (android-developer): novos `vehicle/{BodyInfo,EngineInfo,MaintenancePlan,RaiseTrip,SensorCharts,SeriesBuffer,TripHistory,TripRecorder}.java` + edições em `BoardModel`, `NwdTripLog`, `NwdTripStore`, `TripEstimator`, `VehicleProfile` e no JSON do perfil. Parou em "integração no BoardModel"; faltam telas/abas (Histórico, Gráficos, Manutenção, Motor, Veículo), testes e build.
> - **3a Android Auto embutido** (ADR-016): `android/aaengine/` + `android/settings.gradle` e `android/build.gradle`. Parou lendo `AapProjectionActivity` do OHU. Falta quase tudo da tarefa (serviço `:aa`, Binder, `EmbeddedAaProjection`, SurfaceView na AutoScreen, testes). Se o build do app quebrar por causa do módulo, tirar `:aaengine` do `settings.gradle` até terminar.
> Ordem ao retomar: (1) build + testes do estado atual; (2) terminar 1a e 2a, commit por onda com arquivos nomeados (**nunca `git commit -a`**: pega trabalho de outro agente); (3) retomar 3a; (4) seguir a tabela do TASKS.md.

> **ESTEIRA 0.9.0 EM CURSO (2026-12-04) — retomar daqui:** seguir a tabela de ondas em `TASKS.md` (seção ESTEIRA 0.9.0): pegar a próxima onda `[ ]` cujas dependências estejam `[x]`, delegar (máx. 3 agentes, sem dois em `screens/`/`MainActivity`/`SettingsScreen`/`Prefs`), build+testes+lint, commit local, arquivar APK, atualizar STATUS/STATE_MATRIX. Não pedir aprovação de rotina. Veículo: T71/EC5 1587 cm³/AEE2004.ev (`DIRETRIZES_ESTEIRA.md`, Complemento 1). Clones externos (fora do Git): `C:/308OS_ext/PSA-RE`, `C:/308OS_ext/open-headunit`.

> **2026-12-04 — leia primeiro:** diretriz vigente `docs/DIRETRIZES_ESTEIRA.md` (frentes A–G; 1.0 = 7.1 otimizado, 2.0 = Android 10+). **Estado único: `docs/STATE_MATRIX.md`**; fila: `TASKS.md` (reescrito). APK da visita: 0.2.0 `10def7a411ae…02ba` (runbook 3d). CI em `.github/workflows/ci.yml`; versão/assinatura/reversão em `docs/RELEASE.md` (APKs da central = chave debug deste PC; APK do CI não instala por cima). Pesquisas: `docs/research/ANDROID_AUTO_OPEN_SOURCE.md`, `VEHICLE_SIGNAL_MATRIX.md`. Itens abaixo marcados como pendentes podem estar superados: vale a matriz.

> **2026-12-02 — leia primeiro:** usuário escolheu a opção A (ROM 7.1 enxuta). Desenho aprovado e plano em `docs/superpowers/plans/2026-12-02-rom-enxuta-7.1.md` (tarefas 1–2 feitas; seguir da 3). APK `56EA1B6F…8A73` não instalado (substitui o `899B1D07…`). Motor: 1.6 aspirado, 308 2015 Brasil. **Prioridade do usuário:** dados do computador de bordo original pela NWD: runbook passo 7 primeiro. **Visual:** protótipo aprovado; 1ª leva portada (STATUS, 5ª etapa), APK `5A8626E8EBFE…F053` substitui os anteriores (STATUS, 6ª etapa; runbook 3d). Na central: medir fluidez (gfxinfo), ouvir Bass Boost/loudness e conferir o sentido de balanço/fader. Plano: tarefas 3 a 7 feitas (o 13 é só plano); falta tudo o que depende da central.

> **2026-12-01 noite (offline) — leia primeiro:** APK launcher `899B1D077A96…63FD` (não instalado): OBD sem os PIDs que nunca respondem (10 ciclos; 05/0C/0D protegidos), TIMEOUT isolado não aborta o ciclo, freio de mão do CAN despublicado, `ObdReleaseReceiver` para liberar o socket OBD antes de reinstalar. Próxima visita: runbook passo 3 (broadcast antes do install, se o receiver já existir) e **3c**. Pendentes de campo: botão Música → Bluetooth (ADR-014), recovery (passo 8), vaga SPP da GOC. Mix CAN+OBD é decisão do usuário (sempre). JVM 420/420. **Obsoleto abaixo:** ADR-009 não está mais em stash; o rádio próprio foi validado em campo (2026-12-01 18:05, `2008dd7`).

> **2026-12-01 tarde — leia primeiro:** usuário deu autonomia total (ADR-013; memória `autonomia-total-2026-12-01`). Feito e commitado: bordo v2, perfis, rádio próprio, Bluetooth/telefone próprio, ADR-009 destravado. APK launcher `91CA04AF…` não instalado → runbook passo 3b + 8b-bis na próxima visita. Android 10: bloqueado por disco (AOSP ≈ 400 GB); próximos passos offline possíveis: imagem de bancada por SD (u-boot mainline + kernel 6.12 + initramfs) para testar tela/toque sem tocar no eMMC.

> **2026-12-01 08:47 — leia primeiro:** visita ao vivo. OBD-II BT: o TouchScan conecta via SPP da NWD (framework encaminha RFCOMM ao `gocsdk_xr829`), mas caiu por `HCI_ERROR_AUTH_FAIL` → parear o OBDII de novo. O `BluetoothTransport` do 308 OS falhou antes do socket: ler o `detail` no Diagnóstico com OBD ativo e corrigir. Detalhes: `docs/research/NWD_BT_SPP_OBD.md`. Viagem de 40 min registrada em `diagnostics/session_20261201_obd/` (fora do Git). Pendentes da visita: recovery (passo 8) e canapp_debug. **Offline já feito:** preflight não bloqueante + log `308os.obd` (APK `DFC5A291…`, não instalado); seguir o runbook 8b-bis.


> **Próxima vez com a central ligada:** o usuário diz "central ligada em <IP>" → executar `docs/RUNBOOK_CENTRAL.md` (passos 0–9; perguntas só no passo 2 e nos portões).

**Sessão:** 2026-11-30 fim de tarde (Opus 5.5) · visita ao vivo pelo hotspot (10.170.112.34) concluída; o trabalho segue offline.

## Visita 2026-11-30 (resumo; detalhe no STATUS.md)
- APK launcher novo instalado (`/data`), 308 OS = HOME. `debug_carinfo_log` ligado; `canapp_debug` = null.
- **DTB lido** (`backups/boot_regions_20261130_175057`, ÍNTEGRO; DTS em `dtb/`): painel LVDS 1024×600 @52 MHz, DRAM 648 MHz tipo 7, AXP221s, Wi-Fi SDIO 3 → `docs/firmware/K2001N_HARDWARE_MATRIX.md` §0.1. Bloqueio "DTB da placa" da trilha A10 **resolvido**.
- CarInfo em campo: velocidade (km/h, = GPS), odômetro (km, = painel), temperatura externa (= painel), piscas — confirmados. Sem rpm/temperatura do motor/consumo.
- **`/cache/update.zip` (768 MB) existe** → ensaio de recovery bloqueado até analisar o arquivo.
- Depois do fechamento: Hodômetro real e velocidade média estimada no Shell (APK `0119636c…9a68` instalado); TripInfo da NWD (autonomia, Trip A/B) **não é exposto** a apps externos (2 análises do agente, `docs/research/NWD_TRIPINFO_RE.md`); coleta só-leitura de hardware para o A10 (matriz §0.1). Saída final: `canapp_debug` null, 308 OS HOME, sem arquivos temporários na central, ADB desconectado.
- **Feito offline depois (2026-11-30 noite):** script 12 (coleta HW pela guarda); `update.zip` analisado (recovery seguro condicionado; runbook passo 8); DTS real + TCON-LCD do R40 + pipeline LVDS, kernel 6.12 compila (nunca bootado); OBD-II por Bluetooth no Shell (APK `86eb4ad2…`, não instalado). **Amanhã (2026-12-01): teste do OBD-II do usuário — runbook passo 8b.** Usuário autorizou downloads/instalações (memória `autorizacao-downloads`).
- **Próximo offline (antigo):** cruzar `hw_a10_readonly.txt` (gpio/pinmux) com o DTB e escrever `rom/a10/kernel/sun8i-t3-k2001n.dts` (painel LVDS, GT9xx I2C-2 0x5d, AXP221s, SDIO mmc2, PT2313/QN8035); analisar `/cache/update.zip` antes do ensaio de recovery; decidir sobre OBD-II (ELM327) para rpm/temp. do motor/consumo.
- Logs: `diagnostics/session_20261130_174049/` (`logcat_conducao_live.txt`, `carinfo_live.txt`, snapshots).

## Estado da central (instalado 2026-11-29, `fd7f10b`)
- 308 OS = tela inicial (launcher `br.os308.shell`, único app nosso). HOME pela opção "launcher padrão" da NWD.
- ADR-007 (portas, BT, rádio, leitura) e ADR-008 (comandos BT/rádio/EQ) **validados de ouvido**. Tela "Computador de bordo (CAN)" instalada, **não validada**.
- `canapp_debug` revertido (`null`). O launcher antigo da NWD foi parado por `am force-stop` (volta no boot).

## Fatos novos
- **Caixa CAN:** `canprovider_raise_fd` / `peugeot_3008.raise.CanManager` (confirmado pelo `can_config_app_cartype_json`).
- **EQ:** máximo 14 nas faixas de agudos/médios/graves e de balanço/fader.
- **Lentidão:** duas threads `GPS NATIVE THREAD` no `system_server`, ~200% de CPU (HAL de GPS da NWD). O 308 OS usa ~2%.

## ROM própria (2026-11-30, offline; ADR-010)
- Backup: ÍNTEGRO em 3 lugares: original, `C:\308OS_BACKUP_COPIA1` e pendrive `D:\308OS_BACKUP` (tools/copy_backup.py).
- Extração: `firmware/extracted/S212101/{system,boot,recovery}` (fora do Git; 7-Zip perde dono/modo, só para revisão).
- Receita `rom/308os-7.1-alpha.json` validada/aplicada (firmware/modified/...). Imagem: `rom/inject_alpha.sh` (debugfs numa cópia, roda no WSL Ubuntu).
- Recuperação: env com boot_recovery/fastboot por tecla ADC; recovery NWD com adbd root por USB. Ensaio sem gravar na próxima visita (RECOVERY_PLAN).
- Pesquisa FEL delegada (research-assistant) → docs/recovery/FEL_RESEARCH.md.
- Ubuntu no WSL (e2fsprogs 1.47.2); imagem candidata `firmware/builds/system_308os-7.1-alpha.img` (SHA-256 7293c38a…) gerada e verificada. Portões 1 e 3 ✅; faltam 2 (ensaio de recovery na central, sem gravar) e 4 (decisão do usuário).
- **Simulação:** AVD `os308_t3_71` (7.1.1) com a receita aplicada por `scripts/avd_rom_sim.ps1` (porta 5676, sem janela; ver TEST_PLAN). Simulador NWD integrado (`android/nwdsim`, flavors can/bt/setting/radio com os pacotes NWD; só emulador) e validado de ponta a ponta com selo SIMULAÇÃO.

## Trilha Android 10 (2026-11-30 tarde; ADR-011)
- Instruções do usuário: `docs/308OS_FIRMWARE_ANDROID_RECENTE_CLAUDE_CODE.md`; proposta visual: `docs/308_OS_Proposta_de_Firmware.pdf` (fora do Git).
- Kernel 6.12.120 R40 compilado (`rom/a10/kernel/`, `docs/firmware/A10_BUILD.md`), nunca bootado. Matrizes em `docs/firmware/`. Pesquisa em `docs/research/A10_*.md`.
- Bloqueios: ~~DTB da placa~~ (lido em 2026-11-30), disco/RAM para o AOSP (SSD externo), TCON-LCD R40 (série v2 a aplicar), XR829, PR2000 (sem driver).
- Shell: Bordo por métrica + Navegar com mapa offline (ADR-012). Mapa em `firmware/downloaded/maps/sul.map`; para o AVD, `adb push` em `/sdcard/308os/maps/`.
- Emulador: `scripts/avd_up.cmd` (com janela) ou `scripts/avd_rom_sim.ps1`; atenção à RAM (o sistema já matou o emulador por falta de memória).

1. ~~ADR-009 em stash~~ — resolvido (rádio próprio validado em campo em 2026-12-01).
2. **Atalho Android Auto:** feito (Home, Navegação, Apps; estado USB passivo 18d1:4ee1/2d00, sem permissão nova). **Não instalado na central** (o usuário saiu); instalar na próxima visita e validar o texto com o celular conectado.
3. **Próxima visita:** NEXT_CONNECTION §6b (dirigir com o log do CarInfo, `canapp_debug` + reboot, teste da Localização, ADR-009, capô).
4. Backlog: modo aprender do volante, player local, consolidar as telas "trip" e "bordo", `didisrv` (root, `/data/local/tmp`, papel não verificado).

## Testes
Ver Indicadores do STATUS.md (valores antigos desta seção removidos em 2026-12-04 por contradizerem o STATUS).
## 2026-12-07 noite — fechamento V3 offline
- Ler `docs/plans/v3/V3-15_FECHAMENTO_OFFLINE.md` para resumo dos gates, hashes do candidato vc30 e pendências.
- Gate Gradle terminou com sucesso (332 tarefas); candidato Eval/Launcher arquivado, nenhum instalado.
- Há correção de teste ainda a commitar e os commits `663cf88`/`dd1fc4c` são locais. Push continua bloqueado por autenticação de escrita ausente; reautenticar e publicar `main`.
- Não considerar o pacote integralmente encerrado: ainda faltam capturas e revisão visual API25, reteste Python/PowerShell e visita ao carro após backup V3-02.

