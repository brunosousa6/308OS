# ADR-007 — Portas por abertura (DoorInfo) e exibição de BT/rádio da NWD, somente leitura

**Status:** aceito em 2026-11-28, por decisão do usuário ("siga como você recomendar"). A validação física fica para a próxima ida à central.

**Contexto.**
- O usuário quer o 308 OS como tela inicial e mais integrado, com menos troca de app (TASKS, 2026-11-28).
- A análise estática (NWD_REVERSE_ENGINEERING §12) encontrou:
  - **Portas:** `ICanRemote4OuterFeature` tem `addDoorCallBack` (tx 11) e `removeDoorCallBack` (tx 12). O callback chega como `onDistributeCanData` (tx 1 **da interface de callback**, entrando no nosso Binder) com o quadro `6E 03 01 <bits> FF`. Os bits são FL<<7, FR<<6, BL<<5, BR<<4, porta-malas<<3 e capô<<2 (`RemoteProtocalPack.java:459-463`). Não há estado inicial ao registrar. O capô só é preenchido por alguns analisadores, e o HiWorld (a caixa instalada) não preenche.
  - **BT:** sem MediaSession. A leitura sem dado pessoal sai de `Settings.System key_bt_state` / `key_bt_a2dp_state` e do broadcast `AVRCP_MUSIC_ID3` (título e artista). Todos os comandos são proprietários, e `ACTION_A2DP_CONTROL_COMMAND` troca a fonte no MCU.
  - **Rádio:** a frequência sai pelo broadcast `ACTION_SEND_RADIO_FREQUENCE_NEW` (int) quando a fonte é FM.

**Decisão.**
1. **Portas:** a lista de permissões do `NwdTxGuard` passa a incluir **11 e 12**, além de 17, 18, 27 e 28. O tx 1 **de saída** (`sendCanData`) continua recusado. O tx 1 **de entrada** no nosso callback é só recepção e é aceito apenas do uid da NWD, como no ADR-006.
   - O quadro só é decodificado se o prefixo for exatamente `6E 03 01` e o tamanho bater; qualquer outra coisa vira UNKNOWN.
   - Sem estado inicial: cada abertura fica UNKNOWN até o primeiro quadro.
   - O capô fica UNKNOWN até ser observado em campo. *(Errata de 2026-11-29: a caixa provavelmente **não** é HiWorld e sim do protocolo Raise, cujo analisador preenche o capô; NWD_REVERSE_ENGINEERING §14. Manter UNKNOWN até ver o bit 2 com o capô aberto.)*
2. **BT e rádio:** só **exibição**. Ler `Settings.System` e receber broadcasts passivos (título/artista, estado A2DP/chamada, frequência FM).
   - **Proibido:** enviar qualquer broadcast da NWD (inclusive `ACTION_QUERY_A2DP_ID3` e `A2DP_CONTROL_COMMAND`), fazer bind em `BTService`/`RadioService` e ler os providers `com.nwd.bt.provider`/`com.visualframe.btphone` (agenda, SMS).
   - Os comandos continuam nos apps da NWD, abertos por Intent.
   - Número de telefone e nome de contato **não** são lidos nem mostrados.
3. Sem permissões novas no manifest.

**Consequências.**
- A Vehicle API continua sem escrita (ADR-004). A Media API ganha uma fonte "NWD (somente exibição)".
- **Risco:** como os broadcasts não exigem permissão, qualquer app pode forjá-los. O dado é só informativo, sem decisão de segurança.
- **Validação na central:** abrir cada porta, as traseiras e o porta-malas, e conferir os bits. Com o Shell inscrito, conferir câmera de ré, widget e rádio. Com música BT tocando, conferir título e artista; com o rádio, conferir a frequência.

**Revisitar quando:** a validação física contradisser os bits ou os extras, ou se a NWD mudar o Binder.
