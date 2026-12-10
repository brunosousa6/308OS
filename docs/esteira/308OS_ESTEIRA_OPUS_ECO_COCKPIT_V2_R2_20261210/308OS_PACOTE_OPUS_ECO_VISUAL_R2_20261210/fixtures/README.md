# Fixtures sintéticas — APENAS TESTE

- `semana_eco_sintetica.csv`: amostras agregadas de dias completos anteriores ao dia atual (D-7 a D-1). Os valores são **inventados exclusivamente para teste de software**.
- `esperado_semana_eco.json`: resultados aritméticos esperados para verificador de pacote e implementação de unit tests.
- Essas fixtures NÃO pertencem à telemetria do Peugeot, não devem ser importadas em `TripRepository` de produção, não são autorização para ECU/OBD e nunca podem aparecer sem banner `SIMULADO`.
- A ausência da linha D-4 representa dia sem viagem; renderizar o dia na série como **lacuna**, não inventar um consumo de 0.
- No app, os agentes devem usar a camada de instrumentação/debug com dados efêmeros e isolados. Não gravar no banco real.
