# Decisões de UI: frontend offline (2026-12-08)

## Arquitetura mantida
- **Base:** Java nativo programático (`Ui`, `Palette`, `ThemeSpec`, `Screen`), API 25, ARMv7. Nenhuma dependência nova (sem Compose, AndroidX ou bibliotecas de ícones).
- **Flavors:** Eval e Launcher continuam distintos. Fixtures, sonda e RouteWalk ficam só em `androidTest`; nada entra em `src/main`.
- **Versão e assinatura:** sem vc34, sem bump de versão e sem mudança de assinatura (limite 5 do pacote). A entrega é código + CI + capturas, não um APK candidato.

## Decisões
| ID | Decisão | Motivo |
|---|---|---|
| UD-01 | `core/UiTokens` com os **mesmos valores** dos literais de `Ui` (4/8/12/16/24 dp; 48/56/64 dp; 14/17/20/22/28/34 sp) | Formalizar sem deriva visual. A revisão conferiu que os valores substituídos são idênticos. |
| UD-02 | Só corrigir defeitos **medidos** pela sonda (`VisualProbe`) | Regra do pacote: demonstrar antes de mudar. Seis defeitos reais foram corrigidos. A suspeita de "favoritos do Rádio com 46 dp" estava errada: o defeito real estava nos botões de gerenciamento. |
| UD-03 | `contentDescription` em todos os ícones clicáveis da barra superior, da Home, da mídia e do Rádio | A sonda contava de 3 a 6 clicáveis sem rótulo por tela; depois, 0 em todos os casos. |
| UD-04 | Home **sem redesenho** (FE-07 parcial) | Nas capturas, a hierarquia carro/aberturas → 4 métricas → mídia/AA → atalhos já segue a D2 do pacote. O defeito medido era corte de texto (status do AA e rótulos de atalho), e foi corrigido. A Home do Launcher é a referência validada em campo. |
| UD-05 | Dock e abas **inalterados** (D1 vira só sugestão) | A personalização atual (`ThemeSpec.tabs`, `MAX_TABS=6`) é preservada; o round-trip do payload é provado por `PrefsPayloadPreservationTest`. Um preset de dock exigiria mudar o payload padrão, o que exige decisão do usuário. |
| UD-06 | `MusicCard` grande: capa 160→120 dp e controles 80→72 dp | A causa do "Abrir app NWD" com 4 dp era a coluna estourando a altura. O modo compacto (Home e Dividido) não muda. |
| UD-07 | Contraste: **sem mudar cores** | `textDim` sobre o fundo no modo dia dá 4,28:1, abaixo dos 4,5:1 recomendados para texto comum de 14 sp. Mudar a cor altera a identidade do tema, então fica como decisão do usuário (REGRESSOES R-01). |
| UD-08 | Teste de congelamento (`tests/test_fe_frozen_paths.py`) | Garante que a onda visual não tocou em CAN/OBD/áudio/AA/DB/versão/ré/DriveMode/prefs/Manifest. No CI ele falha em vez de ser pulado (`fetch-depth: 0`). **A `BASE=3ee5c86` é temporária:** ao fechar a onda de frontend, ou antes do próximo bump de versão ou da próxima correção de veículo, mover a BASE ou aposentar o teste. Senão o CI fica vermelho por desenho. |
| UD-08b | `BASE` do congelamento movida para `c1b269f` (2026-12-10) | Correção de veículo C02: `RaiseTrip`/`staleText` (nunca "vencido há 499126 h") e bump 0.9.0 vc35 da ROM 0.5. Nenhum outro caminho congelado mudou desde `222837e`. |
| UD-08c | `BASE` movida para `6fada92` (2026-12-10) | Motor de viagens TRIP01-03: `BoardFeed` (livro de calibração) e `TripDbSchema` (6 colunas aditivas). Nenhum outro caminho congelado mudou desde `c1b269f`. |
| UD-08d | `BASE` movida para `6904e4c` (2026-12-10) | Versão 0.10.0-alpha vc36 da ROM 0.6 (`version.properties`). Nenhum outro caminho congelado mudou desde `6fada92`. |
| UD-08e | `BASE` movida para `4ebc65c` (2026-12-10) | Correção de veículo R1 (receita CAN/OBD2): `ObdScheduler.onDecoderError` para DATA rejeitado pelo decoder. Nenhum outro caminho congelado mudou desde `6904e4c`. |
| UD-08f | `BASE` movida para `ec677c4` (2026-12-10) | Versão 0.11.0-alpha vc37 da ROM 0.7 (`version.properties`). Nenhum outro caminho congelado mudou desde `4ebc65c`. |
| UD-08g | `BASE` movida para `9181539` (2026-12-10) | Receita CAN/OBD2 R2–R4: `ElmSession`/`ObdGuard` (ATAT1 opt-in, desligado por padrão) e versão 0.12.0-alpha vc38 da ROM 0.8 (`version.properties`). Nenhum outro caminho congelado mudou desde `ec677c4`. |
| UD-08h | `BASE` movida para `38f025f` (2026-12-10) | ROM09: `VehicleApi` (Raise 0x7D em sombra via `RaiseSpeedHub`) e versão 0.13.0-alpha vc39 (`version.properties`). Nenhum outro caminho congelado mudou desde `9181539`. |
| UD-08i | `BASE` movida para `e674c92` (2026-12-11) | Versão 0.13.1-alpha vc40 (`version.properties`), correção do motivo do ECO com AA ao vivo. Nenhum outro caminho congelado mudou desde `38f025f`. |
| UD-08j | `BASE` movida para `1e687b0` (2026-12-11) | Versão 0.13.2-alpha vc41 (`version.properties`): correções da avaliação de campo e Home V2 cockpit escuro. Nenhum outro caminho congelado mudou desde `e674c92`. |
| UD-08k | `BASE` movida para `6530044` (2026-12-15, ROM 0.9 R09-00) | Bumps 0.14.7-alpha vc49 (`bd4c88e`) e 0.14.8-alpha vc50 (`186a82f`) em `version.properties`, ambos instalados na central. Nenhum outro caminho congelado mudou desde `5a4af52`. Na mesma correção do CI, `test_v6_static_security` passou a aceitar `SteeringKeyMap.production()` (pares de campo 5/6/7 tipo 2, vc49) e a fixar o corpo exato desse mapa. |
| UD-08l | `BASE` movida para `2abcb04` (2026-12-15) | Versão 0.15.0-alpha vc51 (`version.properties`), APK candidato da ROM 0.9 compat. Nenhum outro caminho congelado mudou desde `6530044`. |
| UD-08m | `BASE` movida para `d3d6169` (2026-12-15) | `media/NwdMediaGuard.java` aceita a leitura SettingFeature tx 7 (ADR-020, allowlist própria, mesmos bloqueios de ré/chamada) e versão 0.16.0-alpha vc52. Demais caminhos congelados inalterados desde `2abcb04`. |

## O que NÃO mudou
CAN, OBD, MCU, Binder NWD, `:aaengine`, `:audiodsp`, `:nwdsim`, `AaSurfaceView`/viewport, `OverlayPolicy`, `AaModeGate`, `DriveMode`, a prioridade da ré e das chamadas, o banco de viagens, `Prefs`, `version.properties` e a assinatura.
| UD-08n | 2026-12-15 | BASE dos caminhos congelados -> 3458efa (vc53: fix volante AA com A2DP, calibração Trip A ligada ao BoardModel) | aceita |
| UD-08o | 2026-12-15 | BASE dos caminhos congelados -> d190daa (vc54: CarInfo v26.10.30A com mEngineOil) | aceita |
| UD-08p | 2026-12-16 | BASE dos caminhos congelados -> 8eaa4f5 (ROM 1.0.0: AIDL aaengine por acréscimo + ligações inertes) | aceita |
| UD-08q | 2026-12-16 | BASE dos caminhos congelados -> a672a22 (bump 1.0.0-rc1 vc100) | aceita |
| UD-08r | 2026-12-16 | BASE dos caminhos congelados -> ab90ff1 (1.0.0-rc1 vc101; rótulo 7.1-1.0.0-native aceito) | aceita |
| UD-08s | 2026-12-16 | Volante: 2 toques intencionais = 2 ações (decisão do proprietário), WheelGesturePolicy único; duplicata por identidade/40 ms; segurar faixa pula no máx. 2; ponte tipada e wheelDoubleTapAsTwo ligadas por padrão | aceita |
| UD-08t | 2026-12-16 | BASE dos caminhos congelados -> 98a5d71 (UD-08s volante + bump vc102) | aceita |
