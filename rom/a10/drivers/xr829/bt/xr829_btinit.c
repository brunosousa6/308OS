/*
 * xr829_btinit.c -- inicializador de BANCADA do Bluetooth do XRadio XR829 (UART).
 * Ver xr829_btinit.h e docs/research/XR829_BT_INIT.md.
 *
 * Sequencia (fonte: hciattach_xradio.c do Sakura-Pi, XR829; NAO verificada na K2001N):
 *   0x55 -> "OK"/"KO"  |  BROM SETUART (baud rapido)  |  0x55 de novo  |  BROM SEQWR (1 KiB)
 *   BROM SETPC (executa)  |  baud inicial + RTS/CTS  |  HCI_Reset  |  vendor 0xFC18 (baud)
 *   [vendor 0xFC0A (BD_ADDR) + HCI_Reset]
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#include "xr829_btinit.h"

#include <stdarg.h>
#include <stdio.h>
#include <string.h>

#define FW_MIN_LEN   4096u
#define FW_MAX_LEN   (1024u * 1024u)
#define HCI_BUF_LEN  264u          /* 1 (H4) + 2 + 255 + folga */
#define MAX_VENDOR_SKIP 4          /* eventos 0xff tolerados antes do Command Complete esperado */

/* ================================================================= utilitarios */
static void put_be16(uint8_t *p, uint16_t v) { p[0] = (uint8_t)(v >> 8); p[1] = (uint8_t)v; }
static void put_be32(uint8_t *p, uint32_t v)
{
	p[0] = (uint8_t)(v >> 24); p[1] = (uint8_t)(v >> 16); p[2] = (uint8_t)(v >> 8); p[3] = (uint8_t)v;
}
static void put_le16(uint8_t *p, uint16_t v) { p[0] = (uint8_t)v; p[1] = (uint8_t)(v >> 8); }
static void put_le32(uint8_t *p, uint32_t v)
{
	p[0] = (uint8_t)v; p[1] = (uint8_t)(v >> 8); p[2] = (uint8_t)(v >> 16); p[3] = (uint8_t)(v >> 24);
}
static uint16_t get_be16(const uint8_t *p) { return (uint16_t)((p[0] << 8) | p[1]); }
static uint32_t get_be32(const uint8_t *p)
{
	return ((uint32_t)p[0] << 24) | ((uint32_t)p[1] << 16) | ((uint32_t)p[2] << 8) | p[3];
}
static uint16_t get_le16(const uint8_t *p) { return (uint16_t)(p[0] | (p[1] << 8)); }

const char *xr_state_name(xr_state_t s)
{
	switch (s) {
	case XR_S_IDLE: return "IDLE";
	case XR_S_SYNC1: return "SYNC1";
	case XR_S_SETUART: return "SETUART";
	case XR_S_SYNC2: return "SYNC2";
	case XR_S_FW_LOAD: return "FW_LOAD";
	case XR_S_SETPC: return "SETPC";
	case XR_S_HCI_RESET1: return "HCI_RESET1";
	case XR_S_HCI_BAUD: return "HCI_BAUD";
	case XR_S_HCI_BDADDR: return "HCI_BDADDR";
	case XR_S_HCI_RESET2: return "HCI_RESET2";
	case XR_S_DONE: return "DONE";
	case XR_S_FAILED: return "FAILED";
	}
	return "?";
}

const char *xr_err_name(xr_err_t e)
{
	switch (e) {
	case XR_OK: return "OK";
	case XR_E_ARG: return "E_ARG";
	case XR_E_IO: return "E_IO";
	case XR_E_TIMEOUT: return "E_TIMEOUT";
	case XR_E_NO_SYNC: return "E_NO_SYNC";
	case XR_E_BAD_ACK: return "E_BAD_ACK";
	case XR_E_ACK_CSUM: return "E_ACK_CSUM";
	case XR_E_CHIP_ERR: return "E_CHIP_ERR";
	case XR_E_FW_INVALID: return "E_FW_INVALID";
	case XR_E_FW_HASH: return "E_FW_HASH";
	case XR_E_HCI_UNEXP: return "E_HCI_UNEXP";
	case XR_E_HCI_STATUS: return "E_HCI_STATUS";
	case XR_E_HCI_FORMAT: return "E_HCI_FORMAT";
	case XR_E_BUDGET: return "E_BUDGET";
	case XR_E_BDADDR: return "E_BDADDR";
	case XR_E_CANCELLED: return "E_CANCELLED";
	}
	return "?";
}

void xr_config_defaults(xr_config_t *cfg)
{
	memset(cfg, 0, sizeof(*cfg));
	cfg->init_baud = 115200;
	cfg->fast_baud = 1500000;
	cfg->sync_period_ms = 20;
	cfg->sync_max_tries = 150;
	cfg->ack_timeout_ms = 1000;
	cfg->hci_timeout_ms = 4000;
	cfg->total_budget_ms = 60000;
	cfg->chunk = 1024;
	cfg->addr_load = 0;
	cfg->addr_run = 0;
	cfg->hw_flow = 1;
}

/* ================================================================= checksum / pacotes BROM */
uint16_t xr_sum16_le(const uint8_t *p, size_t n)
{
	uint16_t cs = 0;

	while (n > 1) {
		cs = (uint16_t)(cs + (uint16_t)(p[0] | (p[1] << 8)));
		p += 2;
		n -= 2;
	}
	if (n)
		cs = (uint16_t)(cs + p[0]);
	return cs;
}

/*
 * O original calcula o checksum sobre a estrutura em ordem do HOST (little-endian no ARM e
 * no x86) ANTES de converter payload_len/addr/dlen/dcs/lcr/checksum para big-endian no fio.
 * Aqui montamos explicitamente a imagem "host LE" (img), calculamos ~soma e so depois
 * escrevemos o pacote do fio (out) com os campos em big-endian. Independente do host.
 */
static void brom_hdr_image(uint8_t *img, uint32_t payload_len)
{
	img[0] = 'B'; img[1] = 'R'; img[2] = 'O'; img[3] = 'M';
	img[4] = XR_BROM_FLAG_CHECK;
	img[5] = 0;                       /* version:4 | reserved:4 */
	put_le16(img + 6, 0);             /* checksum (preenchido depois) */
	put_le32(img + 8, payload_len);
}

static void brom_finish(const uint8_t *img, size_t total, uint8_t *out)
{
	uint16_t cs = (uint16_t)~xr_sum16_le(img, total);

	memcpy(out, img, total);
	put_be16(out + 6, cs);                          /* checksum no fio: BE */
	put_be32(out + 8, get_le16(img + 8) | ((uint32_t)get_le16(img + 10) << 16));  /* payload_len: BE */
}

int xr_brom_build_setuart(uint8_t *out, size_t cap, uint32_t baud, uint8_t lcr)
{
	uint8_t img[XR_BROM_HDR_LEN + 5];
	uint32_t v = (baud & 0x00ffffffu) | ((uint32_t)lcr << 24);

	if (!out || cap < sizeof(img) || baud == 0 || baud > 0x00ffffffu)
		return XR_E_ARG;
	brom_hdr_image(img, 5);
	img[12] = XR_BROM_CMD_SETUART;
	put_le32(img + 13, v);
	brom_finish(img, sizeof(img), out);
	put_be32(out + 13, v);
	return (int)sizeof(img);
}

int xr_brom_build_setpc(uint8_t *out, size_t cap, uint32_t pc)
{
	uint8_t img[XR_BROM_HDR_LEN + 5];

	if (!out || cap < sizeof(img))
		return XR_E_ARG;
	brom_hdr_image(img, 5);
	img[12] = XR_BROM_CMD_SETPC;
	put_le32(img + 13, pc);
	brom_finish(img, sizeof(img), out);
	put_be32(out + 13, pc);
	return (int)sizeof(img);
}

int xr_brom_build_seqwr(uint8_t *out, size_t cap, uint32_t addr, const uint8_t *data, uint32_t len)
{
	uint8_t img[XR_BROM_HDR_LEN + 11];
	uint16_t dcs;

	if (!out || !data || len == 0 || len > 1024 || cap < sizeof(img))
		return XR_E_ARG;
	dcs = (uint16_t)~xr_sum16_le(data, len);
	brom_hdr_image(img, 11);
	img[12] = XR_BROM_CMD_SEQWR;
	put_le32(img + 13, addr);
	put_le32(img + 17, len);
	put_le16(img + 21, dcs);
	brom_finish(img, sizeof(img), out);
	put_be32(out + 13, addr);
	put_be32(out + 17, len);
	put_be16(out + 21, dcs);
	return (int)sizeof(img);
}

int xr_brom_check_ack(const uint8_t hdr[XR_BROM_HDR_LEN])
{
	uint8_t img[XR_BROM_HDR_LEN];
	uint8_t flags;

	if (memcmp(hdr, "BROM", 4) != 0)
		return XR_E_BAD_ACK;
	flags = hdr[4];
	if (flags & XR_BROM_FLAG_ERROR)
		return XR_E_CHIP_ERR;
	if (!(flags & XR_BROM_FLAG_ACK))
		return XR_E_BAD_ACK;
	if (get_be32(hdr + 8) != 0)
		return XR_E_BAD_ACK;
	if (flags & XR_BROM_FLAG_CHECK) {
		/* converte checksum/payload_len do fio (BE) para a imagem host LE e soma tudo */
		memcpy(img, hdr, sizeof(img));
		put_le16(img + 6, get_be16(hdr + 6));
		put_le32(img + 8, get_be32(hdr + 8));
		if (xr_sum16_le(img, sizeof(img)) != 0xffff)
			return XR_E_ACK_CSUM;
	}
	return XR_OK;
}

/* ================================================================= HCI */
int xr_hci_parse_event(const uint8_t *buf, size_t len, xr_hci_evt_t *out, size_t *consumed)
{
	size_t plen;

	if (!buf || !out || !consumed)
		return XR_E_ARG;
	if (len < 1)
		return 1;
	if (buf[0] != 0x04)               /* so eventos H4 */
		return XR_E_HCI_FORMAT;
	if (len < 3)
		return 1;
	plen = buf[2];
	if (len < 3 + plen)
		return 1;
	memset(out, 0, sizeof(*out));
	out->evt = buf[1];
	out->plen = (uint8_t)plen;
	out->params = buf + 3;
	if (out->evt == 0x0e) {           /* Command Complete: ncmd, opcode(LE16), retorno... */
		if (plen < 3)
			return XR_E_HCI_FORMAT;
		out->ncmd = buf[3];
		out->opcode = get_le16(buf + 4);
		out->status = plen >= 4 ? buf[6] : 0;
	} else if (out->evt == 0x0f) {    /* Command Status: status, ncmd, opcode(LE16) */
		if (plen != 4)
			return XR_E_HCI_FORMAT;
		out->status = buf[3];
		out->ncmd = buf[4];
		out->opcode = get_le16(buf + 5);
	}
	*consumed = 3 + plen;
	return 0;
}

/* ================================================================= firmware / bdaddr / sha256 */
int xr_fw_validate(const uint8_t *fw, size_t len)
{
	size_t i;

	if (!fw || len < FW_MIN_LEN || len > FW_MAX_LEN)
		return XR_E_FW_INVALID;
	/*
	 * Heuristica OBSERVADA em fw_xr829_bt.bin / fw_xr829_bt_sco_hci_uart.bin da NWD e no
	 * fw_xr829_bt.bin do Sakura-Pi: o arquivo comeca com uma tabela de 4 entradas "48 00 xx xx"
	 * (offsets 0, 4, 8, 12). NAO e especificacao do formato; so evita carregar um arquivo
	 * qualquer (ELF, texto, zeros...) no chip.
	 */
	for (i = 0; i < 4; i++)
		if (fw[4 * i] != 0x48 || fw[4 * i + 1] != 0x00)
			return XR_E_FW_INVALID;
	return XR_OK;
}

int xr_bdaddr_valid(const uint8_t a[6])
{
	static const uint8_t zero[6];

	if (!memcmp(a, zero, 6))
		return 0;
	/* LAP reservado 0x9E8B00-0x9E8B3F (mesma regra do hciattach_xradio.c); a[0]=LAP[0] LSB */
	if (a[2] == 0x9e && a[1] == 0x8b && (a[0] & ~0x3f) == 0)
		return 0;
	return 1;
}

#define ROR32(x, n) (((x) >> (n)) | ((x) << (32 - (n))))
static const uint32_t K256[64] = {
	0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
	0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
	0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
	0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
	0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
	0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
	0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
	0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
};

static void sha256_block(uint32_t h[8], const uint8_t *p)
{
	uint32_t w[64], a, b, c, d, e, f, g, hh, t1, t2;
	int i;

	for (i = 0; i < 16; i++)
		w[i] = get_be32(p + 4 * i);
	for (i = 16; i < 64; i++) {
		uint32_t s0 = ROR32(w[i - 15], 7) ^ ROR32(w[i - 15], 18) ^ (w[i - 15] >> 3);
		uint32_t s1 = ROR32(w[i - 2], 17) ^ ROR32(w[i - 2], 19) ^ (w[i - 2] >> 10);

		w[i] = w[i - 16] + s0 + w[i - 7] + s1;
	}
	a = h[0]; b = h[1]; c = h[2]; d = h[3]; e = h[4]; f = h[5]; g = h[6]; hh = h[7];
	for (i = 0; i < 64; i++) {
		t1 = hh + (ROR32(e, 6) ^ ROR32(e, 11) ^ ROR32(e, 25)) + ((e & f) ^ (~e & g)) + K256[i] + w[i];
		t2 = (ROR32(a, 2) ^ ROR32(a, 13) ^ ROR32(a, 22)) + ((a & b) ^ (a & c) ^ (b & c));
		hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
	}
	h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
}

void xr_sha256(const uint8_t *data, size_t len, uint8_t out[32])
{
	uint32_t h[8] = { 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19 };
	uint8_t tail[128];
	size_t full = len / 64, rem = len % 64, tl, i;
	uint64_t bits = (uint64_t)len * 8;

	for (i = 0; i < full; i++)
		sha256_block(h, data + 64 * i);
	memset(tail, 0, sizeof(tail));
	if (rem)
		memcpy(tail, data + 64 * full, rem);
	tail[rem] = 0x80;
	tl = (rem < 56) ? 64 : 128;
	for (i = 0; i < 8; i++)
		tail[tl - 1 - i] = (uint8_t)(bits >> (8 * i));
	sha256_block(h, tail);
	if (tl == 128)
		sha256_block(h, tail + 64);
	for (i = 0; i < 8; i++)
		put_be32(out + 4 * i, h[i]);
}

/* ================================================================= maquina de estados */
typedef struct {
	const xr_io_t *io;
	const xr_config_t *cfg;
	xr_ctx_t *c;
} run_t;

static void rlog(run_t *r, const char *fmt, ...)
{
	char line[200];
	va_list ap;

	if (!r->cfg->log)
		return;
	va_start(ap, fmt);
	vsnprintf(line, sizeof(line), fmt, ap);
	va_end(ap);
	r->cfg->log(r->cfg->log_user, line);
}

static int fail(run_t *r, xr_err_t e)
{
	if (r->c->state != XR_S_FAILED)
		r->c->failed_in = r->c->state;
	r->c->err = e;
	r->c->state = XR_S_FAILED;
	rlog(r, "FALHA em %s: %s", xr_state_name(r->c->failed_in), xr_err_name(e));
	return e;
}

static int is_cancelled(run_t *r)
{
	return r->cfg->cancel && r->cfg->cancel(r->cfg->cancel_user) != 0;
}

static int enter(run_t *r, xr_state_t s)
{
	uint32_t el = r->io->now_ms(r->io->ctx) - r->c->t_start_ms;

	if (is_cancelled(r))
		return fail(r, XR_E_CANCELLED);
	if (el > r->cfg->total_budget_ms)
		return fail(r, XR_E_BUDGET);
	r->c->state = s;
	rlog(r, "[%5u ms] estado %s", (unsigned)el, xr_state_name(s));
	return XR_OK;
}

/* le exatamente n bytes ate timeout_ms no total */
static int rd_exact(run_t *r, uint8_t *buf, size_t n, uint32_t timeout_ms)
{
	uint32_t t0 = r->io->now_ms(r->io->ctx);
	size_t got = 0;

	while (got < n) {
		uint32_t el = r->io->now_ms(r->io->ctx) - t0;
		int k;

		if (is_cancelled(r))
			return XR_E_CANCELLED;
		if (el >= timeout_ms)
			return XR_E_TIMEOUT;
		k = r->io->read(r->io->ctx, buf + got, n - got, timeout_ms - el);
		if (k < 0)
			return XR_E_IO;
		if (k == 0)
			return XR_E_TIMEOUT;     /* contrato: 0 = esperou todo o timeout */
		got += (size_t)k;
	}
	return XR_OK;
}

static int wr(run_t *r, const uint8_t *buf, size_t n)
{
	return r->io->write(r->io->ctx, buf, n) < 0 ? XR_E_IO : XR_OK;
}

/* sincroniza com a BROM: 0x55 a cada sync_period_ms ate receber "OK" ou "KO" */
static int do_sync(run_t *r)
{
	static const uint8_t sync = 0x55;
	uint32_t i;

	for (i = 1; i <= r->cfg->sync_max_tries; i++) {
		uint8_t ack[2] = { 0, 0 };
		int k, got = 0;

		if (is_cancelled(r))
			return fail(r, XR_E_CANCELLED);
		if (r->io->now_ms(r->io->ctx) - r->c->t_start_ms > r->cfg->total_budget_ms)
			return fail(r, XR_E_BUDGET);
		r->c->sync_tries++;
		if (wr(r, &sync, 1))
			return fail(r, XR_E_IO);
		k = r->io->read(r->io->ctx, ack, 2, r->cfg->sync_period_ms);
		if (k < 0)
			return fail(r, XR_E_IO);
		got = k;
		if (got == 1) {
			k = r->io->read(r->io->ctx, ack + 1, 1, r->cfg->sync_period_ms);
			if (k < 0)
				return fail(r, XR_E_IO);
			got += k;
		}
		if (got == 2 && ((ack[0] == 'O' && ack[1] == 'K') || (ack[0] == 'K' && ack[1] == 'O'))) {
			rlog(r, "sync ok apos %u tentativa(s) (%c%c)", (unsigned)i, ack[0], ack[1]);
			return XR_OK;
		}
		if (got > 0)
			r->io->flush_rx(r->io->ctx);   /* lixo/desalinhado: descarta e tenta de novo */
	}
	return fail(r, XR_E_NO_SYNC);
}

/* le o ACK BROM (12 bytes [+1 de erro]) */
static int brom_ack(run_t *r)
{
	uint8_t hdr[XR_BROM_HDR_LEN];
	int e = rd_exact(r, hdr, sizeof(hdr), r->cfg->ack_timeout_ms);

	if (e)
		return fail(r, (xr_err_t)e);
	e = xr_brom_check_ack(hdr);
	if (e == XR_E_CHIP_ERR) {
		uint8_t code = 0;

		if (rd_exact(r, &code, 1, r->cfg->ack_timeout_ms) == XR_OK)
			r->c->chip_err = code;
		r->io->flush_rx(r->io->ctx);
		return fail(r, XR_E_CHIP_ERR);
	}
	if (e) {
		r->io->flush_rx(r->io->ctx);
		return fail(r, (xr_err_t)e);
	}
	return XR_OK;
}

static int brom_cmd(run_t *r, const uint8_t *pkt, size_t n)
{
	r->io->flush_rx(r->io->ctx);
	if (wr(r, pkt, n))
		return fail(r, XR_E_IO);
	return brom_ack(r);
}

/* envia comando HCI e espera o Command Complete do opcode, tolerando poucos eventos vendor */
static int hci_cmd(run_t *r, const uint8_t *cmd, size_t n, uint16_t opcode)
{
	uint8_t buf[HCI_BUF_LEN];
	size_t have = 0;
	unsigned skipped = 0;
	uint32_t t0 = r->io->now_ms(r->io->ctx);

	r->io->flush_rx(r->io->ctx);
	if (wr(r, cmd, n))
		return fail(r, XR_E_IO);
	for (;;) {
		xr_hci_evt_t ev;
		size_t used = 0;
		int p = xr_hci_parse_event(buf, have, &ev, &used);

		if (p < 0)
			return fail(r, XR_E_HCI_FORMAT);
		if (p == 0) {
			if (ev.evt == 0xff && skipped < MAX_VENDOR_SKIP) {
				skipped++;
				memmove(buf, buf + used, have - used);
				have -= used;
				rlog(r, "evento vendor ignorado (%u)", skipped);
				continue;
			}
			if (ev.evt != 0x0e || ev.opcode != opcode) {
				rlog(r, "evento fora de sequencia: evt=0x%02x opcode=0x%04x (esperado CC 0x%04x)",
				     ev.evt, ev.opcode, opcode);
				return fail(r, XR_E_HCI_UNEXP);
			}
			if (ev.plen < 4)
				return fail(r, XR_E_HCI_FORMAT);
			if (ev.status != 0) {
				r->c->hci_status = ev.status;
				return fail(r, XR_E_HCI_STATUS);
			}
			return XR_OK;
		}
		{
			uint32_t el = r->io->now_ms(r->io->ctx) - t0;
			int k;

			if (is_cancelled(r))
				return fail(r, XR_E_CANCELLED);
			if (el >= r->cfg->hci_timeout_ms)
				return fail(r, XR_E_TIMEOUT);
			if (have >= sizeof(buf))
				return fail(r, XR_E_HCI_FORMAT);
			k = r->io->read(r->io->ctx, buf + have, sizeof(buf) - have, r->cfg->hci_timeout_ms - el);
			if (k < 0)
				return fail(r, XR_E_IO);
			if (k == 0)
				return fail(r, XR_E_TIMEOUT);
			have += (size_t)k;
		}
	}
}

int xr_btinit_run(xr_ctx_t *ctx, const xr_io_t *io, const xr_config_t *cfg,
		  const uint8_t *fw, size_t fw_len)
{
	run_t r;
	uint8_t pkt[XR_BROM_HDR_LEN + 11];
	uint8_t hci[13];
	uint8_t digest[32];
	size_t off;
	int n, e;

	if (!ctx || !io || !cfg || !io->write || !io->read || !io->set_baud || !io->set_flow ||
	    !io->flush_rx || !io->sleep_ms || !io->now_ms || !fw)
		return XR_E_ARG;
	memset(ctx, 0, sizeof(*ctx));
	ctx->state = XR_S_IDLE;
	r.io = io; r.cfg = cfg; r.c = ctx;
	if (cfg->chunk == 0 || cfg->chunk > 1024 || cfg->init_baud == 0 || cfg->fast_baud == 0 ||
	    cfg->fast_baud > 0x00ffffffu)
		return fail(&r, XR_E_ARG);
	ctx->t_start_ms = io->now_ms(io->ctx);

	/* ---- pre-condicoes (nada e enviado ao chip antes disto) ---- */
	if (xr_fw_validate(fw, fw_len))
		return fail(&r, XR_E_FW_INVALID);
	if (cfg->fw_sha256) {
		xr_sha256(fw, fw_len, digest);
		if (memcmp(digest, cfg->fw_sha256, 32) != 0)
			return fail(&r, XR_E_FW_HASH);
	}
	if (cfg->bdaddr && !xr_bdaddr_valid(cfg->bdaddr))
		return fail(&r, XR_E_BDADDR);

	/* ---- BROM ---- */
	if (io->set_baud(io->ctx, cfg->init_baud))
		return fail(&r, XR_E_IO);
	if (io->set_flow(io->ctx, 0))
		return fail(&r, XR_E_IO);
	if ((e = enter(&r, XR_S_SYNC1)) || (e = do_sync(&r)))
		return e;

	if ((e = enter(&r, XR_S_SETUART)))
		return e;
	n = xr_brom_build_setuart(pkt, sizeof(pkt), cfg->fast_baud, 3);   /* lcr = 3 (8 bits), como o original */
	if (n < 0 || (e = brom_cmd(&r, pkt, (size_t)n)))
		return n < 0 ? fail(&r, XR_E_ARG) : e;
	if (io->set_baud(io->ctx, cfg->fast_baud))
		return fail(&r, XR_E_IO);
	if ((e = enter(&r, XR_S_SYNC2)) || (e = do_sync(&r)))
		return e;

	if ((e = enter(&r, XR_S_FW_LOAD)))
		return e;
	for (off = 0; off < fw_len; off += cfg->chunk) {
		uint32_t len = (uint32_t)((fw_len - off) < cfg->chunk ? (fw_len - off) : cfg->chunk);

		if (is_cancelled(&r))
			return fail(&r, XR_E_CANCELLED);
		if (io->now_ms(io->ctx) - ctx->t_start_ms > cfg->total_budget_ms)
			return fail(&r, XR_E_BUDGET);
		n = xr_brom_build_seqwr(pkt, sizeof(pkt), cfg->addr_load + (uint32_t)off, fw + off, len);
		if (n < 0)
			return fail(&r, XR_E_ARG);
		if ((e = brom_cmd(&r, pkt, (size_t)n)))      /* ACK do comando */
			return e;
		if (wr(&r, fw + off, len))                   /* dados */
			return fail(&r, XR_E_IO);
		if ((e = brom_ack(&r)))                      /* ACK dos dados */
			return e;
		ctx->blocks_sent++;
	}
	rlog(&r, "firmware enviado: %u bytes em %u bloco(s)", (unsigned)fw_len, (unsigned)ctx->blocks_sent);

	if ((e = enter(&r, XR_S_SETPC)))
		return e;
	n = xr_brom_build_setpc(pkt, sizeof(pkt), cfg->addr_run);
	if (n < 0 || (e = brom_cmd(&r, pkt, (size_t)n)))
		return n < 0 ? fail(&r, XR_E_ARG) : e;

	/* ---- HCI (o firmware sobe em init_baud, como no original) ---- */
	io->sleep_ms(io->ctx, 5);
	if (io->set_baud(io->ctx, cfg->init_baud))
		return fail(&r, XR_E_IO);
	io->sleep_ms(io->ctx, 10);
	if (io->set_flow(io->ctx, cfg->hw_flow))
		return fail(&r, XR_E_IO);
	io->sleep_ms(io->ctx, 10);

	if ((e = enter(&r, XR_S_HCI_RESET1)))
		return e;
	hci[0] = 0x01; hci[1] = 0x03; hci[2] = 0x0c; hci[3] = 0x00;                 /* HCI_Reset */
	if ((e = hci_cmd(&r, hci, 4, 0x0c03)))
		return e;

	if ((e = enter(&r, XR_S_HCI_BAUD)))
		return e;
	hci[0] = 0x01; hci[1] = 0x18; hci[2] = 0xfc; hci[3] = 0x04;                 /* vendor 0xFC18 */
	put_le32(hci + 4, cfg->fast_baud);
	if ((e = hci_cmd(&r, hci, 8, 0xfc18)))
		return e;
	if (io->set_baud(io->ctx, cfg->fast_baud))
		return fail(&r, XR_E_IO);
	io->sleep_ms(io->ctx, 100);

	if (cfg->bdaddr) {
		if ((e = enter(&r, XR_S_HCI_BDADDR)))
			return e;
		hci[0] = 0x01; hci[1] = 0x0a; hci[2] = 0xfc; hci[3] = 0x09;             /* vendor 0xFC0A */
		hci[4] = 0x02; hci[5] = 0x00; hci[6] = 0x06;                            /* bytes do original (semantica nao verificada) */
		memcpy(hci + 7, cfg->bdaddr, 6);
		if ((e = hci_cmd(&r, hci, 13, 0xfc0a)))
			return e;
		if ((e = enter(&r, XR_S_HCI_RESET2)))
			return e;
		hci[0] = 0x01; hci[1] = 0x03; hci[2] = 0x0c; hci[3] = 0x00;
		if ((e = hci_cmd(&r, hci, 4, 0x0c03)))
			return e;
	}
	ctx->state = XR_S_DONE;
	rlog(&r, "concluido em %u ms", (unsigned)(io->now_ms(io->ctx) - ctx->t_start_ms));
	return XR_OK;
}
