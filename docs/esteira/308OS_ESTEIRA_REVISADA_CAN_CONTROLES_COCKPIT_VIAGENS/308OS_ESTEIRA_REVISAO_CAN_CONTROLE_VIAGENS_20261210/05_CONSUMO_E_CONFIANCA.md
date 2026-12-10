# Frente FUEL-QA — consumo confiável e comparação com computador original

## Estado que não devemos apagar

- OBD MAF 0110 não anunciado; app já estima fluxo de ar por **Speed Density** (`SpeedDensity.airGs`) a partir de MAP, RPM e IAT; usa cilindrada EC5 1,587 L, VE base 0,80 (premissa não calibrada), AFR e densidade do combustível baseado em E30 por padrão (`CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md`).
- Fotos de 10/12 mostram ~5,9–6,5 km/L, **estimado**. A cobertura `100%` mede disponibilidade de amostras, não erro absoluto do estimador; incerteza pode ser dezenas de porcento sem calibração.
- A ROM 0.5 já corrige a mistura de relógio civil com monotônico, `vencido há 499126 h`, e viagens com saltos no horário. Reavaliar em campo, não refazer sem evidência.
- Raise 0x34 e 0x35 têm consumo médio e distância correlacionados com painel (amostras reais em 06/12): números em L/100km *10 como bruto, conversão km/L = 1000/bruto validada para Trip A/B (não presumir mesmo para instantâneo 0x33).

## Sequência de melhoria

1. **Continuar OBD estável**: não modificar GOC/ELM sem regressão medida; registrar qualidade de resposta por PID e duração da sessão.
2. **Tempo/viagem**: preservar a lógica monotônica para integração e relógio civil somente para datas apresentadas; testar desligamento da ACC, reboots, perda de sinal, viagem órfã e hora ajustada por GPS. `TripRecorder` precisa evitar viagens duplicadas se app reiniciar.
3. **Raise média como referência**: após consulta 0x8F supervisionada, comparar `Trip A/B OEM` com `Trip 308OS estimado`, rotular cada origem e permitir mostrar lado a lado; nunca preencher lacuna de OEM com valor OBD sem rótulo.
4. **Calibração tanque cheio a tanque cheio**: registrar litros da bomba, hodômetro, combustível declarado e cobertura. `FuelMeter` pode calibrar fator VE dentro dos limites somente com evidência e >=100km/condições do perfil; registrar regressões e incerteza.
5. **Mistura**: se não houver leitura direta da ECU, atualizar o estimador pela proporção de abastecimentos, com base real de volume e estado explicitamente inferido. Não permitir que a incerteza de etanol desapareça da etiqueta "estimado".
6. **UX**: exibir `Consumo OEM` (quando presente), `Consumo calculado`, `Precisão não validada`, `Origem do combustível`, `Último dado` e estado stale. O trip diário/histórico mantém dados íntegros.

## Casos de teste representativos

- E30 vs E100 sem PID 52 (estimativas diferentes, nunca `medido`); sensor MAF null vs MAF stale; MAP/RPM/IAT expirados; falha de OBD; perda de hora; motor em marcha lenta (mostrar L/h em vez de ∞ km/L); cut-off com injeção cortada só quando prova suficiente; tanque nível ausente deve produzir autonomia estimada `—`, não 0.
- Confirmar que novas funções não apaguem `29 viagens / 198,9 km` observadas na tela de campo; schema e backup preservados.
- Indicadores de qualidade por sinal: amplitude e idade, não porcentagem global enganosa de "100%" quando só alguns PIDs respondem.
