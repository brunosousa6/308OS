# TASKS — backlog do 308 OS

> Reescrito em 2026-12-04 pela consolidação (diretriz §4). **Estado de cada funcionalidade: [docs/STATE_MATRIX.md](docs/STATE_MATRIX.md)** — aqui fica só
> a fila de trabalho. Versão anterior (2026-11-27, com itens já concluídos em campo marcados como pendentes) no histórico do Git.
> Executor: S=script · H=Haiku · So=Sonnet · O=Opus (sessão principal). Legenda: `[ ]` pendente · `[~]` em andamento · `[B]` bloqueado.

## Na próxima visita à central (`docs/RUNBOOK_CENTRAL.md`)
- [ ] Instalar o launcher 0.2.0 `10def7a411ae…02ba` (passo 3d); conferir fluidez (`gfxinfo`), Bass Boost/loudness, sentido balanço/fader.
- [ ] **Passo 7 (prioridade do usuário):** captura autorizada dos quadros Raise 0x33/0x34/0x35 com `canapp_debug`; desfazer no fim.
- [ ] Passo 8: ensaio de recovery sem gravar. · Bits por porta/capô. · Botão Música → BT (ADR-014). · Telefone com celular real.
- [ ] Medições da frente A: PSS em repouso, CPU, temperatura, inicialização, Wi-Fi × BT música × SPP OBD.

## A · Estabilidade e desempenho
- [ ] (So) Script de medição na central (só leitura, pela guarda): `dumpsys meminfo/gfxinfo/cpuinfo`, temperatura, ANRs → relatório.
- [ ] (O) Decidir o lote 1 de otimização (GPS NATIVE THREAD) — aprovação da lista pelo usuário.
- [ ] (So) Avaliar OBD-II por USB (ELM327 USB-serial no API 25, sem root).

## B · Interface e UX
- [ ] (So) Portar o visual novo para Veículo, Apps, Ajustes e Rádio; revisão com UI/UX Pro Max em 1024×600.
- [ ] (So) Modo condução (redução de distrações), atalhos configuráveis, central de notificações.
- [ ] (So) Esfumaçar a borda da foto (CarHero).

## C · CAN, OBD-II e computador de bordo
- [~] (H) Matriz de sinais PSA-RE/OpenLEO × Raise × OBD (`docs/research/VEHICLE_SIGNAL_MATRIX.md`).
- [ ] (So) Ligar `NwdTripFrame` à Vehicle API após a captura do passo 7 (origem "original", prioridade sobre MAP).
- [ ] (So) Histórico de abastecimentos → calibração da VE do `SpeedDensity`; custo/km.
- [ ] (So) DTC somente leitura (modo 03/07) na lista fechada do `ObdGuard`, histórico de falhas, gráficos de sensores.

## D · Áudio, Bluetooth e Android Auto
- [ ] (So) Ler o código do open-headunit (ABI armeabi-v7a, MediaCodec, AOA) → plano de teste como APK separado (AGPL: sem linkar ao Shell). HUR segue fallback.
- [ ] (So) Player local USB. · Modo aprender do volante (códigos em `docs/research/NWD_REVERSE_ENGINEERING.md`).
- [ ] (O) AudioProvider: prioridade entre fontes, volume por fonte, ducking do GPS, retomada.

## E · Android 7.1 otimizado
- [B] Ensaio de recovery (visita) → portão 2 da ROM alfa. Gravação: só com aprovação específica.
- [ ] (So `firmware-engineer`) Ciclo de laboratório com imagens artificiais; diff da imagem candidata vs. original (permissões, metadados, assinaturas).

## F · Android 10+
- [ ] (H) Pesquisa GloDroid (H3 ARM32 histórico), Lima, drm_hwcomposer, memfd × ashmem/ION no kernel 6.12 — complementar `docs/research/A10_MAINLINE_ANDROID.md`.
- [ ] (So `firmware-engineer`) DTS da placa (`sun8i-t3-k2001n.dts`) e imagem de bancada por SD (U-Boot mainline + kernel 6.12 + initramfs).
- [B] AOSP: disco (~400 GB) → SSD externo.

## G · Testes, documentação e recuperação
- [~] GitHub Actions — primeiro run verde no GitHub.
- [~] Lint como portão (baseline), versionamento e reversão (`docs/RELEASE.md`).
- [ ] (decisão do usuário) Chave de release: manter assinatura debug local (atualização sem desinstalar) ou migrar para chave própria (exige desinstalar uma vez).
- [ ] (So `code-reviewer`) Revisão completa do repositório.
- [ ] (So) Testes instrumentados no AVD API 25.

## Bloqueios
| # | Item | Tipo | Desbloqueio |
|---|---|---|---|
| H-visita | Tudo que exige a central (acima) | hardware | "central ligada" → runbook |
| E4 | AOSP | ambiente | SSD externo / máquina Linux ~400 GB |
| R1 | Gravação da ROM | segurança | Recovery comprovado + aprovação específica |
