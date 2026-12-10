# Roteiro de validação física — Peugeot 308 T71 (EC5 Flex) · preparado offline em 2026-12-04

> Diretriz: Complemento 1 §14 (`docs/DIRETRIZES_ESTEIRA.md`). Executado **dentro** do `docs/RUNBOOK_CENTRAL.md` (passos 5–7), nunca no lugar dele.
> **Parado:** carro estacionado (ou bancada) para tudo que exige toque, instalação ou comando. **Em movimento:** só coleta passiva, sem pedir nada ao motorista.
> Cada item registra: resultado, evidência (arquivo em `diagnostics/session_*/`, fora do Git) e o novo estado na `docs/STATE_MATRIX.md`.

## 0. Portão da guarda (antes da visita, offline)
A guarda OBD (`ObdGuard`) hoje permite **só**: `ATZ ATE0 ATL0 ATS0 ATH0 ATSP0`, modo 01 (PIDs do decodificador + bitmaps de suporte) e `03` (DTC armazenados).
Itens marcados **[G]** exigem ampliar a lista fechada. **Ampliação = revisão (code-reviewer) + aprovação explícita do usuário antes do teste real** (Complemento 1 §11).

| Comando proposto | Para quê | Risco | Situação |
|---|---|---|---|
| `ATDPN` / `ATDP` | Protocolo em uso (confirmação do diagnóstico) | nenhum (comando do adaptador) | proposto |
| `0900`, `0904`, `090A` | Bitmap do modo 09, CALID (calibração), nome da ECU | leitura padrão | proposto |
| `0902` (VIN) | — | **dado pessoal** | **fora**: não pedir; se vier, redigir antes de gravar |
| `07`, `0A` | DTC pendentes e permanentes | leitura padrão | proposto |
| Diagnóstico PSA ME749_EC5 (identificação/leitura) | ECU/BSI e parâmetros além do OBD | depende do inventário PSA-RE | **não proposto** até o inventário + fixtures + replay |
| `04`, `14`, atuadores, reset, codificação, programação | — | escrita/alteração | **proibido** |

## 1. Identificação (parado, motor ligado)
| # | Item | Método | Aceite |
|---|---|---|---|
| I1 | Protocolo de diagnóstico | [G] `ATDPN` | Registrado (esperado ISO 15765-4 CAN; **não verificado**) |
| I2 | PIDs suportados | bitmaps `0100/0120/0140/0160` (já permitidos) | Lista salva no perfil `peugeot_308_t71_ec5_flex_br_2015` (`pids.supported`, origem "campo") |
| I3 | ECU | [G] `0904`/`090A`; senão etiqueta da ECU (foto, sem nº de série) | ME7.4.9 / ME7.4.9R confirmada ou descartada |
| I4 | BSI | etiqueta (foto) ou diagnóstico PSA futuro | BSI04EV2 confirmada ou descartada |

## 2. Computador de bordo (passo 7 do runbook; autorização de 2026-12-02)
| # | Item | Método | Aceite |
|---|---|---|---|
| B1 | Quadros Raise 0x33/0x34/0x35 | `canapp_debug` + reinício + abrir a tela de viagem **da NWD** (quem pede o 0x8F é ela; o 308 OS nunca envia) → logcat | Quadros com checksum válido no log |
| B2 | Unidade do consumo e da autonomia | Comparar com o painel do carro (foto do painel no mesmo minuto) | Unidade e fator confirmados |
| B3 | Consumo instantâneo | Lenta (L/h), 60 km/h constante, desaceleração (cut-off) — **passivo**, comparar 308 OS × painel | Diferença registrada; cut-off mostrado como tal |
| B4 | Autonomia | Original (Raise) × estimada (308 OS) lado a lado | Origens distintas na tela; nenhuma vira 0 sem dado |
| B5 | Nível de combustível | PID `012F` (se suportado) × ponteiro do painel | Faixa coerente ou "indisponível" |
| B6 | Hodômetro, velocidade, temperatura externa | já 🟢; reconferir só se o APK mudou a fonte | Igual ao painel |
| B7 | Calibração | Abastecimento de tanque cheio registrado no 308 OS (litros, km) | 1º ponto do FuelLog real (nunca simulado) |

## 3. Carroceria e comandos (parado)
| # | Item | Método | Aceite |
|---|---|---|---|
| C1 | Portas individuais, porta-malas, capô | abrir uma a uma | Bit correto por abertura (ADR-007) |
| C2 | Faróis, lanternas, setas, ré, freio de mão | acionar um a um | Publicado só o que bater; freio de mão segue despublicado se não confiável |
| C3 | Comandos do volante | cada tecla; log `ACTION_KEY_VALUE` | Códigos conferidos. Tabela NWD (nomes, não o que o carro envia): vol± 0x0E/0x0F, mudo 0x02, próx. 0x05, ant. 0x06, play 0x07, busca± 0x10/0x11, MODE 0x17. Anotar `extra_key_type` (0 painel, 1 remoto, 2 volante) e o efeito nativo (`docs/research/NWD_AUDIO_KEYS_CONTRACT.md` §4) |

## 4. Multimídia e Android Auto (parado, depois passivo)
| # | Item | Método | Aceite |
|---|---|---|---|
| M1 | Bluetooth: pareamento, música, chamada | celular do usuário | Áudio, metadados, chamada sem número na tela |
| M2 | Android Auto USB — HUR (fallback) | cabo USB | Abre, projeta, volta à Home |
| M3 | Android Auto USB — Open Headunit | **só se** o APK estiver instalado com aprovação; senão adiar | H.264 por hardware, áudio, mic, toque, PSS, retorno à Home |
| M4 | Prioridades | ré durante projeção; chamada durante música | Ré e chamada sempre vencem |

## 5. Desempenho e coexistência
| # | Item | Método | Aceite (meta §12) |
|---|---|---|---|
| D1 | PSS em repouso | `dumpsys meminfo br.os308.shell` | ≤ 80 MB |
| D2 | Fluidez | `dumpsys gfxinfo br.os308.shell` (normal e "modo leve") | 30 FPS estáveis |
| D3 | Toque | observação + gfxinfo | ≤ 150 ms |
| D4 | CPU/temperatura | `top -n 1`, `/sys/class/thermal/*/temp` (só leitura) | Registrado, sem regressão |
| D5 | Coexistência AA + OBD + música BT | 10 min com os três ativos (passivo em movimento) | Sem queda do SPP do OBD, sem travar o áudio |

## 6. Fechamento
`canapp_debug` = null, READ_LOGS revogado, nada temporário na central, matriz e STATUS atualizados (runbook passo 9).
