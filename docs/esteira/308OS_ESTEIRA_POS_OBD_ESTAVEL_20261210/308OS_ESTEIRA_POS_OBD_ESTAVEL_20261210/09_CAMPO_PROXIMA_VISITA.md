# Próxima visita à central — roteiro supervisionado e não destrutivo

**Não executar como parte da esteira noturna.** A ROM 0.4 está funcionando; o novo ELM327 já pareou e mostrou dados reais. Fazer observação e testes sem atrapalhar a condução (colaborador acompanhando, carro parado para navegação de menus; se houver trajeto, apenas passageiro opera o app).

## Preparação no PC

1. Validar que novo APK está **somente embutido na ROM candidata** e não necessita `adb install` para a missão; guardar a 0.4 e o original imutáveis.
2. Levar notebook, energia, logs com captura controlada, pendrive aprovado, backup em mídia externa. Conferir SOAT/keys/hashes.
3. Guardar cópia segura dos dados de viagem; nunca `pm clear` ou `wipe data` sem backup e autorização separados.

## Observação de dados de veículo (antes de qualquer flash)

1. Confirmar identidade do novo adaptador no app Ferramentas da NWD (foto/snapshot privado). Registrar protocolo `ATDPN`, estado GOC/RFCOMM/ELM/ECU e bitmasks. Não fotografar/MAC completo no repo.
2. Testar três conexões e uma sessão de estabilidade. Não fixar KWP à força se auto-detecção `A5` já está estável.
3. Capturar `0100/0120/0140` autorizados, e comparar PIDs realmente recebidos com UI; separar ausentes, timeout e não decodificados.
4. Conferir velocidade CAN × OBD e temperatura motor no painel, mantendo tolerâncias medidas; fotografar OBD e 'Minha viagem' com rótulos de origem e idade.
5. Desligar/ligar ACC sem mexer em instalação, verificar marcação de ignição confiável e fechamento de viagem; registrar logs antes/depois. Não confiar em AVD para prova de `mcu_state` real.
6. Abrir Info Car original OEM e observar Trip A/B ao mesmo tempo que o bridge passivo tenta receber; documentar quadros, sem enviar `0x8F` nem mudar CAN.
7. Validar áudio AA→FM→BT→FM→AA com volume baixo e referência A/B; proteger telefone/chamada e prioridade de ré. Não enviar comandos PT2313/I²C de engenharia durante a sessão.
8. Reproduzir UI noturna/diurna, verificar legibilidade e mapa offline sem interferência no carro.

## Gravação da ROM 0.5 — etapa DIFERENTE e bloqueada

A existência de `2_INSTALAR_rom_0.5.zip` e assinatura correta não basta. Precisa de backup externo verificado, manifestação expressa do usuário, método e ensaio de retorno em bootloop. O sucesso anterior da 0.4 valida um caminho de **instalação com Android funcional**, não resgate universal. Se não houver recuperação comprovada, usar esta visita só para diagnóstico e sair com 0.4 intacta.

## Relatório

`docs/field/ENSAIO_ROM05_YYYYMMDD.md`: foto/hora, versão de firmware real, adaptador e protocolo, bitmap por PID, perdas/latências, ACC/viagem, Raise, áudio, hashes e aprovação individual. Não chamar 'testado' o que não foi observado.
