/*
 * xr829_fakechip.h -- MODELO do XR829 (BROM + HCI) para testes de bancada e de host.
 *
 * ATENCAO: isto NAO e o chip. E uma simulacao escrita a partir da leitura do hciattach_xradio.c;
 * se o protocolo real diferir, o modelo e o inicializador erram juntos. Serve para exercitar a
 * maquina de estados, os limites de tempo e as falhas, nunca como prova de compatibilidade.
 * Todo resultado vindo daqui deve ser rotulado SIMULADO.
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#ifndef XR829_FAKECHIP_H
#define XR829_FAKECHIP_H

#include <stddef.h>
#include <stdint.h>

#define FC_FW_CAP   (1024u * 1024u)
#define FC_TXQ_CAP  8192u

typedef struct {
	/* ---- injecao de falhas (0 = comportamento normal) ---- */
	unsigned sync_after;        /* so responde "OK" a partir da N-esima tentativa de 0x55 (1 = imediato) */
	int      never_sync;        /* nunca responde ao 0x55 */
	int      bad_ack_csum_at;   /* corrompe o checksum do N-esimo ACK BROM (1-based; 0 = nunca) */
	int      bad_ack_magic_at;  /* corrompe o magic do N-esimo ACK BROM */
	int      chip_err_at;       /* N-esimo ACK BROM vira erro (flag ERROR + codigo) */
	uint8_t  chip_err_code;
	int      reset_silent;      /* nao responde ao HCI_Reset */
	uint8_t  reset_status;      /* status devolvido no Command Complete do HCI_Reset */
	int      wrong_opcode_cc;   /* responde ao HCI_Reset com CC de outro opcode */
	unsigned vendor_noise;      /* N eventos vendor (0xff) antes do Command Complete do HCI_Reset */
	int      check_baud;        /* 1: ignora bytes se o baud do host != baud do chip */
	unsigned min_power_ups;     /* so responde ao sync depois de N subidas de energia (fc_power(1)); 0 = sempre */

	/* ---- observaveis ---- */
	uint8_t *fw;                /* firmware recebido (FC_FW_CAP bytes, alocado por fc_init) */
	uint32_t fw_bytes;          /* total de bytes de dados aceitos */
	uint32_t fw_blocks;
	int      pc_set;
	uint32_t pc;
	uint32_t chip_baud;
	uint32_t host_baud;
	int      hci_mode;
	unsigned hci_resets;
	int      bdaddr_set;
	uint8_t  bdaddr[6];
	unsigned sync_seen;         /* quantos 0x55 chegaram */
	unsigned acks_sent;
	unsigned dropped;           /* bytes descartados por baud divergente */
	unsigned unexpected_cmds;
	int      off;               /* 1 = sem energia (bytes do host descartados, nada a transmitir) */
	unsigned power_ups;         /* subidas de energia (fc_power(c, 1) com o chip desligado) */
	unsigned power_downs;

	/* ---- interno ---- */
	uint8_t  txq[FC_TXQ_CAP];
	size_t   txh, txt;
	uint8_t  cmd[64 + 1024];
	size_t   cmdn;
	uint32_t want;              /* total esperado para o pacote atual */
	int      phase;             /* 0 = cabecalho BROM, 1 = dados SEQWR, 2 = HCI */
	uint32_t seq_addr, seq_len;
	uint16_t seq_dcs;
} fakechip_t;

int  fc_init(fakechip_t *c);            /* 0 = ok (aloca fw) */
void fc_free(fakechip_t *c);
/* Modelo de energia (pino do LDO do BT). on=0: perde TODO o estado de protocolo (fila, fase, baud do chip, HCI,
 * firmware recebido, PC); on=1 a partir de desligado: conta uma subida e volta ao BROM em 115200. Os botoes de falha
 * (never_sync, min_power_ups, ...) e o contador de eventos sao preservados. */
void fc_power(fakechip_t *c, int on);
void fc_set_host_baud(fakechip_t *c, uint32_t baud);
void fc_rx(fakechip_t *c, const uint8_t *d, size_t n);       /* host -> chip */
size_t fc_tx(fakechip_t *c, uint8_t *out, size_t max);        /* chip -> host */
size_t fc_tx_pending(const fakechip_t *c);

#endif
