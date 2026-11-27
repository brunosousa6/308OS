# AUDIO_SYSTEM — 308 Audio

## Cadeia (hipótese 🟡)
Apps → AudioFlinger → audio HAL `audio.primary.*` (codec do T3 ou I2S) → amplificador da placa (controlado pelo MCU) → alto-falantes.
EQ/fader/loudness do **amplificador** são comandados por `com.nwd.audioset` → MCU (protocolo ⚪).

## Camadas do 308 Audio
| Camada | Implementação | Status |
|---|---|---|
| EQ de software | `android.media.audiofx.Equalizer` + `BassBoost` na sessão global 0 | ✅ (sessão 0 é *deprecated*, mas funciona no 7.1; validar na central) |
| Presets | 10 bandas de referência reamostradas para as bandas do dispositivo (`EqPresets`, testado) | ✅ |
| Balance/fader/graves/agudos/loudness do amp | armazenados em preferências; aplicação pendente | ⛔ protocolo NWD |
| ViPER4Android | já instalado; atalho no EQ | avaliação abaixo |

## ViPER4Android
- Prós: EQ/convolver/compressor muito superiores.
- Contras: exige driver no `/system` (root), alto consumo de CPU no Cortex-A7 e possíveis conflitos com o EQ de sessão 0.
- Decisão: **um de cada vez**. O usuário escolhe entre o EQ 308 (leve) e o ViPER (completo). Medir a CPU nas duas opções (PERFORMANCE.md).

## Pendências
Descobrir no `com.nwd.audioset` (nwd-re) como o EQ do amp é enviado. Se forem broadcasts documentáveis, implementar
`AmpBridge` **somente depois** de revisão, com valores limitados e reversíveis.
