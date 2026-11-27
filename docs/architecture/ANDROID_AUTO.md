# ANDROID_AUTO — 308 Connect

| Item | Situação | Classe |
|---|---|---|
| Receptor instalado | Headunit Reloaded (`gb.xxy.hr`) | ✅ |
| AA com fio (USB) | caminho recomendado: o HUR decodifica H.264; o T3 tem decoder HW (CedarX) acessível via MediaCodec | 🟡 |
| AA sem fio | requer Wi-Fi 5 GHz + Bluetooth para handshake; XR829 provavelmente só 2,4 GHz | 🟡 inviável/instável |
| CarPlay/HiCar | `sys.nwd.support.*=false` | ✅ desativado |
| Alternativas | OpenAuto (Linux, não Android); AAWireless/Motorola MA1 (adaptador externo que converte sem fio → USB) | 🟡 opção física |

## Integração no 308 Shell
`AutoScreen`: estado do HUR, botão de início e atalhos de Wi-Fi/BT. O 308 OS não reimplementa o protocolo AA (licença Google).

## A verificar na central (NEXT_CONNECTION §4)
Banda do XR829 (`iw list`), resolução que o HUR negocia (800×480 ou 1280×720 com escala), latência de áudio, convivência com a ré.
