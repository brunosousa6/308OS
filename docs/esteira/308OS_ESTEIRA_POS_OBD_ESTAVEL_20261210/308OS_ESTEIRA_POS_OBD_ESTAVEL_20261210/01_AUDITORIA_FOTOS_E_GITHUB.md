# Auditoria: telas reais de 10/12/2026 × `main`

**Fonte primária 1:** 15 fotografias anexadas na conversa, tiradas na central às ~08:37–08:39. **Fonte primária 2:** GitHub `brunosousa6/308OS`, `main` auditada em `c68776cc03866247fd56768775f1b0fba1f539be`. O código local pode estar adiante. Diferenciar observação visual, inferência e prova de código.

## Fotografias e conclusões

| Tema | O que está VISÍVEL | Não concluir só pela foto | Ação |
|---|---|---|---|
| OBD | tela `Motor / Mais`: ELM327 `ao vivo`, protocolo ISO 14230-4 KWP rápido (5), `ATDPN`; 100% respostas válidas acumuladas para os PIDs modo 01 tentados; RPM ~721, MAP 34 kPa, carga 26%, ar 58 °C, arrefecimento 97 °C, borboleta 11% | 100% de todos PIDs, robustez por horas, correção universal de decoders | preservar transporte e fazer diagnóstico por PID |
| PIDs ausentes | MAF PID 10, nível PID 2F, tensão PID 42, óleo PID 5C, etc, como não suportados/sem suporte | ECU defeituosa ou necessidade de protocolo proprietário | bitmasks + logs → estados corretos |
| Combustível | 5,9–6,5 km/L, anotado `Estimado`, com `~`; viagem 11,8 km, 35min, 1,99L e R$11,95 | consumo medido ou cálculo calibrado; 'cobertura completa' = precisão | validar algoritmo Speed Density e semântica dos rótulos |
| Idade impossível | `Estimado · vencido há 499126 h` em painel | relógio da ECU ou Bluetooth errado | bug de bases de tempo no BoardModel/TripEstimator |
| Viagem | `Gravando desde 08:03 — SEM ignição confiável`; 29 viagens, 198,9 km no histórico | viagem encerrada no momento correto, sem duplicatas | testar ACC/tempo parado/retomada, preservar BD |
| Raise/Info Car | `Trip B` e `sem quadro Raise`; campos vazios de média e distância | serviço CAN fisicamente quebrado, porque portas e outros dados CAN existem | investigar exposição de TripInfo e captura passiva 0x33/34/35 |
| Mapa | `Mapa offline não instalado`, instrução para importar arquivo `.map` (aprox. 387 MB ilustrado na UI) | app de mapas em falha | documentar importação externa, não embutir mapão na `/system` |
| Multimídia | Android Auto conectado; fonte Bluetooth NWD com nome de faixa; Audio Studio, controles Hardware PT2313 visíveis | controle físico de cada slider foi comprovado | teste A/B com prova física e regressão chamada/ré/FM |
| Layout | cards densos, textos menores/pálidos, brilho/reflexo e moiré fotografados | problema exclusivo de CSS/layout: reflexo de foto é fator | teste em aparelho real e AVD 1024×600, contraste e toque >=48dp |

**Contradição de veículo:** conversas anteriores registraram 308 2013 1.6 aspirado manual, porém `VehicleProfile.ASSET` e `docs/STATE_MATRIX.md` apresentam `peugeot_308_t71_ec5_flex_br_2015.json` e 2015 EC5 Flex. Não escolher motor/ECU por palpite. Criar gate de conformidade do perfil à identidade real do veículo, sem publicar VIN ou informações pessoais.

## Fatos de código auditados

- ROM 0.4 mínima vc33 foi gravada via recovery e deu boot, mas rollback por Android que não inicializa não é homologado: `docs/firmware/ROM_INSTALL_PROCEDIMENTO_2026-12-09.md` e `docs/recovery/RECOVERY_READINESS.md`.
- vc34 ainda é versão do fonte: `android/version.properties`. Não há `rom/308os-7.1-0.5-integrado.json`, nem manifesto e imagem ROM 0.5 comprovados no Git; `rom/build_05.sh`, `rom/make_recipe_05.py`, `rom/ota/stage_05.py` são ferramentas prontas para executar no PC com arquivos grandes privados.
- CI da HEAD `c68776c` terminou **failure**: https://github.com/brunosousa6/308OS/actions/runs/48529233079. O teste `tests/test_rom05_readonly.py` referencia `vehicle/CanProfile.java` que não existe no Git; verificar LOG integral antes de atribuir todas as falhas a isso.
- `ObdGuard` permite por whitelist `0100`, `0120`, `0140`, PIDs de leitura suportados e modo 03; há modo 09 experimental separado. **Não ampliar ou executar comandos proprietários por conta própria.**
- `ObdScheduler` já implementa consulta rápida, média e lenta, descoberta e supressão de PIDs repetidamente silenciosos; `Obd2Decoder.supported()` interpreta bitmaps. Melhorar sem refazer.
- `BoardModel.airGs` faz estimativa por MAP/RPM/IAT (SpeedDensity) quando MAF está ausente; `TripEstimator` converte ar em estimativa de combustível usando AFR/densidade do perfil. Dados derivados não se tornam medidos pelo aumento da cobertura.
- `NwdTripStore` guarda quadros 0x33,0x34,0x35, distingue monotônico/restaurado; `RaiseObservation` é passivo. Trip A/B ainda sem dados reais na foto.
- Em `TripEstimator.feed` o relógio usado é monotônico; `BoardModel.localReading()` recebe `nowMs` civil e subtrai `lastSpeedMs` monotônico. **Defeito de relógio reproduzível em tese e consistente com 499126h**; escrever teste antes de patch.
- `NWD_AUDIO_KEYS_CONTRACT.md` mapeia volume, mute, ACC, ré, volante e fonte NWD. `ACTION_KEY_VALUE` com extra ausente pode significar POWER; não enviar broadcast de tecla. `mcu_system_volume` é observável, mas setVolume na NWD pode escrever MCU.

## Links para o Claude

- Código base e testes: https://github.com/brunosousa6/308OS/tree/main/android/app/src
- OBD: https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/Obd2VehicleProvider.java
- Scheduler: https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/ObdScheduler.java
- Model/tempo: https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/BoardModel.java
- NWD: https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_AUDIO_KEYS_CONTRACT.md
- ROM: https://github.com/brunosousa6/308OS/blob/main/rom/make_recipe_05.py
