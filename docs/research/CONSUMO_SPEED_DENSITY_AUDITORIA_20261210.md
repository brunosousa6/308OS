# C05 — Auditoria do consumo estimado (Speed Density) e do perfil do veículo — 2026-12-10

Escopo: código em `main` após `6e18faa`. Nada foi medido no carro nesta sessão. Classificação: **confirmado** (lido no código/documento), **provável**, **não verificado**.

## 1. Perfil do veículo — contradição resolvida

| Fonte | Diz | Classificação |
|---|---|---|
| Documento oficial do proprietário (registrado em 2026-12-04, memória do projeto e `docs/DIRETRIZES_ESTEIRA.md` Complemento 1) | Peugeot 308 Active, fabricado 2014 (Argentina), ano/modelo 2015, EC5 Flex 1587 cm³ | **confirmado** (ano/modelo, cilindrada); motor EC5 = provável |
| Conversas antigas citadas pelo pacote da esteira | "308 2013 1.6 aspirado manual" | superado: anterior ao documento; 1.6 aspirado é coerente com EC5, o ano não |
| `assets/vehicle/peugeot_308_t71_ec5_flex_br_2015.json` | o mesmo do documento | **confirmado** como perfil em uso |

**Decisão:** o perfil continua `peugeot_308_t71_ec5_flex_br_2015`. Nenhum perfil alternativo foi criado. Gate de conformidade: a cilindrada (único número do motor que entra na fórmula) é `oficial` no perfil e confere com 4 × π/4 × 78,5² × 82 mm = 1587,4 cm³.

## 2. Fórmula (confirmado no código)

`SpeedDensity.airGs` (só quando o PID 0110 MAF não responde — e a ECU real **não anuncia** 0110, ver `docs/research/ECU_PIDS_REAIS_20261210.md`):

ṁ_ar [g/s] = MAP[kPa] × V[L] × VE × (rpm/120) × 28,97 / (8,314 × (IAT[°C] + 273,15))

Motor de 4 tempos (rpm/120 ciclos/s), gás ideal; kPa·L = J. Combustível (`TripEstimator.litersPerHour`):

L/h = ṁ_ar / AFR(mistura) / densidade(mistura) × 3600, com AFR e densidade ponderados por massa a partir do % de etanol em volume (`VehicleProfile.fuelAfr/fuelDensity`).

Entradas e premissas:

| Termo | Valor | Origem | Classificação |
|---|---|---|---|
| V | 1,587 L | documento oficial | confirmado |
| VE base | 0,80 | premissa de projeto | **não verificado** |
| Fator VE | 1,0 até haver abastecimentos (limites 0,75–1,25) | calibração por abastecimento (`FuelMeter`) | não calibrado |
| % etanol | PID 52 se lido (a ECU **não anuncia** 0152) → senão Ajustes → padrão E30 (`fuel.preset.gasoline_pct`) | premissa do usuário | provável |
| AFR gasolina A / etanol | 14,7 / 9,0 | literatura | provável |
| Densidade gasolina A / etanol | 740 / perfil | faixa típica | não verificado |

## 3. Sanidade com a foto de 10/12 (08:39)

Marcha lenta: 721 rpm, MAP 34 kPa, ar 58 °C, VE 0,80 → ṁ ≈ 2,7 g/s → ≈ 1,0 L/h com E30. Ordem de grandeza plausível para 1,6 L aspirado em marcha lenta (**provável**, sem medição de referência).

Viagem exibida: 11,8 km, 35 min, 1,99 L → 5,9 km/L, 3,4 L/h médio. **Não é medição.** É compatível tanto com trânsito urbano pesado/muito tempo em marcha lenta quanto com superestimação de ar. Fontes de erro conhecidas, sem medição para separar:

- VE fixa 0,80: em marcha lenta e carga baixa a VE real de motor aspirado costuma ser menor (gás residual, cruzamento de válvulas) → tende a **superestimar** o ar em baixa carga (não verificado no EC5).
- IAT aquecido (58 °C com o carro parado) entra como temperatura de carga → tende a **subestimar** o ar; os dois efeitos não se cancelam de forma garantida.
- % de etanol desconhecido: E30 × E100 muda o volume de combustível em ~40 %; E30 × E27 em ~1 %.
- Corte de injeção é heurística (`FuelCutoff`, premissa).

Incerteza honesta da média sem calibração: **dezenas de por cento**. A cobertura (% da distância com vazão) é qualidade de amostragem, **não** precisão.

## 4. Rotulagem (confirmado no código)

- `MyTrip.FuelBasis.MEASURED` só existe com litros do computador original (Raise); OBD é sempre `ESTIMATED` (`TripPresenter.fuelBasisLabel`, `quality`): "estimada · completa" nunca vira "medida".
- Cartões: origem "Estimado" + sufixo "~" (`TripPresenter`), consistente com a foto.
- Defeito de rótulo encontrado e corrigido nesta sessão: a idade ("vencido há 499126 h") — C02, commit `6e18faa`.
- Comentários antigos dizem "premissa de gasolina pura" (`BoardModel.setFuelEthanolPct`, `TripEstimator`), mas o padrão efetivo é E30 via `BoardFeed.applyEngine`. Só documentação; o cálculo usa E30.

## 5. O que fecha a incerteza (campo, não offline)

1. Dois abastecimentos de tanque cheio com litros da bomba e hodômetro → `FuelMeter` calibra o fator de VE (já implementado; aplicado só dentro de 0,75–1,25).
2. Comparar com Trip A/B do painel quando houver quadro Raise real (C07).
3. Informar em Ajustes o combustível realmente no tanque.

**Gate G05:** PASSOU_OFFLINE para "origem estimada, cobertura distinta de precisão, perfil conciliado". **Não** autoriza promover o consumo a medido nem afirmar precisão.
