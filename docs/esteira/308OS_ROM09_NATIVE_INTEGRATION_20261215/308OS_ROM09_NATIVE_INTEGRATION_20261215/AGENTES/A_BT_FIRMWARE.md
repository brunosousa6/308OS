# Agente A — Bluetooth firmware (Sonnet / esforco alto)

Investigar o defeito `SPP1 disconnect fecha socket SPP0` no binario `gocsdk_xr829` exato da base NWD S212101. Referencias: `03_BLUETOOTH_CORRECAO.md`, `OBD_SPP_CELULAR_20261215.md`, `NWD_BT_SPP_OBD.md`, `XR829_BT_INIT.md`.

Entregar 1) mapa ARM32 de funcoes e estruturas de instancia/fd, 2) provas/contraexemplos, 3) harness de falha reproducivel com dois SPP, 4) patch testado **apenas offline** se for seguro, 5) limites e plano de rollback. Sem acessar UART real e sem transformar `AT#VH` em comando geral. Declarar PROVAVEL se nao puder confirmar o mecanismo. Nao alterar ROM builder, UI ou CAN. Commit com tests.
