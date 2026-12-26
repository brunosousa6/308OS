# Por que a chamada derruba o Bluetooth quando o OBD está ligado

2026-12-25 · análise offline do `gocsdk_xr829` (dual-pass `13d84141…`, o da ROM 1.0.0) e dos logs já coletados.

## Causa (confirmada no binário, no tombstone e nos logs)
O daemon da NWD tenta se proteger: em chamada, descarta o dado do OBD e registra isso. O texto do registro está errado.

- `sub_6a138` (envio para o SPP), com `G_MODE == 0` e SPP conectado, consulta o estado de chamada (`sub_50f38`). Se for 1 ou 2, registra e descarta (`0x6a1d6..0x6a1f6`).
- Formato em `0xdecb8`: `%s because cur talking(%), skip obd data %s`. Falta o `d`: `%)` não consome argumento.
- Argumentos: função, estado, dados. O segundo `%s` recebe o **estado** e o processo morre em `strlen((char *) 2)`.
- Tombstone de 05/12: `r0 = 2`, pilha em `__vfprintf`, e `sl - base = 0xdece3`, o fim desse texto. O log mostra `talking[2]` 130 ms antes.
- Estado 3 (tocando) não entra nesse caminho.

## O que dispara
| Caminho | Evidência |
|---|---|
| Escrita do app no OBD durante a chamada (`spp_socket_thread`) | 05/12 14:41:13; 14/12 18:13:22 |
| Reenvio de `ATST19` pelo próprio daemon, cerca de 500 ms depois de o SPP conectar (`sub_6a274`, thread principal) | 14/12: 18:13:56.288 → .786 e 18:14:52.082 → .582 |

Com a pausa desligada, o app reconectava dentro da ligação e o ciclo recomeçava. Em 06/12 foram 7 quedas, uma a cada 66 s, entre 10:56 e 11:03.

## O que a pausa por `key_bt_state` cobre
- **Recebida:** a pausa entra no toque, antes do estado 1 ou 2 (7 s de folga em 14/12). Coberta.
- **Feita:** o daemon vai direto ao estado 2. A chave da NWD muda 126, 235 e 315 ms depois (05/12, 3 chamadas). O OBD escreve a cada 200 a 450 ms, então a pausa pode chegar tarde.

## Correção no app (`CallLogWatch`)
Lê a tag `nwdbt` do logcat e pausa o OBD na linha `callsetup`, que sai no mesmo ms. Emulador, 5 repetições com linha simulada: 0 a 5 ms. **Não medido na central.** Nenhum texto da linha é guardado ou registrado, porque a tag também traz número e nome.

Fechar o socket evita a queda: com `read() <= 0` a thread pula `sub_6a138`. A conclusão "inviável" do `docs/rom09/BT_ROOT_CAUSE.md` trata de outro defeito (a queda do celular fechando o OBD).

**Resta sem cobertura no app:** uma escrita já em curso no instante da chamada, e uma conexão SPP iniciada segundos antes dela (o reenvio de `ATST19` é do daemon).

## Correção na origem (não aplicada)
`rom/gocsdk_talking_patch.py` troca 2 bytes do texto em `0xdecd0` (`29 2c` → `64 29`): `talking(%d) skip`. Saída `7bed8b38302b29c4125fa767f36c4d34f8b2b23f85a683f714ae7f4a870a8bdf`. Cobre os dois disparos. Ver ADR-031.

## Microfone
Provável: o áudio da ligação morre junto com o daemon. Nenhum log mostra o caminho do microfone. Se a outra pessoa continuar sem ouvir numa chamada **sem** queda, a causa é outra.

## Pesquisa no GitHub
| Projeto | Uso |
|---|---|
| `gncftg20/k2401-gocsdk8800-bt-audio-patch` (MIT) | Mostra que a família `gocsdk` tem outros defeitos e que se corrige por bytes. O próprio autor diz que o script recusa o `gocsdk_xr829`. Binários dele não servem aqui. |
| `chiyang17/gocsdk-vehicle-patches` | Outra central (Geely/DESAY), outro objetivo. |
| `RKFleming/cruiser-launcher-public` (GPL-3.0) | Launcher para NWD com Android 14. Envia comandos de ar pela CAN, o que a ADR-004 proíbe. Nenhum código copiado. |

## Microfone: medição de 26/12/2026 (vc121 TESTE, ROM 1.0.0)
Chamada feita de 93 s, Android Auto por USB, OBD pausado, sem queda do daemon. A outra pessoa ouviu abafado e cortando.

**Confirmado no log e na central**
- Áudio da chamada constante nos dois sentidos: média 16.079 B/s, de 15.840 a 16.260, em 91 amostras. Não houve buraco na transmissão; o contador não diz se o conteúdo era voz ou silêncio.
- 16.000 B/s equivalem a 8 kHz em 16 bits, a banda estreita do telefone. Isso limita a nitidez, mas não explica os cortes.
- Ajustes: `persist.sys.nwd.double.mic=1`, `persist.zj.apm.aectype=3`, `delay=200`, `micdelaycount=2`, `micgain=1`, `speakergain=9`, `rnn=false`; reforço dos dois microfones em 4.
- Carga da central alta (média de 1 min entre 7,85 e 8,53), com `dex2oat` ativo às 18:20, depois da chamada.

**Hipóteses, nenhuma provada**
1. O cancelamento de eco corta a voz (modo de microfone duplo ou atraso errado).
2. A captura do Android Auto ou a carga de CPU atrapalha o microfone.
3. Microfone físico: posição, furo tapado ou cabo.

**Como separar:** repetir sem o cabo do Android Auto. Se continuar igual, comparar com "microfone duplo" desligado na tela de fábrica da NWD, com a decisão do Bruno. Não usar `setprop`.
