# 08 — Roteiro SEPARADO de instalação da nova ROM na central

**Não executar durante a esteira offline.** Este documento fica no pacote para o dia da visita. A existência de `2_INSTALAR_rom_0.5.zip` **não autoriza** executar o ZIP. É somente uma candidata.

## Antes de sequer considerar flash

- [ ] ROM 0.5 passou todos os gates offline G00/G09..G16 e foi auditada; manifesto indica SHA completo, assinatura OTA NWD e diferenças de `/system`.
- [ ] Backups originais (`system`, `boot`, `recovery`, `carconfig`, `nwdprivate`, `mmcblk0_head_64MiB`) e chave de APK local preservados, SHA conferido, **pelo menos uma cópia em outro dispositivo físico independente**, preferencialmente duas.
- [ ] Pendrive da ROM 0.4 (já instalada) e pacotes de recuperação originais guardados **separadamente** do pendrive da candidata 0.5.
- [ ] Método real de retorno a recovery **sem Android/ADB** e restauração testável foi estudado e demonstrado; sem isso, qualquer flash segue com risco de bootloop irrecuperável pela rota atual. **Portão físico ainda não comprovado na data do pacote.**
- [ ] Proprietário presente, carro parado e em local ventilado, fonte de energia estável, motor só se necessário e seguro, sem testes de condução durante flash.
- [ ] Logs de 0.4 e estado da central antes da nova instalação guardados, incluindo áudio, rádio, ré, HOME, GOC, OBD, CAN e versionCode.
- [ ] Hash das imagens e ZIPs no USB conferido depois de desconectar e reconectar a mídia.
- [ ] Caminho real `/usbhost/308OS_STAGING/ROM_05/...` e partição `by-name/system` **confirmados no dispositivo** antes de gravar.
- [ ] Usuário aprovou **especificamente** usar pacote 2 na nova visita (aprovação de 0.4 não equivale a autorização ilimitada de flash 0.5).

## Ensaio físico em ordem (sem pular etapas)

**F0 — Preflight somente leitura:** verificar identificação `t3-k2001-nwd`, versão de Android, versão da ROM instalada (0.4), partição `/system`, montagem USB, integridade de `/misc` e estado do recovery. Sem escrever `setprop`, sem mudar MCU/perfil CAN. Usar a guarda `scripts/lib/Adb308.psm1` para leituras, sem contornar proteções de `scripts/14_deploy_apk.ps1` (não é necessário instalar APK).

**F1 — USB/verificador:** após autorização e revisão do runbook de 0.4, executar **somente ZIP de teste `MODE=verify`** no recovery NWD. Este pacote foi desenhado para não gravar `/system`; ainda assim, entrar no recovery é operação de risco e só deve ocorrer com o proprietário e plano de retorno. Conferir `signature verified`, checksum de imagem, tamanho/partição e `TESTE OK` no log. Qualquer diferença => ABORTAR instalação.

**F2 — Decisão GO/NO-GO:** cruzar logs, retorno ao Android e gate físico de recuperação. Se não há rota independente de retorno em bootloop, estado **NO-GO** por padrão. Não avançar por pressão de prazo.

**F3 — Flash ROM 0.5:** só se F1/F2 aprovados e autorizado especificamente. Executar pacote `2_INSTALAR_rom_0.5.zip` pelo método NWD comprovado para a 0.4, como documentado em `docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md`; **não** executar script manual `dd of=`, não usar ROM de outro fabricante. O instalador local valida hash, escreve apenas `/system` e relê a partição. Qualquer divergência => tratar `/system` como estado desconhecido; usar recuperação avaliada, não repetir `dd` cegamente.

**F4 — Pós-boot:** verificar HOME, `getprop ro.308os.rom=7.1-0.5-integrado`, versionCode e signer, inicialização/encerramento, ré e prioridades, FM, A2DP, chamada, volume, navegação, AA, dados CAN e OBD com adaptador novo e antigo, padrões de logs, temperatura/CPU/RAM. O diagnóstico da Raise não deve enviar TX nem mudar perfil CAN.

**F5 — Rollback:** `3_RESTAURAR_original.zip` *não é botão de emergência comprovado* em bootloop: ele depende de conseguir iniciar recovery. Se Android iniciar, há caminho via ADB; sem Android, o acesso físico ainda é pendente. Não tentar reflash repetido se não entrar no recovery. O plano de recuperação deve ter evidência real, fotos/comandos, riscos e autorização.

## Abortar imediatamente se

- Divergência de checksum, partição ou display id.
- Cenário de ROM 0.5 involuntariamente tocando `boot`, `recovery`, `/misc`, `carconfig`, MCU ou `nwdprivate`.
- Falha na inicialização de ré, chamadas, rádio ou fonte/volume sem reversão rápida.
- Som ausente após troca de fonte, CAN sumido, erros GOC graves, reinício espontâneo.
- Falha do logger ou perda de ADB antes de concluir os gates de verificação (não improvisar comando manual de reparo).
- Impossibilidade de restaurar uma unidade que entre em bootloop — não usar como experimento de tentativa e erro sem bancada e método independente.

## Critério de homologação real

`PASSOU_CAMPO` exige coleta controlada por subsistema, fonte original e resultado mensurável. Sem o novo adaptador físico ou sem frames Raise espontâneos, marcar `NAO_TESTADO`/`INCONCLUSIVO`, **nunca PASSOU**. Evitar testes de direção durante ajustes, e não manipular configurações CAN ou enviar quadros ao carro.
