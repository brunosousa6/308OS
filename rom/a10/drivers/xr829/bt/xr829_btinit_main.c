/*
 * xr829_btinit_main.c -- CLI de bancada do inicializador de BT do XR829.
 *
 * Modos:
 *   --selftest              PTY + chip SIMULADO (xr829_fakechip) + firmware sintetico; nao toca em nada real.
 *   --pty /dev/pts/N --fw F executa contra o outro lado de um PTY (ex.: um simulador/ponte em teste).
 *
 * Esta build recusa qualquer caminho fora de /dev/pts/ (ver xr829_fdio.h): NAO fala com UART real.
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#define _GNU_SOURCE
#include "xr829_btinit.h"
#include "xr829_fdio.h"

#include <ctype.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* SIGINT/SIGTERM -> cancelamento cooperativo (xr_config_t.cancel): nada mais e escrito ao chip. */
static volatile sig_atomic_t g_cancel;
static void on_signal(int sig) { (void)sig; g_cancel = 1; }
static int cancel_cb(void *u) { (void)u; return g_cancel != 0; }

static void logline(void *u, const char *line)
{
	(void)u;
	fprintf(stderr, "xr829_btinit: %s\n", line);
}

static int hex2bin(const char *s, uint8_t *out, size_t n)
{
	size_t i;

	if (strlen(s) != n * 2)
		return -1;
	for (i = 0; i < n; i++) {
		unsigned v;
		char t[3] = { s[2 * i], s[2 * i + 1], 0 };
		char *e;

		if (!isxdigit((unsigned char)t[0]) || !isxdigit((unsigned char)t[1]))
			return -1;
		v = (unsigned)strtoul(t, &e, 16);
		out[i] = (uint8_t)v;
	}
	return 0;
}

static int parse_bdaddr(const char *s, uint8_t out[6])        /* "AA:BB:CC:DD:EE:FF" -> LSB primeiro */
{
	unsigned b[6];
	int i;

	if (sscanf(s, "%x:%x:%x:%x:%x:%x", &b[0], &b[1], &b[2], &b[3], &b[4], &b[5]) != 6)
		return -1;
	for (i = 0; i < 6; i++) {
		if (b[i] > 255)
			return -1;
		out[5 - i] = (uint8_t)b[i];
	}
	return 0;
}

static uint8_t *read_file(const char *path, size_t *len)
{
	FILE *f = fopen(path, "rb");
	uint8_t *buf;
	long sz;

	if (!f)
		return NULL;
	if (fseek(f, 0, SEEK_END) || (sz = ftell(f)) < 0 || sz > 4 * 1024 * 1024 || fseek(f, 0, SEEK_SET)) {
		fclose(f);
		return NULL;
	}
	buf = malloc((size_t)sz ? (size_t)sz : 1);
	if (!buf || fread(buf, 1, (size_t)sz, f) != (size_t)sz) {
		free(buf);
		fclose(f);
		return NULL;
	}
	fclose(f);
	*len = (size_t)sz;
	return buf;
}

static void usage(void)
{
	fprintf(stderr,
		"uso: xr829_btinit --selftest [--fw ARQ]   (chip SIMULADO; firmware sintetico se sem --fw)\n"
		"     xr829_btinit --pty /dev/pts/N --fw ARQ [--fw-sha256 HEX64] [--bdaddr AA:BB:CC:DD:EE:FF]\n"
		"                  [--init-baud N] [--fast-baud N] [--no-flow]\n"
		"STATUS: bancada/SIMULADO. Recusa qualquer dispositivo que nao seja /dev/pts/N.\n");
}

int main(int argc, char **argv)
{
	const char *pty = NULL, *fwpath = NULL, *shahex = NULL, *bd = NULL;
	int selftest = 0, i, rc;
	xr_config_t cfg;
	xr_ctx_t ctx;
	xr_io_t io;
	xr_fdio_t d = { -1 };
	uint8_t fw_sha[32], bdaddr[6];
	uint8_t *fw = NULL;
	size_t fwlen = 0;

	xr_config_defaults(&cfg);
	cfg.log = logline;
	cfg.cancel = cancel_cb;
	{
		struct sigaction sa;

		memset(&sa, 0, sizeof(sa));
		sa.sa_handler = on_signal;               /* sem SA_RESTART: read/poll devolvem EINTR e o laco consulta cancel */
		sigemptyset(&sa.sa_mask);
		sigaction(SIGINT, &sa, NULL);
		sigaction(SIGTERM, &sa, NULL);
	}
	for (i = 1; i < argc; i++) {
		if (!strcmp(argv[i], "--selftest")) selftest = 1;
		else if (!strcmp(argv[i], "--pty") && i + 1 < argc) pty = argv[++i];
		else if (!strcmp(argv[i], "--fw") && i + 1 < argc) fwpath = argv[++i];
		else if (!strcmp(argv[i], "--fw-sha256") && i + 1 < argc) shahex = argv[++i];
		else if (!strcmp(argv[i], "--bdaddr") && i + 1 < argc) bd = argv[++i];
		else if (!strcmp(argv[i], "--init-baud") && i + 1 < argc) cfg.init_baud = (uint32_t)strtoul(argv[++i], NULL, 10);
		else if (!strcmp(argv[i], "--fast-baud") && i + 1 < argc) cfg.fast_baud = (uint32_t)strtoul(argv[++i], NULL, 10);
		else if (!strcmp(argv[i], "--no-flow")) cfg.hw_flow = 0;
		else { usage(); return 2; }
	}
	if (shahex) {
		if (hex2bin(shahex, fw_sha, 32)) { fprintf(stderr, "sha256 invalido\n"); return 2; }
		cfg.fw_sha256 = fw_sha;
	}
	if (bd) {
		if (parse_bdaddr(bd, bdaddr)) { fprintf(stderr, "bdaddr invalido\n"); return 2; }
		cfg.bdaddr = bdaddr;
	}

	if (selftest) {
		fakechip_t chip;
		xr_ptychip_t p;
		uint8_t *syn = calloc(1, 8192);
		int k;
		size_t synlen = 8192;

		if (!syn || fc_init(&chip)) { fprintf(stderr, "sem memoria\n"); return 1; }
		for (k = 0; k < 8192; k++)                       /* firmware SINTETICO (nao e do chip) */
			syn[k] = (uint8_t)(k * 31 + 7);
		for (k = 0; k < 4; k++) { syn[4 * k] = 0x48; syn[4 * k + 1] = 0x00; }
		if (fwpath) {                                    /* --selftest --fw ARQ: firmware real contra o chip SIMULADO */
			free(syn);
			syn = read_file(fwpath, &synlen);
			if (!syn) { fprintf(stderr, "nao li %s\n", fwpath); return 2; }
		}
		if (xr_ptychip_start(&p, &chip)) { fprintf(stderr, "PTY indisponivel\n"); return 1; }
		if (xr_fdio_open(&d, p.slave_path)) { fprintf(stderr, "open %s falhou\n", p.slave_path); return 1; }
		xr_fdio_make_io(&d, &io);
		fprintf(stderr, "*** SELFTEST SIMULADO: chip = modelo xr829_fakechip, firmware = %s, PTY %s ***\n",
			fwpath ? "arquivo informado (lido, enviado so ao modelo)" : "sintetico", p.slave_path);
		rc = xr_btinit_run(&ctx, &io, &cfg, syn, synlen);
		xr_ptychip_stop(&p);
		fprintf(stderr, "resultado: %s (estado final %s)  fw_aceito=%u B  blocos=%u  pc=0x%x  resets=%u\n",
			xr_err_name((xr_err_t)rc), xr_state_name(ctx.state), chip.fw_bytes, chip.fw_blocks, chip.pc, chip.hci_resets);
		xr_fdio_close(&d);
		fc_free(&chip);
		free(syn);
		return rc ? 1 : 0;
	}

	if (!pty || !fwpath) { usage(); return 2; }
	fw = read_file(fwpath, &fwlen);
	if (!fw) { fprintf(stderr, "nao li %s\n", fwpath); return 2; }
	rc = xr_fdio_open(&d, pty);
	if (rc) {
		fprintf(stderr, "recusado/falhou abrir %s (%d): so /dev/pts/N e permitido nesta build\n", pty, rc);
		free(fw);
		return 3;
	}
	xr_fdio_make_io(&d, &io);
	rc = xr_btinit_run(&ctx, &io, &cfg, fw, fwlen);
	fprintf(stderr, "resultado: %s (estado final %s, falhou em %s)\n", xr_err_name((xr_err_t)rc),
		xr_state_name(ctx.state), rc ? xr_state_name(ctx.failed_in) : "-");
	xr_fdio_close(&d);
	free(fw);
	return rc ? 1 : 0;
}
