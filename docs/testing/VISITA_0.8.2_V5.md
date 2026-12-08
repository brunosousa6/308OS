# Roteiro da próxima visita: 0.8.2-alpha vc32 (V5). PREPARADO, NÃO EXECUTADO

> Este roteiro foi escrito na sessão V5, 100% offline (2026-12-08). Nada aqui foi executado.
> Só pode rodar com o usuário presente, energia estável, carro parado e autorização explícita de cada etapa que escreve.
> Uma compilação aprovada não é prova física.

## Estado de referência (último registro físico, pode ter mudado)
- HOME: `br.os308.shell` 0.6.6-alpha vc27.
- Eval coexistente: `br.os308.shell.eval` 0.8.1-alpha vc31.
- Candidatos locais: `backups/apk/32_eval_18979c93ed69.apk` e `32_launcher_fa445011388a.apk`, fora do Git, `GIT_SHA=4ba07e4`. Hashes em `backups/apk/32_SHA256SUMS.txt`. O assinante tem o mesmo certificado da vc27 e da vc31 (`7b38b249…eb681`).
- **Nunca** usar o APK do CI como atualização: a chave debug é outra.

## Antes de sair do PC
1. Conferir o SHA-256 dos dois APKs vc32 contra `32_SHA256SUMS.txt`.
2. Conferir o assinante com `apksigner verify --print-certs`.
3. Conferir `aapt badging`: vc32, armeabi-v7a, `assets/marca/*`.
4. Preparar o PC na energia, uma sessão de logs privada e espaço em disco.

## Ordem (cada passo exige o anterior OK)
1. **Identidade, só leitura.** Confirmar modelo/NWD, API 25, HOME atual e as versões vc27 e vc31 instaladas (`dumpsys package`).
2. **Diagnóstico de `run-as` e do processo duplicado, só leitura** (ver `docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md`):
   - `pm path`, `ls -ld /data/app/br.os308.shell-*`, a linha `br.os308` de `packages.list`;
   - `ps -A | grep os308`: existe **um único** processo por pacote, iniciado depois de `lastUpdateTime`?
   - `logcat -d -b events | grep -E "am_proc_start|am_kill|am_crash|am_relaunch"`.
3. **Eval vc32 (pacote separado, não mexe no HOME).** Instalar só com autorização. Depois:
   - Home com rótulo por métrica: velocidade, autonomia NWD/Raise e motor devem mostrar a fonte e o estado. Nada real pode aparecer como SIMULADO, e vice-versa.
   - Rápidas: Wi-Fi, BT, volume e brilho aparecem bloqueados. **Não tocar Wi-Fi nos Ajustes do Android** (derruba o ADB).
   - Ajustes › Aparência sem moldura vazia; menu Opções sem barras do sistema por cima; Voltar fecha o menu.
   - Limite conhecido da vc32: a coluna AA e o Dividido não nomeiam a fonte da leitura Raise ao vivo. Não interpretar esses valores como confirmados.
   - Conferir que o processo do HOME vc27 não muda de PID nem dá crash.
4. **Ensaio passivo OBD/AA/áudio com a Eval.** Só se não houver disputa de recurso com a vc27. Carro parado. Registrar o tempo até o 1º DATA, os gaps de RPM e os reinits (baseline vc27: 23,2 s / 79,2 s / 5).
5. **CAN × painel sincronizado.** Anotar o hodômetro e a Trip A do painel e o valor do app no mesmo instante, no início e no fim (divergência anterior 92,1 × 68 km, causa indeterminada).
6. **Snapshot legado e troca de HOME: BLOQUEADO.** O mecanismo tem LAB-APROVADO (PC/WSL) e ensaio AVD API25 (`docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md`), mas o campo NÃO está autorizado:
   - a guarda `Adb308.psm1` nega `sh/kill/chmod/pidof`, e isso é o correto;
   - liberar exige decisão específica do usuário, por escrito, com o plano de reversão vc27 à mão;
   - o campo ainda precisa provar: toybox/mksh e SELinux da NWD, o tempo real de pausa na T3, o HOME real com Binder/MCU/AA, o caminho canônico real e o pull por Wi-Fi.

## Cancelar (não contornar) se
Houver bateria fraca, ADB instável, divergência de versão ou assinatura, guarda rejeitando, carro em movimento, regressão de ré ou áudio, processo HOME duplicado, ou qualquer escrita não autorizada.
