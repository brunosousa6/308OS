# Pacote de atualização do app 0.8.4-alpha vc34 (com rollback para vc33) — NÃO INSTALADO

Estado: **PASSOU_OFFLINE** (JVM + AVD API 25) · **NÃO_TESTADO_CARRO**. Não instalar sem a visita de campo (ensaio E-01/E-02 em `FILA_ENSAIOS_CAMPO.md`).

| APK | Pacote | versionCode | SHA-256 | Assinante |
|---|---|---|---|---|
| `backups/apk/34_launcher_deb85548eede.apk` | `br.os308.shell` (HOME) | 34 (0.8.4-alpha) | `deb85548eede0fba7841fd4914bfd31e38dcced041890e2b23488016f3daa6e0` | `7b38b249…eb681` (= vc33) |
| `backups/apk/34_eval_291ed17f75fb.apk` | `br.os308.shell.eval` | 34 (0.8.4-alpha) | `291ed17f75fb18279394a2a5a4aa3b1546e9590e5031d7660230ef775cb8ce67` | `7b38b249…eb681` (= vc33) |
| Rollback: `backups/apk/33_launcher_1ab4e749d71c.apk` | `br.os308.shell` | 33 (0.8.3-alpha) | `1ab4e749…7fe6` | idem |
| Rollback: `backups/apk/33_eval_bd1b8c05b9da.apk` | `br.os308.shell.eval` | 33 | `bd1b8c05…00ff` | idem |

`backups/apk/34_SHA256SUMS.txt` e `33_SHA256SUMS.txt` ficam fora do Git, como os APKs. ABI: `armeabi-v7a`; minSdk 25.

Conteúdo novo em relação ao vc33:
- **OBD com dono único, fail-closed.** A trava é feita com um socket abstrato `@br.os308.obd.owner`, e o launcher tem prioridade sobre o eval.
  - Falha na trava ou processo legado detectado: o OBD e a gravação de viagem ficam bloqueados, e os demais serviços seguem.
  - Recuperação automática com espera de 2 a 30 s. O diagnóstico aparece em Diag › "Trava OBD".
- **Raise em observação:** Diag › "Raise (observação) · EXPERIMENTAL". Os dados não são promovidos para o cockpit.
- **Replay da Vehicle Bridge** só no eval.

## Instalação (na visita; serial nunca no Git)

```powershell
# 0) PrepareUpdateReceiver no app em execução (fluxo vigente), depois:
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/34_eval_291ed17f75fb.apk -Serial <ip:porta> -DryRun
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/34_eval_291ed17f75fb.apk -Serial <ip:porta>
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell      -Apk backups/apk/34_launcher_deb85548eede.apk -Serial <ip:porta> -DryRun
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell      -Apk backups/apk/34_launcher_deb85548eede.apk -Serial <ip:porta>
```

Os dois DryRun passaram no PC em 2026-12-09, mas a política de versão só é checada no modo Live.

## Rollback (se E-01/E-02 reprovar)

```powershell
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell      -Apk backups/apk/33_launcher_1ab4e749d71c.apk -Serial <ip:porta> -Rollback
pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/33_eval_bd1b8c05b9da.apk  -Serial <ip:porta> -Rollback
```

O script usa `install -r -d`, sem desinstalar e sem limpar dados. O rollback nunca foi executado (NÃO_TESTADO).

Atenção: o vc33 não tem a trava. Depois do rollback volta o risco de processo duplicado visto em campo.

## Riscos para observar primeiro no carro

1. **SELinux da K2001N.** Se a política negar o bind abstrato ao `untrusted_app`, o fail-closed deixa o carro **sem OBD e sem gravação de viagem**. No AVD API 25 em Enforcing não houve nenhuma negação. A primeira coisa a olhar é `logcat -s 308os.owner`, procurando `UNAVAILABLE`.
2. **Órfão vc33/vc27 sem trava.** A detecção de legado é best-effort, só no mesmo UID. Antes de instalar, conferir `pidof br.os308.shell` (precisa haver um processo só).
