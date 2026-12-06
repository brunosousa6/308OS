# Inicializador de bancada do BT do XR829 (rom/a10/drivers/xr829/bt).
#   make test       compila e roda os testes de host (x86; tudo SIMULADO)
#   make test-asan  idem com AddressSanitizer + UBSan
#   make test-arm   testes compilados p/ ARMv7 estatico e executados sob qemu-user (qemu-arm); so simulado, nunca UART real
#   make arm        binario ARMv7 estatico (arm-linux-gnueabihf-gcc) em build/arm/ (fora do Git via build/)
#   make clean
# Nenhum alvo habilita -DXR829_ALLOW_REAL_UART: a CLI so aceita /dev/pts/*.
CC      ?= gcc
CROSS   ?= arm-linux-gnueabihf-
ARM_CC  := $(CROSS)gcc
WARN    := -Wall -Wextra -Werror -Wshadow -Wpointer-arith -Wcast-align -Wstrict-prototypes -Wformat=2
CFLAGS  ?= -O2 -g
CORE    := xr829_btinit.c xr829_fakechip.c xr829_fdio.c
B       := build
BR_SRC  := xr829_bringup.c
BR_DEPS := xr829_bringup.h xr829_btinit.h xr829_fakechip.h tests/test_bringup.c

all: test arm

$(B)/host/test_btinit: $(CORE) tests/test_btinit.c tests/golden_vectors.h xr829_btinit.h xr829_fakechip.h xr829_fdio.h
	@mkdir -p $(B)/host
	$(CC) $(CFLAGS) $(WARN) -std=gnu11 -o $@ tests/test_btinit.c $(CORE) -lpthread

$(B)/host/test_btinit_asan: $(CORE) tests/test_btinit.c tests/golden_vectors.h xr829_btinit.h xr829_fakechip.h xr829_fdio.h
	@mkdir -p $(B)/host
	$(CC) -O1 -g $(WARN) -std=gnu11 -fsanitize=address,undefined -fno-omit-frame-pointer -o $@ tests/test_btinit.c $(CORE) -lpthread

$(B)/host/test_bringup: $(CORE) $(BR_SRC) $(BR_DEPS)
	@mkdir -p $(B)/host
	$(CC) $(CFLAGS) $(WARN) -std=gnu11 -o $@ tests/test_bringup.c $(BR_SRC) $(CORE) -lpthread

$(B)/host/test_bringup_asan: $(CORE) $(BR_SRC) $(BR_DEPS)
	@mkdir -p $(B)/host
	$(CC) -O1 -g $(WARN) -std=gnu11 -fsanitize=address,undefined -fno-omit-frame-pointer -o $@ tests/test_bringup.c $(BR_SRC) $(CORE) -lpthread

test: $(B)/host/test_btinit $(B)/host/test_bringup
	$(B)/host/test_btinit
	$(B)/host/test_bringup

test-asan: $(B)/host/test_btinit_asan $(B)/host/test_bringup_asan
	$(B)/host/test_btinit_asan
	$(B)/host/test_bringup_asan

# Mesmos testes em ARMv7 estatico, executados por qemu-user (QEMU_ARM=qemu-arm). O chip continua SIMULADO.
QEMU_ARM ?= qemu-arm
$(B)/arm/test_btinit: $(CORE) tests/test_btinit.c tests/golden_vectors.h xr829_btinit.h xr829_fakechip.h xr829_fdio.h
	@mkdir -p $(B)/arm
	$(ARM_CC) -O2 $(WARN) -std=gnu11 -march=armv7-a+fp -static -o $@ tests/test_btinit.c $(CORE) -lpthread

$(B)/arm/test_bringup: $(CORE) $(BR_SRC) $(BR_DEPS)
	@mkdir -p $(B)/arm
	$(ARM_CC) -O2 $(WARN) -std=gnu11 -march=armv7-a+fp -static -o $@ tests/test_bringup.c $(BR_SRC) $(CORE) -lpthread

test-arm: $(B)/arm/test_btinit $(B)/arm/test_bringup
	$(QEMU_ARM) $(B)/arm/test_btinit
	$(QEMU_ARM) $(B)/arm/test_bringup

$(B)/arm/xr829_btinit: $(CORE) xr829_btinit_main.c xr829_btinit.h xr829_fakechip.h xr829_fdio.h
	@mkdir -p $(B)/arm
	$(ARM_CC) -O2 $(WARN) -std=gnu11 -march=armv7-a+fp -static -o $@ xr829_btinit_main.c $(CORE) -lpthread
	$(CROSS)strip -o $@.stripped $@

arm: $(B)/arm/xr829_btinit

# Mesmo codigo, build nativo, para --selftest em x86 (PTY + chip simulado)
$(B)/host/xr829_btinit: $(CORE) xr829_btinit_main.c
	@mkdir -p $(B)/host
	$(CC) $(CFLAGS) $(WARN) -std=gnu11 -o $@ xr829_btinit_main.c $(CORE) -lpthread

selftest: $(B)/host/xr829_btinit
	$< --selftest

clean:
	rm -rf $(B)

.PHONY: all test test-asan test-arm arm selftest clean
