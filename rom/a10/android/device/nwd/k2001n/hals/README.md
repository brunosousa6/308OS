# HALs do K2001N (esqueleto)
| HAL | Implementacao | Estado |
|---|---|---|
| graphics | drm_hwcomposer + minigbm (Lima/Mesa) | nao verificado |
| audio | tinyalsa (audio.primary.k2001n) | nao verificado |
| bluetooth | HCI H4 -> XR829 via ttyS1 (btinit, ver XR829_BT_BLUEZ.md) | provavel |
| wifi | XR829 (xradio, fora da arvore) + wpa_supplicant | nao verificado |
| lights | backlight sysfs | nao verificado |
| health | health@2.0 padrao | nao verificado |
| sensors | vazio (sem HAL) | n/a |
| vehicle | STUB somente leitura | TODO |
TODO(pesquisa): vehicle HAL stub. NAO inventar o protocolo do MCU/CAN NWD (UART ttyS3/ttyS4); ver docs/firmware/NWD_DEPENDENCY_GRAPH.md e K2001N_HARDWARE_MATRIX.md. Retornar sempre UNAVAILABLE ate haver captura confirmada.
