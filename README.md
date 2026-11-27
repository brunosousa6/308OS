# 308 OS

Sistema próprio para a central multimídia Android (Allwinner T3, `t3-k2001-nwd`, firmware NWD
`K2001N_LTDZ_S212101`) instalada em um Peugeot 308 2015 branco.

O objetivo de longo prazo é uma **Custom ROM** instalável e recuperável, com identidade visual
própria, otimizações e funções automotivas. Ela será construída em etapas que nunca coloquem
em risco câmera de ré, comandos de volante, rádio, áudio, Bluetooth, GPS, CAN e energia.

> **Estado atual:** fase *offline* (sem acesso à central). Tudo que roda hoje usa **dados
> simulados**, marcados como tais. Veja [TASKS.md](TASKS.md) para o progresso.

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `docs/` | Documentação técnica (hardware, firmware, arquitetura, recuperação, pesquisa) |
| `tools/` | `setup_environment.ps1` e ferramentas de laboratório |
| `scripts/` | Scripts de diagnóstico/backup para a próxima conexão (`run_diagnostics.ps1`) |
| `toolkit/` | **308 OS Toolkit** — Python (stdlib), interface web local |
| `android/` | App Android **308 OS Shell** (launcher, API 25+, ARMv7) |
| `vehicle-api/` | Especificação da **308 Vehicle API** (contrato comum Java/Python) |
| `simulation/` | Fixtures do dispositivo simulado (derivadas do diagnóstico inicial) |
| `tests/` | Testes automatizados (Python + Pester-like PowerShell) |
| `firmware/`, `backups/`, `diagnostics/` | Dados locais — **não versionados** |
| `recovery/` | Procedimentos e manifestos de recuperação |

## Início rápido

```powershell
# 1. Verificar/preparar o ambiente (idempotente, gera relatório)
pwsh tools/setup_environment.ps1

# 2. Toolkit em modo simulação
python -m toolkit --simulate          # abre http://127.0.0.1:8308

# 3. Testes
python -m unittest discover -s tests -v
pwsh scripts/run_diagnostics.ps1 -Simulate

# 4. APK (requer JDK 17)
cd android; ./gradlew.bat assembleDebug
```

## Regras de segurança (resumo)

Sem flash, erase, format, atualização de MCU ou desbloqueio de bootloader nesta fase.
Nenhum firmware é "pronto" sem procedimento de recuperação comprovado.
Ver [docs/SECURITY.md](docs/SECURITY.md) e [docs/recovery/RECOVERY_PLAN.md](docs/recovery/RECOVERY_PLAN.md).
