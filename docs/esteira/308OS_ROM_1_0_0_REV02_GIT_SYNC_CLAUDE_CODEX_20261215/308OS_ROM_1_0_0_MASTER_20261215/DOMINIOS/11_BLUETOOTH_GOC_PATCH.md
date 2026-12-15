> **AVISO DE REVISAO GIT, 15/12/2026:** esta especificacao preserva o objetivo funcional, mas NAO e uma ordem para refazer codigo existente. Use a auditoria `00_AUDITORIA_GITHUB_20261215.md` e o estado por ID em `06_BACKLOG_MASTER.csv`; a fila real e `06_BACKLOG_EXECUTAVEL.csv`. Patch GOC, ROM09 nativeexp, 308 Audio Undo/TX7, TripCalibrationMath/Sampler, TripAResetCoordinator e tela Conexoes ja existem no Git SHA `dc2b3e36`. Codex e autorizado como executor com Claude integrador; ver `07_CLAUDE_CODEX_EXECUCAO.md`. Nao implementar TX reset Trip A sem frame real comprovado.

# Bluetooth: correcao nativa do bug SPP `gocsdk_xr829`

### Causa fundamentada
`docs/rom09/BT_ROOT_CAUSE.md`: `sub_104f0` em Thumb-2 fecha primeiro slot com `flag=1`, sem comparar `spp_num`; ao cair SPP do celular o slot do OBD pode ser fechado. A instancia BT segue conectada e reconectar mostra `already connected: 0`. `ATST19` e replay de buffer, **nao a causa do fechamento errado**. Nao comecar mexendo no chip/BlueZ.

### Patch unico aprovado para experimento
Fonte exacta SHA `3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17`, janela 30 bytes `0x104f6..0x10513`, bytes antigos e novos em `CODIGO_REFERENCIA/scripts/apply_gocsdk_dualpass.py`. SHA novo esperado `13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db`. A politica dualpass: slot com SPP exato primeiro, pendente 0xff depois, ninguem -> log/uninited. Nao neutralizar ATST19 de forma separada nesta 1.0 sem reproduzir outro bug.

### Execucao
- Rodar gerador de patch offline na copia do binario local; verificar SHA do ORIGINAL, janela, ELF, tamanho e SHA novo. `emulate_104f0.py` recebe original e, em memoria, patch e prova scenarios da funcao com Unicorn.
- Integrar copia patchada ao ext4 e reler. Check `gocsdk` `DT_NEEDED`, permissions, SELinux e boot NWD, sem trocar `com.bt.bc03`, HFP, AVRCP nem UART `/dev/ttyS1`.
- Criar diagnostico `GocIncidentRecorder`: em caso de SPP queda registrar `{role, spp_index, fd_hash, event, obdLastPidAge, a2dp, hfp, tmonotonic, daemonPid}` sem expor MAC; ancorar no BlackBox.
- Criar tambem caminho de fallback se o OBD real fica `connected` mas sem PID: exibir `SPP_STALE`; nao reiniciar GOC enquanto telefone ligado/ligacao ativa; relatorio guiado de reboot ou remedio por instancia quando verificado.

### Testes offline e fisicos
Emulacao original reproduz fecha fd 10 ao cair spp 1; patch preserva fd 10; queda spp 0 fecha fd 10; 2 slots coexistem; pendente antes de exato fecha exato; `spp=0xff` nunca fecha slot vinculado; nao altera fora tabela; callee saved intactos.
No carro: 20 ciclos aleatorios de celular reconectar com OBD lendo, 10 A2DP toggles, 5 chamadas HFP, 5 reboot, 1h OBD continuo, 30min AA. PASS: mesma instacia OBD responde depois de cada ciclo, sem `already connected: 0` persistente e sem processo gocsdk crash. FAIL: restaurar ROM anterior e anexar BlackBox.

### Explicitar limites
Teste Unicorn da funcao isolada nao prova execucao concorrente; patch foi emulado, nao instalado no baseline. O usuario autorizou experimentar mesmo assim. Protocolo XR829/BlueZ independente e investigacao futura, **nao outra pilha operando simultaneamente**.
