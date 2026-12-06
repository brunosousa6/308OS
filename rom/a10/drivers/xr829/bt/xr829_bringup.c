/* xr829_bringup.c -- ver xr829_bringup.h. SIMULADO: sem GPIO/UART reais. SPDX-License-Identifier: GPL-2.0-or-later */
#include "xr829_bringup.h"

#include <string.h>

void xr_power_defaults(xr_power_cfg_t *p)
{
	memset(p, 0, sizeof(*p));
	p->off_ms = 20;
	p->on_ms = 20;
	p->wake_ms = 5;
	p->ldo_active_high = 1;
	p->wake_active_high = 1;
	p->drive_wake = 1;
	p->max_power_cycles = 3;
}

static int setl(const xr_gpio_ops_t *g, xr_line_t l, int active_high, int on)
{
	return g->set(g->ctx, l, (on ? 1 : 0) ^ (active_high ? 0 : 1));
}

int xr_power_off(const xr_gpio_ops_t *g, const xr_power_cfg_t *p)
{
	int rc = 0, r2;

	if (!g || !g->set || !p)
		return XR_E_ARG;
	if (p->drive_wake)
		rc = setl(g, XR_LINE_AP_WAKEUP, p->wake_active_high, 0);
	r2 = setl(g, XR_LINE_BT_LDO_EN, p->ldo_active_high, 0);      /* o LDO e desligado mesmo se o wake falhou */
	if (g->sleep_ms)
		g->sleep_ms(g->ctx, p->off_ms);
	return r2 ? r2 : rc;
}

int xr_power_cycle(const xr_gpio_ops_t *g, const xr_power_cfg_t *p)
{
	int rc;

	if (!g || !g->set || !g->sleep_ms || !p)
		return XR_E_ARG;
	rc = xr_power_off(g, p);
	if (rc)
		return rc;
	rc = setl(g, XR_LINE_BT_LDO_EN, p->ldo_active_high, 1);
	if (rc)
		return rc;
	g->sleep_ms(g->ctx, p->on_ms);
	if (p->drive_wake) {
		rc = setl(g, XR_LINE_AP_WAKEUP, p->wake_active_high, 1);
		if (rc) {
			(void)xr_power_off(g, p);
			return rc;
		}
		g->sleep_ms(g->ctx, p->wake_ms);
	}
	return 0;
}

static void blog(const xr_config_t *cfg, const char *s)
{
	if (cfg && cfg->log)
		cfg->log(cfg->log_user, s);
}

static int cancelled(const xr_config_t *cfg)
{
	return cfg && cfg->cancel && cfg->cancel(cfg->cancel_user) != 0;
}

static int fail_off(xr_bringup_t *r, const xr_gpio_ops_t *g, const xr_power_cfg_t *p, xr_err_t e)
{
	r->err = e;
	if (xr_power_off(g, p) == 0)
		r->powered_off_on_fail = 1;
	return e;
}

int xr_bringup_run(xr_bringup_t *r, const xr_gpio_ops_t *gpio, const xr_attach_ops_t *att, const xr_io_t *io,
		   const xr_config_t *cfg, const xr_power_cfg_t *pcfg, const uint8_t *fw, size_t fw_len)
{
	xr_power_cfg_t pdef;
	int rc;

	if (!r || !gpio || !gpio->set || !gpio->sleep_ms || !att || !att->attach_h4 || !io || !cfg)
		return XR_E_ARG;
	memset(r, 0, sizeof(*r));
	if (!pcfg) {
		xr_power_defaults(&pdef);
		pcfg = &pdef;
	}
	if (pcfg->max_power_cycles == 0)
		return fail_off(r, gpio, pcfg, XR_E_ARG);

	for (;;) {
		if (cancelled(cfg))
			return fail_off(r, gpio, pcfg, XR_E_CANCELLED);
		if (r->power_cycles >= pcfg->max_power_cycles) {
			blog(cfg, "bringup: BROM nao sincronizou apos o limite de ciclos de energia");
			return fail_off(r, gpio, pcfg, XR_E_NO_SYNC);
		}
		r->power_cycles++;
		rc = xr_power_cycle(gpio, pcfg);
		if (rc) {
			r->gpio_err = rc;
			return fail_off(r, gpio, pcfg, XR_E_IO);
		}
		rc = xr_btinit_run(&r->init, io, cfg, fw, fw_len);
		if (rc == XR_OK)
			break;
		if (rc == XR_E_NO_SYNC && r->init.failed_in == XR_S_SYNC1) {
			blog(cfg, "bringup: sem sync; novo ciclo de energia");
			continue;
		}
		return fail_off(r, gpio, pcfg, (xr_err_t)rc);
	}
	rc = att->attach_h4(att->ctx, cfg->fast_baud, cfg->hw_flow);
	if (rc) {
		r->gpio_err = rc;
		return fail_off(r, gpio, pcfg, XR_E_IO);
	}
	r->attached = 1;
	r->err = XR_OK;
	return XR_OK;
}
