/*
 * test_bringup.c -- testes do orquestrador energia -> BROM/HCI -> attach (xr829_bringup).
 * TUDO SIMULADO: GPIO = gravador de eventos com relogio virtual; chip = xr829_fakechip com modelo de energia
 * (fc_power); "attach" = contador. Nada toca em GPIO, UART ou kernel reais.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#define _GNU_SOURCE
#include "../xr829_bringup.h"
#include "../xr829_fakechip.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int g_fail, g_pass;
#define CHECK(cond) do { if (cond) g_pass++; else { g_fail++; fprintf(stderr, "FALHOU %s:%d: %s\n", __FILE__, __LINE__, #cond); } } while (0)
#define CHECK_EQ(a, b) do { long long _a = (long long)(a), _b = (long long)(b); \
	if (_a == _b) g_pass++; else { g_fail++; fprintf(stderr, "FALHOU %s:%d: %s (%lld) != %s (%lld)\n", __FILE__, __LINE__, #a, _a, #b, _b); } } while (0)

typedef struct { int line, level; uint32_t t; } ev_t;
typedef struct {
	fakechip_t chip;
	uint32_t now, baud;
	int flow;
	ev_t ev[64];
	int nev;
	int fail_set_n;            /* >0: o N-esimo gpio.set falha (-5) */
	int nset;
	int fail_wake;             /* 1: qualquer set da linha WAKEUP em nivel 1 falha */
	int ldo_level;             /* nivel FISICO atual do LDO */
	int ldo_active_high;       /* para traduzir nivel fisico -> energia do chip */
	int attach_calls; uint32_t attach_baud; int attach_flow; int attach_rc;
	int ldo_on_at_attach;
	int cancel_after_ldo_ups;  /* >0: cancela quando houve N subidas do LDO */
	int ldo_ups;
	size_t max_read;
} rig_t;

static int g_set(void *c, xr_line_t l, int lv)
{
	rig_t *r = c;

	r->nset++;
	if (r->fail_set_n && r->nset == r->fail_set_n)
		return -5;
	if (r->fail_wake && l == XR_LINE_AP_WAKEUP && lv == 1)
		return -6;
	if (r->nev < 64) { r->ev[r->nev].line = l; r->ev[r->nev].level = lv; r->ev[r->nev].t = r->now; r->nev++; }
	if (l == XR_LINE_BT_LDO_EN) {
		int on = r->ldo_active_high ? lv : !lv;

		if (on && !(r->ldo_level >= 0 && (r->ldo_active_high ? r->ldo_level : !r->ldo_level)))
			r->ldo_ups++;
		r->ldo_level = lv;
		fc_power(&r->chip, on);
	}
	return 0;
}
static void g_sleep(void *c, uint32_t ms) { ((rig_t *)c)->now += ms; }

static int a_attach(void *c, uint32_t baud, int flow)
{
	rig_t *r = c;

	r->attach_calls++; r->attach_baud = baud; r->attach_flow = flow;
	r->ldo_on_at_attach = r->chip.off ? 0 : 1;
	return r->attach_rc;
}

static int m_write(void *c, const uint8_t *b, size_t n) { rig_t *r = c; fc_rx(&r->chip, b, n); return 0; }
static int m_read(void *c, uint8_t *b, size_t max, uint32_t to)
{
	rig_t *r = c;
	size_t n;

	if (!fc_tx_pending(&r->chip)) { r->now += to; return 0; }
	if (r->max_read && max > r->max_read) max = r->max_read;
	n = fc_tx(&r->chip, b, max);
	return (int)n;
}
static int m_baud(void *c, uint32_t b) { rig_t *r = c; r->baud = b; fc_set_host_baud(&r->chip, b); return 0; }
static int m_flow(void *c, int on) { ((rig_t *)c)->flow = on; return 0; }
static void m_flush(void *c) { rig_t *r = c; uint8_t s[256]; while (fc_tx_pending(&r->chip)) fc_tx(&r->chip, s, sizeof(s)); }
static void m_sleep(void *c, uint32_t ms) { ((rig_t *)c)->now += ms; }
static uint32_t m_now(void *c) { return ((rig_t *)c)->now; }

static int cancel_cb(void *c)
{
	rig_t *r = c;

	return r->cancel_after_ldo_ups > 0 && r->ldo_ups >= r->cancel_after_ldo_ups;
}

typedef struct { rig_t r; xr_gpio_ops_t g; xr_attach_ops_t a; xr_io_t io; xr_config_t cfg; xr_power_cfg_t p; xr_bringup_t out; uint8_t *fw; size_t fwlen; } t_t;

static void t_init(t_t *t)
{
	size_t i;

	memset(t, 0, sizeof(*t));
	fc_init(&t->r.chip);
	t->r.chip.check_baud = 1;
	t->r.baud = 115200;
	t->r.ldo_level = 1;
	t->r.ldo_active_high = 1;
	t->g.ctx = &t->r; t->g.set = g_set; t->g.sleep_ms = g_sleep;
	t->a.ctx = &t->r; t->a.attach_h4 = a_attach;
	t->io.ctx = &t->r; t->io.write = m_write; t->io.read = m_read; t->io.set_baud = m_baud;
	t->io.set_flow = m_flow; t->io.flush_rx = m_flush; t->io.sleep_ms = m_sleep; t->io.now_ms = m_now;
	xr_config_defaults(&t->cfg);
	t->cfg.cancel = cancel_cb; t->cfg.cancel_user = &t->r;
	xr_power_defaults(&t->p);
	t->fwlen = 8192;
	t->fw = malloc(t->fwlen);
	for (i = 0; i < t->fwlen; i++) t->fw[i] = (uint8_t)(i * 13 + 5);
	for (i = 0; i < 4; i++) { t->fw[4 * i] = 0x48; t->fw[4 * i + 1] = 0x00; }
}
static void t_free(t_t *t) { fc_free(&t->r.chip); free(t->fw); }
static int t_run(t_t *t) { return xr_bringup_run(&t->out, &t->g, &t->a, &t->io, &t->cfg, &t->p, t->fw, t->fwlen); }

static void test_fc_power_model(void)
{
	fakechip_t c;
	uint8_t o[8];

	fc_init(&c);
	c.check_baud = 0;
	fc_rx(&c, (const uint8_t *)"\x55", 1);
	CHECK_EQ(fc_tx_pending(&c), 2);                         /* "OK" */
	fc_power(&c, 1);                                        /* ja ligado: nao conta */
	CHECK_EQ(c.power_ups, 0);
	fc_power(&c, 0);
	CHECK_EQ(c.off, 1);
	CHECK_EQ(fc_tx_pending(&c), 0);                         /* estado perdido */
	fc_rx(&c, (const uint8_t *)"\x55", 1);
	CHECK_EQ(fc_tx_pending(&c), 0);                         /* sem energia: mudo */
	CHECK_EQ(c.dropped, 1);
	fc_power(&c, 1);
	CHECK_EQ(c.power_ups, 1);
	CHECK_EQ(c.power_downs, 1);
	fc_rx(&c, (const uint8_t *)"\x55", 1);
	CHECK_EQ(fc_tx(&c, o, sizeof(o)), 2);
	c.min_power_ups = 2;
	fc_power(&c, 0); fc_power(&c, 1);                       /* ups = 2 */
	fc_rx(&c, (const uint8_t *)"\x55", 1);
	CHECK_EQ(fc_tx_pending(&c), 2);
	fc_free(&c);
}

static void test_happy(void)
{
	t_t t; int rc;

	t_init(&t);
	rc = t_run(&t);
	CHECK_EQ(rc, XR_OK);
	CHECK_EQ(t.out.power_cycles, 1);
	CHECK_EQ(t.out.attached, 1);
	CHECK_EQ(t.out.init.state, XR_S_DONE);
	CHECK_EQ(t.r.attach_calls, 1);
	CHECK_EQ(t.r.attach_baud, 1500000);
	CHECK_EQ(t.r.attach_flow, 1);
	CHECK_EQ(t.r.ldo_on_at_attach, 1);
	CHECK_EQ(t.r.chip.off, 0);
	/* sequencia exata: wake0, ldo0, [20 ms], ldo1, [20 ms], wake1, [5 ms] */
	CHECK_EQ(t.r.nev, 4);
	CHECK(t.r.ev[0].line == XR_LINE_AP_WAKEUP && t.r.ev[0].level == 0);
	CHECK(t.r.ev[1].line == XR_LINE_BT_LDO_EN && t.r.ev[1].level == 0);
	CHECK(t.r.ev[2].line == XR_LINE_BT_LDO_EN && t.r.ev[2].level == 1);
	CHECK(t.r.ev[3].line == XR_LINE_AP_WAKEUP && t.r.ev[3].level == 1);
	CHECK_EQ(t.r.ev[2].t - t.r.ev[1].t, 20);                /* desliga 20 ms */
	CHECK_EQ(t.r.ev[3].t - t.r.ev[2].t, 20);                /* liga 20 ms */
	CHECK_EQ(t.r.chip.fw_bytes, 8192);
	CHECK_EQ(t.r.chip.power_ups, 1);                        /* houve de fato um ciclo de energia */
	t_free(&t);
}

static void test_retry_no_sync(void)
{
	t_t t; int rc;

	t_init(&t);
	t.r.chip.min_power_ups = 2;                              /* a 1a subida nao basta */
	rc = t_run(&t);
	CHECK_EQ(rc, XR_OK);
	CHECK_EQ(t.out.power_cycles, 2);
	CHECK_EQ(t.out.attached, 1);
	t_free(&t);

	t_init(&t);
	t.r.chip.never_sync = 1;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_NO_SYNC);
	CHECK_EQ(t.out.power_cycles, 3);                         /* limite padrao */
	CHECK_EQ(t.out.attached, 0);
	CHECK_EQ(t.out.powered_off_on_fail, 1);
	CHECK_EQ(t.r.chip.off, 1);                               /* chip deixado DESLIGADO */
	CHECK_EQ(t.r.attach_calls, 0);
	t_free(&t);

	t_init(&t);
	t.r.chip.never_sync = 1;
	t.p.max_power_cycles = 1;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_NO_SYNC);
	CHECK_EQ(t.out.power_cycles, 1);
	t_free(&t);
}

static void test_no_retry_other_errors(void)
{
	t_t t; int rc;

	t_init(&t);
	t.r.chip.reset_status = 3;                               /* HCI_Reset falha */
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_HCI_STATUS);
	CHECK_EQ(t.out.power_cycles, 1);                         /* nao insiste */
	CHECK_EQ(t.r.attach_calls, 0);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);

	t_init(&t);
	t.r.chip.chip_err_at = 3;                                /* erro BROM no meio do firmware */
	t.r.chip.chip_err_code = 2;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_CHIP_ERR);
	CHECK_EQ(t.out.power_cycles, 1);
	CHECK_EQ(t.r.chip.off, 1);                               /* firmware parcial nunca fica ligado */
	CHECK_EQ(t.r.chip.pc_set, 0);
	t_free(&t);

	t_init(&t);
	t.fw[0] = 0x7f; t.fw[1] = 'E'; t.fw[2] = 'L'; t.fw[3] = 'F';   /* arquivo errado */
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_FW_INVALID);
	CHECK_EQ(t.r.chip.fw_bytes, 0);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);
}

static void test_attach_failure(void)
{
	t_t t; int rc;

	t_init(&t);
	t.r.attach_rc = -22;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_IO);
	CHECK_EQ(t.out.attached, 0);
	CHECK_EQ(t.out.gpio_err, -22);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);
}

static int always_cancel(void *u) { (void)u; return 1; }

static void test_cancel(void)
{
	t_t t; int rc;

	/* cancelado antes do primeiro ciclo: o LDO nunca sobe */
	t_init(&t);
	t.r.cancel_after_ldo_ups = 0;
	t.cfg.cancel = NULL;
	t.r.ldo_level = 0;
	t.r.chip.off = 1;
	t.cfg.cancel = always_cancel;                            /* cancela de imediato */
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_CANCELLED);
	CHECK_EQ(t.r.ldo_ups, 0);
	CHECK_EQ(t.out.power_cycles, 0);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);

	/* cancelado entre ciclos: so 1 subida do LDO, depois desliga */
	t_init(&t);
	t.r.chip.never_sync = 1;
	t.r.cancel_after_ldo_ups = 1;
	rc = t_run(&t);
	CHECK(rc == XR_E_CANCELLED);
	CHECK_EQ(t.r.chip.off, 1);
	CHECK_EQ(t.r.attach_calls, 0);
	t_free(&t);
}

static void test_polarity_and_gpio_errors(void)
{
	t_t t; int rc;

	t_init(&t);                                               /* LDO ativo-baixo: niveis fisicos invertidos */
	t.p.ldo_active_high = 0;
	t.r.ldo_active_high = 0;
	t.r.ldo_level = 0;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_OK);
	CHECK(t.r.ev[1].line == XR_LINE_BT_LDO_EN && t.r.ev[1].level == 1);   /* "desligado" = nivel 1 */
	CHECK(t.r.ev[2].line == XR_LINE_BT_LDO_EN && t.r.ev[2].level == 0);
	t_free(&t);

	t_init(&t);                                               /* falha ao subir o LDO (3o set: wake0, ldo0, ldo1) */
	t.r.fail_set_n = 3;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_IO);
	CHECK_EQ(t.out.gpio_err, -5);
	CHECK_EQ(t.out.power_cycles, 1);
	CHECK_EQ(t.r.attach_calls, 0);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);

	t_init(&t);                                               /* falha no wake: desliga o LDO de novo */
	t.r.fail_wake = 1;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_E_IO);
	CHECK_EQ(t.r.chip.off, 1);
	t_free(&t);

	t_init(&t);                                               /* sem wake (drive_wake=0): so o LDO */
	t.p.drive_wake = 0;
	rc = t_run(&t);
	CHECK_EQ(rc, XR_OK);
	CHECK_EQ(t.r.nev, 2);
	t_free(&t);
}

static void test_args(void)
{
	t_t t;
	xr_bringup_t o;

	t_init(&t);
	CHECK_EQ(xr_bringup_run(&o, NULL, &t.a, &t.io, &t.cfg, &t.p, t.fw, t.fwlen), XR_E_ARG);
	CHECK_EQ(xr_bringup_run(&o, &t.g, NULL, &t.io, &t.cfg, &t.p, t.fw, t.fwlen), XR_E_ARG);
	t.p.max_power_cycles = 0;
	CHECK_EQ(t_run(&t), XR_E_ARG);
	CHECK_EQ(t.r.chip.off, 1);                                /* argumento ruim nao deixa o chip ligado */
	CHECK_EQ(xr_power_cycle(NULL, &t.p), XR_E_ARG);
	t_free(&t);
	t_init(&t);
	t.fw[0] = 0;                                              /* default pcfg=NULL usa os padroes */
	CHECK_EQ(xr_bringup_run(&o, &t.g, &t.a, &t.io, &t.cfg, NULL, t.fw, t.fwlen), XR_E_FW_INVALID);
	t_free(&t);
}

int main(void)
{
	test_fc_power_model();
	test_happy();
	test_retry_no_sync();
	test_no_retry_other_errors();
	test_attach_failure();
	test_cancel();
	test_polarity_and_gpio_errors();
	test_args();
	printf("test_bringup: %d verificacoes ok, %d falhas (TUDO SIMULADO: GPIO/chip/attach = modelos)\n", g_pass, g_fail);
	return g_fail ? 1 : 0;
}
