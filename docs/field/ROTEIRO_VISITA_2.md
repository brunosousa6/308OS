# ROTEIRO_VISITA_2 — próxima visita à central (plano; nada foi executado)

Elaborado em 19/12/2026, offline. Vale só com "central ligada" e com o dono presente.
Base: `TESTES/MATRIZ_CAMPO.csv` (F04, F17, F18, F19, F21), cards C18, C19, C31, C40, C44, C46, `docs/ui/1.1.0/TELAS.md`.
Conexão, backup e fechamento seguem o `docs/RUNBOOK_CENTRAL.md` (passos 0, 1 e 9). Aqui não se repete.
Classes: **[C]** confirmado · **[P]** provável · **[N]** não verificado.

## Regras da visita

- Somente leitura na central. Única escrita permitida: instalar o APK vc106 pelo `scripts/14_deploy_apk.ps1`, com backup antes.
- Proibido: flash, `setprop`, `remount`, qualquer mudança de configuração CAN. O 308 OS não envia nada ao CAN.
- Os parâmetros `-Lab` dos scripts (14, 15) são para emulador. **Não usar na central.** "APK LAB" é outro assunto: é o APK com `PHONE_STATUS_ENABLED=true`.
- `dumpsys gfxinfo`, `input tap`, `screencap`, `tar` do app e `settings get` não passam pela guarda do `Adb308.psm1`. Na visita de 18/12 foram feitos por `adb` direto, só leitura e navegação, com autorização do dono. Repetir só com a mesma autorização. Nada de `force-stop`, `setprop`, `settings put`, `am start`.
- Pasta da visita: `diagnostics/drive_<AAAAMMDD_HHMM>/` (fora do Git). Abaixo, `<D>` = essa pasta.
- APKs: `backups/apk/106_launcher_af59e6f541c2.apk` (normal) e o `106_launcher_LAB_phonestatus_9de494439370.apk` (LAB). Mesmo versionCode (106). Nenhum foi instalado ainda.
- Relógio de referência: o do PC. Anote o desvio do relógio do celular e do painel no passo 0.

## Ordem física (para não ir e voltar)

| Bloco | Passos | Condição | Min |
|---|---|---|---|
| A | 0, 1a, 1b, F17, F21 | parado | 53 |
| B | 1b, F04, 6a (passivo), F19 | andando, passageiro opera | 30 + 10 no posto |
| C | 3, 4, 5, 6b–6d | parado | 54 |
| D | Fim | parado | 10 |

A numeração abaixo segue o pedido (0 a 6). Fora de ordem de propósito: a Trip A só é zerada (passo 3) **depois** do F04 e do F19. Zerar a Trip A muda a leitura de viagem que o app usa [P].

---

## Passo 0 — Preparação (15 min · parado)

1. Runbook, passos 0 e 1: PC, `pwsh scripts/01_connect.ps1 -Ip <ip>`, estado `device`, modelo `t3-k2001-nwd`.
2. Pasta `<D>`. Anotar: hora do PC (`Get-Date -Format o`), hora do celular e hora do painel (foto). Desvio de cada um.
3. Logger contínuo (deixar rodando a visita inteira): `pwsh scripts/15_field_logger.ps1 -Serial <ip:5555> -SessionDir <D> -MaxMB 50`. Saída: `<D>/logcat/logcat_<HHmmss>_NN.txt`.
4. Backup do app antes de instalar: `<D>/app_inicio.tar` e cópia em `backups/app_<data>_pre_vc106/app_bkp.tar`. Conferir md5 central = PC (como em 18/12).
5. Foto do estado inicial: tela do 308 OS (versão do app, deve mostrar vc105 LAB), Caixa CAN (chave ligada ou desligada), Spotify/fonte de áudio atual. Isso é o "como estava".
6. Instalar o vc106 **normal**: `-DryRun` primeiro, depois sem. `pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell -Apk backups/apk/106_launcher_<normal>.apk -Serial <ip:5555>`. Saída: `<D>/deploy.jsonl`.
7. Confirmar 1 processo `br.os308.shell` (`ps`) e a HOME abrindo em até 10 s.

**Coletar:** `deploy.jsonl`, `app_inicio.tar`, fotos do estado inicial, desvios de relógio.
**Aceite:** exit 0 e `post_check` = `versionCode 106`; HOME abre; logger gravando.
**Se falhar:** exit ≠ 0, não retentar. Registrar o código. Voltar ao vc105 LAB (`-Rollback`, passo Fim) e seguir só com observação.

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

- **Pré:** ligar a chave da Caixa CAN em Ajustes › Caixa CAN (vem desligada de fábrica; é opção do app, não muda o CAN). Anotar que foi ligada, para desligar no fim.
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

## Passo 4 — Foto do CAN TYPE SET, código 16176699 (5 min · parado, sem mudar nada)

- **Fazer:** abrir a tela de configuração da caixa CAN da NWD (a que mostra o modelo "Peugeot 308 2012~2018 (Keep Host) Mid {1-81-98}") até "CAN TYPE SET". **Só olhar e fotografar. Não tocar em item de lista, em OK, Salvar ou Aplicar.** Sair com Voltar.
- **Foto:** tela inteira, legível, mostrando o código **16176699**. Uma foto com a versão do CanAllInOne (26.10.30A), se aparecer.
- **Coletar:** `<D>/c44/can_type_set.jpg` (+ `can_type_set_versao.jpg`).
- **Aceite:** código legível, nada alterado (conferir que o modelo continua {1-81-98} ao sair; foto final da tela do modelo).
- **Aborto:** se a tela pedir senha, ou se um toque mudou algo, parar e anotar.

---

## Passo 5 — Ligação com o Android Auto conectado, APK LAB (25 min · parado, passageiro opera)

Cobre C18 (canal PhoneStatus), C19 (cartão de chamada) e o F09.

### 5a — Trocar para o vc106 LAB (8 min)

- **Antes:** os dados dos passos 1 a 4 já estão coletados. `<D>/app_pre_swap.tar` (mesmo procedimento do `app_inicio.tar`).
- **Problema [C]:** o normal e o LAB têm o mesmo versionCode (106). O script 14 só instala `vc_apk > vc_instalado`: LAB por cima do normal é **recusado**.
- **Caminho (o mesmo retorno de 18/12):** `adb -s <ip:5555> uninstall br.os308.shell` (tira só a atualização; volta o vc103 do /system), depois `14_deploy_apk.ps1 -Package br.os308.shell -Apk backups/apk/106_launcher_LAB_<sha12>.apk` (103 → 106). `-DryRun` antes.
- **Dados do app [N]:** a desinstalação da atualização pode apagar os dados do app. Conferir ajustes, perfil e tema. Se zeraram, avaliar restaurar o `app_pre_swap.tar` com o procedimento de 18/12 (só se o dono quiser; senão seguir).
- **Aceite:** `versionCode 106`, 1 processo, HOME abre.

### 5b — Conectar o Android Auto (3 min)

- Celular por cabo USB. Música tocando (Spotify ou outra), volume moderado. Anotar o modelo do celular.
- **Esperado:** o motor anuncia o canal PhoneStatus (a chave só vale no LAB). Sem o LAB, o anúncio é idêntico ao de antes (já provado em teste). Aqui só interessa o LAB.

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
- Logcat do logger (já gravando). `app_fim_lab.tar` ao fim do passo.
- **Verificação de privacidade no PC (aceite C19):** `Select-String` no logcat e no `app_fim_lab.tar` pelo nome do contato e pelos últimos dígitos do número de teste. **Esperado: 0 ocorrências.** O número é digitado só na hora, sem anotar em arquivo.
- **Aceite C18/C19:** cartão com nome e foto vindos do AA (ou do estado BT se não houver); atender/recusar só com confirmação do BT; número e nome fora do logcat; sem cartão fantasma 3 s depois do fim.

---

## Passo 6 — A NWD abre a tela CAN sozinha? (C46)

Gatilho provável [P]: quadro `FD 04 02 20 26`, que a NWD trata como tecla 56 e abre `com.nwd.can.setting`. Origem física provável [P]: haste do computador de bordo. Tudo isso **não verificado** em campo. A tela Caixa CAN do vc106 **não mostra** esse evento (a proposta do C46 não foi aplicada). A prova é o logcat.

### 6a — Observação passiva (o tempo todo; logger do passo 0)

- **Condição:** em qualquer momento, sobretudo andando.
- **Quem anota:** passageiro, por voz no celular ou caderno.
- **Quando a tela CAN da NWD abrir sozinha, anotar na hora:**
  - **hora exata** (olhar o relógio do PC ou do celular e usar o desvio do passo 0);
  - **o que acontecia no carro:** alguém tocou na haste do computador de bordo? aviso no painel (qual)? porta aberta? ré engatada? seta, farol, volante? parado ou andando, velocidade;
  - **Spotify (ou áudio):** tocando antes? continuou depois? a música cortou? o app sumiu da lista de recentes?
  - foto da tela aberta; anotar se o 308 OS voltou sozinho e em quanto tempo.
- **Também:** 10 minutos andando **sem tocar em nada** no carro. Se abrir, é ruído ou o painel.
- **No PC, depois:**
  - `Select-String 'START.*com.nwd.can.setting' <D>/logcat/*.txt`
  - `Select-String 'FD 04 02 20 26' <D>/logcat/*.txt` (quadro) e `FD .. .. 3F` (aviso do painel; não visto em 18/12)
  - `Select-String 'force stop service|Force stopping' <D>/logcat/*.txt`
  - `Select-String 'chatty.*can.setting' <D>/logcat/*.txt` (linhas descartadas)
- **Coletar:** `<D>/nwd_can/nwd_can_notas.txt` (hora, evento, contexto, Spotify) e `nwd_can_foto_<hhmm>.jpg`.

### 6b — Toque controlado na haste (5 min · parado, Spotify tocando, Shell no topo)

- O dono ou o passageiro toca **3 vezes** na haste (ou botão) do computador de bordo, falando a hora de cada toque. Intervalo de 30 s.
- **Aceite do gatilho:** a tela CAN abre perto de cada toque e o logcat mostra `FD 04 02 20 26`, com pulso de 21 a 40 ms. Se abrir sem o quadro (ou o quadro sem abrir), anotar.
- **Spotify:** anotar se morreu e em quanto tempo (0,2 a 0,5 s após a troca de atividade, em 18/12).

### 6c — Spotify em segundo plano (5 min · parado) [pendência 1 do C46]

- Spotify tocando em segundo plano, Shell no topo, esperar **mais de 5 min**. Abrir "Ajustes" do Android (não a tela CAN) e voltar. Spotify morreu? Separa "idade em segundo plano" de "tela CAN".
- **Coletar:** hora, resultado, logcat da janela (`force stop service`).

### 6d — Leitura das regras (2 min · só leitura)

- `adb -s <ip:5555> shell settings get system whitelist_packagename` · `... background_services_limit_count` · `... kill_background_services`. Esperado de 17/12: sem `whitelist_packagename`, limite 1, kill 1.
- `adb -s <ip:5555> shell ls -l /nwdappconfig/app/BackgroundManager.ini` e, se houver, `cat` do arquivo (1,7 KB). **Não alterar nada.** O C46 só propõe a lista branca; a decisão é do dono.
- **Coletar:** `<D>/nwd_can/regras_background.txt`.

---

## Fim — coletar a saída e devolver o carro como estava (10 min · parado)

1. Parar o logger (Ctrl+C). Conferir `<D>/logcat/` e anotar o tamanho.
2. `<D>/app_fim.tar` (como `app_fim.tar` de 18/12). Foto final do 308 OS (versão vc106 LAB).
3. `<D>/deploy.jsonl` completo. `ps` final: 1 processo `br.os308.shell`.
4. **Devolver como estava:**
   - Caixa CAN: chave **desligada** de novo (se estava desligada no passo 0).
   - Android Auto desconectado, celular de volta, volume e fonte de áudio como no passo 0, Bluetooth do celular como estava.
   - Aba/HOME do 308 OS; tema e perfil como antes. Porta fechada.
   - Trip A: **não volta** (zerada no passo 3). Avisar o dono; Trip B intacta.
   - Calibração: desfeita em cada janela do F04; conferir o valor final.
   - Estado do app ao sair: **vc106 LAB** (o carro chegou com o vc105 LAB, então o tipo de APK é o mesmo). Se o dono quiser o vc106 normal, é outra desinstalação: decidir com ele.
5. **Retorno de emergência:** se algo travar, `14_deploy_apk.ps1 -Rollback -Apk backups/apk/105_launcher_LAB_phonestatus_*.apk` (105 < 106). Se o app quebrar de vez: `adb uninstall br.os308.shell` e restaurar o `app_inicio.tar`.
6. Registrar no `STATUS.md` e na `MATRIZ_CAMPO.csv` (F04, F17, F18, F19, F21, e F09/F23 se houve dado).

---

## Resumo de tempo

| Passo | O que | Condição | Min |
|---|---|---|---|
| 0 | Preparação, backup, instalar vc106 normal, logger | parado | 15 |
| 1a | F18: 20 trocas com o C31 | parado | 8 |
| 1b | F18: telas pendentes do livro | parado | 12 |
| 2 | F17 apagar histórico | parado | 6 |
| 2 | F21 Caixa CAN | parado, motor ligado | 12 |
| 1c + F04 + 6a | F18 andando, 3 janelas de 5 km, observação passiva | andando | 30 |
| 2 | F19 tanque, "Enchi" | posto | 10 |
| 3 | C40: zerar a Trip A 3 vezes | parado | 12 |
| 4 | Foto do CAN TYPE SET | parado | 5 |
| 5 | Android Auto, LAB, chamadas, F18 com AA | parado | 25 |
| 6b–6d | Toque na haste, Spotify, leitura das regras | parado | 12 |
| Fim | Coletar saída, devolver | parado | 10 |
| **Total** | | | **157 min (≈ 2 h 40)** |

Sem o posto (F19): 147 min. Se faltar tempo, cortar nesta ordem: 1b (telas de baixo), 6c, 6d, 5d.
Não cortar: 0, 1a, 3, 4, Fim.

Conta: 15+8+12+6+12+30+10+12+5+25+12+10 = 157.

## Pendente de campo que este roteiro cobre

- F18 (REPROVADO em 18/12): 1a, 1b, 1c, 5d.
- F04, F17, F19, F21: passo 2.
- C40: passo 3. C44: foto do passo 4.
- C18, C19, F09: passo 5.
- C46: passo 6.
