/*
 * test_btinit.c -- testes de host (x86/ARM) do inicializador de BT do XR829.
 *
 * TUDO AQUI E SIMULADO: o "chip" e o modelo xr829_fakechip (nao o XR829), o relogio dos testes
 * "mock" e virtual e o PTY liga o mesmo modelo a um descritor real. Nada fala com hardware.
 * Os vetores dourados (golden_vectors.h) vieram da aritmetica VERBATIM do hciattach_xradio.c
 * original, compilada em x86 (ver docs/research/XR829_BT_INIT.md §5).
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#define _GNU_SOURCE
#include "../xr829_btinit.h"
#include "../xr829_fakechip.h"
#include "../xr829_fdio.h"
#include "golden_vectors.h"

#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int g_fail, g_pass;
#define CHECK(cond) do { if (cond) g_pass++; else { g_fail++; fprintf(stderr, "FALHOU %s:%d: %s\n", __FILE__, __LINE__, #cond); } } while (0)
#define CHECK_EQ(a, b) do { long long _a = (long long)(a), _b = (long long)(b); \
	if (_a == _b) g_pass++; else { g_fail++; fprintf(stderr, "FALHOU %s:%d: %s (%lld) != %s (%lld)\n", __FILE__, __LINE__, #a, _a, #b, _b); } } while (0)

/* ------------------------------------------------------------------ mock io (relogio virtual) */
typedef struct {
	fakechip_t *chip;
	uint32_t now;
	uint32_t baud;
	int flow;
	unsigned delivered;
	long cut_after;            /* >=0: depois de N bytes entregues, descarta o resto do chip */
	unsigned baud_changes;
	unsigned flushes;
	size_t max_read;           /* >0: entrega no maximo N bytes por leitura (fragmentacao) */
	int fail_baud_call;        /* >0: a N-esima chamada de set_baud falha (-1) */
	uint32_t baud_skew;        /* soma ao baud que o host aplica de fato (host != chip) */
} mock_t;

static int m_write(void *c, const uint8_t *b, size_t n) { mock_t *m = c; fc_rx(m->chip, b, n); return 0; }
static int m_read(void *c, uint8_t *b, size_t max, uint32_t to)
{
	mock_t *m = c;
	size_t n;

	if (m->cut_after >= 0 && m->delivered >= (unsigned long)m->cut_after) {
		uint8_t sink[256];

		while (fc_tx_pending(m->chip))
			fc_tx(m->chip, sink, sizeof(sink));
	}
	if (!fc_tx_pending(m->chip)) {
		m->now += to;                       /* contrato: 0 = esperou todo o timeout */
		return 0;
	}
	if (m->cut_after >= 0 && max > (size_t)m->cut_after - m->delivered)
		max = (size_t)m->cut_after - m->delivered;
	if (m->max_read && max > m->max_read)
		max = m->max_read;
	n = fc_tx(m->chip, b, max);
	m->delivered += (unsigned)n;
	return (int)n;
}
static int m_baud(void *c, uint32_t b)
{
	mock_t *m = c;

	m->baud_changes++;
	if (m->fail_baud_call > 0 && m->baud_changes == (unsigned)m->fail_baud_call)
		return -1;
	m->baud = b + m->baud_skew;
	fc_set_host_baud(m->chip, b + m->baud_skew);
	return 0;
}
static int m_flow(void *c, int on) { mock_t *m = c; m->flow = on; return 0; }
static void m_flush(void *c) { mock_t *m = c; uint8_t s[256]; m->flushes++; while (fc_tx_pending(m->chip)) fc_tx(m->chip, s, sizeof(s)); }
static void m_sleep(void *c, uint32_t ms) { ((mock_t *)c)->now += ms; }
static uint32_t m_now(void *c) { return ((mock_t *)c)->now; }

static void mock_io(mock_t *m, xr_io_t *io)
{
	io->ctx = m; io->write = m_write; io->read = m_read; io->set_baud = m_baud;
	io->set_flow = m_flow; io->flush_rx = m_flush; io->sleep_ms = m_sleep; io->now_ms = m_now;
}

static uint8_t *make_fw(size_t n)            /* firmware SINTETICO que passa na heuristica de forma */
{
	uint8_t *f = malloc(n);
	size_t i;

	for (i = 0; i < n; i++)
		f[i] = (uint8_t)(i * 13 + 5);
	for (i = 0; i < 4; i++) { f[4 * i] = 0x48; f[4 * i + 1] = 0x00; }
	return f;
}

typedef struct { fakechip_t chip; mock_t m; xr_io_t io; xr_config_t cfg; xr_ctx_t ctx; } rig_t;
static void rig_init(rig_t *r)
{
	memset(r, 0, sizeof(*r));
	fc_init(&r->chip);
	r->chip.check_baud = 1;
	r->m.chip = &r->chip;
	r->m.cut_after = -1;
	r->m.baud = 115200;
	mock_io(&r->m, &r->io);
	xr_config_defaults(&r->cfg);
}

/* ------------------------------------------------------------------ 1. vetores dourados */
static uint8_t hexv(const char *s, uint8_t *out, size_t cap)
{
	size_t n = strlen(s) / 2, i;

	for (i = 0; i < n && i < cap; i++) {
		unsigned v;
		sscanf(s + 2 * i, "%2x", &v);
		out[i] = (uint8_t)v;
	}
	return (uint8_t)n;
}

static void test_golden(void)
{
	uint8_t exp[64], got[64], data[1024];
	unsigned i;
	int n;

	n = xr_brom_build_setuart(got, sizeof(got), 1500000, 3);
	CHECK_EQ(n, hexv(GV_SETUART_1500000, exp, sizeof(exp)));
	CHECK(memcmp(got, exp, (size_t)n) == 0);

	n = xr_brom_build_setpc(got, sizeof(got), 0x0);
	CHECK_EQ(n, hexv(GV_SETPC_0, exp, sizeof(exp)));
	CHECK(memcmp(got, exp, (size_t)n) == 0);
	n = xr_brom_build_setpc(got, sizeof(got), 0x201101);
	hexv(GV_SETPC_201101, exp, sizeof(exp));
	CHECK(memcmp(got, exp, (size_t)n) == 0);
	n = xr_brom_build_setpc(got, sizeof(got), 0x12345678);
	hexv(GV_SETPC_12345678, exp, sizeof(exp));
	CHECK(memcmp(got, exp, (size_t)n) == 0);

	for (i = 0; i < 1024; i++)
		data[i] = (uint8_t)((i * 7 + 3) & 0xff);
	n = xr_brom_build_seqwr(got, sizeof(got), 0, data, 16);
	CHECK_EQ(n, hexv(GV_SEQWR_0_16, exp, sizeof(exp)));
	CHECK(memcmp(got, exp, (size_t)n) == 0);
	n = xr_brom_build_seqwr(got, sizeof(got), 0x400, data, 1024);
	hexv(GV_SEQWR_400_1024, exp, sizeof(exp));
	CHECK(memcmp(got, exp, (size_t)n) == 0);
	n = xr_brom_build_seqwr(got, sizeof(got), 0x1000, data, 7);
	hexv(GV_SEQWR_1000_7, exp, sizeof(exp));
	CHECK(memcmp(got, exp, (size_t)n) == 0);

	hexv(GV_ACK_OK, exp, sizeof(exp));
	CHECK_EQ(xr_brom_check_ack(exp), XR_OK);
	exp[7] ^= 1;                                         /* checksum corrompido */
	CHECK_EQ(xr_brom_check_ack(exp), XR_E_ACK_CSUM);
	hexv(GV_ACK_OK, exp, sizeof(exp));
	exp[0] = 'X';
	CHECK_EQ(xr_brom_check_ack(exp), XR_E_BAD_ACK);
	hexv(GV_ACK_OK, exp, sizeof(exp));
	exp[11] = 1;                                         /* payload_len != 0 */
	CHECK_EQ(xr_brom_check_ack(exp), XR_E_BAD_ACK);
	hexv(GV_ACK_OK, exp, sizeof(exp));
	exp[4] = 0x01;                                       /* flag ERROR */
	CHECK_EQ(xr_brom_check_ack(exp), XR_E_CHIP_ERR);
	hexv(GV_ACK_OK, exp, sizeof(exp));
	exp[4] = 0x04;                                       /* sem flag ACK */
	CHECK_EQ(xr_brom_check_ack(exp), XR_E_BAD_ACK);

	/* limites dos builders */
	CHECK_EQ(xr_brom_build_seqwr(got, sizeof(got), 0, data, 0), XR_E_ARG);
	CHECK_EQ(xr_brom_build_seqwr(got, sizeof(got), 0, data, 1025), XR_E_ARG);
	CHECK_EQ(xr_brom_build_setuart(got, 10, 1500000, 3), XR_E_ARG);
	CHECK_EQ(xr_brom_build_setuart(got, sizeof(got), 0x2000000, 3), XR_E_ARG);
}

static void test_primitives(void)
{
	uint8_t d[32], s[32], big[1000];
	static const uint8_t exp_abc[32] = {
		0xba, 0x78, 0x16, 0xbf, 0x8f, 0x01, 0xcf, 0xea, 0x41, 0x41, 0x40, 0xde, 0x5d, 0xae, 0x22, 0x23,
		0xb0, 0x03, 0x61, 0xa3, 0x96, 0x17, 0x7a, 0x9c, 0xb4, 0x10, 0xff, 0x61, 0xf2, 0x00, 0x15, 0xad };
	static const uint8_t exp_empty[32] = {
		0xe3, 0xb0, 0xc4, 0x42, 0x98, 0xfc, 0x1c, 0x14, 0x9a, 0xfb, 0xf4, 0xc8, 0x99, 0x6f, 0xb9, 0x24,
		0x27, 0xae, 0x41, 0xe4, 0x64, 0x9b, 0x93, 0x4c, 0xa4, 0x95, 0x99, 0x1b, 0x78, 0x52, 0xb8, 0x55 };
	static const uint8_t exp_two[32] = {              /* "abcdbcde...nopq" (448 bits, 2 blocos) */
		0x24, 0x8d, 0x6a, 0x61, 0xd2, 0x06, 0x38, 0xb8, 0xe5, 0xc0, 0x26, 0x93, 0x0c, 0x3e, 0x60, 0x39,
		0xa3, 0x3c, 0xe4, 0x59, 0x64, 0xff, 0x21, 0x67, 0xf6, 0xec, 0xed, 0xd4, 0x19, 0xdb, 0x06, 0xc1 };
	const char *two = "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq";
	size_t i;

	xr_sha256((const uint8_t *)"abc", 3, d);
	CHECK(memcmp(d, exp_abc, 32) == 0);
	xr_sha256((const uint8_t *)"", 0, d);
	CHECK(memcmp(d, exp_empty, 32) == 0);
	xr_sha256((const uint8_t *)two, strlen(two), d);
	CHECK(memcmp(d, exp_two, 32) == 0);
	for (i = 0; i < sizeof(big); i++)
		big[i] = (uint8_t)i;
	xr_sha256(big, sizeof(big), s);                   /* so garante determinismo e sensibilidade */
	big[500] ^= 1;
	xr_sha256(big, sizeof(big), d);
	CHECK(memcmp(d, s, 32) != 0);

	{ const uint8_t a[] = { 0x01, 0x02, 0x03 }; CHECK_EQ(xr_sum16_le(a, 3), 0x0201 + 0x03); }
	{ const uint8_t a[] = { 0xff, 0xff, 0x02, 0x00 }; CHECK_EQ(xr_sum16_le(a, 4), 0x0001); }  /* wrap mod 2^16 */

	{ const uint8_t ok[6] = { 1, 2, 3, 4, 5, 6 }, z[6] = { 0 };
	  const uint8_t res[6] = { 0x10, 0x8b, 0x9e, 0x11, 0x22, 0x33 };    /* LAP 9E8B10: reservado */
	  const uint8_t edge[6] = { 0x40, 0x8b, 0x9e, 0x11, 0x22, 0x33 };   /* LAP 9E8B40: fora da faixa */
	  CHECK(xr_bdaddr_valid(ok)); CHECK(!xr_bdaddr_valid(z)); CHECK(!xr_bdaddr_valid(res)); CHECK(xr_bdaddr_valid(edge)); }
}

static void test_hci_parser(void)
{
	xr_hci_evt_t ev;
	size_t used = 0;
	const uint8_t cc[] = { 0x04, 0x0e, 0x04, 0x01, 0x03, 0x0c, 0x00 };
	const uint8_t cs[] = { 0x04, 0x0f, 0x04, 0x00, 0x01, 0x03, 0x0c };

	CHECK_EQ(xr_hci_parse_event(cc, sizeof(cc), &ev, &used), 0);
	CHECK_EQ(used, 7); CHECK_EQ(ev.evt, 0x0e); CHECK_EQ(ev.opcode, 0x0c03); CHECK_EQ(ev.status, 0); CHECK_EQ(ev.ncmd, 1);
	CHECK_EQ(xr_hci_parse_event(cc, 0, &ev, &used), 1);
	CHECK_EQ(xr_hci_parse_event(cc, 2, &ev, &used), 1);
	CHECK_EQ(xr_hci_parse_event(cc, 6, &ev, &used), 1);               /* falta 1 byte */
	{ uint8_t bad[] = { 0x02, 0x0e, 0x04, 0x01, 0x03, 0x0c, 0x00 };   /* ACL, nao evento */
	  CHECK_EQ(xr_hci_parse_event(bad, sizeof(bad), &ev, &used), XR_E_HCI_FORMAT); }
	{ uint8_t shortcc[] = { 0x04, 0x0e, 0x02, 0x01, 0x03 };          /* CC curto demais */
	  CHECK_EQ(xr_hci_parse_event(shortcc, sizeof(shortcc), &ev, &used), XR_E_HCI_FORMAT); }
	CHECK_EQ(xr_hci_parse_event(cs, sizeof(cs), &ev, &used), 0);
	CHECK_EQ(ev.evt, 0x0f); CHECK_EQ(ev.opcode, 0x0c03);
	{ uint8_t st[] = { 0x04, 0x0f, 0x03, 0x00, 0x01, 0x03 };         /* Command Status com tamanho errado */
	  CHECK_EQ(xr_hci_parse_event(st, sizeof(st), &ev, &used), XR_E_HCI_FORMAT); }
	{ uint8_t two[] = { 0x04, 0xff, 0x01, 0x07, 0x04, 0x0e, 0x04, 0x01, 0x03, 0x0c, 0x00 };   /* dois eventos colados */
	  CHECK_EQ(xr_hci_parse_event(two, sizeof(two), &ev, &used), 0); CHECK_EQ(used, 4); CHECK_EQ(ev.evt, 0xff);
	  CHECK_EQ(xr_hci_parse_event(two + used, sizeof(two) - used, &ev, &used), 0); CHECK_EQ(ev.evt, 0x0e); }
}

static void test_fw_validate(void)
{
	uint8_t *f = make_fw(8192);
	uint8_t elf[8192];

	CHECK_EQ(xr_fw_validate(f, 8192), XR_OK);
	CHECK_EQ(xr_fw_validate(f, 100), XR_E_FW_INVALID);                  /* pequeno demais */
	CHECK_EQ(xr_fw_validate(f, 2 * 1024 * 1024), XR_E_FW_INVALID);      /* grande demais */
	CHECK_EQ(xr_fw_validate(NULL, 8192), XR_E_FW_INVALID);
	f[8] = 0x49;
	CHECK_EQ(xr_fw_validate(f, 8192), XR_E_FW_INVALID);                 /* tabela de vetores errada */
	memset(elf, 0, sizeof(elf));
	memcpy(elf, "\x7f" "ELF", 4);
	CHECK_EQ(xr_fw_validate(elf, sizeof(elf)), XR_E_FW_INVALID);
	memset(elf, 'A', sizeof(elf));
	CHECK_EQ(xr_fw_validate(elf, sizeof(elf)), XR_E_FW_INVALID);        /* texto */
	free(f);
}

/* ------------------------------------------------------------------ 2. sequencia completa (mock) */
static void test_happy_path(void)
{
	rig_t r;
	uint8_t *fw = make_fw(5000);                       /* 5 blocos: 4 x 1024 + 904 */
	int rc;

	rig_init(&r);
	rc = xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000);
	CHECK_EQ(rc, XR_OK);
	CHECK_EQ(r.ctx.state, XR_S_DONE);
	CHECK_EQ(r.chip.fw_bytes, 5000);
	CHECK_EQ(r.chip.fw_blocks, 5);
	CHECK(memcmp(r.chip.fw, fw, 5000) == 0);             /* firmware chegou intacto, no endereco 0 */
	CHECK(r.chip.pc_set); CHECK_EQ(r.chip.pc, 0);
	CHECK_EQ(r.chip.hci_resets, 1);
	CHECK(!r.chip.bdaddr_set);                           /* sem --bdaddr: nada de 0xFC0A */
	CHECK_EQ(r.chip.dropped, 0);                         /* nenhum byte perdido por baud errado */
	CHECK_EQ(r.chip.chip_baud, 1500000);
	CHECK_EQ(r.m.baud, 1500000);
	CHECK_EQ(r.m.flow, 1);
	CHECK_EQ(r.ctx.sync_tries, 2);                       /* uma por fase de sync */
	CHECK(r.ctx.blocks_sent == 5);
	CHECK(r.m.now < 1000);                               /* relogio virtual: rapido */
	free(fw);
	fc_free(&r.chip);
}

static void test_bdaddr_path(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);
	const uint8_t bd[6] = { 0x11, 0x22, 0x33, 0x44, 0x55, 0x66 };

	rig_init(&r);
	r.cfg.bdaddr = bd;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_OK);
	CHECK(r.chip.bdaddr_set);
	CHECK(memcmp(r.chip.bdaddr, bd, 6) == 0);
	CHECK_EQ(r.chip.hci_resets, 2);                      /* reset antes e depois do BD_ADDR */
	free(fw);
	fc_free(&r.chip);

	rig_init(&r);                                        /* BD_ADDR reservado: recusado sem enviar nada */
	{ const uint8_t res[6] = { 0x10, 0x8b, 0x9e, 1, 2, 3 }; r.cfg.bdaddr = res;
	  fw = make_fw(4096);
	  CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_BDADDR);
	  CHECK_EQ(r.chip.sync_seen, 0); }
	free(fw);
	fc_free(&r.chip);
}

/* ------------------------------------------------------------------ 3. firmware errado, hash */
static void test_wrong_file(void)
{
	rig_t r;
	uint8_t elf[8192];
	uint8_t *fw;
	uint8_t sha[32];

	rig_init(&r);
	memset(elf, 0, sizeof(elf));
	memcpy(elf, "\x7f" "ELF", 4);
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, elf, sizeof(elf)), XR_E_FW_INVALID);
	CHECK_EQ(r.ctx.state, XR_S_FAILED);
	CHECK_EQ(r.chip.sync_seen, 0);                       /* nada foi transmitido ao chip */
	CHECK_EQ(r.m.baud_changes, 0);
	fc_free(&r.chip);

	rig_init(&r);                                        /* hash fixado: confere */
	fw = make_fw(4096);
	xr_sha256(fw, 4096, sha);
	r.cfg.fw_sha256 = sha;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_OK);
	fc_free(&r.chip);

	rig_init(&r);                                        /* hash fixado: diverge (1 bit) */
	r.cfg.fw_sha256 = sha;
	fw[1000] ^= 1;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_FW_HASH);
	CHECK_EQ(r.chip.sync_seen, 0);
	fc_free(&r.chip);
	free(fw);
}

/* ------------------------------------------------------------------ 4. falhas do protocolo */
static void test_out_of_sequence(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);
	r.chip.wrong_opcode_cc = 1;                          /* CC de outro opcode no lugar do HCI_Reset */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_HCI_UNEXP);
	CHECK_EQ(r.ctx.failed_in, XR_S_HCI_RESET1);
	fc_free(&r.chip);

	rig_init(&r);                                        /* 3 eventos vendor antes do CC: tolerados */
	r.chip.vendor_noise = 3;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_OK);
	fc_free(&r.chip);

	rig_init(&r);                                        /* 5 eventos vendor: passa do limite (4) */
	r.chip.vendor_noise = 5;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_HCI_UNEXP);
	fc_free(&r.chip);
	free(fw);
}

static void test_timeouts(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);                                        /* chip nunca responde ao 0x55 */
	r.chip.never_sync = 1;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_NO_SYNC);
	CHECK_EQ(r.ctx.failed_in, XR_S_SYNC1);
	CHECK_EQ(r.ctx.sync_tries, 150);
	CHECK(r.m.now >= 150 * 20 && r.m.now < 150 * 20 + 500);   /* ~3 s de relogio virtual */
	CHECK_EQ(r.chip.sync_seen, 150);
	fc_free(&r.chip);

	rig_init(&r);                                        /* responde so na 5a tentativa */
	r.chip.sync_after = 5;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_OK);
	fc_free(&r.chip);

	rig_init(&r);                                        /* HCI_Reset sem resposta: estoura hci_timeout */
	r.chip.reset_silent = 1;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_TIMEOUT);
	CHECK_EQ(r.ctx.failed_in, XR_S_HCI_RESET1);
	fc_free(&r.chip);

	rig_init(&r);                                        /* orcamento total curto: para no meio da sincronia */
	r.chip.sync_after = 100;
	r.cfg.total_budget_ms = 500;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_BUDGET);
	CHECK(r.chip.sync_seen < 40);
	fc_free(&r.chip);

	rig_init(&r);                                        /* ACK truncado no meio do cabecalho */
	r.m.cut_after = 2 + 5;                               /* "OK" + 5 dos 12 bytes do ACK do SETUART */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_TIMEOUT);
	CHECK_EQ(r.ctx.failed_in, XR_S_SETUART);
	fc_free(&r.chip);
	free(fw);
}

static void test_reset_failure(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);
	r.chip.reset_status = 0x03;                          /* Hardware Failure no CC do HCI_Reset */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_HCI_STATUS);
	CHECK_EQ(r.ctx.hci_status, 0x03);
	CHECK_EQ(r.ctx.failed_in, XR_S_HCI_RESET1);
	CHECK_EQ(r.chip.hci_resets, 1);                      /* nao insiste */
	fc_free(&r.chip);
	free(fw);
}

static void test_ack_faults(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);
	r.chip.bad_ack_csum_at = 1;                          /* 1o ACK = SETUART */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ACK_CSUM);
	CHECK_EQ(r.ctx.failed_in, XR_S_SETUART);
	fc_free(&r.chip);

	rig_init(&r);
	r.chip.bad_ack_magic_at = 3;                         /* 1o bloco: ACK do comando OK=2, dos dados=3 */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_BAD_ACK);
	CHECK_EQ(r.ctx.failed_in, XR_S_FW_LOAD);
	fc_free(&r.chip);

	rig_init(&r);
	r.chip.chip_err_at = 4;                              /* 2o bloco (ACK 4): chip reporta erro 5 */
	r.chip.chip_err_code = 5;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_CHIP_ERR);
	CHECK_EQ(r.ctx.chip_err, 5);
	CHECK_EQ(r.ctx.failed_in, XR_S_FW_LOAD);
	CHECK_EQ(r.chip.fw_blocks, 1);
	fc_free(&r.chip);
	free(fw);
}

static void test_baud_sequence(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);
	r.cfg.fast_baud = 921600;                            /* outro baud: o modelo exige que host e chip casem */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_OK);
	CHECK_EQ(r.chip.chip_baud, 921600);
	CHECK_EQ(r.chip.dropped, 0);
	fc_free(&r.chip);

	rig_init(&r);                                        /* config invalida */
	r.cfg.chunk = 2048;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ARG);
	CHECK_EQ(r.chip.sync_seen, 0);
	fc_free(&r.chip);
	free(fw);
}

/* ------------------------------------------------------------------ 4b. fragmentacao, checksum, baud, cancelamento */
static void test_fragmentation(void)
{
	static const size_t frag[] = { 1, 2, 3, 7 };
	unsigned i;
	uint8_t *fw = make_fw(5000);
	const uint8_t bd[6] = { 0x11, 0x22, 0x33, 0x44, 0x55, 0x66 };

	for (i = 0; i < sizeof(frag) / sizeof(frag[0]); i++) {   /* ACK BROM e eventos HCI chegam em pedacos de 1..7 bytes */
		rig_t r;

		rig_init(&r);
		r.m.max_read = frag[i];
		r.cfg.bdaddr = bd;
		r.chip.vendor_noise = 2;                             /* eventos vendor tambem fragmentados */
		CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_OK);
		CHECK_EQ(r.chip.fw_bytes, 5000);
		CHECK(memcmp(r.chip.fw, fw, 5000) == 0);
		CHECK_EQ(r.chip.hci_resets, 2);
		CHECK_EQ(r.chip.dropped, 0);
		fc_free(&r.chip);
	}
	{
		rig_t r;

		rig_init(&r);                                        /* fragmentado + ACK truncado: continua dando timeout, sem travar */
		r.m.max_read = 1;
		r.m.cut_after = 2 + 5;
		CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_E_TIMEOUT);
		CHECK_EQ(r.ctx.failed_in, XR_S_SETUART);
		fc_free(&r.chip);
	}
	free(fw);
}

static void test_checksum_faults(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);                             /* 4 blocos: ACKs = SETUART(1), 4 x (cmd,dados) = 2..9, SETPC = 10 */

	rig_init(&r);
	r.chip.bad_ack_csum_at = 2;                              /* ACK do comando do 1o bloco */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ACK_CSUM);
	CHECK_EQ(r.ctx.failed_in, XR_S_FW_LOAD);
	CHECK_EQ(r.chip.fw_blocks, 0);
	fc_free(&r.chip);

	rig_init(&r);
	r.chip.bad_ack_csum_at = 9;                              /* ACK dos dados do ultimo bloco */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ACK_CSUM);
	CHECK_EQ(r.ctx.failed_in, XR_S_FW_LOAD);
	CHECK(!r.chip.pc_set);                                   /* nao executa firmware parcial */
	fc_free(&r.chip);

	rig_init(&r);
	r.chip.bad_ack_csum_at = 10;                             /* ACK do SETPC */
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ACK_CSUM);
	CHECK_EQ(r.ctx.failed_in, XR_S_SETPC);
	CHECK_EQ(r.chip.hci_resets, 0);                          /* nao segue para HCI */
	fc_free(&r.chip);

	rig_init(&r);                                            /* checksum ruim com entrega fragmentada (1 byte por vez) */
	r.m.max_read = 1;
	r.chip.bad_ack_csum_at = 1;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ACK_CSUM);
	CHECK_EQ(r.ctx.failed_in, XR_S_SETUART);
	fc_free(&r.chip);
	free(fw);
}

static void test_baud_faults(void)
{
	rig_t r;
	uint8_t *fw = make_fw(4096);

	rig_init(&r);                                            /* set_baud inicial falha: nada transmitido */
	r.m.fail_baud_call = 1;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_IO);
	CHECK_EQ(r.chip.sync_seen, 0);
	fc_free(&r.chip);

	rig_init(&r);                                            /* set_baud do host para o baud rapido falha (2a chamada) */
	r.m.fail_baud_call = 2;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_IO);
	CHECK_EQ(r.ctx.failed_in, XR_S_SETUART);
	CHECK_EQ(r.chip.fw_bytes, 0);                            /* firmware nao foi enviado */
	fc_free(&r.chip);

	rig_init(&r);                                            /* host aplica baud diferente do chip: bytes descartados, falha em SYNC2 */
	r.m.baud_skew = 4800;
	{ uint32_t rc = (uint32_t)xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096);
	  CHECK(rc != (uint32_t)XR_OK); }
	CHECK(r.chip.dropped > 0);
	CHECK_EQ(r.chip.fw_bytes, 0);
	fc_free(&r.chip);

	rig_init(&r);                                            /* baud rapido fora da faixa do chip (>24 bits): recusado antes de enviar */
	r.cfg.fast_baud = 0x01000000u;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 4096), XR_E_ARG);
	CHECK_EQ(r.chip.sync_seen, 0);
	fc_free(&r.chip);
	free(fw);
}

typedef struct { rig_t *r; int calls; int mode; } cancel_t;
static int cancel_cb(void *u)
{
	cancel_t *c = u;

	c->calls++;
	switch (c->mode) {
	case 1: return 1;                                        /* cancelado desde o inicio */
	case 2: return c->r->chip.sync_seen >= 3;                /* durante o sync */
	case 3: return c->r->chip.fw_blocks >= 2;                /* no meio do download do firmware */
	case 4: return c->r->chip.hci_resets >= 1;               /* esperando o evento HCI (leitura fragmentada) */
	default: return 0;
	}
}

static void test_cancel(void)
{
	rig_t r;
	cancel_t c;
	uint8_t *fw = make_fw(5000);

	rig_init(&r);                                            /* 1: antes de qualquer byte */
	c.r = &r; c.calls = 0; c.mode = 1;
	r.cfg.cancel = cancel_cb; r.cfg.cancel_user = &c;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_E_CANCELLED);
	CHECK_EQ(r.chip.sync_seen, 0);
	CHECK_EQ(r.ctx.state, XR_S_FAILED);
	CHECK(strcmp(xr_err_name(XR_E_CANCELLED), "E_CANCELLED") == 0);
	fc_free(&r.chip);

	rig_init(&r);                                            /* 2: no meio do sync (para de transmitir 0x55) */
	c.r = &r; c.calls = 0; c.mode = 2;
	r.chip.sync_after = 100;
	r.cfg.cancel = cancel_cb; r.cfg.cancel_user = &c;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_E_CANCELLED);
	CHECK_EQ(r.ctx.failed_in, XR_S_SYNC1);
	CHECK_EQ(r.chip.sync_seen, 3);
	fc_free(&r.chip);

	rig_init(&r);                                            /* 3: no meio do firmware: nao envia mais blocos, nao executa */
	c.r = &r; c.calls = 0; c.mode = 3;
	r.cfg.cancel = cancel_cb; r.cfg.cancel_user = &c;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_E_CANCELLED);
	CHECK_EQ(r.ctx.failed_in, XR_S_FW_LOAD);
	CHECK_EQ(r.chip.fw_blocks, 2);
	CHECK(!r.chip.pc_set);
	fc_free(&r.chip);

	rig_init(&r);                                            /* 4: esperando evento HCI com leitura de 1 byte */
	c.r = &r; c.calls = 0; c.mode = 4;
	r.m.max_read = 1;
	r.chip.vendor_noise = 3;
	r.cfg.cancel = cancel_cb; r.cfg.cancel_user = &c;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_E_CANCELLED);
	CHECK_EQ(r.ctx.failed_in, XR_S_HCI_RESET1);
	fc_free(&r.chip);

	rig_init(&r);                                            /* 5: callback presente mas nunca cancela: conclui normalmente */
	c.r = &r; c.calls = 0; c.mode = 0;
	r.cfg.cancel = cancel_cb; r.cfg.cancel_user = &c;
	CHECK_EQ(xr_btinit_run(&r.ctx, &r.io, &r.cfg, fw, 5000), XR_OK);
	CHECK(c.calls > 10);
	fc_free(&r.chip);
	free(fw);
}

/* ------------------------------------------------------------------ 5. PTY real + chip simulado */
static void pty_logger(void *u, const char *l) { (void)u; (void)l; }

static void test_pty(void)
{
	fakechip_t chip;
	xr_ptychip_t p;
	xr_fdio_t d = { -1 };
	xr_io_t io;
	xr_config_t cfg;
	xr_ctx_t ctx;
	uint8_t *fw = make_fw(5000);
	int rc;

	CHECK_EQ(fc_init(&chip), 0);
	CHECK_EQ(xr_ptychip_start(&p, &chip), 0);
	CHECK_EQ(xr_fdio_open(&d, p.slave_path), 0);
	xr_fdio_make_io(&d, &io);
	xr_config_defaults(&cfg);
	cfg.log = pty_logger;
	rc = xr_btinit_run(&ctx, &io, &cfg, fw, 5000);
	CHECK_EQ(rc, XR_OK);
	CHECK_EQ(chip.fw_bytes, 5000);
	CHECK(memcmp(chip.fw, fw, 5000) == 0);
	CHECK_EQ(chip.hci_resets, 1);
	xr_fdio_close(&d);
	xr_ptychip_stop(&p);
	fc_free(&chip);

	/* PTY sem chip (ninguem responde): falha por NO_SYNC no tempo, sem travar */
	{
		xr_ptychip_t q;
		fakechip_t c2;

		CHECK_EQ(fc_init(&c2), 0);
		c2.never_sync = 1;
		CHECK_EQ(xr_ptychip_start(&q, &c2), 0);
		CHECK_EQ(xr_fdio_open(&d, q.slave_path), 0);
		xr_fdio_make_io(&d, &io);
		cfg.sync_max_tries = 10;
		CHECK_EQ(xr_btinit_run(&ctx, &io, &cfg, fw, 5000), XR_E_NO_SYNC);
		xr_fdio_close(&d);
		xr_ptychip_stop(&q);
		fc_free(&c2);
	}

	/* guarda: so /dev/pts/N */
	CHECK_EQ(xr_fdio_open(&d, "/dev/null"), -EPERM);
	CHECK_EQ(xr_fdio_open(&d, "/dev/ttyS1"), -EPERM);
	CHECK_EQ(xr_fdio_open(&d, "/dev/ttyUSB0"), -EPERM);
	CHECK_EQ(xr_fdio_open(&d, "/dev/pts/../ttyS1"), -EPERM);        /* traversal: recusado */
	CHECK_EQ(xr_fdio_open(&d, "/dev/pts/../null"), -EPERM);
	CHECK_EQ(xr_fdio_open(&d, "/dev/pts/9999999"), -EPERM);         /* inexistente */
	free(fw);
}

int main(void)
{
	test_golden();
	test_primitives();
	test_hci_parser();
	test_fw_validate();
	test_happy_path();
	test_bdaddr_path();
	test_wrong_file();
	test_out_of_sequence();
	test_timeouts();
	test_reset_failure();
	test_ack_faults();
	test_baud_sequence();
	test_fragmentation();
	test_checksum_faults();
	test_baud_faults();
	test_cancel();
	test_pty();
	printf("test_btinit: %d verificacoes ok, %d falhas (TUDO SIMULADO: chip = modelo, nao o XR829)\n", g_pass, g_fail);
	return g_fail ? 1 : 0;
}
