# ADR-009 — Troca de fonte de áudio (Rádio ↔ Android/BT) pedida ao kernel da NWD

**Status:** aceito pelo arquiteto em 2026-11-29, a pedido do usuário ("quando seleciono a fonte ele abre o app"), que deu autonomia. **Implementado em 2026-12-01** (ADR-013: usuário tirou as travas): varredura permite a ação só no `NwdMediaGuard` (uma menção, destino `com.nwd.kernel.setting`) e 4 testes do guarda (0/4, ré, chamada, espera, intervalo). Validação de ouvido pendente na central. Histórico — **antes estava bloqueada:** o ajuste do teste `NwdReadOnlySweepTest`, que hoje proíbe essa ação, foi negado pelo controle de permissões do Claude Code. O rascunho do código está em `git stash` ("ADR-009 troca de fonte").

**Contexto.**
- Com o ADR-008, os comandos de BT e rádio funcionam dentro do Shell (validado de ouvido em 2026-11-29). Para **entrar** no rádio ou no BT, porém, a fonte do MCU precisa mudar. Hoje só os apps NWD fazem isso, e o fazem ao abrir.
- A cadeia está confirmada (NWD_REVERSE_ENGINEERING §13.1): `ACTION_REQUEST_CHANGE_SOURCE` (extra `extra_source_id`, byte) → `SourceMgr` → `MCUDeviceManager.requestChangeSource` → quadro MCU 1/3. É o mesmo Intent de `KernelUtils.requestChangeSourceDirect`, que os apps NWD usam (`KernelUtils.java:170-174`).
- Na central, em 2026-11-29: com o Shell em primeiro plano a fonte 4 se manteve (o risco 13.1(a) não ocorreu).

**Decisão.**
- O Shell pode emitir **somente** `com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE`, com `setPackage("com.nwd.kernel.setting")` e `extra_source_id` ∈ {0 Android/BT, 4 rádio}.
- **Guardas** (no `NwdMediaGuard`):
  - fonte atual ≠ destino;
  - `mcu_state==1`;
  - `mcu_backcar_state!=1`;
  - `key_bt_state ∉ {3,4,5}` (chamada);
  - intervalo ≥ 2 s;
  - estado ilegível → recusa.
- O envio fica no ponto único de broadcast (`NwdRadioCommands`). A constante aparece uma única vez no guarda, e o teste de varredura deve garantir isso.
- **UI:** "Rádio FM" e "Bluetooth" na tela Música chamam a troca. O toque longo abre o app NWD (alternativa).

**Continua proibido.**
- Outras fontes (AUX, DVD etc.).
- `ACTION_APP_IN_OUT`, `ACTION_A2DP_CONTROL_COMMAND` e teclas/EMU.
- Qualquer quadro MCU montado pelo Shell.

**Consequências e riscos.**
- O kernel envia o quadro 1/3, o mesmo efeito de abrir o app NWD.
- No 1º envio com id 4, o kernel manda os dados de rádio ao MCU e inicia o serviço de rádio (`MCUDeviceManager.java:448-459`).
- **Riscos:** BT mudo depois de voltar à fonte 0 (o `ACTION_A2DP_MUTE` do kernel não é desfeito por tx 23; não verificado) e corrida com o `ProcessManager` na limpeza de memória.
- **Reversão:** abrir o app NWD da fonte desejada.

**Para ativar:**
1. O usuário remove a linha `Pattern.compile("ACTION_REQUEST_CHANGE_SOURCE"),` da lista FORBIDDEN em `NwdReadOnlySweepTest`, ou libera a edição.
2. Acrescentar a checagem "só como constante única no guarda".
3. `git stash pop`, testes e instalação; validar de ouvido (rádio → BT → rádio).
