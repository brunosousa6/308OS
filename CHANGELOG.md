# CHANGELOG

> Formato *Keep a Changelog*. Ao gerar um APK para a central: fechar `[Não lançado]` com versão, data e SHA-256 (ver `docs/RELEASE.md`).

## [Não lançado]
### Adicionado (P0, 2026-12-05 — vira 0.5.0-alpha)
- Bordo: modelo por sinal com relógio monotônico; publicação por PID; agendador OBD rápido/médio/lento com orçamento; PIDs não suportados com reteste; CAN+OBD simultâneos; carroceria em estado triplo; ré imediata e alertas vivos durante o AA.
- Áudio: módulo `:audiodsp` (EQ 10 bandas, paramétrico, pré-amp, bass, HPF/LPF, limitador, presets, bypass bit-exato); DSP na mídia do Android Auto (AIDL v3); player local MediaCodec→DSP→AudioTrack; tela Audio Studio.
- AA: pedido de microfone na autoconexão; cartão da Home por estado do motor; ByeBye no encerramento e descarte estendido de sessão velha.
- Docs: `docs/research/AUDIO_DSP.md`, diretriz Complemento 3, runbook passo 3f.
### Alterado
- Reinit do ELM327 só por falha real (3 passadas sem dado ou com timeout), cooldown 60 s. EQ do framework não é mais aberto na sessão do player próprio.
### Removido
- OBD-II USB da esteira (usuário só tem ELM327 BT; parcial fora do Git).


## [0.2.0] — 2026-12-04 (versionCode 2) · launcher `10def7a411ae2762a5ee7ce5f9eed09f84f331a81d93bcca8d051c47d59c02ba` · eval `6fff5aae21b843b3a7bb3fd4c9070ae228445a43b9f5100ddb5c3702c5e2ec66`
### Adicionado
- `docs/DIRETRIZES_ESTEIRA.md` (diretriz vigente), `docs/STATE_MATRIX.md` (estado único, frentes A–G), `docs/RELEASE.md`.
- GitHub Actions (`.github/workflows/ci.yml`): Python, PowerShell, JVM, lint e APKs debug.
- Versionamento por `android/version.properties`, `BuildConfig.GIT_SHA`, assinatura de release por variáveis de ambiente.
- Pesquisas: Android Auto open source, matriz de sinais do veículo, GloDroid/Lima/memfd.
### Alterado
- Lint passa a falhar o build em problema novo (baseline versionada).
- TASKS.md reescrito como fila por frente; ROADMAP e SESSION_HANDOFF sem contradições.
### Corrigido
- `nwd-re`: redação do diretório home também em POSIX (teste falhava no Linux/CI).

## [0.1.0] — 2026-11-27 (versionCode 1; todos os APKs instalados até 2026-12-04)
### Adicionado
- Estrutura inicial do repositório, `.gitignore`, README, CLAUDE.md, TASKS.md, ROADMAP.md.
- P1 pesquisa de firmware/BSP/kernel, matriz Android, estratégias A/B/C/D.
- tools/setup_environment.ps1; apktool/jadx verificados por digest.
- scripts 01–09 + run_diagnostics + Adb308.psm1; fixtures de simulação; 54 testes PowerShell.
- 308 OS Toolkit (Python stdlib) com UI web, fwlib, APK inspector, nwd-re; 24 testes.
- App 308 OS Shell 0.1.0 (API 25) com 12 telas/painéis; Vehicle API Java/Python.
- Documentação obrigatória e NEXT_CONNECTION.md.
- Metodologia multiagente: agentes, skills, ADRs, AI_EFFICIENCY, SESSION_HANDOFF, Superpowers (projeto), Graphify local.
