# Qualidade e gates da ROM 0.9

## Gates obrigatorios

| Gate | Nome | Evidencia minima | Bloqueio |
|---|---|---|---|
| G00 | Baseline/CI | HEAD fixo e CI Android/PowerShell/Python verde | Nao integrar release com CI vermelho |
| G01 | Mapa de dependencias | Lista de pacotes, processos, servicos e quem depende de quem | Nao remover dependencias essenciais |
| G02 | BT causa raiz | disassembly com fluxo por indice/fd + caso reproduzido | Nao chamar o problema de corrigido |
| G03 | Patch BT | simulacao de falha e controles negativos; hash ELF; teste de indice SPP | Nao gravar binario proprietario sem prova |
| G04 | UI Conexoes | screen 1024x600, 48dp, estado por perfil, ações seguras | Sem acao falsa ou diagnostico mentiroso |
| G05 | Audio real | leitura + envio + readback + confirmacao auditiva; rota por fonte | Sem promessa 32 bandas/boost fora da rota |
| G06 | Persistencia | 5 boots e ciclos ACC com perfil salvo; sem overwrites | Qualquer perda de som critico falha |
| G07 | Carro protegido | re, HFP, chamada, CAN/volante, fm/radio, AA | Zero regressao critica |
| G08 | ROM content | hash original, diff explicito e sem alteracoes fora allowlist | Qualquer diff inesperado aborta |
| G09 | Recovery/retorno | boot, recuperacao sem Android, backup 2 midias, teste de retorno | Sem prova nao instalar |
| G10 | AVD | 1024x600, emulador clicavel, UI em teste (rotulo SIMULADO) | nao confundir com hardware real |
| G11 | BT em campo | 20 reconexoes HFP/A2DP/SPP + PID continuos | Sem reboot e sem socket preso |
| G12 | Estabilidade | 30 min OBD+musica+AA e ao menos chamadas, ré e ACC | Sem crash/ANR/mute indevido |
| G13 | Lancamento | APK signer/version, image SHA, 2 USB, ROM 0.8 retorno, consentimento | Nao autoriza flash automaticamente |

## Matriz de ensaios de Bluetooth

- S1: celular conectado antes de ligar OBD. Validar 20 min.
- S2: OBD conectado antes do celular, depois reconectar HFP/A2DP e SPP adicional.
- S3: OBD com PID ativo, telefone conecta e desconecta repetidamente 20 vezes.
- S4: tocar musica A2DP ao mesmo tempo que PID OBD flui.
- S5: chamada de teste e depois OBD retoma sem duplicar viagem.
- S6: Android Auto USB minimizado e SPP do telefone; confirmar que a GOC nao cruza sockets.
- S7: queda da conexao SPP do celular apenas; socket OBD nunca e fechado erroneamente.
- S8: injetar falha de socket (emulador/fake) e verificar recuperacao segura.
- S9: ACC sleep/wake, cold boot, app crash e restart, fonte BT/FM/AA.
- S10: papel de dispositivo desconhecido -> nenhuma sondagem ELM automatica em conexao de telefone.

## Matriz de audio

- FM: volume, bass, treble, loudness, fader, balance, preset e retorno.
- A2DP: musica ativa e pausada, fonte trocada, sem EQ duplo.
- Android Auto: musica e Waze guiando em paralelo, ducking preservado e boost so na midia.
- Chamada: voz intocada por DSP e audio roteado corretamente; sem reset do equalizador.
- Ré: prioridades e mute/atenuacao NWD preservados.
- Boot: 5 reinicios em sequencia com perfil e sem perfil, confirmando `init audio` e volume nao inesperado.
- Protecao: bass boost em nivel maximo permitido nao deve causar clipping medido, estalos ou excursao excessiva; testes de medicao em volume seguro, nao supor que slider = efeito fisico.

## Controle negativo de patch

- Base com hash errado: aborta.
- Arquivo fora allowlist (`system/bin` diferente) aborta.
- ELF errado (x86/ARM64) aborta.
- `com.nwd.audioset` removido via recipe aborta.
- Particoes boot/recovery/env/carconfig alteradas abortam.
- Ausencia de manifestos/xattrs/diff aborta.
- CI vermelho aborta.

## Plano de rollback

*Rollback de APK:* reinstalar launcher vc50 pelo fluxo PREPARE_UPDATE e manter banco/historico; provar compatibilidade de dados.
*Rollback de ROM:* recuperar ROM 0.8 por pacote original e meio fisico testado; se Android nao iniciar, usar recovery/USB offline previamente comprovado. Preparar duas midias, bateria estabilizada e carro estacionado. Nao executar patch de radio/Bluetooth com chamada ativa.

## Regra final

ROM 0.9 pode ser aprovada como imagem de laboratorio (sem instalar) mesmo com G11 pendente; **ROM 0.9 nao pode ser declarada Bluetooth corrigido nem receber autorizacao tecnica de flash** sem provas BT e recovery. Nao classificar simulacao como campo.
