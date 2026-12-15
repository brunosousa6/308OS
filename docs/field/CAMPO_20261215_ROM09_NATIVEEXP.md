# Campo 2026-12-15 — instalação da ROM 0.9 NATIVE-EXP e primeiro ciclo BT/OBD

Central K2001N (S212101), PC por Wi-Fi (192.168.1.127, depois hotspot 10.170.112.34). Logs brutos fora do Git:
`diagnostics/session_20261215_nativeexp_campo/` (contêm nomes de aparelhos pareados: não publicar).

## Instalação — CONFIRMADO_EM_CAMPO

| Etapa | Resultado |
|---|---|
| Antes | `ro.308os.rom=7.1-0.8-integrado`, APK vc50, gocsdk md5 `444d6b39…` (= original `3586625b…`) |
| Backup do app | `backups/app_20261215_pre_nativeexp/app_bkp.tar` (mytrips db/wal/shm + 13 prefs), md5 `73ee4fed…` igual na central e no PC |
| Pré-voo | pendrive em `/mnt/media_rw/udisk`, zips com md5 iguais aos do PC, sem `/cache/recovery/command`, `/misc` zerado |
| 1_TESTE | assinatura verificada (RSA key 0), partição 4194304 setores, imagem `656fffa5…` conferida, **TESTE OK**, nada gravado (130 s) |
| 2_INSTALAR | imagem conferida, gravado, **"relido identico (656fffa5…)"** (449 s), boot normal |
| Depois | `ro.308os.rom=7.1-0.9-nativeexp`; `/system/bin/gocsdk_xr829` md5 `6bb9240c…` (= candidato `13d84141…`), 1010096 B, `root shell`, `u:object_r:system_file:s0`; APK 0.16.0-alpha vc52; 1 processo do app; daemon GOC vivo |

## Mudança feita pelo usuário durante a visita (fora do 308 OS)

18:49:53 — no app NWD de configuração CAN: `CanAllInOne` atualizado para `v.26.10.30A_3.0[2400]` (`/nwdappconfig/app/.app/`),
versão do carro `carversion_peugeot_308_2012_12_15_all` → `..._all_m` ("Mid"); Raise(FD), 38400. A central reiniciou.
**Impacto possível nos quadros 0x34/0x35 (Trip A/B): revalidar o formato antes de usar a calibração.**

## Ciclo BT/OBD 1 — PARCIAL

- 18:53:35 celular desligou o BT: HFP `LINK_STATUS_DISCONNECTED` + ACL fechado. **OBD seguiu sem lacuna** (50 respostas 18:53:20–18:53:47).
  Não houve evento de SPP do celular no log: o caminho `sub_104f0` (queda do SPP do celular) **não foi exercitado**; não conta como prova.
- 18:53:48 celular reconectou (A2DP, depois HFP após 3 s). O daemon registrou
  `HfActivatedStateHfServiceConnectReq error: cur hfstate(1) is not active, so err` → `ExitProcess`; o supervisor (pid 2017)
  reiniciou `nwdbt_main` (`main nwdbt_main exit,restarting`). Todos os sockets caíram, inclusive o SPP do OBD.
  O 308 OS reconectou o OBD sozinho em ~30 s (18:54:18 conexão, 18:54:25 dados).
- **Esse reinício já existia com o daemon original** (`nwdbt_main exit,restarting` em logs de 01/12, 05/12, 07/12 e 14/12): é uma
  SEGUNDA causa de queda do OBD, independente do patch (que só altera `sub_104f0`). Status BT segue **BT_PENDENTE**.

## Próximo

- Repetir o ciclo com o celular usando SPP (apps que abrem SPP) para exercitar o patch; 20 ciclos.
- Investigar offline o caminho `HfServiceConnectReq` → `ExitProcess` (estado HF 1 ao reconectar) como candidato a novo patch (só com ADR).
- Revalidar 0x34/0x35 com o `CanAllInOne` v26.10.30A.

## 19:00–19:30 — rodando com o carro

- 19:07 volante: cada NEXT/PREV gerava `a2dp_Next`/`a2dp_Last` (NWD, A2DP CONECTADO) **e** `AA=87/88` (Shell) → 2 faixas. Corrigido no vc53.
- 19:14 vc53 instalado: OBD caiu ~35 s (reinício do app; 1ª tentativa sem `>` no ATSP0) e voltou.
- CanAllInOne v26.10.30A: `carinfo rejeitado: string com tamanho inválido: 3407922` em todos os pacotes; jadx mostra `B:mEngineOil` a mais. vc54 (19:26) aceita: 0 rejeições.
- Quadros 0x34 seguem no logcat `CAN` (ex.: `FD0934 0096 0011 0005` = 15,0 L/100, 17 km/h, 5 km). Usuário relatou Trip A "3, 6 e 14": a conferir.
- Logcat bruto: `diagnostics/session_20261215_nativeexp_campo/` (captura parada às 19:31).
