/* xr829_fdio.c -- ver xr829_fdio.h. SPDX-License-Identifier: GPL-2.0-or-later */
#define _GNU_SOURCE
#include "xr829_fdio.h"

#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <poll.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

static speed_t baud_to_speed(uint32_t b)
{
	switch (b) {
	case 115200: return B115200;
	case 230400: return B230400;
	case 460800: return B460800;
	case 921600: return B921600;
	case 1000000: return B1000000;
	case 1500000: return B1500000;
	case 2000000: return B2000000;
	case 3000000: return B3000000;
	}
	return 0;
}

int xr_fdio_adopt(xr_fdio_t *d, int fd)
{
	struct termios t;

	d->fd = fd;
	if (tcgetattr(fd, &t) < 0)
		return -errno;
	cfmakeraw(&t);
	t.c_cc[VMIN] = 0;
	t.c_cc[VTIME] = 0;
	return tcsetattr(fd, TCSANOW, &t) < 0 ? -errno : 0;
}

int xr_fdio_open(xr_fdio_t *d, const char *path)
{
	int fd;
	char rp[PATH_MAX];

	if (!path)
		return -EPERM;
#ifndef XR829_ALLOW_REAL_UART
	/* so PTY: resolve links e ".." ANTES de comparar o prefixo (evita /dev/pts/../ttyS1) */
	if (!realpath(path, rp) || strncmp(rp, "/dev/pts/", 9) != 0)
		return -EPERM;     /* nada de UART real nesta fase */
	path = rp;
#else
	(void)rp;
#endif
	fd = open(path, O_RDWR | O_NOCTTY | O_NONBLOCK);
	if (fd < 0)
		return -errno;
	if (xr_fdio_adopt(d, fd) < 0) {
		close(fd);
		return -EIO;
	}
	return 0;
}

void xr_fdio_close(xr_fdio_t *d)
{
	if (d->fd >= 0)
		close(d->fd);
	d->fd = -1;
}

static int io_write(void *ctx, const uint8_t *buf, size_t len)
{
	xr_fdio_t *d = ctx;
	size_t off = 0;
	int stalls = 0;

	while (off < len) {
		ssize_t k = write(d->fd, buf + off, len - off);

		if (k > 0) {
			off += (size_t)k;
			stalls = 0;
			continue;
		}
		if (k < 0 && (errno == EAGAIN || errno == EINTR)) {
			struct pollfd p = { d->fd, POLLOUT, 0 };

			if (poll(&p, 1, 100) == 0 && ++stalls > 50)    /* ~5 s sem escoar */
				return -ETIMEDOUT;
			continue;
		}
		return -EIO;
	}
	return 0;
}

static int io_read(void *ctx, uint8_t *buf, size_t max, uint32_t timeout_ms)
{
	xr_fdio_t *d = ctx;
	struct pollfd p = { d->fd, POLLIN, 0 };
	int r = poll(&p, 1, (int)timeout_ms);
	ssize_t k;

	if (r < 0)
		return errno == EINTR ? 0 : -EIO;
	if (r == 0)
		return 0;
	k = read(d->fd, buf, max);
	if (k < 0)
		return (errno == EAGAIN || errno == EINTR) ? 0 : -EIO;
	return (int)k;
}

static int io_set_baud(void *ctx, uint32_t baud)
{
	xr_fdio_t *d = ctx;
	struct termios t;
	speed_t s = baud_to_speed(baud);

	if (!s || tcgetattr(d->fd, &t) < 0)
		return -1;
	cfsetispeed(&t, s);
	cfsetospeed(&t, s);
	return tcsetattr(d->fd, TCSANOW, &t);
}

static int io_set_flow(void *ctx, int on)
{
	xr_fdio_t *d = ctx;
	struct termios t;

	if (tcgetattr(d->fd, &t) < 0)
		return -1;
	if (on)
		t.c_cflag |= CRTSCTS;
	else
		t.c_cflag &= ~CRTSCTS;
	return tcsetattr(d->fd, TCSANOW, &t);
}

static void io_flush_rx(void *ctx) { tcflush(((xr_fdio_t *)ctx)->fd, TCIFLUSH); }

static void io_sleep_ms(void *ctx, uint32_t ms)
{
	struct timespec ts = { ms / 1000, (long)(ms % 1000) * 1000000L };

	(void)ctx;
	while (nanosleep(&ts, &ts) < 0 && errno == EINTR)
		;
}

static uint32_t io_now_ms(void *ctx)
{
	struct timespec ts;

	(void)ctx;
	clock_gettime(CLOCK_MONOTONIC, &ts);
	return (uint32_t)(ts.tv_sec * 1000u + ts.tv_nsec / 1000000u);
}

void xr_fdio_make_io(xr_fdio_t *d, xr_io_t *io)
{
	io->ctx = d;
	io->write = io_write;
	io->read = io_read;
	io->set_baud = io_set_baud;
	io->set_flow = io_set_flow;
	io->flush_rx = io_flush_rx;
	io->sleep_ms = io_sleep_ms;
	io->now_ms = io_now_ms;
}

/* ------------------------------------------------------------------ PTY + chip simulado */
static void *chip_thread(void *arg)
{
	xr_ptychip_t *p = arg;
	uint8_t buf[2048];

	while (!p->stop) {
		struct pollfd pf = { p->master, POLLIN, 0 };
		int r = poll(&pf, 1, 5);

		if (r > 0 && (pf.revents & POLLIN)) {
			ssize_t k = read(p->master, buf, sizeof(buf));

			if (k > 0)
				fc_rx(p->chip, buf, (size_t)k);
		}
		while (fc_tx_pending(p->chip)) {
			size_t n = fc_tx(p->chip, buf, sizeof(buf));
			size_t off = 0;

			while (off < n) {
				ssize_t w = write(p->master, buf + off, n - off);

				if (w > 0)
					off += (size_t)w;
				else if (w < 0 && errno != EAGAIN && errno != EINTR)
					break;
				else
					usleep(1000);
			}
		}
	}
	return NULL;
}

int xr_ptychip_start(xr_ptychip_t *p, fakechip_t *chip)
{
	char name[64];
	struct termios t;

	memset(p, 0, sizeof(*p));
	p->chip = chip;
	p->master = posix_openpt(O_RDWR | O_NOCTTY | O_NONBLOCK);
	if (p->master < 0)
		return -errno;
	if (grantpt(p->master) < 0 || unlockpt(p->master) < 0 || ptsname_r(p->master, name, sizeof(name)) != 0) {
		close(p->master);
		return -EIO;
	}
	snprintf(p->slave_path, sizeof(p->slave_path), "%s", name);
	if (tcgetattr(p->master, &t) == 0) {
		cfmakeraw(&t);
		tcsetattr(p->master, TCSANOW, &t);
	}
	if (pthread_create(&p->th, NULL, chip_thread, p) != 0) {
		close(p->master);
		return -EAGAIN;
	}
	p->started = 1;
	return 0;
}

void xr_ptychip_stop(xr_ptychip_t *p)
{
	if (p->started) {
		p->stop = 1;
		pthread_join(p->th, NULL);
		p->started = 0;
	}
	if (p->master >= 0)
		close(p->master);
	p->master = -1;
}
