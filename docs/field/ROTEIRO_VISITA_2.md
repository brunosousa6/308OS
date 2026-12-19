# ROTEIRO_VISITA_2 — próxima visita à central (plano; nada foi executado)

Elaborado em 19/12/2026, offline; atualizado para a **vc107** (NORMAL e TESTE). Vale só com "central ligada" e com o dono presente.
O que mudou, como desligar e como voltar: `docs/field/ENTREGA_VC107.md`.
Base: `TESTES/MATRIZ_CAMPO.csv` (F04, F05–F08, F11, F17, F18, F19, F21), cards C11–C19, C22, C23, C31, C38, C40, C41, C44, C46, `docs/ui/1.1.0/TELAS.md`.
Conexão, backup e fechamento seguem o `docs/RUNBOOK_CENTRAL.md` (passos 0, 1 e 9). Aqui não se repete.
Classes: **[C]** confirmado · **[P]** provável · **[N]** não verificado.

## Regras da visita

- Somente leitura na central. Escritas permitidas: (1) instalar o APK vc107 TESTE pelo `scripts/14_deploy_apk.ps1`, com backup antes; (2) trocar TESTE ↔ NORMAL por `adb install -r`, só com o dono presente; (3) copiar a base de radares para o cartão, **fisicamente, sem adb** (passo 8). O app **não envia nada ao CAN**, exceto o botão do C41: só `FD 04 8F 33/34/35` (passo 3B).
- Proibido: flash, `setprop`, `remount`, qualquer mudança de configuração CAN. O 308 OS não envia nada ao CAN além do trio do botão da Trip (C41).
- Os parâmetros `-Lab` dos scripts (14, 15) são para emulador. **Não usar na central.** O "APK LAB" (`PHONE_STATUS_ENABLED=true`) **não é mais usado**: o vc107 TESTE já traz o PhoneStatus ligado.
- `dumpsys gfxinfo`, `input tap`, `screencap`, `tar` do app e `settings get` não passam pela guarda do `Adb308.psm1`. Na visita de 18/12 foram feitos por `adb` direto, só leitura e navegação, com autorização do dono. Repetir só com a mesma autorização. Nada de `force-stop`, `setprop`, `settings put`, `am start`.
- Pasta da visita: `diagnostics/drive_<AAAAMMDD_HHMM>/` (fora do Git). Abaixo, `<D>` = essa pasta.
- APKs: `backups/apk/107_launcher_36dfae0246c2.apk` (NORMAL, SHA-256 `36dfae0246c245dcfe5aed1b31789271ca412efdc8e916cd2cba0412d43226a3`: funções novas **desligadas**) e `backups/apk/107_launcher_TESTE_2bf83ca18ee4.apk` (TESTE, `1.1.0-onda2-teste`, SHA-256 `2bf83ca18ee468148ae160e1a43564ff1a4354985b0230c6141ac5896656d92b`: tudo **ligado**, com PhoneStatus). Mesmo versionCode (107), mesma assinatura. Nenhum foi instalado ainda. Conferir o SHA-256 dos dois no PC antes de sair.
- Relógio de referência: o do PC. Anote o desvio do relógio do celular e do painel no passo 0.

## Ordem física (para não ir e voltar)

| Bloco | Passos | Condição | Min |
|---|---|---|---|
| A | 0, 1a, 1b, F17, F21 | parado | 53 |
| B | 1c, F04, 6a (passivo), F11 (radares, passo 8), F19 | andando, passageiro opera | 55 + 10 no posto |
| C | 3B, 3, 4, 5, 6b–6d, 7 | parado | 81 |
| D | Fim | parado | 10 |

A numeração abaixo segue o pedido (0 a 6). Fora de ordem de propósito: a Trip A só é zerada (passo 3) **depois** do F04 e do F19. Zerar a Trip A muda a leitura de viagem que o app usa [P]. O passo 3B (botão da Trip) vem em volta do passo 3: uma consulta antes, outra depois. O F11 (passo 8) pode usar o mesmo trajeto das janelas do F04.

---

## Passo 0 — Preparação (15 min · parado)

1. Runbook, passos 0 e 1: PC, `pwsh scripts/01_connect.ps1 -Ip <ip>`, estado `device`, modelo `t3-k2001-nwd`.
2. Pasta `<D>`. Anotar: hora do PC (`Get-Date -Format o`), hora do celular e hora do painel (foto). Desvio de cada um.
3. Logger contínuo (deixar rodando a visita inteira): `pwsh scripts/15_field_logger.ps1 -Serial <ip:5555> -SessionDir <D> -MaxMB 50`. Saída: `<D>/logcat/logcat_<HHmmss>_NN.txt`.
4. Backup do app antes de instalar: `<D>/app_inicio.tar` e cópia em `backups/app_<data>_pre_vc107/app_bkp.tar`. Conferir md5 central = PC (como em 18/12).
5. Foto do estado inicial: tela do 308 OS (versão do app, deve mostrar vc105 LAB), Caixa CAN (chave ligada ou desligada), Spotify/fonte de áudio atual. Isso é o "como estava".
6. Instalar o vc107 **TESTE** (tudo ligado, para avaliar): `-DryRun` primeiro, depois sem. `pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell -Apk backups/apk/107_launcher_TESTE_2bf83ca18ee4.apk -Serial <ip:5555>`. Saída: `<D>/deploy.jsonl`. Passa pelo script (105 → 107).
   - **Trocar para o NORMAL (e voltar ao TESTE) quando quiser:** o script 14 só instala versionCode maior, então a troca é direta: `adb -s <ip:5555> install -r backups/apk/107_launcher_36dfae0246c2.apk` (ou `107_launcher_TESTE_2bf83ca18ee4.apk`). Mesma assinatura e mesmo versionCode 107: não apaga dados, não exige `uninstall`. Só com o dono presente. Depois, conferir `versionName` (`1.1.0-onda2` = NORMAL; `1.1.0-onda2-teste` = TESTE).
7. Confirmar 1 processo `br.os308.shell` (`ps`) e a HOME abrindo em até 10 s.

**Coletar:** `deploy.jsonl`, `app_inicio.tar`, fotos do estado inicial, desvios de relógio.
**Aceite:** exit 0 e `post_check` = `versionCode 107`; HOME abre; logger gravando.
**Se falhar:** exit ≠ 0, não retentar. Registrar o código. Voltar ao vc105 (ENTREGA_VC107 §4: `adb uninstall` + script 14) e seguir só com observação.

---

## Passo 1 — F18: medir a troca de tela com o C31 corrigido

Mesmo método de 18/12 (`diagnostics/drive_20261218_1711/c30/gfx.txt`).

Receita por medição (PowerShell no PC):

```powershell
$S='<ip>:5555'; $F='<D>/f18'; mkdir $F -Force | Out-Null
adb -s $S shell dumpsys gfxinfo br.os308.shell reset | Out-Null
# ... tela medida por 15 s (ou as 20 trocas) ...
"=== <nome> $(Get-Date -f HH:mm:ss)" | Add-Content $F/gfx.txt
adb -s $S shell dumpsys gfxinfo br.os308.shell | Select-String 'Total frames|Janky|percentile|Missed|Slow' | Add-Content $F/gfx.txt
adb -s $S shell screencap -p /sdcard/_s.png; adb -s $S pull /sdcard/_s.png $F/<nome>.png
```

Formato igual ao de 18/12: blocos `=== <nome> HH:mm:ss`. O `_s.png` fica no cartão da central. Não apague nada além dele.

### 1a — 20 trocas rápidas, carro parado (8 min)

- **Condição:** parado. Efeito esperado do C31: cruzamento (saída 90 ms, entrada 160 ms, deslize 24 dp).
- **Fazer:** `reset`. 20 toques nas abas, alternando Carro ↔ Mídia ↔ Apps ↔ Início, cerca de 1 por segundo. Terminar na **Mídia** (como em 18/12). Rodar a receita com nome `C31_20trocas_fim_midia`.
- **Logcat da troca:** no PC, `Select-String 'layouts durante a animacao' <D>/logcat/*.txt`. Filtrar também `308os.motion`.
- **Coletar:** bloco em `<D>/f18/gfx.txt`, `<D>/f18/C31_20trocas_fim_midia.png`, saída do `Select-String`.
- **Aceite (C31/F18):** nenhum quadro acima de 32 ms (p99 ≤ 32 ms e 0 janky grave); termina na Mídia, opaca e na posição zero; **zero** linhas "layouts durante a animacao". Referência de 18/12: 642 quadros, 51 janky, p99 61 ms.
- **Mais exato (opcional, [N] nesta central):** `adb -s $S shell dumpsys gfxinfo br.os308.shell framestats` dá a lista de quadros, com contagem exata acima de 32 ms. Se vier vazio, anotar e seguir com percentis.

### 1b — Telas pendentes do livro, parado (12 min)

Lista em `docs/ui/1.1.0/TELAS.md` (34 de 36 linhas "pendente F18"). 15 s por tela, `reset` antes de cada. Prioridade de cima para baixo; cortar de baixo se faltar tempo.

1. **Início de verdade** (aba Início, não Calibração; `KEYCODE_HOME` não leva à aba Início). Foto confirma a tela.
2. Ajustes › Viagens (p99 38 ms em 18/12).
3. Início em uso real, 30 s com dados ao vivo (p99 34 ms em 18/12, C33).
4. Aparência (editor de tema) · Mídia › Arquivos · Perfis.
5. Diagnóstico: Volante · Caixa-preta · Raio-X (rolar até "Histórico de calibração") · Saúde elétrica · Dados brutos da caixa CAN.
6. Carro › Mais: ROM e serviços · Calibração.
7. Caixa CAN (ligada, sem fonte) · Painel (tanque calculado).
8. Painel de notificações.
9. **Abertura:** abrir a porta do motorista por 15 s (alerta). Fechar depois.

Não medir as variantes -DIA (capturas idênticas, ver C32/C35). Não medir CALLCARD/LANES/COCKPITV3 aqui: ficam para o passo 5, com Android Auto real.

- **Coletar:** um bloco por tela em `<D>/f18/gfx.txt` e o PNG com o mesmo nome.
- **Aceite:** cada tela com p99 ≤ 32 ms. Tela com poucos quadros (menos de 10) só vale como "sem travada grave". Registrar tela, quadros, janky, p50/p90/p99.

### 1c — Andando, passageiro opera (10 min, dentro do trajeto do bloco B)

- **Condição:** andando; o passageiro opera. O motorista não olha para a tela.
- **Efeito esperado do C31:** dirigindo, só transparência de 100 ms, sem deslize.
- **Fazer:** o passageiro faz 20 trocas de aba (mesmo vai-e-vem). O PC dispara o `reset` antes e o `dumpsys` depois. Rodar também Ajustes › Viagens e Início em uso real. Nome: `andando_20trocas_fim_midia`, `andando_viagens`, `andando_inicio_30s`.
- **Aceite:** igual a 1a. Anotar a velocidade e se o carro estava em estrada boa ou ruim.
- **Também:** "letra lida de relance" e "sem piscar" (a matriz pede). O passageiro dá nota: lê de relance? sim/não, e vê piscar? sim/não, de dia. Se a visita escurecer, repetir uma leitura à noite.

**F18 só muda de REPROVADO depois do aceite de 1a e 1c e do passo 5d.**

---

## Passo 2 — F17, F21, F04 e F19

### F17 — Apagar histórico (6 min · parado)

- **Fazer:** Ajustes › Viagens (histórico). Foto da lista (quantas viagens). Testar nesta ordem: apagar **marcadas** → desfazer; apagar **um mês** → desfazer; apagar **tudo** → desfazer. A viagem atual não pode sumir.
- **Coletar:** foto antes e depois de cada passo em `<D>/f17/` (nomes: `f17_0_antes.png`, `f17_1_marcadas.png`, `f17_1_desfeito.png`, e assim por diante). Anotar a contagem de viagens em cada foto.
- **Aceite:** some de todas as telas (Viagens, Diagnóstico, Raio-X); "desfazer" traz de volta, com a mesma contagem de antes; viagem atual fica.
- **Atenção:** se "desfazer" não trouxer de volta, parar e anotar. Os dados antigos estão no `app_inicio.tar`.

### F21 — Caixa CAN: ao vivo, aprender, consultar, relógio (12 min · parado, motor ligado)

- **Pré:** a chave da Caixa CAN (Ajustes › Avançado › "Caixa CAN (somente leitura)") já vem **ligada** no TESTE; no NORMAL vem desligada (opção do app, não muda o CAN). Anotar o estado inicial, para devolver no fim.
- **Ao vivo:** abrir Carro › Caixa CAN. Ver "Ao vivo: leitor …", "Tipos com quadro íntegro", lista "Quadro (hex)" com idade. Foto. Anotar quais tipos aparecem (0x82, 0xA6, 0x33–0x35, o `FD 04 02 20 26`).
- **Aprender (só ver o roteiro):** abrir "Aprender um ajuste (C40)". Ler as instruções, **não iniciar**: a sessão de verdade é o passo 3.
- **Consultar:** abrir a lista de quadros e o registro. Ver que o texto diz **SOMENTE LEITURA** e "não verificado" onde não há dado.
- **Relógio:** ler "Último 0xA6 visto" e comparar com a hora do painel (foto lado a lado). **Não tocar em "Ajustar data e hora do Android".**
- **Coletar:** `<D>/f21/` com fotos (`f21_aovivo.png`, `f21_aprender.png`, `f21_consultar.png`, `f21_relogio_app.png`, `f21_relogio_painel.jpg`) e trecho do logcat com `FD`.
- **Aceite da matriz:** "comando aprendido tem efeito visto e desfeito". **Neste passo só vale o "ao vivo / consultar / relógio".** O aprender completo é o passo 3 (e pode terminar em "por esta caixa não dá", que também é resultado).

### F04 — Calibração (trajeto · andando; mexer só parado)

- **Fazer:** Carro › Mais › Calibração. Foto do estado antes. Rodar **3 janelas de 5 km ou mais**. Em cada uma: no fim, **parado**, aplicar a calibração e depois **desfazer**.
- **Anotar por janela:** km (odômetro ou app), litros esperados, valor do fator antes e depois de aplicar e depois de desfazer.
- **Desligar o carro** (ACC) uma vez entre duas janelas e religar, para o teste "a contagem sobrevive ao desligar".
- **Coletar:** `<D>/f04/` com fotos antes e depois de cada janela (`f04_j1_antes.png`, `f04_j1_aplicado.png`, `f04_j1_desfeito.png`, ...), tabela `f04_janelas.csv` (`janela,km,fator_antes,fator_aplicado,fator_desfeito,obs`).
- **Aceite:** contagem sobrevive ao desligar; desfazer volta ao valor anterior exato. Se faltar uma janela, F04 fica "parcial".

### F19 — Tanque calculado, "Enchi" (10 min no posto · parado, motor desligado)

- **Pré:** abastecer até **encher** (cheio a cheio). Um tanque só prova metade; o aceite pede 2 tanques cheio a cheio, então este é o 1º ponto.
- **Antes de encher:** foto do painel original (autonomia, nível) e do 308 OS (Painel: tanque calculado). Anotar km.
- **Na bomba:** foto da bomba (litros e valor). Anotar litros.
- **Depois:** ligar o ACC e esperar a autonomia do painel subir pelo menos 50 km com o carro parado. O app pergunta se abasteceu (C36). **Apertar "Enchi".** Foto do nível depois.
- **Se a pergunta não aparecer:** anotar autonomia antes/depois e não forçar. O caminho alternativo é um toque em Ajustes, que registra o abastecimento e atualiza o nível. Anotar que foi o alternativo.
- **Coletar:** `<D>/f19/` com `f19_bomba.jpg`, `f19_painel_antes.jpg`, `f19_painel_depois.jpg`, `f19_enchi.png`, `f19_dados.txt` (`km_antes,km_depois,litros_bomba,autonomia_antes,autonomia_depois,nivel_app_antes,nivel_app_depois`).
- **Aceite:** litros do app dentro da faixa dos litros da bomba, em 2 tanques. Esta visita entrega 1. Se não houver abastecimento, F19 fica sem execução e anotar.

---

## Passo 3 — Sessão do C40: zerar a Trip A pela tela da NWD, 3 vezes (12 min · parado, ACC ligado)

**Só depois do F04 e do F19.** Zerar a Trip A **não tem desfazer**.

- **Antes:** foto do painel original e da tela de viagens da NWD, com Trip A e Trip B. Trip B precisa ficar intacta.
- **Pré no app:** Caixa CAN ligada, tela "Aprender um ajuste (C40)" aberta. O app **não envia nada**.
- **Cada uma das 3 repetições:**
  1. "Iniciar roteiro" (3 repetições). 10 s de silêncio, sem tocar em nada (cronometrar).
  2. Zerar a Trip A pela tela de computador de bordo da NWD (botão de zerar; provável `bt_page1_reset` [P]). Foto da tela da NWD no momento: ela mostra qual página é a Trip A.
  3. Apertar "Mudei o ajuste — confirmar". 10 s de silêncio.
  4. "Desfizei o ajuste — confirmar" (só quando houver o que desfazer). Anotar que a Trip A **não volta**.
- **Se a Trip A já estiver em zero** nas repetições 2 e 3 e a NWD não mandar nada: anotar, rodar 1 km de volta ao trajeto e repetir. O quadro só conta se aparecer nas 3 vezes.
- **Confirmar no logcat e na tela:** quadro tipo **0x82** (`FD 06 82 <dado> <soma>`) perto de cada zerada, e o byte de **página** (`mPage`, esperado 0, 1 ou 2). Relatar qual página é a Trip A. Dados esperados: 0x41, 0x22 ou `mPage` [P, ver `RAISE_COMANDOS_APRENDIDOS.md`].
- **Coletar:** `<D>/c40/` com `c40_aprender_rep1.png`, `rep2`, `rep3`, fotos da NWD (`c40_nwd_tripA_antes.jpg`, `_depois.jpg`), trecho do logcat (`Select-String 'FD ' ` na janela de cada repetição) em `c40_logcat_rep<n>.txt`, tabela `c40_resultado.csv` (`rep,hora,quadro_hex,tipo,dado,pagina,aparece_em_3`).
- **Aceite do C40:** o app não enviou nada. Candidato = quadro nas 3 repetições. Se a NWD não enviar nada ao zerar, registrar em `docs/research/RAISE_COMANDOS_APRENDIDOS.md`: "por esta caixa não dá".

---

## Passo 3B — Botão "Atualizar Trip e autonomia" (C41, D6) (8 min · parado, ACC ligado)

Só o que já foi provado em campo: `FD 04 8F 33 / 34 / 35` (autonomia, Trip A, Trip B). Nada mais sai. **Uma consulta logo antes do passo 3 e outra logo depois.**

- **Pré:** Caixa CAN ligada, "Consulta Trip e autonomia" ligada (Ajustes › Avançado; o TESTE já vem ligado), "Ao vivo: leitor rodando" na Caixa CAN. Para o RX aparecer o log da NWD precisa estar ligado (`canapp_debug=1`). **Não mexer em `Settings.System`**: se não estiver em 1, o botão recusa e isso é o resultado.
- **Fazer:** Carro › Caixa CAN, cartão "Atualizar Trip e autonomia (C41)". Tocar no botão e **de novo em até 5 s** (confirmação). Esperar a resposta (cerca de 1,5 s). Uma tentativa por consulta; não passar de 3 quadros em 10 s. Em dúvida: "Parar consultas".
- **Anotar o texto da tela:** "Caixa respondeu…", "Enviado, sem confirmação.", "Não enviado: <motivo>" (ex.: `canapp_debug = não lido (precisa ser 1)`, "ACC desligado", "carro em movimento") ou "SIMULADO: nada foi enviado". Recusa e simulado são resultados válidos; **nunca insistir**.
- **Confirmar no logcat (se o adb estiver ativo):** 3 pedidos `FD 04 8F 33`, `34`, `35` e os quadros de retorno 0x33, 0x34 e 0x35 em até 1 s. Formato exato do log [N]: usar `Select-String 'FD ' <D>/logcat/*.txt` na janela da consulta.
- **Conferir na tela e no painel:** autonomia (0x33), Trip A (0x34), Trip B (0x35) nos cartões, contra a foto do painel original.
- **Consulta 2 (depois de zerar a Trip A no passo 3):** 0x34 deve mostrar a Trip A zerada e 0x35 (Trip B) intacta.
- **Coletar:** `<D>/c41/` com `c41_antes.png`, `c41_depois.png`, foto do painel nas duas, `c41_logcat.txt` e `c41_resultado.csv` (`consulta,hora,texto_na_tela,tx33,tx34,tx35,rx33,rx34,rx35,confere_painel`).
- **Aceite:** o texto da tela e o logcat dizem a mesma coisa; se enviou, 3 quadros e nada além; valores batem com o painel. "Passa" não exige resposta: "enviado, sem confirmação" é resultado e fica registrado.
- **Aborto:** qualquer quadro fora do trio no log, ou envio andando/ACC desligado → parar, "Parar consultas", anotar.

---

## Passo 4 — Foto do CAN TYPE SET, código 16176699 (5 min · parado, sem mudar nada)

- **Fazer:** abrir a tela de configuração da caixa CAN da NWD (a que mostra o modelo "Peugeot 308 2012~2018 (Keep Host) Mid {1-81-98}") até "CAN TYPE SET". **Só olhar e fotografar. Não tocar em item de lista, em OK, Salvar ou Aplicar.** Sair com Voltar.
- **Foto:** tela inteira, legível, mostrando o código **16176699**. Uma foto com a versão do CanAllInOne (26.10.30A), se aparecer.
- **Coletar:** `<D>/c44/can_type_set.jpg` (+ `can_type_set_versao.jpg`).
- **Aceite:** código legível, nada alterado (conferir que o modelo continua {1-81-98} ao sair; foto final da tela do modelo).
- **Aborto:** se a tela pedir senha, ou se um toque mudou algo, parar e anotar.

---

## Passo 5 — Ligação com o Android Auto conectado, vc107 TESTE (19 min · parado, passageiro opera)

Cobre C18 (canal PhoneStatus), C19 (cartão de chamada) e o F09.

### 5a — Conferir o TESTE (2 min)

- O vc107 TESTE **já traz o PhoneStatus ligado** (a constante só vale no build; o NORMAL não anuncia o canal). **Sem `adb uninstall`, sem trocar de APK, sem risco para os dados do app.**
- **Antes:** os dados dos passos 1 a 4 já estão coletados. `<D>/app_pre_aa.tar` (mesmo procedimento do `app_inicio.tar`).
- **Aceite:** `versionName 1.1.0-onda2-teste`, `versionCode 107`, 1 processo, HOME abre. Se for o NORMAL, trocar por `adb install -r 107_launcher_TESTE_2bf83ca18ee4.apk` (passo 0).

### 5b — Conectar o Android Auto (3 min)

- Celular por cabo USB. Música tocando (Spotify ou outra), volume moderado. Anotar o modelo do celular.
- **Esperado:** o motor anuncia o canal PhoneStatus (só no TESTE). No NORMAL o anúncio é idêntico ao de antes (já provado em teste). Aqui só interessa o TESTE.

### 5c — Chamadas (12 min)

Use um contato de **teste** conhecido do dono. **Não anotar nome nem número em lugar nenhum.** Se precisar de foto da tela, só com autorização do dono, e fora do Git.

1. Chamada **recebida**: ligar de outro telefone. Observar o cartão de chamada: nome e foto aparecem? Atender pelo botão do cartão. Cronometrar do toque até o áudio.
2. Chamada **ativa**: conversar 30 s. O áudio sai pelos alto-falantes do carro? O microfone funciona? Estado no cartão: "ativa", tempo contando.
3. Segunda chamada entrando (chamada em espera) e depois **recusar** a segunda. Duas fontes (AA e Bluetooth) nunca mostram duas chamadas.
4. Encerrar. **Cronometrar quanto tempo o cartão fica depois do fim.** Aceite do F09: sem cartão fantasma 3 s depois do fim. Gravar vídeo do celular (tela do 308 OS) para isso.
5. Chamada **feita** pelo celular (discar pelo AA). Estado e áudio.
6. Quando o Bluetooth **não confirma** a chamada: o cartão deve mostrar "atenda no Android Auto" e **não** oferecer atender/recusar. Anotar se isso aconteceu.
7. Música: ao atender, a música pausa e volta no fim? (retorno do áudio).

- **Observar e anotar:** áudio (por onde sai, corta, eco), retorno (música volta, volume volta), estado da chamada (cartão x celular x painel), prioridade do espaço (ré > chamada > mensagem > viagem).

### 5d — F18 com Android Auto ativo (2 min)

- Com o AA conectado e a tela do 308 OS ativa, repetir as 20 trocas (receita do passo 1). Esperado do C31: **troca direta** (sem animação) com o AA ativo.
- Nome do bloco: `aa_20trocas`. Aceite: igual a 1a.
- Medir também CALLCARD e LANES (rota ativa no AA) com 15 s cada, se a chamada/rota estiverem em curso.

### Coletar (passo 5)

- `<D>/aa/` com `aa_cartao_recebida.png`, `aa_cartao_ativa.png`, `aa_cartao_fim_3s.mp4` (vídeo do celular), `aa_notas.txt` (cada item acima com hora e resultado, **sem nome nem número**).
- Logcat do logger (já gravando). `app_fim_aa.tar` ao fim do passo.
- **Verificação de privacidade no PC (aceite C19):** `Select-String` no logcat e no `app_fim_lab.tar` pelo nome do contato e pelos últimos dígitos do número de teste. **Esperado: 0 ocorrências.** O número é digitado só na hora, sem anotar em arquivo.
- **Aceite C18/C19:** cartão com nome e foto vindos do AA (ou do estado BT se não houver); atender/recusar só com confirmação do BT; número e nome fora do logcat; sem cartão fantasma 3 s depois do fim.

---

## Passo 6 — A NWD abre a tela CAN sozinha? (C46)

Gatilho provável [P]: quadro `FD 04 02 20 26`, que a NWD trata como tecla 56 e abre `com.nwd.can.setting`. Origem física provável [P]: haste do computador de bordo. Tudo isso **não verificado** em campo. A tela Caixa CAN do vc107 **mostra** esse evento (cartão "Eventos que abrem a tela CAN da NWD (C46)", últimos 10; precisa da chave Caixa CAN ligada, que o TESTE já traz). O logcat continua sendo a prova, porque a tela só vê o que o log da NWD entrega (linha descartada pelo `chatty` não aparece). Roteiro de causa completo: `docs/field/C46_ROTEIRO_CAUSA.md` (Testes 1 a 4); aqui ele entra assim.

### 6a — Observação passiva (o tempo todo; logger do passo 0)

- **Condição:** em qualquer momento, sobretudo andando.
- **Quem anota:** passageiro, por voz no celular ou caderno.
- **Quando a tela CAN da NWD abrir sozinha, anotar na hora:**
  - **hora exata** (olhar o relógio do PC ou do celular e usar o desvio do passo 0);
  - **o que acontecia no carro:** alguém tocou na haste do computador de bordo? aviso no painel (qual)? porta aberta? ré engatada? seta, farol, volante? parado ou andando, velocidade;
  - **Spotify (ou áudio):** tocando antes? continuou depois? a música cortou? o app sumiu da lista de recentes?
  - foto da tela aberta; anotar se o 308 OS voltou sozinho e em quanto tempo.
- **Também (C46 Teste 2):** 10 minutos andando **sem tocar em nada** no carro. Anotar o contador "Tecla 0x20 · Aviso 0x3F" da Caixa CAN antes e depois. **Passa se** o contador não muda e a tela CAN não abre. Se abrir, é ruído ou o painel (causa não verificada).
- **No PC, depois:**
  - `Select-String 'START.*com.nwd.can.setting' <D>/logcat/*.txt`
  - `Select-String 'FD 04 02 20 26' <D>/logcat/*.txt` (quadro) e `FD .. .. 3F` (aviso do painel; não visto em 18/12)
  - `Select-String 'force stop service|Force stopping' <D>/logcat/*.txt`
  - `Select-String 'chatty.*can.setting' <D>/logcat/*.txt` (linhas descartadas)
- **Coletar:** `<D>/nwd_can/nwd_can_notas.txt` (hora, evento, contexto, Spotify) e `nwd_can_foto_<hhmm>.jpg`.

### 6b — Toque controlado na haste (5 min · parado, Spotify tocando, Shell no topo) [C46 Teste 1]

- O dono ou o passageiro toca **3 vezes** na haste (ou botão) do computador de bordo, falando a hora de cada toque. Intervalo de 30 s.
- **Na tela Caixa CAN:** cada toque deve gerar uma linha `#n · hh:mm:ss.SSS · Tecla 0x20 — …` a menos de 1 s da hora anotada.
- **Aceite do gatilho:** a tela CAN abre perto de cada toque, a lista mostra o evento e o logcat mostra `FD 04 02 20 26`, com pulso de 21 a 40 ms. Se abrir sem evento (outra origem: 0x3F, outra tecla, quadro perdido), ou o evento sem abrir, anotar. Se aparecer 0x3F, anotar o que o painel mostrava.
- **Spotify:** anotar se morreu e em quanto tempo (0,2 a 0,5 s após a troca de atividade, em 18/12).

### 6c — Spotify em segundo plano (10 min · parado) [pendência 1 do C46, Testes 3 e 4]

- **Teste 3:** Spotify tocando em segundo plano, Shell no topo, esperar **mais de 5 min** sem tocar na haste (conferir que o contador 0x20 não mudou). Abrir "Ajustes" do Android (não a tela CAN) e voltar. Spotify morreu? Separa "idade em segundo plano" de "tela CAN".
- **Teste 4 (variante com a tecla):** repetir, mas no lugar de abrir Ajustes **tocar a haste** (0x20). Comparar: morreu nos dois, só em um, ou em nenhum. É diagnóstico, não "bug resolvido".
- **Coletar:** hora, resultado, logcat da janela (`force stop service`).

### 6d — Leitura das regras (2 min · só leitura)

- `adb -s <ip:5555> shell settings get system whitelist_packagename` · `... background_services_limit_count` · `... kill_background_services`. Esperado de 17/12: sem `whitelist_packagename`, limite 1, kill 1.
- `adb -s <ip:5555> shell ls -l /nwdappconfig/app/BackgroundManager.ini` e, se houver, `cat` do arquivo (1,7 KB). **Não alterar nada.** O C46 só propõe a lista branca; a decisão é do dono.
- **Coletar:** `<D>/nwd_can/regras_background.txt`.

---

## Passo 7 — Celular real: F05/F06/F07/F08 (20 min · parado, vc107 TESTE)

Celular de uso do dono, WhatsApp real, outro número do dono como remetente de teste. **Não anotar nome, número nem texto de mensagem** (nem em foto sem autorização). O F05 (prova de mesa em casa, tela do celular apagada) **continua pendente do Bruno**: aqui é a prova no carro.

- **Rede (risco [N]):** a central entra no hotspot do celular e **sai da rede do PC: o adb cai**. Escolher antes: (A) o PC também entra no hotspot, novo IP, `pwsh scripts/01_connect.ps1 -Ip <novo>`, e reiniciar o logger (novo `logcat_<HHmmss>_NN.txt`); ou (B) sem adb neste passo: só tela e fotos; voltar à rede do PC no fim. Anotar a opção.
- **Pré:** no celular, KDE Connect instalado, acesso às notificações liberado só para o WhatsApp, hotspot ligado. Na central, "Celular (ponte)" ligada (o TESTE já vem ligado).

1. **Parear (F06):** Ajustes › Avançado › "Abrir a tela Celular". Carro **parado**. "Parear celular", conferir o código de 8 caracteres igual nos dois, confirmar no celular. **Passa se:** estado "Celular pareado"/conectado; "Testar: fazer o celular tocar" faz o celular tocar.
2. **Reconectar (F06):** desligar e ligar o ACC (ou o hotspot) 3 vezes, sem tocar em nada. Cronometrar. **Passa se:** reconecta em até 30 s em 3 de 3, sem toque. (O F06 pede 10 partidas: aqui é parcial.)
3. **Mensagem (F07):** do outro número, mandar 1 mensagem de texto. Olhar a Home (layout V3, no lugar de "Minha viagem"). **Passa se:** parado, aparece quem escreveu e o texto; o passageiro (andando, depois) vê só o nome e "N novas"; ré não mostra nada; chamada tem prioridade. Repetir com grupo e foto, se der.
4. **Ouvir (F08):** botão **Ouvir**. **Passa se:** a voz lê a mensagem; o som da música volta ao normal depois (foco devolvido); engatar a ré interrompe a fala. Sem voz pt-BR o botão vira "Abrir no Android Auto" (anotar).
5. **Frase pronta (F07):** parado, tocar numa frase pronta. **Passa se:** aparece "Enviada ao celular" e a resposta chega **uma só vez** no WhatsApp. "Responder por voz" abre o Android Auto.
6. **Bateria e esquecido (F08):** na barra de cima: "Celular 64% · carga · 3 min". Depois, com o celular conectado dentro do carro, **desligar o ACC**: o aviso de celular esquecido só existe no TESTE e o ACC=0 **não está provado em campo** [N]. **Passa se:** aviso aparece; se não aparecer, anotar (é informação, não falha da ponte).
7. **Desligar:** tela Celular › "Esquecer celular" (2 toques) só se o dono quiser; senão deixar pareado.

- **Coletar:** `<D>/celular/celular_notas.txt` (hora, passo, resultado, opção de rede; **sem nomes, números nem textos**) e fotos da tela do 308 OS. No PC, se houver logcat: `Select-String` pelo nome do contato e pelos últimos dígitos do número de teste. **Esperado: 0 ocorrências.**
- **Fica de fora:** F16 (60 min de internet do celular com a ponte ligada) e F15 (ponte desligada por 1 dia) não cabem na visita.

---

## Passo 8 — F11: radares, percurso de 30 km (+25 min · andando, passageiro anota; pode usar o trajeto do F04)

**Antes da visita, no PC (offline):** montar a base com o `tools/radar_pack.py` (os CSV do Pardal de cada estado; `--base-date` AAAA-MM-DD e `--origin-commit` do repositório do Pardal):

```powershell
python tools/radar_pack.py --out <pasta_saida> --origin-commit <hash_pardal> --base-date <AAAA-MM-DD> <radares_UF1.csv> [<radares_UF2.csv> ...]
```

Copiar o `radares.csv` e o `radares.meta` da pasta de saída para `<cartão da central>/308os/radares/`, **fisicamente, sem adb**. A base **nunca vai para o Git**. Escolher o percurso de 30 km e listar, no papel, os radares **conhecidos** nele.

- **Pré (parado):** Ajustes › Avançado › "Radares (base offline)" ligado (o TESTE já vem ligado). **Abrir a aba Navegar uma vez e aceitar a localização** (é o único lugar que pede). A nota na Navegar deve mostrar a data da base e o nº de radares; "ATENÇÃO" = base com mais de 180 dias; "base recusada" = hash ou meta errados (anotar o motivo). Conferir a atribuição Pardal/ODbL na tela. Parado, sem aviso (silêncio abaixo de 20 km/h).
- **Andando:** o passageiro anota (papel ou voz, sem dados pessoais): hora, local, o que apareceu (faixa âmbar "Radar 60 km/h · 190 m", vermelha "REDUZA", bipe), distância do 1º aviso. Marcar também: **perdido** (radar conhecido sem aviso) e **falso** (aviso sem radar). O motorista não olha a tela. Anotar o km pelo odômetro. Se o Android Auto estiver ativo no trecho, conferir a faixa sobre a projeção.
- **Passa se (F11):** menos de 1 falso a cada 10 km (no máximo 2 em 30 km); perdidos listados um a um; faixa some na ré/câmera; nenhuma travada visível na troca de tela.
- **Coletar:** `<D>/radares/radares_notas.csv` (`hora,local,radar_conhecido,aviso_visto,distancia_m,tipo,obs`), foto da nota da Navegar, logcat. Contar: certos, perdidos, falsos, km.

---

## Fim — coletar a saída e devolver o carro como estava (10 min · parado)

1. Parar o logger (Ctrl+C). Conferir `<D>/logcat/` e anotar o tamanho.
2. `<D>/app_fim.tar` (como `app_fim.tar` de 18/12). Foto final do 308 OS (versão vc107 TESTE ou NORMAL, conforme o dono).
3. `<D>/deploy.jsonl` completo. `ps` final: 1 processo `br.os308.shell`.
4. **Devolver como estava:**
   - Caixa CAN, Radares, Celular, Consulta Trip, BSI e o resto das chaves novas: no TESTE ficam **ligadas** (é o que o dono quer avaliar). Para devolver como no vc105/NORMAL: instalar o NORMAL (`adb install -r 107_launcher_36dfae0246c2.apk`) e desligar em Ajustes o que foi mexido (ENTREGA_VC107 §3). Decisão do dono.
   - Celular: "Esquecer" só se o dono quiser; Wi-Fi da central de volta à rede anterior.
   - Android Auto desconectado, celular de volta, volume e fonte de áudio como no passo 0, Bluetooth do celular como estava.
   - Aba/HOME do 308 OS; tema e perfil como antes. Porta fechada.
   - Trip A: **não volta** (zerada no passo 3). Avisar o dono; Trip B intacta.
   - Calibração: desfeita em cada janela do F04; conferir o valor final.
   - Estado do app ao sair: **vc107 TESTE** (o carro chegou com o vc105 LAB). Se o dono quiser o NORMAL, é `adb install -r 107_launcher_36dfae0246c2.apk`: sem desinstalar, sem perder dados.
5. **Retorno de emergência para a vc105:** versionCode menor **não** instala por cima. `adb -s <ip:5555> uninstall br.os308.shell` (tira só a atualização; volta o vc103 do /system), depois `14_deploy_apk.ps1 -Package br.os308.shell -Apk backups/apk/105_launcher_LAB_phonestatus_270d62315cbe.apk -Serial <ip:5555>` (ou o `105_launcher_04a29ec5ec1b.apk` normal), `-DryRun` antes. **Os dados do app podem se perder**: há o `app_inicio.tar` (e o `backups/app_<data>_pre_vc107/app_bkp.tar`); restaurar pelo procedimento de 18/12 só se o dono quiser. Detalhe em ENTREGA_VC107 §4.
6. Registrar no `STATUS.md` e na `MATRIZ_CAMPO.csv` (F04, F06, F07, F08, F11, F17, F18, F19, F21, e F09/F23 se houve dado). Resultado de campo só o dono marca.

---

## Resumo de tempo

| Passo | O que | Condição | Min |
|---|---|---|---|
| 0 | Preparação, backup, instalar vc107 TESTE, logger | parado | 15 |
| 1a | F18: 20 trocas com o C31 | parado | 8 |
| 1b | F18: telas pendentes do livro | parado | 12 |
| 2 | F17 apagar histórico | parado | 6 |
| 2 | F21 Caixa CAN | parado, motor ligado | 12 |
| 1c + F04 + 6a | F18 andando, 3 janelas de 5 km, observação passiva | andando | 30 |
| 8 | F11 radares, 30 km (pode sobrepor o F04) | andando | 25 |
| 2 | F19 tanque, "Enchi" | posto | 10 |
| 3 | C40: zerar a Trip A 3 vezes | parado | 12 |
| 3B | C41: botão da Trip, antes e depois do passo 3 | parado, ACC ligado | 8 |
| 4 | Foto do CAN TYPE SET | parado | 5 |
| 5 | Android Auto (TESTE, sem trocar de APK), chamadas, F18 com AA | parado | 19 |
| 6b–6d | Toque na haste (Teste 1), Spotify (Testes 3 e 4), leitura das regras | parado | 17 |
| 7 | Celular real: parear, mensagem, Ouvir, frase pronta | parado | 20 |
| Fim | Coletar saída, devolver | parado | 10 |
| **Total** | | | **209 min (≈ 3 h 30)** |

Era 157 min na vc106. Mudou: 5a de 8 para 2 min (sem `uninstall`), +25 do F11, +8 do 3B, +5 do 6c (Teste 4), +20 do passo 7.
Sem o posto (F19): 199 min. Se faltar tempo, cortar nesta ordem: 1b (telas de baixo), 6c, 6d, 5d, passo 7 itens 2 e 7, F11 reduzido a 15 km.
Não cortar: 0, 1a, 3, 3B, 4, Fim.

Conta: 15+8+12+6+12+30+25+10+12+8+5+19+17+20+10 = 209.

## Pendente de campo que este roteiro cobre

- F18 (REPROVADO em 18/12): 1a, 1b, 1c, 5d.
- F04, F17, F19, F21: passo 2.
- C40: passo 3. C44: foto do passo 4.
- C18, C19, F09: passo 5.
- C46: passo 6 (roteiro de causa em `docs/field/C46_ROTEIRO_CAUSA.md`).
- C41: passo 3B. F06, F07, F08 (e C11–C17): passo 7; **F05 (mesa, em casa) segue com o Bruno**.
- F11, C22, C23: passo 8.
- Fora desta visita: F10, F15, F16, F20 (sem cabo PSA DIAG), F22.
