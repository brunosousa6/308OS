# OBD — novo ELM estável, limitações reais da ECU e catálogo de PIDs

## Premissa revisada

A foto do usuário mostra OBD vivo com `ATDPN=A5`, ISO 14230-4 KWP2000 Fast Init, ~721 RPM, temperatura ~97°C, MAP 34 kPa e taxa exibida de 100% **das tentativas contabilizadas**. NÃO redesenhar GOC/Bluetooth sem nova falha reproduzida. Preservar `BluetoothTransport`, `ObdOwnership` fail-closed, estratégias de chamada/ACC e os limites do scheduler, salvo defeito comprovado.

## O que já existe: NÃO refazer

- `ObdGuard.java`: whitelist modo 01, bitmasks `0100`, `0120`, `0140`, `03` leitura; bloqueia escrita e comandos desconhecidos.
- `Obd2Decoder.supported(base,response)`: bitmask da ECU.
- `ObdScheduler`: `FAST` 010C/010D/010B, `MEDIUM` 010F/0104/0111, `SLOW` 0105/0106/0107/010E/0101/0121/0110/012F/0142/0146; extras 0152/015C/011F/0133/0131 só quando declarados. Cadências, timeout, NO DATA e retentativas já existem.
- `ObdPidMetrics`: p50/p90/p99 por comando; `ObdEngineView.validRatePct`: DATA ÷ tentativas dos PIDs realmente testados (exclui descoberta), NÃO representa percentual de cobertura do padrão.
- `Obd2VehicleProvider`: discovery progressiva, `ObdLayers`, telemetria de conexão, per-PID banco de sinais, perfis e reinit por orçamento.

## Ação C03 — matriz de suporte por ECU

Criar `docs/research/ECU_PIDS_REAIS_20261210.md` e o DTO puro `PidCapability` (nome a ajustar conforme arquitetura). Para cada PID documentar:

| Campo | Exemplo | Regra |
|---|---|---|
| `pid` | `0110` | somente PID permitido |
| `name` | `MAF` | nome SAE, não inferir hardware |
| `bitmap` | `NOT_ADVERTISED/ADVERTISED/UNKNOWN` | de `0100/0120/0140` reais, nunca da UI |
| `query` | `DATA/NO_DATA/TIMEOUT/NOT_QUERIED/DECODER_ERROR` | registrar evidência de tentativa |
| `last_valid_at` | monotônico | `-1` se nunca |
| `availability` | `AVAILABLE/UNSUPPORTED_BY_ECU/UNRESPONSIVE/NOT_TESTED/STALE` | não chamar timeout de "ECU não suporta" sem critério |
| `source` | `OBD_MODE01` | outras fontes em canal separado |
| `evidence` | hash de captura sanitizada | dados reais só se logs presentes |

**Consulta permitida já presente:** `0100`, `0120`, `0140`; caminhar 0120/0140 somente se bit da faixa seguinte indicar suporte. Não adicionar 0160 à whitelist sem análise de compatibilidade e necessidade. Testar PIDs de sinal apenas se anunciados (ou status desconhecido com política conservadora já existente). Não alterar automaticamente `ATSP5`; a foto mostra seleção automática bem-sucedida (`A5`), fixar protocolo é experimental e deve continuar desligado.

### Interpretação correta dos ausentes

- `0110` MAF: não anunciado pode significar ECU por estratégia Speed Density; o 308 OS já calcula vazão estimada a partir de MAP/RPM/IAT, **marcar como estimativa**.
- `012F` nível tanque: na ECU pode não existir; procurar apenas leitura nativa passiva Peugeot/RAISE já autorizada. Sem fonte, autonomia permanece `—`.
- `0142` tensão de módulo: pode não ser anunciado, mesmo que o adaptador consiga reportar sua própria tensão via AT (não confundir com tensão ECU/bateria). Não usar `AT RV` como substituto automático sem rótulo diferente.
- `015C` óleo e `0152` etanol: só consultar se bitmask suportar; não falsificar.
- `015E` vazão combustível: existe no padrão, mas atualmente NÃO integra `ObdGuard`/`Obd2Decoder`; não prometer leitura. Uma proposta futura pode estudar suporte com ADR, teste de decoder e whitelist, não habilitar sem prova da ECU.
- `0106/0107` trims: foto apresenta +1,6% curto e +53,1% longo. Conferir bytes `41 06`/`41 07`, sinal, conversão `(A-128)*100/128`, idade e anúncios antes de interpretar defeito mecânico; preservar leitura bruta de forma privada para diagnóstico.

## Critérios de aceite

- Fixtures positivas e negativas de bitmask: range, respostas truncadas, desconhecido, bit de continuação, ECU silenciosa, novo adaptador, stop/restart e suporte que some.
- Ao lado de `100% respostas válidas` mostrar `N válidas / M tentativas`, janela e quantidade de PIDs suportados consultados; zero tentativas = `sem amostra`, não 100%.
- OBD ao vivo e SIMULADO sempre identificados; `NO DATA` não tem impacto indevido na reconnect quando outros PIDs continuam com DATA.
- Um dado não disponível não deve ser estimado *como se fosse sensor*. MAF/consumo estimado tem origem `MAP_SD`/`ESTIMADO` e confiança explicada.
- Sem alteração do protocolo observado `A5` e sem redução de estabilidade, latência ou concorrência; rodar replay e AVD com novo conjunto de dados quando arquivos reais existirem.

## Teste de campo futuro (somente proprietário parado, nunca monitorando durante direção)

1. Comparar sessão antes/depois com MESMO adaptador novo, estado do motor e perfil. Registrar duração do teste, PID DATA/NO DATA por comando, reconexões, pausas por chamada e impacto do Android Auto.
2. Amostragem em condições distintas (marcha lenta, carro parado com motor ligado, após aquecimento, percurso conduzido sem operador de teste na direção). Repetir no mínimo três conexões separadas e ensaio contínuo suficiente para demonstrar ausência de lacunas relevantes.
3. Em caso de falha, capturar `ObdPipeline` (dono → GOC → RFCOMM → ELM → ECU → PIDs → estabilidade). Não reescrever GOC se GOC está OK.
4. Coletar somente `ObdExport` sanitizado; remover identificadores pessoais e não commitar VIN/placa/MAC.

## Referências

- ELM327 protocol #5: https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf
- Referência didática SAE modo01 e bitmasks: https://github.com/lazniak/OBDLink_MX-documentation/blob/main/en/pid-reference.md
- Código 308 OS: `ObdGuard.java`, `ObdScheduler.java`, `Obd2Decoder.java`, `Obd2VehicleProvider.java`, `ObdEngineView.java`.
