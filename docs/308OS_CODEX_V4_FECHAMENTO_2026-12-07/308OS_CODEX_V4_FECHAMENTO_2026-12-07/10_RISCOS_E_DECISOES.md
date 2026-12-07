# Riscos tecnicos e limites de conclusao

| Prioridade | Risco | Causa / evidencia | Mitigacao antes de liberar |
|---|---|---|---|
| P0 | Perda do historico na primeira atualizacao | vc27 nao gera `trip_*`; copia DB+WAL com escritor pode nao ser atomica | ensaio de snapshot + criterios negativos + comprovacao/copia fora do carro; se inconclusivo nao instalar |
| P0 | Assinatura diferente | APK GitHub Actions usa chave diferente da chave local vc27 | comparar certificado e hash reais; usar apenas launcher do PC com mesmo assinante |
| P0 | Som indevido durante re/chamada | motor AA e Shell em processos distintos, corridas de evento | cobertura JVM ja existe; teste emulador e depois fisico parado; nunca afirmar audio provado apenas por PCM mock |
| P1 | Layout ilegivel 1024x600 | V3 mudou navegacao/coluna/ajustes, 0/20 capturas | 20 cenarios com fixtures, escalas 1.0/1.2, tema dia/noite, revisao independente |
| P1 | Distancia inflada por velocidade cacheada | NWD pode republicar dados, velocidade constante sem nova evidencia vence 3 s | testes cenarios E11 e 92.1x68, fallback OBD valido e classificacao explicita; calibracao em campo |
| P1 | OBD instavel ao receber ligacao HFP | GOC SPP, Bluetooth stack do fabricante | teste de cancelamento/conexao no codigo; tres conexoes reais >=180 s na visita |
| P1 | Compatibilidade vc27/31 | schema aditivo e rollback com metadados legados possivelmente perdidos | teste no AVD, backup validado e descrever degradacao possivel |
| P1 | Documentacao fala em push bloqueado | STATUS/HANDOFF/V3-15 estao defasados | corrigir status corrente preservando entradas historicas; CI/HEAD em links |
| P2 | Framework visual novo adiciona risco | OpenATX instala auxiliar via ADB | usar runner local; piloto opcional apenas em AVD permitido |
| P2 | Testes locais dependem de PS7/LLVM | ambiente local diverge da CI | fix temporario de PATH e usar PS7 funcional; nao falsear resultado de gate local |

## Niveis de comprovacao

- **CODIGO:** mudou e possui teste automatizado.
- **LABORATORIO:** rodou efetivamente no emulador, evidencias reproduziveis.
- **CANDIDATO:** APK local existe, SHA/certificado provados, release documentado.
- **INSTALACAO:** gate de seguranca/backup verificado e autorizacao aplicavel.
- **CAMPO:** ensaio fisico documentado, com medidas e logs de procedencia campo.

Nao elevar status sem evidencia correspondente. `INCONCLUSIVO` vale mais que falso PASS.
