# Modelos de saída e rastreio (copiar para `docs/plans/v6/`)

## A. `V6_RELATORIO_FINAL.md`

```markdown
# V6 — Relatório técnico de fechamento
- Data: AAAA-MM-DD
- Repo/HEAD inicial: ...
- HEAD final e branch: ...
- CI: URL + jobs (resultado efetivamente observado)
- Candidato: versionName/versionCode/ABI/flavor/sha256/signatário
- Operação física na NWD durante esta esteira: NÃO / SIM, se sim com autorização e evidência

| ID | Antes / causa | Patch mínimo | Teste positivo | Teste negativo | Evidência | Status | Risco residual |
|---|---|---|---|---|---|---|---|
| O1 | ... | ... | ... | ... | ... | PASSOU_OFFLINE | campo pendente |

## Evidências de qualidade
Python: ...; PowerShell 7: ...; JVM: ...; lint: ...; AVD: ...
Testes reais no carro: ... (ou NÃO EXECUTADOS)

## Bloqueios remanescentes
- BLOQUEADO_CAMPO: ...
- BLOQUEADO_DECISAO: ...

## O que NÃO foi alegado
Sem validação física no carro, sem comando CAN TX, sem instalação HOME, sem upgrade de ROM.

## Retomada
Próximo passo e permissão requerida: ...
```

## B. Exemplo `V6_GATES.json` (apenas MODELO; preencher com status real)

```json
{
  "schema": "308os-v6-gates/1",
  "base_head": "1b72f5530fc6b9f692daf0fd37cafb4eaaa3601b",
  "final_head": null,
  "run_date": null,
  "actual_ci_url": null,
  "physical_test_performed": false,
  "physical_home_installed": false,
  "can_vehicle_tx_performed": false,
  "items": {
    "B1": {"status": "NAO_INICIADO", "evidence": [], "reviewed_by": null},
    "O1": {"status": "NAO_INICIADO", "evidence": [], "reviewed_by": null},
    "C3": {"status": "BLOQUEADO_DECISAO", "evidence": ["ADR-018 PROPOSTA"], "reviewed_by": null},
    "V1": {"status": "BLOQUEADO_CAMPO", "evidence": ["SteeringKeyMap.disabled()"], "reviewed_by": null}
  }
}
```

**Nunca** mudar `physical_test_performed` para true só por rodar emulador. Os valores do exemplo são placeholders.

## C. Template de matriz para captura de volante

`tempo_wall;tempo_monotonic_ms;code_raw;tipo_java;extra_key_type;phase_inferida;fonte_ativa;tecla_fisica;toque_curto_longo;efeito_nwd_observado;efeito_shell;duplicou;origem;evidencia_privada_sha`

O tipo Java e os códigos são colunas separadas: não converter `Byte:-108` para `Integer:148` sem preservar o valor original como dado bruto; o sentido da tecla precisa de prova física.

## D. Template de comparação Trip

`tempo;status_marcha;odometro_painel_km;tripA_painel;unidade_tripA;tripA_raise_valor;tripA_raise_idade_ms;tripA_raise_grau;mytrip_id;mytrip_distancia_km;mytrip_cobertura_pct;velocidade_fonte;velocidade_idade_ms;observacao`

Antes/depois devem ser comparados na mesma base temporal e mesmo reset de Trip. Fotografias e dados privados ficam FORA do Git.

## E. Formato do handoff obrigatório

- HEAD/branch/working tree.
- O que foi implementado e testado offline; o que tem PNG/AVD.
- CI URL/resultados e candidato local hashes.
- O que depende do carro e a autorização requerida.
- Precauções de GPIO/MCU/CAN, dados e rollback.
- 3 próximos comandos de PC que são realmente seguros; **não** sugerir comandos destrutivos como continuação automática.
