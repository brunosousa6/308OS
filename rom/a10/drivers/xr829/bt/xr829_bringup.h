/*
 * xr829_bringup.h -- orquestracao de BANCADA: energia/reset (GPIO) -> inicializador BROM/HCI -> entrega ao BlueZ.
 *
 * STATUS: SIMULADO. Nenhum GPIO real e comandado por este codigo: as linhas passam por xr_gpio_ops_t (injetada)
 * e o "attach" por xr_attach_ops_t (injetada). Os unicos implementadores existentes sao os mocks de teste.
 * Uma implementacao real (sysfs/gpiod, ioctl N_HCI) exige ADR + bancada e NAO existe aqui.
 *
 * Mapa de linhas da K2001N (DTB do BSP + gpio_debug vivo; ver sun8i-t3-k2001n.dts):
 *   XR_LINE_BT_LDO_EN  = PA16 "bt_ldo_en"/"bt-nPOEN", ao vivo "out hi" com o BT ativo   [conf pino] / polaridade ativa-alta [prov]
 *   XR_LINE_AP_WAKEUP  = PH10 "ap_wakeup_bt",        ao vivo "out hi"                   [conf pino] / funcao e nivel [prov]
 * Os tempos de energia (20 ms desliga, 20 ms liga, 5 ms wake) vem de xradio_init() do hciattach_xradio.c
 * (rfkill desliga/liga) [conf no fonte]; que o hardware os aceite: [nao verificado].
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#ifndef XR829_BRINGUP_H
#define XR829_BRINGUP_H

#include "xr829_btinit.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef enum { XR_LINE_BT_LDO_EN = 0, XR_LINE_AP_WAKEUP = 1, XR_LINE_COUNT } xr_line_t;

typedef struct xr_gpio_ops {
	void *ctx;
	int  (*set)(void *ctx, xr_line_t line, int level);   /* nivel FISICO 0/1; 0 = ok, <0 = erro */
	void (*sleep_ms)(void *ctx, uint32_t ms);
} xr_gpio_ops_t;

typedef struct xr_attach_ops {
	void *ctx;
	/* Entrega a UART (ja inicializada, baud/fluxo finais) ao kernel: no Linux real seria TIOCSETD(N_HCI) +
	 * HCIUARTSETPROTO(HCI_UART_H4) + HCIUARTSETFLAGS (como btattach/hciattach). Aqui so o mock implementa. 0 = ok. */
	int (*attach_h4)(void *ctx, uint32_t baud, int rtscts);
} xr_attach_ops_t;

typedef struct {
	uint32_t off_ms;            /* padrao 20 (rfkill desliga) */
	uint32_t on_ms;             /* padrao 20 (rfkill liga) */
	uint32_t wake_ms;           /* padrao 5  (btwake/LPM) */
	int      ldo_active_high;   /* padrao 1 [prov] */
	int      wake_active_high;  /* padrao 1 [prov] */
	int      drive_wake;        /* padrao 1: sobe AP_WAKEUP depois do LDO */
	uint32_t max_power_cycles;  /* padrao 3: tentativas de ligar quando o BROM nao sincroniza (original: a cada 15 falhas) */
} xr_power_cfg_t;

typedef struct {
	xr_ctx_t init;              /* estado do inicializador da ultima tentativa */
	uint32_t power_cycles;      /* ciclos de energia executados */
	int      attached;          /* 1 = attach_h4 chamado com sucesso */
	int      powered_off_on_fail; /* 1 = chip deixado desligado apos falha/cancelamento */
	xr_err_t err;               /* resultado final */
	int      gpio_err;          /* erro (<0) devolvido por gpio.set/attach, se houve */
} xr_bringup_t;

void xr_power_defaults(xr_power_cfg_t *p);

/* desliga -> espera -> liga -> espera -> (wake) -> espera. Retorna 0 ou erro (<0) de gpio.set. */
int xr_power_cycle(const xr_gpio_ops_t *g, const xr_power_cfg_t *p);
int xr_power_off(const xr_gpio_ops_t *g, const xr_power_cfg_t *p);

/* Sequencia completa. Politica (mais conservadora que o original, que repete para sempre):
 *  - cancel (cfg->cancel) e checado antes de cada ciclo de energia; cancelado => XR_E_CANCELLED, chip DESLIGADO;
 *  - so XR_E_NO_SYNC na fase SYNC1 repete o ciclo de energia (ate max_power_cycles); QUALQUER outro erro para;
 *  - qualquer falha (inclusive do attach) termina com o LDO desligado (powered_off_on_fail = 1);
 *  - attach_h4 so e chamado depois de XR_S_DONE, com o baud final e o fluxo configurados. */
int xr_bringup_run(xr_bringup_t *r, const xr_gpio_ops_t *gpio, const xr_attach_ops_t *att, const xr_io_t *io,
		   const xr_config_t *cfg, const xr_power_cfg_t *pcfg, const uint8_t *fw, size_t fw_len);

#ifdef __cplusplus
}
#endif
#endif /* XR829_BRINGUP_H */
