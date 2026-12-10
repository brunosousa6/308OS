# AGENTE H — Fixtures de demonstração e capturas verificáveis

- **Modelo:** Claude **Sonnet**, esforço **BAIXO** (MÉDIO só se instrumentação AndroidTest exigir correção substancial).
- **Base Git:** `028eeab548e25737bcb5ff691a912f79da38a029` + SHA integrado depois de D, entregue por Opus.
- **Onda:** 4 em paralelo com E, com arquivos separados.
- **Ownership:** `android/app/src/androidTest/` **arquivos novos ou harness existentes exclusivos de teste**, `fixtures/` locais de teste, scripts de captura/teste. Não alterar `MyTripService` de produção, SQLite real, `MainActivity`, `HomeScreen` nem dados privados.

## Obrigatório

- Construir deterministamente viagens sintéticas da semana, estado corrente com km/L, km, duração, litros, preço e custo, e quatro estados ECO. Trazer também estado vazio/sem referência/marcha lenta/dado stale.
- Garantir rótulo visível **SIMULADO**; dados não vão ao banco real, não disparam RPM/ACC real, não gravam fillups/credenciais.
- Executar **APK Android** no emulador API25 1024×600 e capturar screenshots `09_TESTES_GATES_EVIDENCIAS.md` (lado a lado, gráficos, Viagens, Carro, Motor, Mídia, Ajustes, Home preenchida). Usar harness existente se viável (`Visual25Instrumentation`/`VisualTripFixture`) antes de criar outros.
- Testar retorno a modo real e fim da fixture sem efeito residual; registrar SHA do APK eval testado, comando e diretório fora do Git.
- Gerar documentação de reprodução em 5–10 comandos no Windows do projeto e comparação objetiva com layout Clássico.

## Falhas explícitas

Se o APK não pôde ser executado, não afirmar `PASSOU_AVD` nem inventar PNGs; reportar causa e montar teste mínimo reproduzível. Sem commit/push.
