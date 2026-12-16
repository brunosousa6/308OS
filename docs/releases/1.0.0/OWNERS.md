# Responsáveis lógicos por módulo

| Módulo / pasta versionada | Frente | Responsável lógico |
|---|---|---|
| `android/app/src/main/java/br/os308/shell/` | A, B, C, D, E, F | Firmware (A); Wheel (B); Trip/CAN (C); Audio (D); UX (F) |
| `android/aaengine/` | B, D | Wheel (B); Audio (D) |
| `rom/` | A | Firmware |
| `toolkit/` | A, C, E | Firmware (A/E); Trip/CAN (C) |
| `scripts/` | A, C, G | Firmware (A); Trip/CAN (C); QA (G) |
| `tests/` | B, C, D, E, G | Wheel (B); Trip/CAN (C); Audio (D); Firmware (E); QA (G) |
| `android/app/src/main/java/br/os308/shell/diagnostics/` | E | BlackBox |
| `android/app/src/main/java/br/os308/shell/screens/` | F | UX |

As frentes A–G são Firmware, Wheel, Audio, Trip/CAN, BlackBox, UX e QA. A atribuição é lógica e cobre revisão/coordenação; a pasta pode cruzar mais de uma frente.
