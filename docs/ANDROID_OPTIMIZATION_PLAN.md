# ANDROID_OPTIMIZATION_PLAN — preparar o Android original da central (Shell-first)

> **Somente documentação.** Este plano não autoriza conexão, leitura, escrita, limpeza, instalação nem mudança de HOME.
> Cada gate abaixo exige autorização **específica e separada** do usuário.
> A estratégia segue `308OS_SHELL_PRIMEIRO_MODO_ESTEIRA.md` §8–9 e os ADRs 001–005 (sem relaxar os ADRs 001 e 004).

## 1. Gates de autorização físicos

| Gate | Escopo | Pré-requisito | Produz | Não inclui |
|---|---|---|---|---|
| **H1** | Reconectar e ler: identidade, versão, mapa de partições atual, inventário de pacotes, medições de repouso | Usuário presente, carro estacionado em local aberto, alimentação estável | Sessão `diagnostics/session_*` + inventário (§3) | qualquer escrita |
| **H2** | Backup e política de verificação (D1/D2) | H1 com o MapHash atual revisado | Backup `small-critical`, depois `system`, com manifesto e lacunas | alegar restauração comprovada |
| **H3** | Aplicar o plano de otimização revisado, por lotes pequenos | H2 com cobertura aceita + matriz (§4) **aprovada item a item** + mudança auditada da guarda para o comando exato de reversão | Relatório antes/depois por lote | remoção de pacotes, remount, build.prop, init |
| **H4** | Instalar o flavor `eval` (app comum, sem HOME) | H3 estável (ou dispensado pelo usuário) + plano de desinstalação | Validação visual, desempenho e sinais | seleção de HOME |
| **H5** | Instalar o `launcher` e selecioná-lo como HOME | Aceite do H4 + caminho de volta ao launcher original testado | Aceite físico final | desabilitar o launcher original |

O IP `192.168.1.127` e o MapHash `43360f21a22b85cf` são **históricos**. Se o alvo ou o mapa divergirem, parar e investigar.

## 2. Proteção antes de qualquer alteração (H1 → H2)

- **Identidade:** `ro.product.device=t3-k2001-nwd` e build `K2001N_LTDZ_S212101.20230220.092923` pela guarda existente (scripts 01–06, 10).
- **Hash:** a central só tem SHA-1. Proposta D1:
  - comparar o SHA-1 da origem com o SHA-1 local, registrar SHA-256 local e tamanho;
  - repetir a leitura das regiões críticas estáveis (`-HashPolicy sha1-origin+sha256 -DoubleRead`, e `-AcceptHashPolicy` no 08).
- **Escopos distintos:**
  - `-Batch small-critical` (~280 MB): `boot, env, bootloader, recovery, misc, nwdconfig, nwdprivate, carconfig, persistent, Reserve0`;
  - `-Batch system` (2 GB).
- **Lacunas a decidir:** `alog` (80 MiB), `mmcblk0boot0/1` (4 MiB cada), `mmcblk0p3`, partições mutáveis e dados pessoais excluídos (`UDISK`, `cache`, `metadata`, `private`).
- **`carconfig`** está montada **rw** em `/nwdappconfig`. Uma divergência nela não conta como sucesso.
- **Verificação de bytes ≠ restauração comprovada.** Sem teste de recuperação, o status de recuperação fica "não verificado". Se faltar proteção para uma alteração proposta, **ela não é aplicada**.

## 3. Inventário (H1, só leitura) — campos

Por pacote, registrar:
- nome, versionName/Code, caminho do APK, UID/sharedUserId, flags (system/updated), estado habilitado por usuário;
- serviços e receivers em execução, papéis padrão (HOME, teclado, navegação, música), dependências observadas (`nwd-re`, `name_index` do catálogo).

Do sistema, registrar:
- espaço livre por partição, RAM/PSS por processo (`dumpsys meminfo`), processos e CPU (`top -n 1`), temperatura (`/sys/class/thermal`, se legível);
- tempo de boot/retomada de ACC, uso em repouso e estabilidade.

Identificadores redigidos pela redação existente. Os originais sensíveis ficam só localmente.

**Snapshot histórico (sessão 121524; reconfirmar no H1):** 63 pacotes de sistema e 17 de terceiros.

## 4. Matriz de decisão (modelo)

| Pacote/ajuste | Versão/caminho | Função | Evidência | Dependências | RAM/CPU/espaço medidos | Benefício esperado | Risco | Estado original | Alteração proposta | Reversão exata | Teste de validação | Decisão |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| `<pacote>` | | | coleta/estática/observada | | antes: … | | baixo/médio/alto | enabled/disabled | ex.: desativar para o usuário 0 | comando exato + estado a restaurar | checklist §6 | APROVADO / RECUSADO / PENDENTE |

**Regra:** um nome parecido ou um app que parece inútil não é evidência. Sem medição antes/depois, o item não é aprovado.

## 5. Classificação

| Grupo | Pacotes (snapshot histórico) | Tratamento |
|---|---|---|
| Core Android | `android`, `com.android.systemui`, `settings`, `packageinstaller`, `providers.*`, `defcontainer`, `externalstorage`, `shell`, `keychain`, `inputdevices`, `location.fused`, `storagemanager`, `webview`, `com.google.android.inputmethod.latin`, `com.android.launcher` (launcher original) | **Preservar.** Não desativar nem remover. Não limpar dados do launcher original. |
| NWD e veículo | os 28 APKs NWD (`com.nwd.*`, `com.bt.bc03`, `com.android.car.setting`) e o processo `com.nwd.kernel.setting` (MCU `ttyS3`); `com.nwd.can.setting` (CAN `ttyS4`); `backcar`, `radio(.service)`, `audioset`, `setting.service` | **Preservar por padrão.** São dependências críticas, mesmo quando a UI parece desnecessária. |
| Projeção, mídia, BT e navegação | `gb.xxy.hr` (HUR 8.2), `com.android.bluetooth`, `com.nwd.bt.music`, `com.google.android.apps.maps`, `com.spotify.music`, `com.google.android.apps.youtube.music`, `com.nng.igo…`, `com.didi365.miudrive.navi` | **Preservar.** Validar antes e depois. |
| Terceiros possivelmente dispensáveis (**hipótese**, exige inventário e aprovação) | ex.: `com.apkmirror.helper.prod`, `com.tvcast.brazil.direct`, `com.hbo.hbonow`, `com.netflix.mediaclient`, `com.pittvandewitt.viperfx` (driver inativo segundo AUDIO_SYSTEM), apps OBD duplicados (`org.prowl.torque`, `ai.metaverselabs.obdandroid`, `OCTech…TouchScan`) | Candidatos a **desativação reversível**, um por vez, só se medido e aprovado. |
| Desconhecidos, duplicados ou vendor | `com.android.chrome`, `com.google.android.youtube`, `com.android.vending`/`gms`/`gsf`, `com.android.setting.gps.monitor`, `com.android.provision`, `com.android.managedprovisioning` | **Investigar.** Não desativar sem evidência e aprovação específica (GMS sustenta Maps e Play). |

## 6. Mecanismo, proibições e reversão

- **Preferir** a desativação por usuário, se a central suportar e ela for reversível. Verificar o comportamento do `pm` neste Android 7.1 **antes** de propor, e registrar o estado original e o comando de restauração.
- Desativar não libera disco. Separar o ganho de processos/RAM do ganho de armazenamento.
- **Proibido:**
  - `pm uninstall --user`, apagar APK, debloat em massa;
  - remount de system, build.prop, governor, zRAM, LMK, SELinux, init/serviços;
  - bootloader, MCU, firmware, partições;
  - permissões amplas, listas genéricas de otimização;
  - desligar o Wi-Fi ou o ADB durante a sessão;
  - limpar dados de apps, contas, mapas offline ou configurações por suposição.
- **A guarda continua deny-by-default.** Hoje ela recusa qualquer `pm disable*`/`pm enable`. Para o H3, prepara-se uma mudança **específica e auditada** (comando exato, argumentos fechados, vetores negativos novos), sujeita a autorização explícita. A autorização de leitura/backup não autoriza escrita.

## 7. Execução futura por lotes (H3)

1. Fotografar as configurações e estados necessários: lista de pacotes habilitados, papéis padrão, `settings` relevantes.
2. Aplicar **um item** (ou um lote homogêneo pequeno).
3. Medir nas mesmas condições: tela, conectividade, tempo desde o boot, mídia e carga, com várias amostras.
4. Rodar o checklist §8. Se houver regressão, **reverter já** pelo procedimento aprovado, registrar e parar.
5. Reboot só se necessário, seguro e autorizado, com plano de reconexão.
6. Sem ganho mensurável, não manter o ajuste. Nada de prometer ganho percentual sem medir.

## 8. Checklist antes/depois

Testes físicos com o carro estacionado e assistência quando necessário. Nunca operar menus dirigindo.
- [ ] boot e retomada de ACC
- [ ] ADB e rede
- [ ] HOME original
- [ ] rádio, áudio, volume e mudo
- [ ] comandos do volante
- [ ] ré: câmera original e saída da ré
- [ ] Bluetooth (chamada e música)
- [ ] USB
- [ ] HUR/Carlinkit (sequência AOA `18d1:4ee1 → 2d00`)
- [ ] navegação
- [ ] mídia
- [ ] portas e sensores disponíveis
- [ ] desligamento, sem crashes (`logcat -b crash`)

## 9. Depois da otimização (H4/H5)

Segue `308OS_SHELL_PRIMEIRO_MODO_ESTEIRA.md` §9:
- **H4:** `eval` como app comum, com desinstalação exclusiva do app próprio preparada. Validar o visual, PSS/heap/FPS, retorno da câmera, HUR, mídia e EQ. Observar os sinais pelo script 10 `-Snapshot`, sem escrever em UART/CAN nem usar `request(byte[])`, `sendCanData`, `ACTION_INJECT_KEY` ou `EMU_SEND_DATA_TO_MCU` (ADR-004).
- **H5:** `launcher` selecionado como HOME pela via suportada do Android, mantendo o original instalado e o caminho de volta testado.

## 10. Pendências e decisões (STATUS.md)

- D1–D6.
- ADR para callbacks de leitura em KernelService/CanService.
- Backup de `alog` e `mmcblk0boot0/1`.
- Sinais pendentes: portas, velocidade, RPM, combustível, temperatura e volante só têm evidência estática. Ré e farol: uevent observado; a validação física continua pendente.
