# R10 — Plano de ensaios práticos CAN/OBD2 (2026-12-10)

Origem: receita `docs/esteira/308OS_RECEITA_IMPLEMENTACAO_CAN_OBD2_20261210.md`, seção 11 (R10). Plano só para execução em campo. Nada aqui foi executado. Nenhum ensaio é `CAMPO` até ser feito com o carro e o adaptador atual.

Regra: testes de bancada ou emulador não equivalem a `CAMPO`. Sem carro disponível, o trabalho offline segue e os ensaios ficam em fila.

Regra de base: o adaptador novo e estável deve ser medido de novo. Não extrapolar do clone antigo (em 06/12: 44% de respostas `DATA` e longas lacunas).

## Ensaios

| Ensaio | Pré-condição | Ação | Medir | Classificação do resultado |
|---|---|---|---|---|
| E01 — baseline ELM | Adaptador atual; carro parado; usuário no carro | Coletar sessão com ATAT0, sem mexer no protocolo | DATA%, p90, reinit, SEARCHING, gaps RPM/MAP | CAMPO, se o log for identificado |
| E02 — timing | R3 compilado e flag `obd_adaptive_timing_trial` ligada deliberadamente | Repetir a sessão com ATAT1 | As mesmas métricas de E01, mesma conexão e mesmo telefone | CAMPO; sem declarar vencedor com uma execução. **Exige decisão do proprietário.** |
| E03 — LOW_LOAD | NWD CAN emitindo velocidade fresca | Testar ON e OFF, sem simulado | nº de 010D poupadas; RPM/MAP válidos | CAMPO; reverter se houver regressão. **Exige decisão do proprietário.** |
| E04 — Raise sem emissão ativa | NWD com log habilitado pelo proprietário; processo iniciado corretamente | Capturar 10 min com e sem abrir o Info Car original | quadros 0x33/0x34/0x35, desconhecidos, janela de chegada | CAMPO passivo |
| E05 — nível do tanque | Interface CAN bruta compatível em listen-only, instalada por pessoa competente | Comparar a captura com o painel e um abastecimento conhecido | 0x612, 0x161, outros candidatos | CAMPO, após correlação repetida |
| E06 — identidade da ECU | Ferramenta de diagnóstico adequada | Ler identificação do módulo e versão, sem modificar configuração | código da ECU, SW, transporte | CAMPO informativo |
| E07 — etanol | ECU e transporte validados; piloto de leitura autorizado | Observar o parâmetro proprietário após abastecimentos conhecidos | resposta, escala, estabilidade, origem na ECU | CAMPO, após validação |
| E08 — regressão | Central disponível, sem novo flash | Navegar Home, Motor, Viagens; usar chamadas e AA | fps, toque, fontes, áudio, SPP, energia | CAMPO |

Notas por ensaio:
- E01 e E02 usam o mesmo critério de métricas. Comparar só com mesma conexão e mesmo telefone.
- E03: a forma de ativar o perfil LOW_LOAD não tem UI. Não está verificado, pelo material local, como ele é selecionado em produção. Definir com o arquiteto antes do ensaio.
- E04: a captura passiva não envia comando ao barramento. Iniciar o processo só com a ação do proprietário.
- E05 e E07: não iniciar sem a interface e a validação de R9 (barramento efetivo, ECU e transporte). R9 lista os pré-requisitos.
- E06: só leitura de identificação. Nenhuma escrita, nenhuma alteração de configuração.

## Ferramentas existentes por ensaio

| Ferramenta | Uso | Ensaios |
|---|---|---|
| `tools/field_timeline.py` | linha do tempo de sessão de campo | E01, E02, E03, E08 |
| `tools/obd_goals.py` | cálculo dos indicadores OBD | E01, E02, E03 |
| `toolkit/raisecorr.py` (`raise-correlate`) | correlação de quadros Raise 0x33/0x34/0x35 com anotações do painel | E04 |
| `python -m toolkit raise-unknown` (novo) | agrupa, conta e correlaciona quadros Raise FD de tipo desconhecido, sem atribuir significado; saída em `diagnostics/raise_unknown/<nome>` (ignorada pelo Git) | E04 |

Argumentos de entrada de `field_timeline.py`, `obd_goals.py` e `raise-unknown` não foram conferidos neste plano. Conferir com `--help` antes de rodar.

Apoio do app (já existente): `ObdExport`, `CanLatencyProbe`, `ObdRequestLog`.

## Recursos novos do app para os ensaios

- **Taxa 60 s / 5 min** na tela OBD (`ObdScreen`): janelas deslizantes "Últimos 60 s" e janela de 5 min. Usar nos indicadores de E01 e E02. Os valores são do app; conferir com os logs antes de concluir.
- **Toggle "Tempo adaptativo do ELM (experimental)"** em Configurações (chave `obd_adaptive_timing_trial`, **desligado por padrão**). Liga o ATAT1 só no caminho experimental de R3. Usar apenas em E02, e só com decisão do proprietário. Ao terminar, desligar.
- **LOW_LOAD** (`can_010d_reduced`): **sem UI**. Só existe no código (`ObdScheduler`). Ver nota de E03.

## Indicadores mínimos do relatório comparativo

- `DATA válido / tentativas` por PID e agregado (últimos 60 s, janela 5 min, sessão total).
- `NO DATA`, `TIMEOUT`, `DECODER_ERROR`, `ADAPTER_ERROR` e `UNABLE TO CONNECT`, cada um separado.
- P50/P90/P99 de latência por PID; tempo até o primeiro `DATA`; maior gap sem RPM, MAP e IAT.
- Percentual de tempo com velocidade CAN `VALID` e quanto 010D foi realmente poupado.
- OBD e Raise com fontes e unidades explicadas, inclusive sentinelas e tempo de atualização.
- `ATDPN` por conexão e se `ATSPn` teve fallback.
- CPU e memória quando capturar os dois transportes. Evitar polling pesado novo ou log de produção contínuo.
- Validação humana de tanque e mistura só com referências reais, nunca deduzida de valores da UI.

**Critério de evolução:** estabelecer o baseline do adaptador novo **antes** de escolher um limiar de aprovação. Sem baseline confiável, não usar meta de "95%" e não afirmar ganho de ATAT1.

## Decisões pendentes do proprietário

- E02 (ligar ATAT1 em campo): decisão do proprietário.
- E03 (LOW_LOAD ON/OFF em campo): decisão do proprietário.
- E05 e E07 (interface CAN bruta; piloto de leitura proprietário): decisão do proprietário, além dos pré-requisitos de R9.
- Confirmar o dia e a janela para E01 e E04, com carro parado e com o adaptador atual.
