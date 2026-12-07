# Visita de estabilização do app — candidato 0.7.0-alpha (vc 28)

Foco: **app**. ROM fora desta visita. Base: pacote `docs/308OS_PACOTE_CLAUDE_2026-12-07/` (02_TESTES_E_VISITA.md), runbook `docs/RUNBOOK_CENTRAL.md`, scripts com `scripts/lib/Adb308.psm1`. Instalação, ajustes, captura de teclas e ensaios de UI **com o carro parado**. Em trajeto: só registro passivo.

## 0. Ficha do candidato

| Campo | Valor |
|---|---|
| Candidato | 0.7.0-alpha, versionCode 28, commit `6ba7db5` |
| APK launcher (HOME, com marca) | `backups/apk/28_launcher_c95aa9420799.apk` SHA-256 `c95aa94207999d9b6f3ae987bbf5280edcab31cc70ee5b6ffa33c08bda970371` (6 assets de marca) |
| APK eval | `backups/apk/28_eval_2c4691ee8cb2.apk` SHA-256 `2c4691ee8cb21c7837cbe3b56d81f3227cdaf6a20c15e36a1c983fe4d82dc0e3` |
| Assinatura | `7b38b249…eb681` = mesma da vc 27 → `adb install -r` sem desinstalar |
| Instalada (esperado) | 0.6.6-alpha vc 27 `backups/apk/27_launcher_50171e1f71b2.apk` — **confirmar** com `adb shell dumpsys package br.os308.shell \| grep version` |
| Retorno | vc 27 (`27_launcher_50171e1f71b2.apk`): `adb install -r -d` (app debuggable). Banco: `TripDbSchema.VERSION` continua 1; a 0.7.0 só **acrescenta colunas** (ALTER ADD COLUMN idempotente em onOpen) → a vc 27 abre o mesmo banco (consultas com colunas explícitas). Ao regravar uma viagem, a vc 27 perde só os campos novos daquela linha (voltam ao default "legado"). **Não verificado no aparelho** → passo 1.3. |
| Backup do banco antes de instalar | Com o app parado pelo PREPARE_UPDATE: `adb shell run-as br.os308.shell` não serve (root); usar `adb shell su -c "cp /data/data/br.os308.shell/databases/mytrips.db* /sdcard/308os_bkp/"` copiando **db, -wal e -shm juntos** depois de `force-stop`; conferir tamanho. Copiar só o `.db` com WAL ativo não é backup completo. |

## 1. Instalação (parado)

1. Pré-voo do runbook (modelo, firmware, versão instalada). Registrar `diagnostics/session_<data>/`.
2. `adb shell am broadcast -n br.os308.shell/.PrepareUpdateReceiver -a br.os308.shell.action.PREPARE_UPDATE` → exigir `aa=prepared;usb=released;audio=released;obd=released` e marca de reinício planejado da viagem. `unconfirmed`/timeout **não** é liberação → `CANCEL_UPDATE` e investigar.
3. Backup consistente do banco (ficha acima). Opcional e recomendado: copiar o banco para o PC e abrir com `sqlite3` para conferir `PRAGMA table_info(trips)` antes/depois.
4. `adb install -r backups/apk/28_launcher_c95aa9420799.apk` → `versionName=0.7.0-alpha`, `versionCode=28`; HOME = br.os308.shell.
5. Conferir: viagem retomada (não duplicada), Histórico com viagens antigas marcadas **legado**, sem crash (`logcat -b crash`).

## 2. Casos

### V-01 Painel original e áudio de referência
- Ajustes → **Configurações originais do carro**: (a) Hora e data → `Settings$DateTimeSettingsActivity`; (b) Menu do carro (Peugeot · NWD CAN) → `com.nwd.can.setting` (abas Viagem/Central…); (c) Tela e ajustes da central (NWD) → `com.android.car.setting`. Para cada: abriu a tela certa? Voltou pelo Início? **Qual delas é a "tela superior"** (resposta física pendente do NATIVE-01). Não alterar nada sem pedido do usuário.
- Hora do painel do carro segue a do Android? (não verificado estaticamente.)
- Áudio: mesmo arquivo/volume — AA com DSP em bypass × player local em bypass × fonte nativa. Um parâmetro por vez. Equalizador: após preset nativo, a tela mostra "refletido pela NWD"? Registrar timbre/distorção/ruído/queda separadamente.

### V-02 CAN e lentidão
- Ligar a sonda: `adb shell touch /sdcard/Android/data/br.os308.shell/files/canlat.on` (efeito em ≤10 s; desligar com `rm`). Coletar `adb logcat -v time -s 308os.canlat` 3 min com a tela NWD **fechada** e 3 min **aberta** (aberta manualmente pelo usuário; não automatizar). `python tools/canlat_report.py <log>`.
- Conferir aba Dados brutos: velocidade CAN vira "retida/vencida" após 3 s sem nova observação; ver quanto isso acontece parado e em velocidade constante. **Calibrar `SPEED_LIMIT_MS`** a partir da cadência medida (`cb_gap`, `speed_renew_gap`).
- Não iniciar consulta ativa (ADR-018 é proposta; TX proibido).

### V-03 OBD por conexão
- `adb logcat -v time > obd.txt` durante as conexões naturais da visita (não forçar ciclos de ignição). Separar "start do app" de "ACC".
- `python tools/obd_goals.py obd.txt` → metas provisórias: 1º DATA ≤ 20 s; maior lacuna 010C ≤ 30 s; ≤ 1 reinit/conexão; 010C/010D ≥ 0,5/s; 010B ≥ 0,4/s; 0105 ≥ 1/15 s; ATDPN = A5 em 3/3. Baseline 07/12 (log misto 0.6.2–0.6.6): 5 conexões com DATA, 1–9 reinits, metas de taxa/lacuna reprovadas.
- Sem 3 conexões que atendam: "medido, ainda experimental". Não ligar `obd_fixed_proto`.

### V-04 Volante por fonte
- Logger passivo já ativo (pacote `keys/`, tag do KeyEventReceiver): para cada tecla × fonte (AA, local, BT, FM): toque, dois toques, segurar/soltar. Registrar evento bruto (extras e tipos), fonte ativa, ação nativa observada. **Mapa do app está vazio**: hoje o app não age em tecla nenhuma; o objetivo é capturar para mapear depois sem duplicar a NWD.
- Volume e telefone continuam nativos.

### V-05 AA na mesma sessão USB
- minimizado → aberto → dividido → lado invertido → cheio → minimizado; áudio contínuo, toque nos 4 cantos/bordas, coluna Bordo / Minha viagem / Motor com idade e marcas (vencido, ~ estimado, * parcial).
- Ajustes AA: "Modo agora" ≠ "preferência da próxima conexão".
- Ré e chamada (operador controla; condição estacionária do runbook): motivo de bloqueio visível; sem suspensão presa ao terminar em qualquer ordem; chamada iniciada antes de plugar o celular também suspende.
- Desligar só o OBD pelo app: AA e dados CAN continuam.

## 3. Trajeto passivo
- Antes e depois (parado): foto do computador de bordo (Trip A/B: km, média, autonomia) e da tela Minha viagem. Não zerar Trip A/B.
- Depois: no Histórico, a viagem mostra distância medida, "+X km com velocidade retida" se houver, cobertura de distância **e de tempo**, lacuna de combustível, método (estimado VE 0,80 não calibrado). Comparar intervalos equivalentes (Trip A pode ter começado antes).
- Repetir o caso dos 92,1 km × 68 km: ver se a distância local ainda supera a Trip A no mesmo intervalo.

## 4. Ficha de evidência (por caso)
```text
Caso / APK+commit / condição inicial / estímulo realizado / esperado / observado / arquivo de evidência / passou|falhou|não executado|inconclusivo / limitação / próxima ação
```
