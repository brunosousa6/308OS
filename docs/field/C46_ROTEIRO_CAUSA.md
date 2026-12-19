# C46 — Roteiro de campo: causa da tela CAN que abre sozinha e do Spotify fechado

Origem: `docs/research/C46_NWD_TELA_CAN_SPOTIFY.md` (§2, §6). Só observação: nada é enviado à caixa CAN, nada é instalado ou alterado na central. Resultados de campo só o dono marca (simulado nunca vira FEITO_CAMPO).

Pré-requisito: Ajustes > Caixa CAN **ligada** (a lista de eventos só grava com a chave ligada) e o leitor do log da NWD rodando (tela Caixa CAN mostra "Ao vivo: leitor rodando"). Abra a tela Caixa CAN e role até o cartão "Eventos que abrem a tela CAN da NWD (C46)".

Classificação: **confirmado** = tecla 0x20 chega 4–8 ms antes de a NWD abrir a tela CAN (3 de 3 ocorrências com quadro no log de 18/12). **Provável** = origem física na haste do computador de bordo; 0x3F abre a tela pelo código da NWD (nunca visto em log). **Não verificado** = a ocorrência das 17:09:19 (quadro perdido pelo `chatty`) e por que o Spotify morreu às 17:16:25.

## Teste 1 — tocar a haste e ver o evento (separa "tecla" de "ruído")
1. Parado, motor ligado, Shell no topo. Anote a hora do relógio (hh:mm:ss) antes de começar.
2. Toque UMA vez a haste/botão do computador de bordo (o do Trip). Anote a hora e o que a NWD fez (abriu a tela CAN? o Shell voltou à frente?).
3. Repita 3 vezes, com pausa de 10 s. Anote a hora de cada toque.
4. Na Caixa CAN, leia a lista: cada toque deve gerar uma linha `#n · hh:mm:ss.SSS · Tecla 0x20 — ...`.
5. OPCIONAL, só leitura, a critério do dono (o roteiro não exige ADB): `adb logcat -d -v time -s CAN Can | grep FD04022026` e `adb logcat -d | grep "START.*com.nwd.can.setting"`; anote as horas.
- **Passa se:** cada toque gera 1 evento 0x20 na tela com a hora a menos de 1 s da anotada, e a abertura da tela CAN pela NWD ocorre em seguida (no log, START 4–8 ms depois do quadro). **Falha se:** a tela CAN abre sem evento (outra origem: 0x3F, outra tecla ou quadro perdido) ou o evento aparece sem toque.

## Teste 2 — sem tocar nada (ruído)
1. Carro andando (ou ligado), Shell no topo, 10 min sem tocar na haste nem na tela.
2. Anote a hora de qualquer abertura da tela CAN e o contador da lista antes e depois.
- **Passa se:** o contador não muda e a tela CAN não abre. Se o 0x20 aparecer sozinho, anote as horas: a causa (ruído/contato do botão ou toque) é **não verificada**; o log de 18/12 só mostra pulsos de 21–40 ms, contra 130 ms de uma tecla de volante comum, o que apenas sugere toque curto ou ruído.

## Teste 3 — Spotify em segundo plano >5 min, sem tecla
1. Abra o Spotify, toque música, volte ao Shell (Spotify em segundo plano). Anote a hora.
2. Espere mais de 5 min SEM tocar na haste. Confirme que o contador 0x20 não mudou.
3. Abra Ajustes (app nativo, não a tela CAN) e volte ao Shell.
4. Anote: o Spotify parou de tocar? (Opcional, só leitura, a critério do dono: `adb logcat -d | grep "force stop service"`.)
- **Passa se (diagnóstico, não "bug resolvido"):** o resultado fica registrado. Spotify morre sem tecla = indica (provável) que a regra de segundo plano da NWD (`background_services_limit_count=1`) basta como causa, independente da tela CAN. Spotify sobrevive = a excursão isolada do `can.setting` é improvável como causa (ele está na whitelist); a hipótese que sobra, **não verificada**, são as duas tarefas do Shell (8223/8225) e o retorno rápido do C12.

## Teste 4 — variante com a tecla (separa as causas)
1. Repita o Teste 3, mas no passo 3 toque a haste (0x20) em vez de abrir Ajustes. Anote a hora.
2. Compare com o Teste 3: Spotify morreu nos dois, só em um, ou em nenhum.

## O que anotar (cada teste)
Hora de cada toque, evento visto na tela (#, hora, tipo), o contador 0x20/0x3F antes e depois, o que a NWD abriu, se o Shell voltou à frente (C12) e quanto tempo levou, se o Spotify continuou tocando. Não anote nome, número de telefone nem texto de mensagem.

## Resultado esperado de cada hipótese
- Evento 0x20 + tela CAN abre = causa confirmada em campo (marca só o dono).
- Tela CAN abre sem 0x20 e sem 0x3F na lista = origem não coberta (ex.: 0x3F cai fora do filtro do logcat ou o quadro foi perdido); capturar log da tag `CAN` sem `chatty`.
- Evento 0x3F aparece = aviso do painel; anotar o que o painel mostrava (luz/mensagem) naquele instante.

Limites: o leitor só vê o que o logcat da tag `CAN`/`Can` entrega; com o log da NWD desligado ou com linhas descartadas (`chatty`) o evento não aparece, e isso NÃO prova que o quadro não chegou.

Pendências deste item (não feitas, fora do escopo desta etapa): duração do pulso (de `20` até `00`), marca "Shell no topo / retorno C12" e exportação no diário; o 0x3F é mostrado sem decodificar os bits 6/7 que a NWD usa; a lista só existe depois de a tela Caixa CAN ser criada (eventos antes da primeira abertura da tela se perdem, como no livro C39).
