# Visita de confiabilidade — candidato 0.7.1-alpha (vc 29)

Foco: **app**. ROM, flash e consulta CAN ativa ficam **fora**. Base: pacote `docs/308OS_PACOTE_CLAUDE_CONFIABILIDADE_V2_2026-12-07/.../04_VISITA_E_CRITERIOS.md`, `docs/RUNBOOK_CENTRAL.md`, guarda `scripts/lib/Adb308.psm1`, roteiro anterior `VISITA_ESTABILIZACAO_0.7.0.md` (a vc 28 **nunca foi instalada**). Instalação, ajustes e ensaios de UI **só com o carro parado**; em trajeto, apenas coleta passiva já preparada. Operador presente. Serial explícito: `<IP>:5555` (`-s`). Qualquer negação da guarda: **não contornar**, registrar e avisar.

## 0. Ficha do candidato (o principal preenche os marcadores)

| Campo | Valor |
|---|---|
| Candidato | 0.7.1-alpha, versionCode 29, commit `8df4afd` |
| APK launcher (HOME) | `backups/apk/29_launcher_bfab75576968.apk` SHA-256 `bfab7557696832e72d3299178a7928dd477539015d68694a26643283341849d3` |
| APK eval | `backups/apk/29_eval_a220e8b55428.apk` SHA-256 `a220e8b554282cfcbcc174fe911052d5ab5c7af7b9cc311aeb3707d110d468c7` (não instalar na central, salvo pedido) |
| Assinatura | `7b38b249…eb681` = vc 27 → `adb install -r` sem desinstalar |
| Instalada (esperado) | 0.6.6-alpha vc 27 — **confirmar** (`dumpsys package br.os308.shell \| grep version`) |
| Retorno | `adb install -r -d backups/apk/27_launcher_50171e1f71b2.apk` (debuggable, mesmo assinante) |
| Banco | `TripDbSchema.VERSION` continua 1; colunas só acrescentadas. A vc 27 abre o banco, mas **ao regravar uma linha nova perde** `calc_ver`, `quality`, retenção e lacunas (voltam a "legado"). Ensaiado só em AVD API 25 (repositório, não UI). **Não prometer retorno sem perda.** |
| Perfil de carga mínima OBD | **NÃO ligado nesta versão** (`can_010d_reduced` ausente de Prefs/Ajustes). Não testar. |

Antes de sair: conferir `sha256sum`/`Get-FileHash` dos APKs contra esta tabela. Divergência = parar.

## 1. Regras da visita

- Proveniência de tudo que for medido aqui: **campo**. Replay/sintético/desconhecida nunca vira "campo"; o app **nunca** declara `campo` sozinho (a exportação OBD sai `desconhecida`; o operador declara `--provenance campo` no PC).
- Resultado por caso: **aprovado / reprovado / inconclusivo / não executado**. Inconclusivo quando faltar amostra, relógio comum, janela >= 180 s ou condição. Falha que altere a operação do veículo interrompe o ensaio; não corrigir com comandos improvisados.
- Capturas com janela limitada, início/fim e descartes marcados; **sem** filtro que exclua eventos de início/fim. Bruto fica em `diagnostics/session_<data>/` (fora do Git).
- Não ajustar hora do Android no meio de captura sem marcar o evento. Não zerar Trip A/B.
- Ficha por caso (§9). Cabeçalho: ID, data/fuso, APK+SHA+commit, versão instalada confirmada, firmware, perfil OBD/AA, DSP/EQ, proveniência, janela, relógio.

## 2. Pré-voo (parado)

1. `pwsh scripts/01_connect.ps1 -Ip <IP>`; modelo, firmware (`K2001N_LTDZ_S212101.20230220.092923`), pacote e versão instalada. Registrar hora/fuso do PC, do Android e do painel do carro (foto).
2. Abrir `diagnostics/session_<data>/`. Iniciar gravação de logcat no PC em segundo plano: `adb -s <IP>:5555 logcat -v time > diagnostics/session_<data>/logcat_full.txt` (buffer da central é 1 MB; gravar desde o início).
3. Conferir o primeiro plano e o estado de AA/OBD; **OBD desligado** nos ensaios de CAN/AA/painel.
4. Tela e foto "antes" do computador de bordo (Trip A/B: km, média, autonomia) e de Minha viagem.

## 3. Backup por campos e instalação (parado)

1. `adb -s <IP>:5555 shell am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.PREPARE_UPDATE`.
2. Ler a resposta **por campos** com `python tools/prepare_check.py --json < prepare.txt` (exit 0 = confirmado; 1 = não confirmado; 3 = linha ilegível; ordem livre, extras tolerados). Seguro **somente** se TODOS: `aa=prepared`, `usb=released`, `audio=released`, `obd=released`, `trip_backup=ok`, `trip_integrity=ok`, `trip_queue=drained`, `trip_coherent=true` (`TripBackup.REQUIRED`). `timeout`, `pending`, `unconfirmed`, campo ausente ou `trip_backup=failed` = **não confirmado**: `CANCEL_UPDATE` (`…action.CANCEL_UPDATE`), registrar e **parar** (nada de instalar).
3. `adb -s <IP>:5555 pull <trip_dir>/<trip_file>` e `<trip_file>.manifest` — **caminho exato** da resposta (`trip_dir`, `trip_file`), sem glob, com **timeout >= 15 s** no PC. Se a guarda negar ou o caminho físico não existir: registrar a limitação; **não** usar `su -c cp`, `touch` nem shell genérico; parar.
4. No PC: SHA-256 do arquivo = `trip_sha256` (manifesto = resposta); `python -I -c "import sqlite3; ..."` abrindo `file:...?mode=ro`: `PRAGMA integrity_check` = ok; contagens = `trip_n/trip_closed/trip_open/trip_segs`. Divergência = parar. Guardar a cópia em `diagnostics/session_<data>/` (fora do Git).
5. `adb -s <IP>:5555 install -r backups/apk/29_launcher_bfab75576968.apk`. Conferir `versionName=0.7.1-alpha`, `versionCode=29`, assinante, HOME = `br.os308.shell`.
6. Pós-instalação: viagem retomada **sem duplicar**; Histórico mostra as antigas como **legado** (ou "ilegível"/falha de gravação **visível**, nunca "nenhuma viagem" por engano); `adb logcat -b crash -d` sem crash. Preparação cancelada volta a funcionar.
7. Se o banco ficar ilegível: o app quarentena em `<nome>.corrompido-<ms>` e grava em banco novo (aviso visível). Conservar evidência; **restaurar no banco real é decisão do usuário**; `force-stop` não é autorizado.

## 4. Ensaios por tarefa (carro parado)

Cada item: estímulo, aprovado, reprovado. Sem critério atendido por falta de dado = inconclusivo.

**P2-01 Velocidade CAN: recepção x evidência.** Parado a 0 km/h e depois em velocidade constante, com tela NWD fechada. Abrir Dados brutos. Aprovado: velocidade CAN passa a "retida/vencida" após 3 s sem evidência nova; a 1ª velocidade após rebind/ativação aparece como não confirmada até evidência; o fallback OBD entra sem exibir valor velho como vivo. Reprovado: valor repetido mostrado como vivo > 3 s sem nova observação, ou número velho após reiniciar o serviço NWD. Registrar a cadência real dos quadros (limite conhecido: quadros idênticos < 3 s mantêm "vivo"; se a NWD republica cache a 1 Hz, é indistinguível — declarar, não concluir).

**P2-02 Idade do TripInfo.** Com a tela de viagem da NWD aberta manualmente e fechada. Aprovado: linha lida tarde mantém idade (linha 10:40:05 lida 10:40:35 → ~30 s) e aparece como atrasada; nenhuma linha vira "agora". Reprovado: idade zerada na leitura. Contadores `NO_TIME/FUTURE/OUT_OF_ORDER` são citados se aparecerem. A hora da linha é a de publicação no log, não do barramento; `logcat -v time` assume o mesmo fuso do app.

**P2-03 Sonda e relatório (canlat v2).** Ligar: `adb -s <IP>:5555 shell touch /sdcard/Android/data/br.os308.shell/files/canlat.on` (efeito em <= 10 s; **desligar com `rm` ao fim**). Gravar `adb logcat -v time -s 308os.canlat > canlat_fechada.txt` por 3 min com a tela NWD **fechada** e 3 min **aberta** (aberta pelo usuário, sem automatizar; ordem anotada). Relatório: `python tools/canlat_report.py canlat_fechada.txt` (e `…aberta`). Aprovado: relatório identifica canais (speed/slow/trip33/34/35), N >= 30 (>= 5 nos lentos), estágio final model, descartes e proveniência; só cadência = **inconclusivo**; layout/pixel = "não medido" (esperado, sem gancho). Não afirmar "tudo rápido" sem relógio/ID comum. Não iniciar consulta ativa.

**P2-04 Cancelamento x liberação do OBD (TimedConnect).** Com OBD ligado e adaptador à mão: cancelar a conexão durante o connect, e iniciar chamada durante o preflight. Aprovado: sem 2º close, sem socket novo enquanto `isBlocked`, app responsivo, GOC não fica presa (`all clients are connected` ausente). Reprovado: coleta presa, nova conexão enquanto close pendente. Efeito no GOC real **não verificado**; inconclusivo se o cenário não ocorrer. Um ciclo por vez; não forçar ciclos de ignição.

**P2-05 `obd_goals`.** Ver P2-06 (usa os mesmos logs).

**P2-06 Exportação OBD e metas.** Durante conexões naturais, janela >= 180 s (plano: 300 s), 3 conexões elegíveis independentes. Gravar `adb logcat -v time > obd.txt` (tags `308os.obd`, `308os.obdraw`, com `obd_conn id= session= profile=` e `obd_speed conn= covered=`). No fim de cada janela: Diagnóstico → **Exportar OBD (JSON)** (grava em `getExternalFilesDir/obd/obd_export_<epoch>.json`; `adb pull` do caminho exato exibido). No PC: `python tools/obd_goals.py obd.txt --provenance campo --json` (e, em separado, a exportação; **não misturar logcat com exportação**). Saída: exit **0** = metas atendidas, **1** = reprovado, **2** = inconclusivo, **3** = erro técnico/entrada inválida; anotar o código. Metas: 1º DATA <= 20 s; maior lacuna 010C <= 30 s; <= 1 reinit/conexão; 010C/010D >= 0,5/s; 010B >= 0,4/s; 0105 >= 1/15 s; ATDPN = A5 em 3/3. Aprovado: exit 0 com 3 conexões. Sem 3 elegíveis (exportação parcial/sem ATZ, janela < 180 s): "medido, ainda experimental" = inconclusivo. Verificar também: reteste 010C deixa rastro (motivo `reteste_010C`), exportação sem MAC/host/resposta bruta/modo 09, e `provenance` do arquivo = `desconhecida` (nunca `campo`). Anel de 64 comandos **não** é histórico: ler `dropped`/`coverage`. Não ligar `obd_fixed_proto`; não fixar ATSP5/6.

**P2-07 Viagem completa x parcial.** Acompanhar uma viagem curta no pátio ou o trajeto (passivo) e abrir o Histórico. Aprovado: custo só quando a cobertura de combustível é completa (lacuna tempo <= 3 s e km <= 0,05); média com `*`/"parcial" quando cobertura >= 90% mas incompleta; litros faltantes não extrapolados; legado sem custo; CSV coerente com tela. Reprovado: custo/litros exibidos como completos com lacuna.

**P2-08 Retenção, média e CSV.** Aprovado: distância registrada separada de "+X km com velocidade retida"; velocidade média principal = distância registrada/duração e "total estimado" como número separado; cobertura **temporal e de distância** visíveis; AaTripColumn/Home mostram retenção. Exportar CSV (esquema 2: 26 colunas antigas na mesma ordem + 13 novas no fim, `esquema_csv`, `versao_calculo`; vazio = desconhecido; `qualidade` pode valer `parcial`). Conferir CSV x tela x resumo da mesma viagem. Viagens v2 anteriores: retenção vazia, não somada.

**P2-09 Fechamento por parada longa e relógio.** Parar e aguardar o `IDLE_TIMEOUT`. Aprovado: tempo, litros, lacunas e retenção da mesma janela; um registro por viagem; início/fim/duração coerentes; duração vem do monotônico. Reboot/queda: viagem retomada sem duplicar. `boot_id` **não verificado** nesta ROM (política usa época de boot; reinício planejado só se época coerente).

**P2-10 Persistência e retorno.** Parte coberta em §3. Reiniciar o app/aparelho **somente se o usuário pedir** e conferir: contagem/IDs iguais, sem duplicação, Histórico legível, falha de gravação visível. Retorno à vc 27 só em §8, nunca como 1º teste no único banco real.

**P2-11 Suspensão AA sustentada.** Ré e chamada (operador, condições estacionárias do runbook), nas duas ordens, e chamada já ativa antes de plugar o celular. Aprovado: cada razão mantida até seu fim; o fim de uma não libera a outra; sem som acumulado ao retomar; sem reconexão causada só por troca de modo; sem suspensão presa. Observar som físico (máscara "suspenso" não prova silêncio). Efeito do `restartAudio` no mixer/AudioTrack do T3 e tempo de reconstrução da faixa na retomada: **NV**, registrar.

**P2-12 Razões por vínculo/geração.** Matar o `:aa` só se o usuário aceitar; senão observar reconexão natural. Aprovado: com ré/chamada ainda ativas, a razão é reafirmada após novo vínculo/`onEnded`; UNKNOWN de chamada dura <= 5 s; sem janela audível entre `onEnded` e a reafirmação (NV). Ausente de evidência = inconclusivo.

**P2-13 EQ recuperável e A/B.** Salvar a referência ("estado capturado antes do ajuste do app", não ajuste de fábrica). Mesmo trecho, mesmo volume, **um parâmetro por vez**: fonte BT/Rádio (EQ nativo) e AA/local (DSP). Registrar separados: solicitado / enviado / `Settings` / efeito percebido; **Restaurar** ao fim e conferir leitura de volta. Aprovado: sem ajuste enviado quando a referência não puder ser gravada (mensagem "ajuste não enviado…"); restauração só descarta a referência se a leitura coincide. Timbre/distorção/ruído/queda anotados à parte. Efeito do `Equalizer` de hardware no AudioTrack: **NV**.

**P2-14 Painel original, hora e volante.** (a) Ajustes → "Hora da central (Android)" abre `Settings$DateTimeSettingsActivity`; "Menu do carro" → `com.nwd.can.setting`; "Tela e ajustes da central" → `com.android.car.setting` **ou** fallback Android rotulado como tal (nunca como painel NWD). Para cada: Activity efetiva (`dumpsys activity | grep mResumed`), foto, voltou pelo Início. (b) Observação da "tela superior" (sem alterar hora): foto da hora da barra Android e do visor do carro (modelo, linhas); com os comandos **do próprio carro**, abrir o menu do visor e listar itens (data/hora, idioma, unidades, luzes); passo opcional **só a pedido do usuário**: mudar a hora do Android em 1 min e voltar, ver se o visor acompanha (esperado: não). Passivo: `grep -a "FD08A6" logcat_full.txt` (tag `nwdapp_UartCommunication`): presença falsifica a hipótese, ausência apenas é consistente. Leitura: `adb shell settings get system can_carversion_key` (só leitura). Resultado: (a) qual menu contém a hora; (b) se o visor acompanha; (c) outro item de "tela superior". Nome de Activity/string de APK **não** fecha o item; pesquisa negativa delimitada é aceitável, sem chamá-la de implementada. Não abrir menus de fábrica (`com.nwd.factory.setting`) nem mudar `can_carversion_key`. (c) Volante (passivo, parado): para cada tecla × fonte (AA, local, BT, FM): um toque, dois toques separados, longo + soltura. Coletar `logcat -v threadtime` (tag das teclas) e anotar à mão, numa ficha separada, o efeito nativo observado por toque (seq/hora). O formato JSONL (`KeyEventExport`) já está especificado e testado, mas **não está ligado à UI no 0.7.1**: converter depois, no PC, com proveniência `campo`. Aprovado: matriz reproduzível, `seq` sem lacunas (lacuna = descarte por taxa ou sobrescrita do anel de 64), tipos dos extras preservados, volume/telefone seguem nativos, **o app não age em tecla nenhuma** (mapa vazio, `forwarded=-`). Dois toques parecidos podem ser legítimos. Códigos de outro veículo não são a especificação.

**P2-15 Alternativas ao TX 5 / trio TripInfo.** **Nada de TX.** Sem `tx5`, `0x8F`, `ACTION_DEBUG_CMD`, Binder/`transact` ou UART. ADR-018 é **PROPOSTA**: sem aprovação explícita aplicável, não executar. Na visita só vale a **leitura** (log já capturado do P2-02/P2-03 com 0x33/0x34/0x35 separados). A PoC do trio TripInfo existe só em teste (offline) e não está no caminho de produção. Registrar "0x34 só com menu nativo aberto" como associação a investigar, não prova de comando.

## 5. Trajeto passivo (só se o usuário optar)

Logcat no PC desde antes de sair; antes/depois (parado): foto do computador de bordo e de Minha viagem, sem zerar Trip A/B. No Histórico: um registro por viagem, distância registrada x "+X km retidos", média e litros na mesma janela, cobertura de tempo e de distância, perdas parado/movimento, método (VE 0,80 não calibrado), custo "indisponível" sem cobertura completa, persistência após reinício, CSV x tela. Comparação com Trip A/B no **mesmo intervalo**: estimativa `L = D × C / 100` (D km acumulado, C L/100 km; se km/L, `D/C`), diferenciando os dois pontos; declarar resolução/arredondamento e incerteza **antes** de julgar; resultado negativo/impossível = inconsistência da janela. Sem tolerância percentual prometida. O caso 92,1 x 68 km segue sem causa atribuída.

## 6. Coleta ao fim

- Parar logcat; desligar a sonda (`adb … shell rm /sdcard/Android/data/br.os308.shell/files/canlat.on`); religar o que foi desligado (OBD só se o usuário quiser).
- Trazer: `logcat_full.txt`, `canlat_*.txt`, `obd.txt`, `obd_export_*.json`, logcat das teclas do volante (a exportação JSONL `KeyEventExport` existe só como código testado; **não está ligada à UI nesta versão**), CSV de viagens, backup do banco + `.manifest`, fotos, `dumpsys package br.os308.shell | grep version`. Tudo em `diagnostics/session_<data>/` (fora do Git).
- Relatório versionável (identificadores removidos): ficha por caso (§9) + `canlat_report`/`obd_goals` em JSON. Atualizar `STATUS.md` antes do commit.

## 7. Ordem de parada

Parar o ensaio e registrar (sem improvisar) se: a resposta do PREPARE_UPDATE não confirmar todos os campos; SHA/assinatura divergir; o backup não validar; a guarda do ADB negar um comando; o ADB Wi-Fi cair duas vezes (tentar `01_connect` 1x; depois pedir ao usuário reabrir o ADB e aguardar "tente agora"); o aparelho se comportar de forma inesperada; qualquer coisa afetar a operação do veículo; crash/ANR do Shell. Falha de um ensaio de OBD/CAN/painel **não** invalida os demais (marcar só aquele como inconclusivo).

## 8. Retorno (ordem)

1. `CANCEL_UPDATE` se houver preparação pendente. 2. Registrar o motivo e anexar logs. 3. `adb -s <IP>:5555 install -r -d backups/apk/27_launcher_50171e1f71b2.apk` (SHA conferido; mesmo assinante). 4. Conferir `versionCode=27`, Histórico legível, sem crash. 5. Aviso ao usuário: linhas regravadas pela vc 27 perdem retenção/qualidade/lacunas (ficam "legado"). Restaurar o banco do backup no banco real **só por decisão do usuário**, com o app parado por caminho conforme; nunca como 1º teste.

## 9. Ficha de evidência (por caso)

```text
ID / data e fuso / APK, SHA e commit / versão instalada confirmada
firmware / perfil OBD e AA / DSP e EQ / origem: campo
ID de processo, sessão e conexão / início e fim da janela / relógio utilizado
condição inicial / estímulo / esperado / observado / arquivo de evidência
aprovado | reprovado | inconclusivo | não executado / limitação / próxima ação
```

## 10. O que NÃO fazer

Flash, erase, format, `dd of=`, remount rw, `setprop`, atualização de MCU, desbloqueio de bootloader, `setenforce 0`; `su -c cp` do banco; `force-stop`; restaurar o banco real; TX/`tx5`/`0x8F`/`ACTION_DEBUG_CMD`/consulta ativa CAN (ADR-018 é proposta); fixar `ATSP5`/`ATSP6` ou ligar `obd_fixed_proto`; ligar o perfil de carga mínima (inexistente nesta versão); ligar/desligar o Bluetooth do sistema, parear, forçar ciclos de ignição; mudar `can_carversion_key` ou percorrer menus de fábrica; zerar Trip A/B; ajustar a hora do carro/Android sem pedido do usuário; alterar a guarda ou usar `adb` fora dela; abrir TouchScan junto com o OBD do app; chamadas para destinatários alheios ao teste; commitar dados do carro, backups ou APKs.
