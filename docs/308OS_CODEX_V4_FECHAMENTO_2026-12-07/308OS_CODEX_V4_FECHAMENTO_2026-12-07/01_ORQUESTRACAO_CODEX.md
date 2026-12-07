# Regras mestras de execucao para Codex

## Papel e governanca

- Codex principal = **arquiteto, coordenador, integrador e responsavel pelo fechamento**. Nao repita o trabalho da V3 que ja passou; trabalho novo somente para lacunas objetivas. A V3 ja implementou a interface e os reparos de CAN, AA/EQ e viagem.
- **No maximo 3 subagentes simultaneos**, todos com entregavel pequeno, propriedade de arquivos e aceite de teste. Nao duplicar escopo. Se a instancia do Codex nao suportar subagentes, executar os mesmos contratos sequencialmente e registrar `agentes indisponiveis`.
- Cada agente recebe somente objetivo, arquivos, invariantes, contexto minimo, testes e formato de resposta. Codigo compartilhado por duas frentes so passa pela integracao do principal.
- O principal faz git, versao, build completo, revisao e integracao. Agentes nao fazem `git add -A`, push nem alteram o assinante do APK.
- **Modelos/esforco:** simples = modelo economico/esforco LOW; Java/SQLite/fixtures = MEDIUM; backup dificil e revisao final = HIGH apenas se necessario; confirmar a selecao realmente aceita pelo Codex. Nao pressupor que uma denominacao de modelo esteja disponivel. Registrar configurado x observado; nao afirmar gasto de tokens sem medicao.
- Nao mexer em credenciais, configuracoes globais, assinaturas nem hooks sem autorizacao.

## Invariantes do projeto

1. Fase offline: **sem contato com a central**. ADB de laboratorio somente em AVD inequivocamente identificado como emulador QEMU API25/1024x600/160 dpi, serial explicito e wrappers aprovados. Nao instalar OpenATX/auxiliares na central.
2. NUNCA flash, erase, format, dd escrita, remount, MCU update, adb root na central, CAN TX, 0x8F/trio ativo, UART direta, tunel para ECU, root shell arbitrario ou bypass de `Adb308.psm1`.
3. NWD/ECU/volante so leitura/passivo. `NwdTxGuard` permanece intacto. `ADR-018` proposta, sem autorizacao para ensaio de TX.
4. Todo dado sintetico e rotulado `SIMULADO` e so pode entrar na variante Eval e instrumentos de teste, sem contaminar producao nem historico de cliente.
5. Nao sobrescrever tema, atalhos, perfil de AA, base SQLite, historico nem preferencias salvas. Alteracoes em chaves de preferencia precisam de teste de compatibilidade.
6. `trip_backup=ok` sem arquivo validado no PC nao libera instalacao. Em vc27 `PREPARE_UPDATE` nao gera `trip_*`. Nao promover atalho ou piloto legada como prova sem ensaio negativo.
7. Nao afirmar estabilidade de AA, audio, OBD ou velocidade CAN sem teste fisico; nao usar dado replay como `campo`.
8. Escrever logs detalhados em `diagnostics/` (fora do Git) e expor ao usuario resumo curto com links locais; redigir IDs, VIN, coordenadas e dados pessoais.

## Ondas, dependencias e concorrencia

**Onda 0 - levantamento e baseline (principal + A0)**
- V4-00: inventario; preservar arquivos locais e comparar com HEAD. Confirmar CI verde 6817078, assinante/versao local e runner API25 disponivel. V4-01: corrigir textos de estado erroneos, mas deixar changelog final para apos testes.

**Onda 1 - 3 frentes realmente paralelas**
- Agente A1 -> V4-02: fixtures de viagens/historico/qualidade (sem alterar AA).
- Agente A2 -> V4-03: fixtures Surface AA/CHAMADA/RE/Raise/som (sem modificar repositorio de viagens).
- Agente A4 -> V4-06: experimento de backup legado somente em emulador e PC (sem arquivos UI).

**Onda 2 - integrar instrumentos e aplicar evidencias**
- Principal integra A1/A2, entrega a A3 -> V4-04/05: executar UI-01...UI-20 e corrigir apenas problemas observados. A4 -> V4-07: gate de backup e procedimento. A5 -> V4-08/09: regressao CAN/OBD/MyTrip/AA/EQ baseada nas novas fixtures. Ate 3 agentes.

**Onda 3 - gates e auditoria**
- Principal/ A0 -> V4-10: testes JVM Python PowerShell lint + apk; aplicar novas falhas de codigo, nao usar rerun para esconder flake.
- A6 -> V4-11: revisao **independente de quem implementou**, de codigo, backup e imagens. Se houver criticos/importantes, voltar a agente dono e repetir gates.

**Onda 4 - congelar e entregar**
- Principal/A7 -> V4-12: candidato local, assinatura, hash, commit de origem, testado; se codigo de producao mudou depois da vc30, usar novo versionCode **31 ou proximo livre**, versionName coerente. Preservar candidato vc30 anterior.
- A7 -> V4-13: roteiro de campo com checks de nao instalacao ate backup validado. Principal -> V4-14: STATUS/HANDOFF/STATE_MATRIX/CHANGELOG e push para remoto correto.

**Reavaliacao obrigatoria:** em cada onda, confira se novo commit local ou no GitHub ja resolveu o item; marque 'resolvido previamente' com caminho e teste em vez de recriar.

## Fechamento e gate de qualidade

Critico falhou ou dado ausente => item `BLOQUEADO`/`INCONCLUSIVO`, nunca aprovado. A entrega pode estar `offline concluida / instalacao bloqueada`; conclusao da etapa offline nao depende de instalar algo. Apenas usuario decide se, quando e como inicia visita na central.
