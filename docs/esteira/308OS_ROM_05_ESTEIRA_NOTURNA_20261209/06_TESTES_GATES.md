# 06 — Plano de testes e portões obrigatórios da ROM 0.5

**O `gates.json` de entrega começa `PENDENTE`.** Cada gate somente é aprovado por evidência em arquivo real e comando retornando sucesso. Um teste do AVD ou de mock **não** prova hardware. Se não houver gate concluído, entregar `NÃO_PRONTO` e continuar.

## Gates de 0 a 17

| Gate | Exigência | Prova mínima | Bloqueia quê |
|---|---|---|---|
| G00 | baseline, hashes de original, 0.4, workspace | JSON e SHA de arquivos realmente existentes | todo build |
| G01 | documentos atuais e recuperação corretamente classificada | diff com estado físico datado | relatório final |
| G02 | Config Info Car / Info Car / Ferramentas / Telefone mapeados | package+Activity+service+arquivo:linha | integração OEM |
| G03 | estados OBD/GOC, fail-closed, reconexão, ACC/HFP | JVM e AVD mock com eventos | release funcional |
| G04 | mapa Bluetooth OEM sem falsas promessas | matriz de transações e testes com mocks | pareamento próprio ativo |
| G05 | Raise sem TX, sem duplicação, com dados frescos e sentinelas | fixtures reais + testes ZERO TX | VehicleBridge |
| G06 | perfil CAN read-only ou bloqueio honesto | teste de snapshot e ausência de escrita | tela Config Info Car ativa |
| G07 | mídia fonte/volume com guard e fallback | testes de ré/chamada/fonte, Binder falha | controles OEM ativos |
| G08 | teclas e telefone não destrutivos | testes de duplicação, ausência de coleta pessoal | mapeamento volante ativo |
| G09 | novos componentes de ROM integrados em API25 | AVD, parser feature flags, boot/lifecycle | receita 0.5 |
| G10 | JVM + Python + PowerShell + lint + AVD | arquivos de relatório com exit code/tempo | build candidato |
| G11 | revisão externa dos riscos e licenças | code-reviewer e correções P0 | distribuição |
| G12 | APK da ROM API25 ARMv7 versão nova e assinatura igual | `apksigner`, `aapt`, `apk_candidate_check` | imagem 0.5 |
| G13 | receita e allowlist limitadas /system | plan, diff, testes adversariais | injetor |
| G14 | **nova** `system.img` ext4 2GiB íntegra | e2fsck+hash+per-file content+diff | OTA write |
| G15 | OTAs 1/2/3 assinados e conferidos offline | verificador local e hashes de entrada e ZIP | USB |
| G16 | auditoria final sem segredo/firmware OEM no Git | revisão independ., riscos, manifesto | release de laboratório |
| G17 | entrega/estado/continuidade preparados | RESUMO, manifest, gates, README, NEXT_TASK | handoff |

## Testes por domínio

### GOC / OBD

- Simular: hardware Bluetooth ausente; serviço GOC indisponível; `BluetoothAdapter.isEnabled()` falso com RFCOMM funcional; `getBondState` contradiz `getBondedDevices`; PIN incorreto; `HCI_ERROR_AUTH_FAIL`; socket aberto mas ELM não responde; adaptador ELM faz eco e não entrega `>`; `NO DATA` contínuo; ECU acorda lentamente KWP; fim de chamada HFP; ACC on/off; reconexão e timeouts.
- Comprovar que `ObdOwnership` **fail-closed** impede conexões e gravações quando trava perdida ou outro processo presente; testar dois UIDs/flavors, morte do processo, instalação em AVD, ownership daemon não herda descritor indevidamente, processo órfão legado.
- Provar que diagnostico classifica **separadamente** GOC / RFCOMM / ELM / protocolo ECU / PID, com timestamp e causa. Marcar no relatório que latência real de ELM **não foi medida** durante build offline.
- Avaliar limites `ObdGuard`, throttle de consultas, `AT` init; sem inventar compatibilidade com Peugeot ou fixar protocolo sem evidência.

### Raise / CAN

- Replay de quadros reais conhecidos (`FD0E33FFFF008C199900000000007D`, `FD093400620032003D0E`, `FD093500A1001505F1EA`) como **fixtures documentadas**; validar checksum, comprimento, estaleiro, `simulated=true` no AVD. Não imprimir valores de consumo simulados sem etiqueta.
- 0x33/34/35: checksum inválido, duplicação, fora da ordem, clock monotônico alterado, reinício ACC, TTL expirado, valor sentinela, valores fora do intervalo, sem dados.
- Inspecionar teste de ausência de `UartWorker.writeData`/`/dev/ttyS4`/`FD048F33...` no código novo, incluindo transitivos. Nenhum componente 308 OS transmite ao CAN; comandos ao OEM via mídia (radio) são outro domínio com guarda.
- O Frame Raise não é automaticamente sinal CAN PSA; origens separadas.

### Rádio/áudio/telefone/volante

- Fonte Android Auto, FM, A2DP e chamada; transições com callback bem sucedido/falha/atraso; `SENT` diferente de `CONFIRMED`; interrupção de ré e chamada nunca suprimida.
- `NwdMediaGuard` recusa ações fora de fonte ou com `mcu_backcar_state=1`; restaura referência de EQ apenas quando conferida.
- Testar perda e retomada do Binder, serviço indisponível, volume físico e GUI defasados, mute NWD desabilitado se API não comprovada.
- Áudio de AA DSP em bypass/flat não deve apresentar falsas métricas. EQ FM/BT permanece NWD por padrão.
- Eventos `ACTION_KEY_VALUE` não geram comando duplicado sem confirmação de semântica. Dados de telefone e agenda redigidos.

### Integridade Android/ROM

- `:app:testEvalDebugUnitTest`, `:app:testLauncherDebugUnitTest` se disponíveis, `:aaengine:test`, lint real, JVM mocks, Android emulator API25 e screenshots 1024×600; se `-Pemu` necessário apenas AVD, nunca imagem.
- Teste de atualização do APK **no AVD** com dados antigos em `SharedPreferences` (persistência e versão); não instalar APK na central.
- `rom/inject_plan.py` aceita somente ops allowlisted; `rom/inject.sh` e `rom/check_images.sh` saem nonzero em qualquer modificação fora da receita, não mascarar erro (`|| true`) ou perda de SHA de arquivo.
- `e2fsck -fn`/gate existente deve ter status formal, nenhuma imagem truncada `.part`, permissões `0644` APK e dono `root:root`, capacidade da partição; preservar `boot.img`, recovery, kernel, MCU, `carconfig`, SELinux da base.
- Chave de APK real medida via `apksigner verify --print-certs`; mesma assinatura que vc33/34. **Chave OTA testkey pública é outra camada:** só assinar OTA com par que corresponde a `res/keys`, conferir sem divulgar chave privada.
- `rom/ota/build_ota.py` gera `MODE=verify` sem escrita e `MODE=write` com caminho `/usbhost/...`; testes negativos de zip alterado, troca de IMG, SHA divergente e caminho fora de `/usbhost`; nunca invocar `MODE=write` no carro sem decisão separada.

## Comandos existentes (inspecionar scripts antes de adaptar)

```powershell
# Windows, na raiz C:\308OS — o comando exato de testes pode mudar conforme HEAD
python .claude/skills/308os-session-recovery/state.py
python -m unittest discover -s tests
pwsh tests/test_scripts.ps1
cd android
.\gradlew.bat testEvalDebugUnitTest
.\gradlew.bat testLauncherDebugUnitTest
.\gradlew.bat lintLauncherDebug lintEvalDebug
.\gradlew.bat assembleEvalDebug assembleLauncherDebug
```

Para quem tiver RTK, preferir `rtk test ...` mantendo o exit code real. Se o comando Gradle não existir, listar as tarefas e usar os nomes suportados; não reportar como PASSOU um comando que não existe.

## Critério de STOP/GO

1. **GO para continuar engenharia offline:** sempre que existir tarefa independente sem riscos para original; registrar bloqueio e passar adiante.
2. **GO para gerar imagem:** G00, G09, G10, G11, G12, G13 aprovados; se features opcionais não passarem, manter OFF e mostrar claramente.
3. **GO para empacotar OTA:** G14 aprovado com hash/contents; G15 executa em PC.
4. **GO para liberar USB de visita:** G15/G16 aprovados, mais checklist de backups; significa **pronto para ENSAIO supervisionado**, não permissão para escrita.
5. **GO para flash físico:** fora desta sessão, exige decisão do usuário na central e avaliação do caminho real de recuperação sem Android. Enquanto não demonstrado, estado **BLOQUEADO** por segurança, ainda que pacote 0.4 anterior tenha instalado com sucesso.

## Condição de falha

Qualquer teste pendente/falhado consta no relatório com `cmd`, exit status, erro, log de evidência, bloqueio, próximo teste e owner. Não marcar `PULADO` como sucesso. Se a execução terminar antes de concluir as imagens, entregar `FALHAS_E_PROXIMOS.md` com a próxima ação específica e retomar no checkpoint — não inventar um pacote pronto.
