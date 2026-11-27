# ADR-006 — Provider NWD CAN por callbacks de leitura

**Status:** aceito em 2026-11-27, por pedido do usuário ("seguir o caminho A"). Ativação física condicionada ao gate D5.

**Contexto.**
- A observação física de 2026-11-27 (sessão `diagnostics/session_20261127_182421`) confirmou estes caminhos:
  - **ré:** `ACTION_BACKCAR_STATE_CHANGE`;
  - **faróis:** `com.nwd.ACTION_ILL_STATE_CHANGE`;
  - **portas:** `cardoor.FL/FR` e `can_door_show_state`;
  - **volante:** quadros `F006…` e `ACTION_KEY_VALUE`.
- Rotação e temperatura do motor **não** aparecem em log, em `Settings` nem em broadcast. Elas existem só no `CarInfo` entregue pelo Binder `ICanRemote4OuterFeature` do `CanService` (com.nwd.can.setting).
- O analisador da caixa CAN Peugeot do tipo "binary" lê `IND_ENGINE_SPEED_INFO` (23). O usuário não encontrou rotação no app da NWD, então **não se sabe se a caixa instalada envia a rotação**.
- O mesmo Binder expõe escrita (`sendCanData`, `doCheckSumAndWriteData2Uart4CanBox`), que fica proibida (NWD_REVERSE_ENGINEERING §9).

**Decisão.**
- Criar o provider `nwd_can` no Shell. Ele se liga ao `CanService` com Intent explícito e chama **apenas** a registro e remoção de callbacks de leitura (e getters puros, se existirem).
- Um guarda puro (`NwdTxGuard`) mantém a **lista de permissões de códigos de transação**. Qualquer outro código é recusado antes do `transact`, e há testes negativos com os códigos reais de escrita.
- A interface AIDL completa não é copiada para o app.
- Dado ausente, inválido ou parado vira indisponível ou stale. Nunca se inventa valor.
- Sem permissões novas. A fonte é escolhida em Ajustes.

**Consequências.**
- A Vehicle API continua sem nenhum método de escrita (ADR-004 mantido). Esta ADR revisa só o trecho "provider NWD BLOQUEADO".
- A validação física exige instalar o APK eval, o que depende de backup ÍNTEGRO e de D5. A primeira execução deve confirmar, com o usuário olhando o painel, se rotação e temperatura chegam e em que escala.
- **Lista de permissões implementada:** 17 e 18 (add e remove `CarInfoCallBack`), 27 e 28 (add e remove `CanCarInfoCallBack`). Todas as outras são recusadas, inclusive 1 `sendCanData` e 5 `doCheckSumAndWriteData2Uart4CanBox`.
  - **Efeito colateral do 27:** enquanto o Shell está inscrito, todos os clientes NWD recebem o `CarInfo` tipado em vez dos bytes legados. O próprio `CanAppRemoteManager` da NWD também registra o 27, então isso é um comportamento que já existe; ele é desfeito no unbind ou na morte do processo.
  - Na primeira validação física, conferir câmera de ré, widget de velocidade e rádio da NWD com o Shell inscrito.
- O bind usa flags 0 (sem `BIND_AUTO_CREATE`) e o callback só aceita chamadas vindas do uid do pacote NWD.
- Se a caixa não enviar rotação, a alternativa é o OBD ELM327 (provider já existente, somente leitura).

**Revisitar quando:** a validação física confirmar ou negar os campos, ou se a NWD mudar o Binder com atualização de firmware.
