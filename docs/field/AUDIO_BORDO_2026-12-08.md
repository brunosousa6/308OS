# Visita de campo — Som + Computador de bordo (2026-12-08)

> Registro de campo REAL (central física `t3-k2001-nwd`, API 25, ADB Wi-Fi). Logs brutos só em `diagnostics/session_audio_bordo_20261208/` (fora do Git).
> Rótulos: `PASSOU_CAMPO` · `PASSOU_COM_RESTRIÇÃO` · `FALHOU` · `NÃO_TESTADO`. Nada aqui vem de AVD/CI.
> Documento em andamento: as seções marcadas NÃO_TESTADO dependem de carro parado e do proprietário ouvindo.

## 1. Instalação

| Item | Antes | Depois | Como | Resultado |
|---|---|---|---|---|
| Eval `br.os308.shell.eval` | 0.8.1-alpha vc31 | 0.8.3-alpha vc33 | `scripts/14_deploy_apk.ps1` (`install -r`), APK `33_eval_bd1b8c05b9da…` | PASSOU_CAMPO (instalou, sem crash no log; tela não validada visualmente) |
| Launcher `br.os308.shell` (HOME) | 0.6.6-alpha vc27 | 0.8.3-alpha vc33 | `PrepareUpdateReceiver` (aa=prepared, usb/audio/obd=released) → `14_deploy_apk.ps1`, APK `33_launcher_1ab4e749d71c…` | PASSOU_CAMPO (HOME resolve para `br.os308.shell`, AA reconectou sozinho) |
| Assinatura | `7b38b249…eb681` | igual | `apk_candidate_check.py` + install sem `UPDATE_INCOMPATIBLE` | PASSOU_CAMPO |
| Retorno | APKs vc27 (Launcher) e vc31 (Eval) no PC, hashes conferidos | — | `14_deploy_apk.ps1 -Rollback` (`install -r -d`) | NÃO_TESTADO (não foi necessário) |

Sem `pm clear`, sem desinstalar, sem `-t/-g/-d`. Uma queda do ADB Wi-Fi (porta 5555 recusada, ping OK) exigiu reabrir o ADB pela NWD; nada foi instalado durante a queda.

### 1.1 Processo órfão (hipótese B confirmada em campo)

- Antes da instalação havia **dois processos `br.os308.shell`** (vc27): um HOME atual e um antigo, em cache (`oom_adj` 15), ambos filhos do zygote.
- A atualização matou o HOME, mas **o órfão sobreviveu** (o AMS não o rastreava). Ele continuou rodando código vc27, disputando o ELM327 e segurando o `mytrips.db` (`database is locked` na primeira abertura da vc33).
- **Efeito comprovado no banco:** duas viagens abertas começando no mesmo segundo, hoje de manhã (08:11:06) e à tarde (17:27:29). O processo duplicado gravava viagens em dobro.
- Com autorização explícita do proprietário, foi enviado `kill` **somente** a esse PID, após conferir nome e `starttime` em `/proc/<pid>/stat`. Depois disso existe um único processo por pacote.
- Pendência de código: detectar e recusar instância duplicada (trava por processo) e fechar a viagem "fantasma" deixada pelo órfão.

## 2. Computador de bordo (carro em movimento, coleta passiva)

| Sinal | Fonte | Valor observado | Comparação | Resultado |
|---|---|---|---|---|
| Velocidade | CAN NWD (`mInstantanSpeed`) × OBD `010D` | 0–42 km/h | 31 pares (±1,5 s): diferença média +1,3 km/h, média absoluta 2,8 km/h, máxima 11 km/h (acelerações) | PASSOU_CAMPO |
| RPM | OBD `010C` | 780–2212 rpm | plausível com marcha lenta/andando | PASSOU_COM_RESTRIÇÃO (cobertura baixa, ver abaixo) |
| Temperatura do motor | OBD `0105` | 81–82 °C | plausível, motor quente | PASSOU_COM_RESTRIÇÃO |
| MAP / IAT / ajustes de mistura | OBD `010B` / `010F` / `0106` / `0107` | presentes | — | PASSOU_COM_RESTRIÇÃO |
| Protocolo | `ATDPN` após o 1º DATA | `A5` | — | registrado |
| Estabilidade OBD | ELM327 v2.1 (clone), SPP único | DATA em ~38% dos `010C`; maior intervalo de RPM 79 s; 6 reinits e 1 socket fechado em ~5 min | metas do `ELM_STABILITY_ANALYSIS` | FALHOU (instabilidade conhecida do clone, não regressão da vc33) |
| Viagem nova/retomada | `mytrips.db` (cópia via `Invoke-308Pull`) | `integrity_check ok`, `user_version` 1, migração aditiva (40 colunas em `trips`); viagem aberta retomada pela vc33 (`resumes=1`, fonte `misto`), checkpoints avançando, distância somando | — | PASSOU_COM_RESTRIÇÃO (viagem duplicada do órfão ficou aberta; comparação com Trip A não feita) |
| Consumo / autonomia | — | — | — | NÃO_TESTADO |
| Comparação com painel (Trip A / hodômetro) | — | — | — | NÃO_TESTADO |

O histórico antigo **permaneceu** (23 viagens; nada foi apagado).

## 3. Som

| Fonte | Toca? | Estável? | Ruído/estalo | DSP aplicável | Métricas | Nota A/B | Resultado |
|---|---|---|---|---|---|---|---|
| Android Auto (mídia) | sim | sim (trajeto ~7 min) | não medido pelo ouvido | sim (DSP próprio, canal de mídia) | `underrunEventsTotal=0`, `concealedFrames=0`, `staleFrames=0`, 1 xrun na abertura, `mixWorkMax=1ms`; track 48 kHz numa saída HAL de 44,1 kHz (reamostragem no AudioFlinger); 0 cadeias de efeito; `attachHwDspEqualizer=false` | — | PASSOU_COM_RESTRIÇÃO (técnico OK; A/B não feito) |
| FM | — | — | — | não (`SEM DSP`) | — | — | NÃO_TESTADO |
| Bluetooth A2DP | — | — | — | não (`SEM DSP`) | — | — | NÃO_TESTADO |
| Player local | — | — | — | depende do pipeline | — | — | NÃO_TESTADO |

- **Sem EQ duplo:** nenhuma cadeia de efeitos no AudioFlinger e o Equalizer global (sessão 0) desligado no AA.
- **DSP próprio:** a configuração padrão é ativa e plana (bypass desligado, EQ zerado, pré-amplificação automática, limitador ligado). Hoje ele não altera o timbre. A telemetria da tela Audio Studio não foi conferida (carro em movimento).
- **Controles NWD:** a NWD reporta `isArmDsp=false`. Sem `arm_ctrl_ic = 1`, a ADR-008 mantém os ajustes do 308 OS para FM/BT **indisponíveis** e nada foi enviado. O caminho para FM/BT é o EQ nativo da NWD.
  > Correção (2026-12-09): `isArmDsp` e `arm_ctrl_ic` são chaves diferentes. `isArmDsp=false` só diz que não há chip DSP dedicado e não bloqueia os ajustes; quem libera é `arm_ctrl_ic`, que valia 1 em 2026-11-29. O valor em 08/12 não foi registrado aqui: reler na próxima visita (`docs/research/NWD_AUDIO_KEYS_CONTRACT.md` §7).

## 4. Pendente (carro parado, proprietário ouvindo)

1. Conferir o Audio Studio: telemetria do DSP (`streams`, `ageMs`, pico/limitador).
2. A/B no AA com volume igualado: bypass × preset leve (pré-amplificação negativa quando houver reforço).
3. Ciclo AA → FM → BT → FM → AA, com navegação e ré.
4. Player local.
5. EQ nativo NWD conservador em FM/BT.
6. Trip A do painel × app no fim do trajeto.
