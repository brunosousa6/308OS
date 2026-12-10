# Check-list de aceite — V6 (preencher pelo coordenador)

## Identidade e integridade
- [ ] HEAD inicial/final documentado; rebase/delta reconciliado
- [ ] `git status` sem alterações desconhecidas do usuário
- [ ] `CLAUDE.md`, `SESSION_HANDOFF.md`, skills internas consultados
- [ ] Nenhuma chave/APK/log privado entrou no Git
- [ ] `NwdTxGuard` segue exclusivamente callbacks de leitura
- [ ] ADR-018 continua proposta, sem tx5
- [ ] `SteeringKeyMap` desativado até captura física validada
- [ ] API 25 e ARMv7 confirmados
- [ ] Dados de simulação sempre identificados

## Correções offline
- [ ] Caso OBD `ATDPN=A0 -> DATA -> A5` coberto
- [ ] Sem nova requisição ELM antes do `>` válido
- [ ] GOC, chamada, single-flight e NO DATA cobertos
- [ ] Cache CarInfo não renova idade erradamente
- [ ] Trip A/B sem sentinelas e sem unidade falsa
- [ ] Som DSP/AA/NWD não confundido por fonte
- [ ] Sem ajuste EQ hardware sem referência salva
- [ ] Coluna AA e Split têm proveniência por métrica
- [ ] Visual 1024×600 com fonte 1,2 validado no AVD
- [ ] Snapshot WAL e restauração validados em laboratório; campo ainda bloqueado

## Gates
- [ ] Testes Python com log e exit code
- [ ] Testes PS7 com log e exit code
- [ ] JVM Eval + Launcher; AA/DSP; lint e assemble
- [ ] Instrumentação AVD API25 com serial verificado (nunca carro)
- [ ] Revisão A6 em diff final e negativos
- [ ] Nova versão se código alterado
- [ ] Certificado local igual ao original da instalação; APK CI nunca usado para HOME
- [ ] CI verde do SHA final (URL)
- [ ] `STATE_MATRIX`, STATUS, HANDOFF, CHANGELOG atualizados
- [ ] relatório V6 e gates JSON refletem realmente os fatos

## Campo
- [ ] Nenhuma instalação física alegada sem logs reais
- [ ] OBD só aprovado após 3 sessões elegíveis e metas
- [ ] Volante só homologado com captura física e sem duplicação
- [ ] Ré, chamada, rádio, BT, AA e DSP testados no carro
- [ ] Snapshot SIGSTOP / update HOME continuam sem autorização automática
