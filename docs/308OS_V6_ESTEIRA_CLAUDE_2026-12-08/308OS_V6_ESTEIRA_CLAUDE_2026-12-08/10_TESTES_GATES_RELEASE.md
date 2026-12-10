# V6 — Gates automatizados, rastreabilidade e release

## 1. Política de evidência
Cada linha da matriz deve ter:
- `requisito`, `defeito`, `evidencia_antes`, `hipotese`, `mudanca`, `evidencia_depois`, `teste_negativo`, `review`, `status`;
- provenance `CODE`, `REPLAY`, `AVD`, `FIELD`, `UNKNOWN`, `PUBLIC_DOC`;
- `PASSOU_OFFLINE` **não** implica `PASSOU_AVD` nem `PASSOU_CAMPO`;
- artefato de build com `git_sha`, `sha256`, `signer`, `minSdk`, `abi`, `versionCode`, `flavor`;
- `BLOQUEADO_CAMPO` é resultado válido da esteira. Nunca reclassificar em `PASSOU_CAMPO` por número de testes unitários.

## 2. Comandos de referência (NO PC, no repo; adaptar ao ambiente)

```powershell
git status --short
git rev-parse HEAD
git log -5 --oneline
python -m unittest discover -s tests

# Somente se pwsh7 estiver presente. PowerShell 5.1 não substitui pwsh 7.
pwsh -NoProfile -File tests/test_scripts.ps1

# Dentro de C:\308OS\android:
.\gradlew.bat testEvalDebugUnitTest testLauncherDebugUnitTest
.\gradlew.bat lintEvalDebug lintLauncherDebug
.\gradlew.bat assembleEvalDebug assembleLauncherDebug
```

Se existir Gradle cache compatível e a central estiver indisponível, preferir `--offline` e registrar falha de dependência em vez de mudar versões do build. Incluir módulo `:aaengine`/`:audiodsp` conforme tasks reais (`gradlew tasks` só se necessário). `assembleEvalDebugAndroidTest` e casos de instrumentação API25 conforme versão do repo. Não inventar sucesso dos comandos acima; só computar após execução real.

Para o snapshot em PC/WSL (SEM central):
```powershell
python -m unittest tests.test_legacy_snapshot tests.test_avd_adb
```
Reexecutar `tools/avd_snapshot_lab.py` apenas com `emulator-*` explicitamente selecionado e guardas. Confirmar `ro.kernel.qemu=1`, `api=25`, 1024x600 e ABI x86_64 antes de instrumentar; nunca aceitar serial ADB física no teste AVD.

## 3. Escopos de prova por problema

| ID | Prova positiva | Prova negativa obrigatória | Gate final |
|---|---|---|---|
| B1 | Snapshot íntegro + restore + inserir linha | WAL truncado/misturado, segundo PID, corte ADB, SIGCONT | OFFLINE/AVD; campo bloqueado |
| B2 | pacote/uid/path coerentes em AVD | `run-as` erro não autoriza apagar dados | read-only |
| B3 | ABI/versão/certificado/hash corretos | signer CI diferente recusa update | pacote local |
| O1 | A5 após DATA decodificado | A0 antes de DATA não fixa protocolo | JUnit/replay |
| O2 | SPP single-flight e prompt limpo | call abort, no prompt, NO DATA, GOC down | JUnit/replay |
| O3 | scheduler mantém RPM/ECT e fallback | CAN stale, 010D indevidamente suspenso | JUnit/replay |
| C1 | origem/idade de cada sinal | cache recebido não renova outro sinal | JUnit |
| C2 | MyTrip/Trip A séries comparáveis | 0xFFFF, 0x1999, unidade errada, dados esparsos | JUnit + campo |
| C3 | inventário read-only | `tx5`, CAN raw e UART escrita continuam negados | code search + JUnit |
| S1 | player DSP/bypass/medidor | fallback e FM/BT sem selo DSP | JUnit/áudio lab |
| S2 | NWD EQ referência/restauração | sem baseline, `arm_ctrl_ic!=1`, sem faixa | JUnit; audição campo |
| S3 | AA chamada/ré/guia, modo persiste | liberação prematura, reconexão extra, voz com DSP | JVM + campo |
| V1 | observador/JSONL fiel | unknown/duplicado/replay => sem ação | JVM + campo |
| U1 | estado+fonte+grau no AA/Dividido | stale/sem fonte/simulado ficam honestos | JVM + PNG |
| U2 | menus, fonte 1.2, 1024x600 | ré/call/menu/Voltar sem sobreposição | AVD |
| F1 | relatório SHA/CI/commit | commit/assinatura diferente bloqueia | release |

## 4. Verificação de segurança estática obrigatória

- Conferir `NwdTxGuard.allowedCodes()` exatamente `{11,12,17,18,27,28}`.
- Asserção `NwdTxGuard.isAllowed(5)==false` e teste sem qualquer call `transact(5)` em produção.
- Nenhumas novas chamadas a `/dev/ttyS4`, `ACTION_DEBUG_CMD`, custom CAN emit, escrita BSI/ECU ou mudança de `can_carversion_key`.
- `SteeringKeyMap.disabled()` continua mapa produtivo até FIELD validado.
- `ObdGuard` não permite `04`/clear DTC ou comandos desconhecidos; `ATSP6` não passa a default.
- Eval não altera Wi-Fi/BT/volume/brilho nem Equalizer global 0; nenhum comando NWD em `onShow`/boot sem clique.
- Build minSdk25 e import de API acima de 25 guarded; não introduzir bibliotecas de substituição de Android platform sem prova.
- Sem secrets/chaves em commit; sem MAC/IMEI/VIN/CID/SSID/IP em logs versionados.
- Sem desinstalar, limpar dados ou trocar HOME sem backup/restauração demonstrável.

## 5. Protocolo de versionamento

Antes de gerar release, executar verificação de `.gitignore` e status. Arquivos `diagnostics`, `backups/apk`, `*.keystore`, dados brutos e fotos de usuário não entram no Git. **Não** usar “APK com mesmo versionCode” depois de editar código; elevar versionCode. Compara assiante com instalado, sem expor a chave. Build SHA inclui commit de código, não apenas commit de documentação.

CI: commit e push sem `force`, verificar a execução do HEAD em GitHub Actions (não citar apenas um CI anterior), registrar URL e conclusão de todos jobs. Se falhar, corrigir ou declarar bloqueio. CI verde é `PASSOU_CI`, não `PASSOU_CAMPO`.

## 6. Níveis de saída possíveis

| Nível | Critério |
|---|---|
| `CORRIGIDO_OFFLINE` | Patch + teste que reproduzia falha + negativos + revisão |
| `CANDIDATO_AVD` | Cenários de UI/API25 reais no emulador, hashes/capturas |
| `CANDIDATO_APK_LOCAL` | APK ARMv7 assinado e documentado, CI verde |
| `PRONTO_PARA_VISITA` | Roteiro, perigos conhecidos, operador e bloqueios explícitos |
| `HOMOLOGADO_NO_CARRO` | Resultados físicos passados sob protocolo e autorização |
| `BLOQUEADO` | Falta de autorização/evidência não inferível offline |

A esteira termina com pacote pronto e matriz honesta. Não continuar indefinidamente para converter BLOQUEADO em verde.

## 7. Metas físicas OBD que não podem ser afrouxadas
`tools/obd_goals.py`: 3 conexões independentes, >=180 s cada, alvo 300 s; primeiro DATA <=20 s; gap 010C <=30 s; reinits <=1; 010C e 010D >=0,5 DATA/s; 010B >=0,4 DATA/s; gap 0105 <=15 s. Sem essa evidência, OBD continua experimental/sem homologação.
