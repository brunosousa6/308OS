/* xr829_fakechip.c -- ver xr829_fakechip.h. MODELO, nao o chip. SPDX-License-Identifier: GPL-2.0-or-later */
#include "xr829_fakechip.h"

#include <stdlib.h>
#include <string.h>

#define BROM_HDR 12

static void txq_put(fakechip_t *c, const uint8_t *d, size_t n)
{
	size_t i;

	for (i = 0; i < n && c->txt < FC_TXQ_CAP; i++)
		c->txq[c->txt++] = d[i];
}

static uint16_t sum_le(const uint8_t *p, size_t n)
{
	uint16_t s = 0;

	for (; n > 1; n -= 2, p += 2)
		s = (uint16_t)(s + (p[0] | (p[1] << 8)));
	if (n)
		s = (uint16_t)(s + p[0]);
	return s;
}

/* ACK BROM: flags ACK|CHECK, payload_len 0, checksum = ~soma(imagem LE do cabecalho) */
static void send_ack(fakechip_t *c, uint8_t err_code)
{
	uint8_t h[BROM_HDR] = { 'B', 'R', 'O', 'M', 0x06, 0, 0, 0, 0, 0, 0, 0 };
	uint16_t cs;

	c->acks_sent++;
	if (c->chip_err_at && (int)c->acks_sent == c->chip_err_at)
		err_code = c->chip_err_code ? c->chip_err_code : 3;
	if (err_code) {
		h[4] = 0x01;                       /* ERROR */
	}
	cs = (uint16_t)~sum_le(h, BROM_HDR);   /* campo checksum ainda zero, como no original */
	h[6] = (uint8_t)(cs >> 8);             /* BE no fio */
	h[7] = (uint8_t)cs;
	if (c->bad_ack_csum_at && (int)c->acks_sent == c->bad_ack_csum_at)
		h[7] ^= 0x5a;
	if (c->bad_ack_magic_at && (int)c->acks_sent == c->bad_ack_magic_at)
		h[0] = 'X';
	txq_put(c, h, BROM_HDR);
	if (err_code)
		txq_put(c, &err_code, 1);
}

static void send_cc(fakechip_t *c, uint16_t opcode, uint8_t status, int ok_opcode)
{
	uint8_t e[7] = { 0x04, 0x0e, 0x04, 0x01, (uint8_t)opcode, (uint8_t)(opcode >> 8), status };

	(void)ok_opcode;
	txq_put(c, e, sizeof(e));
}

int fc_init(fakechip_t *c)
{
	uint8_t *fw;

	memset(c, 0, sizeof(*c));
	fw = calloc(1, FC_FW_CAP);
	if (!fw)
		return -1;
	c->fw = fw;
	c->chip_baud = 115200;
	c->host_baud = 115200;
	c->sync_after = 1;
	return 0;
}

void fc_free(fakechip_t *c)
{
	free(c->fw);
	c->fw = NULL;
}

void fc_set_host_baud(fakechip_t *c, uint32_t baud) { c->host_baud = baud; }

void fc_power(fakechip_t *c, int on)
{
	if (!on) {
		if (!c->off)
			c->power_downs++;
		c->off = 1;
	} else if (c->off) {
		c->off = 0;
		c->power_ups++;
	} else {
		return;                                /* ja ligado: nada muda */
	}
	/* perde o estado de protocolo; preserva botoes de falha e contadores */
	c->txh = c->txt = 0;
	c->cmdn = 0;
	c->want = 0;
	c->phase = 0;
	c->seq_addr = c->seq_len = 0;
	c->seq_dcs = 0;
	c->pc_set = 0;
	c->pc = 0;
	c->fw_bytes = 0;
	c->fw_blocks = 0;
	c->chip_baud = 115200;
	c->hci_mode = 0;
	c->sync_seen = 0;
}

size_t fc_tx_pending(const fakechip_t *c) { return c->txt - c->txh; }

size_t fc_tx(fakechip_t *c, uint8_t *out, size_t max)
{
	size_t n = c->txt - c->txh;

	if (n > max)
		n = max;
	memcpy(out, c->txq + c->txh, n);
	c->txh += n;
	if (c->txh == c->txt)
		c->txh = c->txt = 0;
	return n;
}

static uint32_t be32(const uint8_t *p) { return ((uint32_t)p[0] << 24) | (p[1] << 16) | (p[2] << 8) | p[3]; }

/* verifica o checksum do comando como o chip faria: reconstroi a imagem "host LE" */
static int brom_cmd_checksum_ok(const uint8_t *p, size_t total)
{
	uint8_t img[BROM_HDR + 16];
	uint8_t cmdid = p[BROM_HDR];

	if (total > sizeof(img))
		return 0;
	memcpy(img, p, total);
	/* checksum e payload_len: BE -> LE */
	img[6] = p[7]; img[7] = p[6];
	img[8] = p[11]; img[9] = p[10]; img[10] = p[9]; img[11] = p[8];
	if (cmdid == 0x10 || cmdid == 0x13) {          /* SETUART/SETPC: u32 BE -> LE */
		img[13] = p[16]; img[14] = p[15]; img[15] = p[14]; img[16] = p[13];
	} else if (cmdid == 0x09) {                    /* SEQWR: addr, dlen (u32), dcs (u16) */
		img[13] = p[16]; img[14] = p[15]; img[15] = p[14]; img[16] = p[13];
		img[17] = p[20]; img[18] = p[19]; img[19] = p[18]; img[20] = p[17];
		img[21] = p[22]; img[22] = p[21];
	}
	return sum_le(img, total) == 0xffff;
}

static void brom_byte(fakechip_t *c, uint8_t b);

static void handle_brom_cmd(fakechip_t *c)
{
	uint8_t id = c->cmd[BROM_HDR];

	if (!brom_cmd_checksum_ok(c->cmd, c->cmdn)) {
		send_ack(c, 3);                        /* MB_ERR_CHECKSUM */
		return;
	}
	switch (id) {
	case 0x10:                                     /* SETUART */
		send_ack(c, 0);
		c->chip_baud = be32(c->cmd + 13) & 0x00ffffffu;
		break;
	case 0x09:                                     /* SEQWR: ack do comando, depois dados */
		c->seq_addr = be32(c->cmd + 13);
		c->seq_len = be32(c->cmd + 17);
		c->seq_dcs = (uint16_t)((c->cmd[21] << 8) | c->cmd[22]);
		if (c->seq_len == 0 || c->seq_len > 1024 || c->seq_addr + c->seq_len > FC_FW_CAP) {
			send_ack(c, 4);                /* MB_ERR_INVALID */
			break;
		}
		send_ack(c, 0);
		c->phase = 1;
		c->cmdn = 0;
		c->want = c->seq_len;
		return;
	case 0x13:                                     /* SETPC */
		send_ack(c, 0);
		c->pc = be32(c->cmd + 13);
		c->pc_set = 1;
		c->hci_mode = 1;
		c->chip_baud = 115200;                 /* o firmware sobe na velocidade inicial (hciattach) */
		c->phase = 2;
		c->cmdn = 0;
		c->want = 0;
		return;
	default:
		c->unexpected_cmds++;
		send_ack(c, 1);                        /* MB_ERR_UNKNOWNCMD */
		break;
	}
	c->phase = 0;
	c->cmdn = 0;
	c->want = 0;
}

static void handle_hci(fakechip_t *c)
{
	uint16_t op = (uint16_t)(c->cmd[1] | (c->cmd[2] << 8));
	uint8_t plen = c->cmd[3];

	switch (op) {
	case 0x0c03:                                   /* HCI_Reset */
		c->hci_resets++;
		if (c->reset_silent)
			break;
		{
			unsigned i;

			for (i = 0; i < c->vendor_noise; i++) {
				static const uint8_t v[] = { 0x04, 0xff, 0x02, 0x01, 0x00 };

				txq_put(c, v, sizeof(v));
			}
		}
		send_cc(c, c->wrong_opcode_cc ? 0x1001 : 0x0c03, c->reset_status, 0);
		break;
	case 0xfc18:                                   /* vendor: baud */
		if (plen == 4) {
			uint32_t nb = (uint32_t)(c->cmd[4] | (c->cmd[5] << 8) | (c->cmd[6] << 16) | ((uint32_t)c->cmd[7] << 24));

			send_cc(c, op, 0, 1);
			c->chip_baud = nb;
		} else {
			send_cc(c, op, 0x12, 1);
		}
		break;
	case 0xfc0a:                                   /* vendor: BD_ADDR (02 00 06 + 6 bytes) */
		if (plen == 9 && c->cmd[4] == 0x02 && c->cmd[5] == 0x00 && c->cmd[6] == 0x06) {
			memcpy(c->bdaddr, c->cmd + 7, 6);
			c->bdaddr_set = 1;
			send_cc(c, op, 0, 1);
		} else {
			send_cc(c, op, 0x12, 1);
		}
		break;
	default:
		c->unexpected_cmds++;
		send_cc(c, op, 0x01, 0);
		break;
	}
}

static void brom_byte(fakechip_t *c, uint8_t b)
{
	if (c->phase == 1) {                           /* dados do SEQWR */
		c->cmd[c->cmdn++] = b;
		if (c->cmdn == c->want) {
			if ((uint16_t)~sum_le(c->cmd, c->cmdn) != c->seq_dcs) {
				send_ack(c, 3);
			} else {
				memcpy(c->fw + c->seq_addr, c->cmd, c->cmdn);
				c->fw_bytes += c->seq_len;
				c->fw_blocks++;
				send_ack(c, 0);
			}
			c->phase = 0;
			c->cmdn = 0;
			c->want = 0;
		}
		return;
	}
	if (c->phase == 2) {                           /* HCI H4 comando */
		if (c->cmdn == 0 && b != 0x01) {
			c->unexpected_cmds++;
			return;
		}
		c->cmd[c->cmdn++] = b;
		if (c->cmdn == 4)
			c->want = 4u + c->cmd[3];
		if (c->cmdn > 4 && c->cmdn == c->want) {
			handle_hci(c);
			c->cmdn = 0;
			c->want = 0;
		} else if (c->cmdn == 4 && c->want == 4) {
			handle_hci(c);
			c->cmdn = 0;
			c->want = 0;
		}
		return;
	}
	/* fase 0: 0x55 (sync) ou cabecalho BROM */
	if (c->cmdn == 0 && b == 0x55) {
		c->sync_seen++;
		if (!c->never_sync && c->sync_seen >= c->sync_after && c->power_ups >= c->min_power_ups)
			txq_put(c, (const uint8_t *)"OK", 2);
		return;
	}
	c->cmd[c->cmdn++] = b;
	if (c->cmdn == 4 && memcmp(c->cmd, "BROM", 4) != 0) {
		c->cmdn = 0;                           /* lixo: descarta */
		return;
	}
	if (c->cmdn == BROM_HDR)
		c->want = BROM_HDR + be32(c->cmd + 8);
	if (c->cmdn > BROM_HDR && c->cmdn == c->want)
		handle_brom_cmd(c);
}

void fc_rx(fakechip_t *c, const uint8_t *d, size_t n)
{
	size_t i;

	if (c->off) {
		c->dropped += (unsigned)n;
		return;
	}
	if (c->check_baud && c->host_baud != c->chip_baud) {
		c->dropped += (unsigned)n;
		return;
	}
	for (i = 0; i < n; i++) {
		if (c->phase == 2 && c->cmdn == 0 && !c->hci_mode)
			c->phase = 0;
		brom_byte(c, d[i]);
	}
}
