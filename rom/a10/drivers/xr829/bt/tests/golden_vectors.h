// SPDX-License-Identifier: GPL-2.0-or-later (deriva em parte do hciattach_xradio.c / BlueZ)
/*
 * Vetores dourados dos pacotes BROM do XR829 (formato do fio, hex).
 *
 * ORIGEM: saida do codigo ORIGINAL do hciattach_xradio.c (Sakura-Pi/Xradio-XR829-Bluetooth,
 * branch bluez-5.54-xradio, commit d7a793ae529de0c27ebd91867636485877c22ef8): macros, estruturas e
 * check_sum16() copiados sem alteracao e os trechos de montagem de com_sync_baudrate(),
 * com_set_pc() e com_stream_write() executados em x86 (little-endian). Sao FATOS sobre o que o
 * hciattach envia; nao provam o que o XR829 aceita. Dados de SEQWR: byte i = (i*7+3) & 0xff.
 */
#ifndef GOLDEN_VECTORS_H
#define GOLDEN_VECTORS_H

#define GV_SETUART_1500000 "42524f4d0400e96f00000005100316e360"
#define GV_SETPC_0         "42524f4d04006052000000051300000000"
#define GV_SETPC_201101    "42524f4d04003f41000000051300201101"
#define GV_SETPC_12345678  "42524f4d0400b3ea000000051312345678"
#define GV_SEQWR_0_16      "42524f4d0400f1300000000b090000000000000010265f"
#define GV_SEQWR_400_1024  "42524f4d0400604f0000000b090000040000000400ffff"
#define GV_SEQWR_1000_7    "42524f4d0400b98f0000000b090000100000000007b79f"
/* ACK de exemplo (flags ACK|CHECK, payload_len 0) cuja soma LE em ordem de host e 0xffff */
#define GV_ACK_OK          "42524f4d06006068" "00000000"

#endif
