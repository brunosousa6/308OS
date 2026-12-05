/*
 * xr829_fdio.h -- camada xr_io_t sobre um descritor de terminal (PTY nos testes) e um helper que
 * liga um chip simulado (xr829_fakechip) ao lado master de um PTY, em uma thread.
 *
 * GUARDA: xr_fdio_open() so aceita caminhos /dev/pts/N (PTY) a menos que o binario seja compilado com
 * -DXR829_ALLOW_REAL_UART=1. Essa opcao NAO e usada por nenhum alvo do Makefile: habilitar o
 * dialogo com o chip real exige ADR e a central ligada (fase offline: proibido).
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#ifndef XR829_FDIO_H
#define XR829_FDIO_H

#include "xr829_btinit.h"
#include "xr829_fakechip.h"

#include <pthread.h>

typedef struct {
	int fd;
} xr_fdio_t;

/* abre path (somente /dev/pts/N sem XR829_ALLOW_REAL_UART), modo raw. 0 = ok */
int xr_fdio_open(xr_fdio_t *d, const char *path);
int xr_fdio_adopt(xr_fdio_t *d, int fd);        /* usa fd ja aberto (slave de um PTY criado aqui) */
void xr_fdio_close(xr_fdio_t *d);
void xr_fdio_make_io(xr_fdio_t *d, xr_io_t *io);

/* PTY com chip simulado */
typedef struct {
	int master;
	char slave_path[64];
	fakechip_t *chip;
	pthread_t th;
	volatile int stop;
	int started;
} xr_ptychip_t;

int xr_ptychip_start(xr_ptychip_t *p, fakechip_t *chip);   /* cria PTY e thread; 0 = ok */
void xr_ptychip_stop(xr_ptychip_t *p);

#endif
