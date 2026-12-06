/*
 * xr829_btinit.h -- inicializador de BANCADA do Bluetooth do XRadio XR829 (UART).
 *
 * STATUS: implementado a partir da LEITURA do hciattach_xradio.c (Sakura-Pi/Xradio-XR829-Bluetooth,
 * branch bluez-5.54-xradio, commit d7a793ae529de0c27ebd91867636485877c22ef8, GPL-2.0+) e de
 * strings do gocsdk_xr829 da NWD. NUNCA falou com um XR829 de verdade: so com o chip simulado
 * (xr829_fakechip.c), que e um MODELO escrito a partir do mesmo entendimento do protocolo,
 * nao uma prova. Ver docs/research/XR829_BT_INIT.md (confirmado / provavel / nao verificado).
 *
 * Esta biblioteca NAO mexe em GPIO/energia, NAO abre dispositivo sozinha e NAO escreve em flash:
 * so troca bytes por uma camada xr_io_t fornecida pelo chamador (UART real, PTY ou mock).
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
#ifndef XR829_BTINIT_H
#define XR829_BTINIT_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* ------------------------------------------------------------------ erros e estados */
typedef enum {
	XR_OK            = 0,
	XR_E_ARG         = -1,   /* parametro invalido */
	XR_E_IO          = -2,   /* falha de leitura/escrita na camada io */
	XR_E_TIMEOUT     = -3,   /* sem resposta no prazo */
	XR_E_NO_SYNC     = -4,   /* BROM nao respondeu "OK"/"KO" ao 0x55 (chip sem energia/reset?) */
	XR_E_BAD_ACK     = -5,   /* resposta BROM sem magic/flag ACK/payload_len != 0 */
	XR_E_ACK_CSUM    = -6,   /* checksum do ACK BROM invalido */
	XR_E_CHIP_ERR    = -7,   /* ACK com flag de erro; codigo em ctx.chip_err */
	XR_E_FW_INVALID  = -8,   /* arquivo de firmware com tamanho/forma incompativel */
	XR_E_FW_HASH     = -9,   /* SHA-256 do firmware difere do esperado */
	XR_E_HCI_UNEXP   = -10,  /* evento HCI fora de sequencia */
	XR_E_HCI_STATUS  = -11,  /* Command Complete com status != 0 */
	XR_E_HCI_FORMAT  = -12,  /* pacote HCI malformado */
	XR_E_BUDGET      = -13,  /* orcamento total de tempo esgotado */
	XR_E_BDADDR      = -14,  /* BD_ADDR invalido (zero ou LAP reservado 9E8B00-9E8B3F) */
	XR_E_CANCELLED   = -15   /* cancelado pelo chamador (cfg->cancel devolveu != 0); nada mais e enviado ao chip */
} xr_err_t;

typedef enum {
	XR_S_IDLE = 0,
	XR_S_SYNC1,        /* 0x55 ate "OK"/"KO" na velocidade inicial */
	XR_S_SETUART,      /* BROM SETUART (troca de baud do chip) */
	XR_S_SYNC2,        /* 0x55 de novo na velocidade rapida */
	XR_S_FW_LOAD,      /* BROM SEQWR em blocos */
	XR_S_SETPC,        /* BROM SETPC: executa o firmware */
	XR_S_HCI_RESET1,   /* HCI_Reset */
	XR_S_HCI_BAUD,     /* vendor 0xFC18 + troca do baud do host */
	XR_S_HCI_BDADDR,   /* vendor 0xFC0A (opcional) */
	XR_S_HCI_RESET2,   /* HCI_Reset final (so se BD_ADDR foi gravado) */
	XR_S_DONE,
	XR_S_FAILED
} xr_state_t;

/* ------------------------------------------------------------------ camada de E/S (injetada) */
typedef struct xr_io {
	void *ctx;
	/* escreve len bytes ou falha: 0 = ok, <0 = erro */
	int (*write)(void *ctx, const uint8_t *buf, size_t len);
	/* le ate max bytes esperando no maximo timeout_ms: >0 = bytes lidos, 0 = timeout, <0 = erro */
	int (*read)(void *ctx, uint8_t *buf, size_t max, uint32_t timeout_ms);
	int (*set_baud)(void *ctx, uint32_t baud);          /* 0 = ok */
	int (*set_flow)(void *ctx, int rtscts);              /* 0 = ok */
	void (*flush_rx)(void *ctx);
	void (*sleep_ms)(void *ctx, uint32_t ms);
	uint32_t (*now_ms)(void *ctx);                       /* relogio monotonico em ms */
} xr_io_t;

/* ------------------------------------------------------------------ configuracao */
typedef struct {
	uint32_t init_baud;        /* padrao 115200 (hciattach: init_speed) */
	uint32_t fast_baud;        /* padrao 1500000 (hciattach/gocsdk: speed) */
	uint32_t sync_period_ms;   /* padrao 20 (hciattach: usleep(20000)) */
	uint32_t sync_max_tries;   /* padrao 150 (= ~3 s; o original nao tem limite) */
	uint32_t ack_timeout_ms;   /* padrao 1000 */
	uint32_t hci_timeout_ms;   /* padrao 4000 (comentario alarm(4) no original) */
	uint32_t total_budget_ms;  /* padrao 60000 */
	uint32_t chunk;            /* padrao 1024 (= SZ_1K do original); maximo 1024 */
	uint32_t addr_load;        /* padrao 0 (XR829) */
	uint32_t addr_run;         /* padrao 0 (XR829) */
	int      hw_flow;          /* padrao 1: RTS/CTS apos o firmware subir */
	const uint8_t *bdaddr;     /* 6 bytes, LSB primeiro (ordem HCI); NULL = nao grava */
	const uint8_t *fw_sha256;  /* 32 bytes esperados do firmware; NULL = nao confere */
	void (*log)(void *user, const char *line);
	void *log_user;
	/* Cancelamento cooperativo (opcional; NULL = desligado). Consultado a cada mudanca de estado, a cada tentativa de sync,
	 * a cada bloco do firmware e a cada espera de byte (rd_exact / evento HCI). != 0 => XR_E_CANCELLED, sem escrever mais nada. */
	int (*cancel)(void *user);
	void *cancel_user;
} xr_config_t;

typedef struct {
	xr_state_t state;
	xr_err_t   err;
	uint8_t    chip_err;       /* byte de erro do ACK BROM (1..5), se err == XR_E_CHIP_ERR */
	uint8_t    hci_status;     /* status do Command Complete, se err == XR_E_HCI_STATUS */
	uint32_t   sync_tries;
	uint32_t   blocks_sent;
	uint32_t   t_start_ms;
	xr_state_t failed_in;      /* estado em que falhou */
} xr_ctx_t;

void xr_config_defaults(xr_config_t *cfg);

/* Executa toda a sequencia. Retorna XR_OK ou o erro (tambem em ctx->err/failed_in).
 * fw/fw_len: conteudo do firmware (fw_xr829_bt*.bin); o chamador le o arquivo. */
int xr_btinit_run(xr_ctx_t *ctx, const xr_io_t *io, const xr_config_t *cfg,
		  const uint8_t *fw, size_t fw_len);

const char *xr_state_name(xr_state_t s);
const char *xr_err_name(xr_err_t e);

/* ------------------------------------------------------------------ pecas testaveis isoladamente */
#define XR_BROM_HDR_LEN 12
#define XR_BROM_FLAG_ERROR (1u << 0)
#define XR_BROM_FLAG_ACK   (1u << 1)
#define XR_BROM_FLAG_CHECK (1u << 2)
#define XR_BROM_FLAG_RETRY (1u << 3)
#define XR_BROM_FLAG_EXE   (1u << 4)
#define XR_BROM_CMD_SETUART 0x10u   /* CMD_ID(SYSCTL=2, 0) */
#define XR_BROM_CMD_SETPC   0x13u   /* CMD_ID(SYSCTL=2, 3) */
#define XR_BROM_CMD_SEQWR   0x09u   /* CMD_ID(SEQRQ=1, 1) */

/* soma de palavras de 16 bits LITTLE-ENDIAN (byte final solto somado como byte), mod 2^16,
 * sem complemento: e o check_sum16() do original aplicado a imagem "host LE". */
uint16_t xr_sum16_le(const uint8_t *p, size_t n);

/* Montam o pacote de COMANDO no formato do fio (campos multi-byte em big-endian).
 * Retornam o tamanho escrito (17, 17, 23) ou <0. out precisa de >= 23 bytes. */
int xr_brom_build_setuart(uint8_t *out, size_t cap, uint32_t baud, uint8_t lcr);
int xr_brom_build_setpc(uint8_t *out, size_t cap, uint32_t pc);
int xr_brom_build_seqwr(uint8_t *out, size_t cap, uint32_t addr, const uint8_t *data, uint32_t len);

/* Valida o cabecalho de 12 bytes de um ACK. 0 = ok; XR_E_BAD_ACK / XR_E_ACK_CSUM /
 * XR_E_CHIP_ERR (nesse caso o chamador le o byte de erro seguinte). */
int xr_brom_check_ack(const uint8_t hdr[XR_BROM_HDR_LEN]);

typedef struct {
	uint8_t evt;          /* codigo do evento (0x0e Command Complete, 0x0f Status, 0xff vendor...) */
	uint8_t plen;
	const uint8_t *params;
	uint8_t  ncmd;        /* so Command Complete */
	uint16_t opcode;      /* so Command Complete / Status */
	uint8_t  status;      /* so Command Complete (primeiro byte de retorno) / Status */
} xr_hci_evt_t;

/* Parser de UM evento HCI H4 (indicador 0x04). Retorna 0 = completo (*consumed preenchido),
 * 1 = faltam bytes, <0 = XR_E_HCI_FORMAT. Nao copia: params aponta para buf. */
int xr_hci_parse_event(const uint8_t *buf, size_t len, xr_hci_evt_t *out, size_t *consumed);

int xr_fw_validate(const uint8_t *fw, size_t len);          /* 0 ou XR_E_FW_INVALID */
int xr_bdaddr_valid(const uint8_t bdaddr[6]);               /* 1 = valido (LSB primeiro) */

/* SHA-256 (para fixar o firmware) */
void xr_sha256(const uint8_t *data, size_t len, uint8_t out[32]);

#ifdef __cplusplus
}
#endif
#endif /* XR829_BTINIT_H */
