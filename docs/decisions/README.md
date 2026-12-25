# Decisões de arquitetura (ADR)

| ADR | Título | Status | Data |
|---|---|---|---|
| [001](ADR-001-estrategia-rom.md) | Estratégia de ROM: D agora → A após recuperação → C em pesquisa | aceita | 2026-11-27 |
| [002](ADR-002-ferramentas-locais.md) | Toolkit em Python stdlib + scripts PowerShell com camada ADB única | aceita | 2026-11-27 |
| [003](ADR-003-app-android-leve.md) | App Android em Java, Views em código, sem AndroidX, minSdk 25 | aceita | 2026-11-27 |
| [004](ADR-004-veiculo-somente-leitura.md) | Vehicle API somente leitura; provider NWD bloqueado até evidência | aceita | 2026-11-27 |
| [005](ADR-005-ferramentas-ia.md) | Adoção de ferramentas de eficiência de IA (escopo de projeto) | aceita, com pendências | 2026-11-27 |
| [017](ADR-017-inject-sh-remove-app-add-file.md) | `rom/inject.sh` com `remove_app` (disable) e `add_file`, só em cópia de imagem, com DRY_RUN | aceito pelo arquiteto, revisável | 2026-12-06 |
| [030](ADR-030-kit-do-carro.md) | Receber os dados do leitor próprio (kit do carro): sombra primeiro, um ponto de entrada, só escuta | proposta; vira aceita com o K09 em campo | 2026-12-24 |
| [031](ADR-031-gocsdk-talking.md) | Corrigir 2 bytes do daemon Bluetooth que cai quando o OBD escreve em chamada | proposta; depende do Bruno | 2026-12-25 |

Formato: Contexto · Decisão · Consequências · Revisitar quando.
