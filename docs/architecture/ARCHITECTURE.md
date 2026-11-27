# ARCHITECTURE — 308 OS

## Visão em camadas

```
┌──────────────────────────────────────────────────────────────────────┐
│ 308 Shell (launcher HOME)  — android/app  br.os308.shell              │
│  Início · Carro · Mapa · Música · Dividida · Auto · Apps · Ajustes    │
│  EQ · Diagnóstico · Notificações · Config. rápidas · Boot overlay     │
├───────────────┬───────────────┬──────────────┬───────────────────────┤
│ 308 Vehicle   │ 308 Media     │ 308 Audio    │ 308 Connect / Nav      │
│ VehicleApi    │ MediaHub      │ AudioEngine  │ Apps (intents)         │
│ providers:    │ MediaSession  │ Equalizer/   │ HUR, Maps, Waze, iGO   │
│ Sim/OBD/NWD   │ + Notif.Lsnr  │ BassBoost    │                        │
├───────────────┴───────────────┴──────────────┴───────────────────────┤
│ 308 System (futuro na ROM): inicialização, config, serviços, OTA,     │
│ diagnóstico, monitor de desempenho                                    │
├──────────────────────────────────────────────────────────────────────┤
│ Android 7.1.1 NWD (estratégia D)  →  ROM 308 OS 7.1.1 (A)  →  AOSP (C)│
│ serviços NWD · MCU (UART?) · caixa CAN · amp · rádio · ré · BT        │
└──────────────────────────────────────────────────────────────────────┘
Ferramentas de PC: toolkit/ (Python) · scripts/ (PowerShell) · simulation/
```

## Princípios
1. **Portabilidade entre estratégias:** a UI só conhece `VehicleSnapshot`, `MediaHub.NowPlaying` e `Apps`. Trocar de 7.1 NWD para uma ROM própria ou para AOSP muda apenas os *providers*.
2. **Somente leitura no veículo:** `VehicleProvider` não tem métodos de escrita. Escrita, se um dia existir, vai para uma interface separada, revisada e desligada por padrão.
3. **Leveza:** Java, Views nativas criadas em código, nenhuma dependência AndroidX, APK de 40–80 KB, atualização a 1 Hz e redesenho só quando o valor muda.
4. **Simulação explícita:** todo dado simulado carrega `simulated=true` e aparece na UI com a faixa SIMULADO.
5. **Integração em três níveis:** app comum (hoje) → HOME padrão → `priv-app` na ROM, com o mesmo APK.

## Módulos (§10 da instrução)
| Módulo | Implementação atual | Na ROM |
|---|---|---|
| 308 System | — (scripts/toolkit no PC) | serviço `os308-system`, props `persist.308os.*`, bootanimation |
| 308 Shell | `MainActivity` + `screens/*` | priv-app HOME |
| 308 Vehicle | `vehicle/*` (Java) e `toolkit/vehicle.py`, mesmo contrato `vehicle-api/vehicle_api.json` | provider NWD real |
| 308 Audio | `audio/*`: EQ de software, presets e parâmetros do amp armazenados | ponte para o amp NWD |
| 308 Connect | `AutoScreen` (HUR), atalhos Wi-Fi/BT | AA com fio prioritário |
| 308 Media | `MediaHub`, `MusicCard` | idem |
| 308 Navigation | `NavScreen`, `SplitScreen` (multi-janela, se habilitada) | freeform/split, se o firmware permitir |

## Fluxo de dados do veículo
`Provider.read()` (1 Hz, thread principal, sem bloqueio) → `Alerts.evaluate` → `VehicleApi` → `MainActivity.onVehicle`
→ tela visível e painel. Telas invisíveis não recebem atualização.

## Telas (§11)
Início, Computador de bordo, Navegação, Música, Equalizador, Android Auto, Configurações, Diagnóstico, Boot,
Central de notificações, Configurações rápidas e Tela dividida. Todas estão implementadas no APK 0.1.0.
