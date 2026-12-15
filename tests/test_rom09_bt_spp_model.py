"""Modelo SIMULADO da tabela SPP/sockets do binario NWD `gocsdk_xr829` (ROM09, R09-02/R09-03).

SIMULADO: nada aqui foi executado na central nem no binario. Este arquivo e uma transcricao em Python,
instrucao por instrucao, da logica desmontada (Thumb-2) de
firmware/extracted/S212101/system/bin/gocsdk_xr829
SHA-256 3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17.
Enderecos nos comentarios = enderecos virtuais do ELF (primeiro PT_LOAD: VA == offset no arquivo).
Analise e rotulos (CONFIRMADO_EM_FONTE / PROVAVEL / NAO_VERIFICADO): docs/rom09/BT_ROOT_CAUSE.md.

O que e modelado so com instrucoes lidas (CONFIRMADO_EM_FONTE):
  - tabela de 3 slots, base 0xfbb14 (.bss), stride 0x24: +0 ativo, +4 fd, +8 spp_num, +0xc bdaddr;
  - sub_10640 (init), sub_fad0 (aloca slot), sub_fb48 (thread: handshake do endereco e leitura),
    sub_10598 (on_spp_connected), sub_104f0 (socket_on_spp_disconnected), sub_6a498 (connect),
    sub_6aa44/6ac02..6ac2c (SPP_CONNECT_IND e armadilha do timer), sub_6a274 (replay), sub_69efc.
Suposicoes marcadas PROVAVEL no codigo: estado `CONNECTED=2` da instancia SPP e liberacao da instancia
no SPP_DISCONNECT_IND (as instrucoes que escrevem isso nao foram seguidas ate o fim).

R09-02 continuacao (BT_ROOT_CAUSE.md secao 9): modelo do close limpo do app (GOC nao percebe) e do patch de passe duplo.
Nao e prova de comportamento em campo; e um modelo para fixar o raciocinio e servir de teste de regressao
de qualquer patch futuro (a correcao proposta aqui tambem e SO MODELO; nao existe binario patcheado).
"""
import hashlib
import os
import unittest

BIN = os.path.join(os.path.dirname(__file__), '..', 'firmware', 'extracted', 'S212101', 'system', 'bin',
                   'gocsdk_xr829')
BIN_SHA256 = '3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17'

NSLOT = 3            # sub_10640 loop 0x10684 `cmp r4,r7` ; sub_10598 0x105d8 `cmp r4,#3`
NO_SPP = 0xff        # sub_10640 0x10670 `strb r6,[r4,#-4]` (r6=-1)
NO_FD = -1           # sub_10640 0x1066a `str r6,[r4,#-8]`
IDLE, CONNECTED, CONNECTING = 1, 2, 0xa   # 6a498 0x6a53c `cmp r8,#1`, 0x6a546 `str 0xa`; 2: PROVAVEL (6a628 0x6a658)

OBD = 'OBD-8DC5'     # mascarado
PHONE = 'PHONE-3320'  # mascarado


class Slot(object):
    """Entrada de 0x24 bytes em 0xfbb14."""
    def __init__(self):
        self.reset()

    def reset(self):
        self.flag = 0        # +0   ; sub_10640 0x10676 `strb r5,[r4,#-0x30]`
        self.fd = NO_FD      # +4
        self.spp = NO_SPP    # +8
        self.bd = None       # +0xc ; sub_a1240+0xe zera

    def __repr__(self):
        return 'Slot(flag=%d fd=%d spp=%#x bd=%s)' % (self.flag, self.fd, self.spp, self.bd)


class Inst(object):
    """sppAppInst[i] (stride 0x24; estado em +4; bdaddr em +0x20 conforme sub_6a2c4/6a498)."""
    def __init__(self):
        self.state = IDLE
        self.bd = None


class Stalled(Exception):
    """sub_fb48 0xfe1e..0xfe32: laco `sleep(1)` sem fim (spp_num==0xff e flag==1)."""


class Nwd(object):
    """variant: None = sub_104f0 original; 'A' = patch passe unico (BT_ROOT_CAUSE.md 6.1);
    'two_pass' = patch de passe duplo (BT_ROOT_CAUSE.md 9.5). `fixed=True` e atalho de 'A'."""
    def __init__(self, fixed=False, variant=None):
        self.variant = variant or ('A' if fixed else None)
        self.fixed = self.variant is not None
        self.peer_closed = set()            # fds cujo cliente local fechou (so o app sabe; a GOC nao)
        self.log = []
        self.closed_fds = []
        self.sent = []                      # (spp, data) enviados ao SPP via sub_6a138
        # sub_10640: init da tabela
        self.slot = [Slot() for _ in range(NSLOT)]
        self.inst = [Inst() for _ in range(NSLOT)]
        # G_MODE = byte @0xf6257: valor inicial 2 em .data (arquivo 0xf5257); escrito por fb48 (0), 69efc (2)
        self.mode = 2
        # buffer "lost sppdata" @0xf6f00: [0]=spp, [2..3]=len, [4..]=dados; inicial ff 00 07 00 "ATST19\r"
        self.lost_spp = 0xff
        self.lost_len = 7
        self.lost_data = b'ATST19\r'
        self.timer = False                  # handle GOT 0xf5a7c / sub_3d154 (0x7a120 = 500000)
        self.next_fd = 10

    # --- sub_fad0 (0xfad0..0xfafe): primeiro slot com fd == -1 recebe o fd aceito
    def accept(self):
        fd = self.next_fd
        self.next_fd += 1
        if self.slot[0].fd == NO_FD:
            i = 0
        elif self.slot[1].fd == NO_FD:
            i = 1
        elif self.slot[2].fd == NO_FD:
            i = 2
        else:
            self.log.append('error: spp_socket error:all clients are connected')   # 0xfb08..0xfb10
            return None
        self.slot[i].fd = fd
        return i

    # --- sub_6a498 (connect_spp chamado por fb48 0xfdf8)
    def connect_6a498(self, bd):
        for i in range(NSLOT):                                  # 0x6a4f0..0x6a532
            if self.inst[i].bd == bd:                           # sub_a1258 compara bdaddr; NAO olha estado
                self.log.append('already connected : %d' % i)   # 0x6a51a
                return 0                                        # 0x6a52a movs r0,#0
        if self.inst[0].state == IDLE:                          # 0x6a534..0x6a540: so a instancia 0
            self.inst[0].state = CONNECTING                     # 0x6a546
            self.inst[0].bd = bd
            return 1
        return 0

    # --- sub_fb48 0xfcc8..0xfdfc: o cliente local escreve o endereco (12 chars) -> handshake
    def client_addr(self, idx, bd):
        s = self.slot[idx]
        s.bd = bd                                               # sub_cc5c: string -> bdaddr em +0xc
        for j in range(NSLOT):                                  # 0xfd4e..0xfdd4
            o = self.slot[j]
            if o.flag != 0 and o.bd == bd:
                s.flag = 1                                      # 0xfd72
                s.spp = o.spp                                   # 0xfd7c..0xfd7e
                self.closed_fds.append(o.fd)                    # 0xfd8a close(o.fd) sem checar -1
                o.fd, o.spp, o.flag = NO_FD, NO_SPP, 0          # 0xfd94..0xfda4
                self.log.append('spp Connected')
                if s.spp == NO_SPP:                             # 0xfdba..0xfdc4
                    self.mode = 0
                    self.connect_6a498(bd)
                return
        s.flag = 1                                              # 0xfde8
        self.mode = 0                                           # 0xfdf4 strb 0 em G_MODE
        self.log.append('spp_socket connect succeed')
        self.connect_6a498(bd)                                  # 0xfdf8

    # --- leitura de dados do cliente local (sub_fb48 0xfdfe..0xfe3a)
    def app_write(self, idx, data):
        s = self.slot[idx]
        if s.spp == NO_SPP and s.flag == 1:
            raise Stalled(idx)                                  # 0xfe26..0xfe32 sleep(1) em laco
        return self.send_6a138(s.spp, data)

    # --- sub_6a138 (envio ao SPP) e armazenamento no buffer "lost"
    def send_6a138(self, spp, data):
        if spp == NO_SPP:                                       # 0x6a150 / 0x6a154
            if self.mode == 0:                                  # `ldrb r1,[r5]` G_MODE; cbnz -> pula
                self.lost_data, self.lost_len = data, len(data)   # 0x6a15c..0x6a170 (spp [0] NAO e alterado)
            return False
        if self.inst[spp].state <= 1:                           # 0x6a190..0x6a194
            if self.mode == 0:
                self.lost_data, self.lost_len = data, len(data)   # 0x6a1b2..0x6a1d0
            return False
        self.sent.append((spp, data))                           # 0x6a204..0x6a22c (sub_6d726 / sub_3d2dc)
        return True

    # --- sub_6a274 (callback do timer 500 ms): replay do buffer
    def replay_timer(self):
        self.timer = False                                      # 0x6a282 str 0 em 0xf5a7c
        if self.lost_len:                                       # 0x6a284 ldrh [r5,#2]; cbz
            self.log.append('lost sppdata [%d] %s' % (self.lost_spp, self.lost_data.decode().strip()))
            self.send_6a138(self.lost_spp, self.lost_data)      # 0x6a2aa b.w sub_6a138 (r0=[0], r1=len, r2=buf+4)

    # --- sub_10598 (on_spp_connected)
    def on_spp_connected_10598(self, spp, bd):
        for i in range(NSLOT):
            s = self.slot[i]
            if s.flag != 0 and s.bd == bd:                      # 0x105b6..0x105c4
                s.spp = spp                                     # 0x105d0 strb r6,[r4,#8]
                return True
        self.log.append('spp connected with no socket')         # 0x10606
        return False

    # --- sub_6aa44 case SPP_CONNECT_IND (0x6ab2c..0x6ac48), caminho result==0
    def spp_connect_ind(self, spp, bd):
        self.inst[spp].state = CONNECTED                        # PROVAVEL (0x6a190 exige >1 p/ enviar)
        self.inst[spp].bd = bd
        if self.mode == 0:                                      # 0x6abf4 ldrb [r8]; cbnz -> 0x6ac30
            self.lost_spp = spp                                 # 0x6ac02 strb r4,[0xf6f00]
            self.on_spp_connected_10598(spp, bd)                # 0x6ac04
            self.timer = True                                   # 0x6ac28 sub_3d154(0x7a120,6a275)

    # --- sub_104f0 ORIGINAL (socket_on_spp_disconnected)
    def _close_slot(self, i):
        s = self.slot[i]
        if s.fd != NO_FD:                                       # 0x10538 adds r2,r0,#1; beq
            self.closed_fds.append(s.fd)                        # 0x1053c close
        s.fd, s.spp, s.flag = NO_FD, NO_SPP, 0                  # 0x1054e..0x10554

    def socket_on_spp_disconnected(self, spp):
        if self.variant == 'two_pass':
            return self._sock_disc_two_pass(spp)
        if self.variant == 'A':
            return self._sock_disc_fixed(spp)
        self.log.append('spp disconnected %d So close socket' % spp)   # 0x10520: spp so entra no log
        for i in range(NSLOT):                                  # 0x104f6..0x10510: 1o slot com flag == 1
            if self.slot[i].flag == 1:
                self._close_slot(i)                             # NAO consulta spp; NAO chama sub_6a628
                return i
        self.log.append('error: uninited spp disconnected %d' % spp)   # 0x10566
        return None

    # --- CORRECAO PROPOSTA (variante A do contrato de patch; SO MODELO)
    def _sock_disc_fixed(self, spp):
        for i in range(NSLOT):
            s = self.slot[i]
            if s.flag == 1 and (s.spp == spp or s.spp == NO_SPP):   # vide BT_ROOT_CAUSE.md "variante A"
                self.log.append('spp disconnected %d So close socket' % spp)
                self._close_slot(i)
                return i
        self.log.append('error: uninited spp disconnected %d' % spp)
        return None

    # --- PASSE DUPLO (BT_ROOT_CAUSE.md 9.5; SO MODELO, espelha os 30 bytes propostos para 0x104f6..0x10513):
    #   r4=0; laco: ldrb flag; cbz -> proximo (flag != 0, nao == 1); ldrb spp; cmp spp,r0; beq achou
    #   fim do laco: se r0 == 0xff -> 0x10558 (nao achou); senao r0 = 0xff e repete (passe 2 = pendente).
    #   r0 e SOBRESCRITO com 0xff no passe 2: so os logs (0x1051c / 0x10560) mostram 255.
    def _sock_disc_two_pass(self, spp):
        key = spp
        while True:
            for i in range(NSLOT):
                s = self.slot[i]
                if s.flag != 0 and s.spp == key:
                    self.log.append('spp disconnected %d So close socket' % key)
                    self._close_slot(i)
                    return i
            if key == NO_SPP:
                self.log.append('error: uninited spp disconnected %d' % key)
                return None
            key = NO_SPP

    # --- o app fecha o seu lado do socket local. A GOC NAO percebe: sub_fb48 0xfe1a `subs r6,r0,#0; ble 0xfe3e`
    #     (read()==0/erro so avanca para o proximo slot); sub_6a628 so e chamada se fcntl(fd,F_GETFL) falhar (0xfbc8..0xfc02).
    def app_close_clean(self, idx):
        self.peer_closed.add(self.slot[idx].fd)     # nada mais muda na tabela, nas instancias SPP nem em G_MODE

    # --- sub_69efc (SPP_DISCONNECT_IND, e tambem falha de conexao via 0x6ac6c)
    def spp_disconnect_ind(self, spp):
        r = self.socket_on_spp_disconnected(spp)                # 0x69f60 (antes: sub_3f578, ignorado)
        if self.lost_spp == spp:                                # 0x69f6a cmp [0xf6f00], r5
            self.mode = 2                                       # 0x69f74
            self.lost_spp = 0xff                                # 0x69f78
        self.inst[spp].state = IDLE                             # PROVAVEL: liberacao da instancia caida
        self.inst[spp].bd = None
        return r


def obd_connected(fixed=False, variant=None):
    """Estado de campo: app abriu socket (slot 0), OBD ligado na instancia SPP 0 e vinculado."""
    n = Nwd(fixed, variant)
    idx = n.accept()
    assert idx == 0
    n.client_addr(idx, OBD)                  # handshake -> mode=0, connect_6a498 -> inst0 CONNECTING
    n.spp_connect_ind(0, OBD)                # BT conecta o OBD: vincula slot 0 <-> spp 0, arma timer
    return n


class InitialStateTests(unittest.TestCase):
    def test_initial_globals(self):
        n = Nwd()
        self.assertEqual(n.mode, 2)                       # .data 0xf6257 = 0x02
        self.assertEqual((n.lost_spp, n.lost_len, n.lost_data), (0xff, 7, b'ATST19\r'))   # .data 0xf6f00
        for s in n.slot:
            self.assertEqual((s.flag, s.fd, s.spp), (0, -1, 0xff))

    def test_accept_first_free_slot_and_overflow(self):
        n = Nwd()
        self.assertEqual([n.accept(), n.accept(), n.accept()], [0, 1, 2])
        self.assertIsNone(n.accept())
        self.assertIn('error: spp_socket error:all clients are connected', n.log)


class IncidentTests(unittest.TestCase):
    """07:39:57 de 2026-12-15 (logcat_0748.txt:8445..9093) reproduzido no modelo."""

    def test_obd_binding_and_atst19_replay_hits_the_obd_too(self):
        n = obd_connected()
        self.assertEqual(n.slot[0].spp, 0)
        n.replay_timer()
        # logs reais: "lost sppdata [0] ATST19" (logcat_boot.txt:10027, logcat_drive.txt:13555)
        self.assertIn('lost sppdata [0] ATST19', n.log)
        self.assertEqual(n.sent, [(0, b'ATST19\r')])

    def test_phone_spp_then_disconnect_closes_obd_socket_and_leaves_inst0_connected(self):
        n = obd_connected()
        n.replay_timer()
        n.log[:] = []
        n.sent[:] = []
        fd_obd = n.slot[0].fd
        # 07:39:57.226 celular abre SPP de entrada na instancia 1 (logcat_0748.txt:8445)
        n.spp_connect_ind(1, PHONE)
        self.assertIn('spp connected with no socket', n.log)
        self.assertEqual(n.slot[0].spp, 0)               # nada foi vinculado ao celular
        # 07:39:57.726 sondagem ATST19 injetada na instancia 1 (logcat_0748.txt:8462)
        self.assertTrue(n.timer)
        n.replay_timer()
        self.assertIn('lost sppdata [1] ATST19', n.log)
        self.assertEqual(n.sent, [(1, b'ATST19\r')])
        # 07:39:57.956 celular derruba o SPP 1 (logcat_0748.txt:8477)
        n.spp_disconnect_ind(1)
        self.assertIn('spp disconnected 1 So close socket', n.log)
        # (a) fd fechado = o do OBD (slot 0), nao o da instancia 1
        self.assertIn(fd_obd, n.closed_fds)
        self.assertEqual((n.slot[0].fd, n.slot[0].spp, n.slot[0].flag), (-1, 0xff, 0))
        # (b) a instancia 0 continua "conectada" no estado SPP, sem socket
        self.assertEqual(n.inst[0].state, CONNECTED)
        self.assertEqual(n.inst[0].bd, OBD)

    def test_app_reconnect_gets_already_connected_and_stalls_on_first_write(self):
        n = obd_connected()
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        n.log[:] = []
        # app reconecta o socket local (slot 0 voltou a ficar livre) e manda o endereco do OBD
        idx = n.accept()
        self.assertEqual(idx, 0)
        n.client_addr(idx, OBD)
        # 07:40:28.684 "connect_spp already connected : 0" (logcat_0748.txt:9093)
        self.assertIn('already connected : 0', n.log)
        self.assertEqual((n.slot[0].flag, n.slot[0].spp), (1, 0xff))      # pendente, nunca vinculado
        # primeiro dado do app: laco sleep(1) infinito da thread (sub_fb48 0xfe1e..0xfe32)
        with self.assertRaises(Stalled):
            n.app_write(0, b'ATZ\r')

    def test_atst19_not_conditioned_on_obd_address(self):
        n = Nwd()
        n.mode = 0                                         # basta G_MODE == 0 (app tem socket aberto)
        n.spp_connect_ind(1, 'QUALQUER-OUTRO-ENDERECO')
        n.inst[1].state = CONNECTED
        n.replay_timer()
        self.assertEqual(n.sent, [(1, b'ATST19\r')])

    def test_no_replay_when_phone_connects_first_mode2(self):
        """Contraexemplo de campo (07:29): celular antes do OBD, G_MODE==2 -> sem replay/vinculo."""
        n = Nwd()
        n.spp_connect_ind(1, PHONE)
        self.assertFalse(n.timer)
        self.assertEqual(n.sent, [])

    def test_failed_outgoing_connect_closes_pending_slot_original_behaviour(self):
        """sub_6aa44 0x6ac6c chama sub_69efc em SPP_CONNECT_IND com result != 0: o slot pendente cai."""
        n = Nwd()
        i = n.accept()
        n.client_addr(i, OBD)                              # pendente: flag=1, spp=0xff
        self.assertEqual((n.slot[0].flag, n.slot[0].spp), (1, 0xff))
        n.inst[0].state = CONNECTING
        n.spp_disconnect_ind(0)                            # mesmo sem vinculo, o 1o slot ativo fecha
        self.assertEqual(n.slot[0].fd, -1)

    def test_1201_contrast_pending_slot_closed_is_recoverable(self):
        """2026-12-01 16:03 (logcat_160634_inicio_filtrado.txt:8866..9246): OBD so com socket pendente,
        celular conecta/derruba, fecha o pendente, app reconecta e a instancia 0 estava livre -> recupera."""
        n = Nwd()
        i = n.accept()
        n.client_addr(i, OBD)                              # 15:55:33 'connect succeed'
        n.inst[0].state, n.inst[0].bd = IDLE, None         # BT ainda nao ligou o OBD (instancia livre)
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual(n.slot[0].fd, -1)                 # slot pendente fechado
        n.log[:] = []
        i = n.accept()
        n.client_addr(i, OBD)                              # 16:03:38.893 'connect succeed' outra vez
        self.assertNotIn('already connected : 0', n.log)
        n.spp_connect_ind(0, OBD)                          # 16:03:45.000 SPP_CONNECT_IND serverOrClient 1
        self.assertEqual(n.slot[0].spp, 0)


class FixedModelTests(unittest.TestCase):
    """Correcao PROPOSTA (so modelo): fechar apenas o slot da instancia que caiu."""

    def test_phone_disconnect_does_not_close_obd(self):
        n = obd_connected(fixed=True)
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].fd, n.slot[0].spp, n.slot[0].flag), (10, 0, 1))
        self.assertEqual(n.inst[0].state, CONNECTED)
        self.assertIn('error: uninited spp disconnected 1', n.log)
        # e o app consegue escrever sem travar
        self.assertTrue(n.app_write(0, b'ATZ\r'))

    def test_obd_own_disconnect_still_closes_its_slot(self):
        n = obd_connected(fixed=True)
        n.spp_disconnect_ind(0)
        self.assertEqual(n.slot[0].fd, -1)

    def test_failed_connect_still_closes_pending_slot(self):
        """Criterio negativo do patch: falha de conexao (spp=0xff ou slot pendente) nao pode deixar o app preso."""
        n = Nwd(fixed=True)
        i = n.accept()
        n.client_addr(i, OBD)
        n.inst[0].state = CONNECTING
        n.spp_disconnect_ind(0)
        self.assertEqual(n.slot[0].fd, -1)

    def test_unmapped_handle_without_pending_slot_closes_nothing(self):
        n = obd_connected(fixed=True)
        n.socket_on_spp_disconnected(0xff)
        self.assertEqual(n.slot[0].fd, 10)                 # OBD vinculado (spp=0) nao e tocado

    def test_known_limitation_pending_slot_is_closed_by_unrelated_drop(self):
        """Limite da variante A: slot pendente (spp=0xff) cai junto com qualquer queda de outra instancia."""
        n = Nwd(fixed=True)
        i = n.accept()
        n.client_addr(i, OBD)                              # pendente
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual(n.slot[0].fd, -1)                 # documentado como risco residual


class AppCleanCloseMitigationTests(unittest.TestCase):
    """Cenario Q3 (03_BLUETOOTH_CORRECAO.md opcao 1): o app fecha o socket do OBD quando o celular conecta HFP/A2DP,
    ~17 s depois o celular abre SPP 1 e cai, e so entao o app reconecta o OBD. SIMULADO."""

    def test_clean_close_is_not_noticed_by_goc(self):
        n = obd_connected()
        fd = n.slot[0].fd
        n.app_close_clean(0)
        self.assertEqual((n.slot[0].flag, n.slot[0].fd, n.slot[0].spp), (1, fd, 0))
        self.assertEqual((n.inst[0].state, n.inst[0].bd), (CONNECTED, OBD))
        self.assertEqual(n.mode, 0)                           # G_MODE nao volta a 2: nenhum escritor no EOF
        self.assertNotIn(fd, n.closed_fds)

    def test_phone_spp_still_triggers_atst19_after_clean_close(self):
        """Q2: sem socket (EOF), G_MODE continua 0 e o SPP do celular ainda arma o replay ATST19."""
        n = obd_connected()
        n.replay_timer()
        n.log[:] = []
        n.sent[:] = []
        n.app_close_clean(0)
        n.spp_connect_ind(1, PHONE)
        self.assertTrue(n.timer)
        n.replay_timer()
        self.assertIn('lost sppdata [1] ATST19', n.log)
        self.assertEqual(n.sent, [(1, b'ATST19\r')])

    def test_clean_close_then_phone_drop_then_reconnect_still_stalls_original(self):
        """Ordem do cenario: fecha limpo -> celular SPP1 -> queda -> reconecta. sub_104f0 acha o slot VELHO (flag==1),
        limpa-o; a reconexao nao tem slot para transferir e cai em 'already connected : 0' + laco sleep(1)."""
        n = obd_connected()
        n.app_close_clean(0)
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].fd, n.slot[0].flag, n.slot[0].spp), (-1, 0, 0xff))   # (i) fechou o slot velho, nao "erro"
        self.assertNotIn('error: uninited spp disconnected 1', n.log)
        self.assertEqual(n.inst[0].state, CONNECTED)           # inst[0] continua ligada ao adaptador
        n.log[:] = []
        idx = n.accept()
        n.client_addr(idx, OBD)
        self.assertIn('already connected : 0', n.log)           # (ii)
        with self.assertRaises(Stalled):
            n.app_write(idx, b'ATZ\r')

    def test_reconnect_before_phone_drop_transfers_slot_but_new_socket_dies_on_drop(self):
        """(iii) o unico revinculo e a TRANSFERENCIA de sub_fb48 0xfd4e..0xfdbc (slot velho vivo, mesmo bdaddr):
        herda spp=0, fecha o fd velho e NAO chama sub_6a498. Mas a queda do celular fecha o slot novo (1o flag==1)."""
        n = obd_connected()
        old_fd = n.slot[0].fd
        n.app_close_clean(0)
        idx = n.accept()
        self.assertEqual(idx, 1)                               # slot 0 ainda tem fd != -1
        n.log[:] = []
        n.client_addr(idx, OBD)
        self.assertNotIn('already connected : 0', n.log)
        self.assertIn(old_fd, n.closed_fds)
        self.assertEqual((n.slot[1].flag, n.slot[1].spp, n.slot[0].flag), (1, 0, 0))
        self.assertTrue(n.app_write(1, b'ATZ\r'))              # funciona ate o celular cair
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[1].fd, n.slot[1].flag), (-1, 0))   # bug original reaparece
        idx = n.accept()
        n.client_addr(idx, OBD)
        self.assertEqual(n.log.count('already connected : 0'), 1)

    def test_connect_spp_never_rebinds_only_logs(self):
        """sub_6a498 0x6a502..0x6a52c: bdaddr ja em inst[i] -> log + sub_3f4a8(notifica), retorna 0; nao toca a tabela."""
        n = obd_connected()
        before = [(s.flag, s.fd, s.spp) for s in n.slot]
        self.assertEqual(n.connect_6a498(OBD), 0)
        self.assertEqual(before, [(s.flag, s.fd, s.spp) for s in n.slot])

    def test_two_pass_makes_the_mitigation_unnecessary_and_keeps_old_slot(self):
        """Com o patch de passe duplo a queda do celular nao toca o slot (velho ou novo): a transferencia continua possivel."""
        n = obd_connected(variant='two_pass')
        n.app_close_clean(0)
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].flag, n.slot[0].spp), (1, 0))
        idx = n.accept()
        n.client_addr(idx, OBD)
        self.assertNotIn('already connected : 0', n.log)
        self.assertEqual(n.slot[idx].spp, 0)


class TwoPassPatchTests(unittest.TestCase):
    """Variante de passe duplo (BT_ROOT_CAUSE.md 9.5), SO MODELO."""

    @staticmethod
    def _pending_before_bound(variant):
        n = Nwd(variant=variant)
        n.slot[0].flag, n.slot[0].fd, n.slot[0].spp, n.slot[0].bd = 1, 10, NO_SPP, 'PEND'   # slot pendente (so socket)
        n.slot[1].flag, n.slot[1].fd, n.slot[1].spp, n.slot[1].bd = 1, 11, 1, OBD           # exato: spp 1
        n.inst[1].state, n.inst[1].bd = CONNECTED, OBD
        return n

    def test_single_pass_closes_pending_slot_instead_of_exact_slot(self):
        n = self._pending_before_bound('A')
        n.spp_disconnect_ind(1)                              # cai a instancia 1 (a do slot 1)
        self.assertEqual((n.slot[0].fd, n.slot[1].fd), (-1, 11))   # ERRADO: fechou o pendente e deixou o do spp 1 vivo

    def test_two_pass_closes_exact_slot_first(self):
        n = self._pending_before_bound('two_pass')
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].fd, n.slot[1].fd), (10, -1))   # fechou o exato; o pendente sobrevive

    def test_original_also_closes_first_active_slot(self):
        n = self._pending_before_bound(None)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].fd, n.slot[1].fd), (-1, 11))

    def test_two_pass_phone_drop_keeps_bound_obd(self):
        n = obd_connected(variant='two_pass')
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual((n.slot[0].fd, n.slot[0].spp, n.slot[0].flag), (10, 0, 1))
        self.assertIn('error: uninited spp disconnected 255', n.log)   # r0 foi sobrescrito: log mostra 255
        self.assertTrue(n.app_write(0, b'ATZ\r'))

    def test_two_pass_failed_connect_still_closes_pending(self):
        n = Nwd(variant='two_pass')
        i = n.accept()
        n.client_addr(i, OBD)
        n.inst[0].state = CONNECTING
        n.spp_disconnect_ind(0)
        self.assertEqual(n.slot[0].fd, -1)
        self.assertIn('spp disconnected 255 So close socket', n.log)    # achou no passe 2 (r0 = 0xff)

    def test_two_pass_own_drop_closes_own_slot_with_exact_log(self):
        n = obd_connected(variant='two_pass')
        n.spp_disconnect_ind(0)
        self.assertEqual(n.slot[0].fd, -1)
        self.assertIn('spp disconnected 0 So close socket', n.log)

    def test_two_pass_unmapped_handle_closes_pending_only(self):
        n = obd_connected(variant='two_pass')
        n.socket_on_spp_disconnected(0xff)
        self.assertEqual(n.slot[0].fd, 10)                    # vinculado nao e tocado
        n2 = Nwd(variant='two_pass')
        i = n2.accept()
        n2.client_addr(i, OBD)
        n2.socket_on_spp_disconnected(0xff)
        self.assertEqual(n2.slot[0].fd, -1)                   # pendente cai (limite residual)

    def test_two_pass_known_limitation_pending_slot_closed_by_unrelated_drop(self):
        n = Nwd(variant='two_pass')
        i = n.accept()
        n.client_addr(i, OBD)                                 # pendente, sem exato
        n.spp_connect_ind(1, PHONE)
        n.spp_disconnect_ind(1)
        self.assertEqual(n.slot[0].fd, -1)

    def test_two_pass_patch_bytes_are_30_and_decode(self):
        patch = bytes.fromhex('00241a7812b11a7a824208d024330134032cf6d16c3bff2823d0ff20f0e7')
        self.assertEqual(len(patch), 30)                      # 0x104f6..0x10513: cabe in-place, sem caverna
        try:
            from capstone import Cs, CS_ARCH_ARM, CS_MODE_THUMB
        except ImportError:
            self.skipTest('capstone ausente')
        got = [(i.mnemonic, i.op_str) for i in Cs(CS_ARCH_ARM, CS_MODE_THUMB).disasm(patch, 0x104f6)]
        self.assertEqual(got, [
            ('movs', 'r4, #0'), ('ldrb', 'r2, [r3]'), ('cbz', 'r2, #0x10502'), ('ldrb', 'r2, [r3, #8]'),
            ('cmp', 'r2, r0'), ('beq', '#0x10514'), ('adds', 'r3, #0x24'), ('adds', 'r4, #1'), ('cmp', 'r4, #3'),
            ('bne', '#0x104f8'), ('subs', 'r3, #0x6c'), ('cmp', 'r0, #0xff'), ('beq', '#0x10558'),
            ('movs', 'r0, #0xff'), ('b', '#0x104f6')])


@unittest.skipUnless(os.path.exists(BIN), 'binario de firmware nao esta no repo (fora do Git)')
class BinaryAnchorTests(unittest.TestCase):
    """Ancora o modelo nos bytes reais (so le o arquivo; nao ha escrita)."""

    @classmethod
    def setUpClass(cls):
        with open(BIN, 'rb') as f:
            cls.data = f.read()

    def test_sha256(self):
        self.assertEqual(hashlib.sha256(self.data).hexdigest(), BIN_SHA256)

    def test_sub_104f0_selector_bytes(self):
        # 0x104f6..0x10513 (30 bytes): ldrb r2,[r3]; cmp r2,#1; beq; ldrb.w r4,[r3,#0x24]; ... movs r4,#0
        want = ('1a78012a0ad093f82440012c07d093f84830012b08bf022423d100e00024')
        self.assertEqual(self.data[0x104f6:0x10514].hex(), want)

    def test_atst19_buffer_in_data(self):
        # VA 0xf6f00 -> offset 0xf5f00 (segmento .data: delta 0x1000)
        self.assertEqual(self.data[0xf5f00:0xf5f0c].hex(), 'ff0007004154535431390d00')

    def test_g_mode_initial_value(self):
        self.assertEqual(self.data[0xf5257], 2)            # VA 0xf6257


if __name__ == '__main__':
    unittest.main()
