# ADR-013 — Autonomia de desenvolvimento e interface própria para rádio e Bluetooth

**Status:** aceito em 2026-12-01 por decisão do usuário: "Estou tirando todas as travas que eu coloquei, nesse momento você é livre para desenvolver e avançar como entender melhor, quero o máximo que a gente conseguir chegar com esse android e já ter pronto o android 10 para eu decidir trocar."

**Contexto.** O usuário acha o rádio da NWD "beeeem ruim" e quer telas próprias de rádio e Bluetooth ("pare de ficar dependente do sistema atrás"), um computador de bordo mais bonito e funcional, e perfis de usuário (bom dia, configurações, celular de cada pessoa, seleção manual).

**Decisão.**
1. O Claude desenvolve sem pedir confirmação a cada passo: telas, refatorações, comandos aos serviços da NWD e novos ADRs técnicos.
2. **ADR-009 destravado** (troca de fonte 0/4 pelo kernel da NWD): a tela é nossa e o app da NWD não precisa abrir.
3. **ADR-007 revisto:** é permitido usar o serviço Bluetooth da NWD (`com.bt.bc03`, Binder `com.bt.BTFeature`) para uma tela de Bluetooth própria: lista de pareados, conectar/desconectar, estado e, depois, discagem. Cada transação entra numa lista de permissões com testes, como no ADR-008. A agenda e as mensagens continuam fora, porque são dados pessoais.
4. **Limite que não muda:** o hardware (sintonizador, chip BT XR829/GOC) continua acessível só pelos serviços da NWD enquanto rodar o Android 7.1 da NWD. Sair de vez só com a ROM própria (trilha Android 10, ADR-011).
5. **Continua exigindo decisão explícita do usuário:** gravar partição/ROM, flash/erase, atualização de MCU, desbloqueio de bootloader.

**Consequências.** Ordem de trabalho: computador de bordo → perfis → rádio → Bluetooth → Android 10. A varredura somente-leitura (`NwdReadOnlySweepTest`) passa a listar as exceções aprovadas em vez de proibir tudo.
