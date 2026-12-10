# Contratos R2 — onda 0 (Opus, 2026-12-10)

Base: `028eeab` · branch `work/308os-eco-cockpit-r2`. Spec: `docs/esteira/308OS_ESTEIRA_OPUS_ECO_COCKPIT_V2_R2_20261210/.../02_PRODUTO_DADOS_ANALYTICS_E_ECO.md`.
Classes puras (sem Android), pacote `br.os308.shell.vehicle`. Não alterar `MyTrip`, `TripDbSchema`, `TripStats`.

## EcoPolicy (A) — limiares versionados, decisões de UX (não fatos da ECU)
```java
public final class EcoPolicy {
    public static final int VERSION = 1;
    public static final EcoPolicy DEFAULT;               // valores abaixo
    public final double minTripFuelKm = 2.0, minCoverage = 0.70;
    public final int minBaselineTrips = 3, minBaselineDays = 2; public final double minBaselineKm = 30.0;
    public final double minCurrentKm = 3.0; public final long minCurrentEngineMs = 5 * 60_000L; public final double minCurrentCoverage = 0.70;
    public final double idleKm = 0.05;
    public final double enterPct = 5.0, exitPct = 3.0;   // histerese de exibição
    public final int stableSamples = 2; public final long minDisplayIntervalMs = 20_000L;
    public boolean eligibleForBaseline(MyTrip t, List<CalibrationLedger.Entry> ledger);   // !simulated, fechada, finitos, fuelKm>=2, cobertura>=0,70, origem conhecida
}
```

## DailyEconomy (A)
```java
public final class DailyEconomy {
    public static final class Day {            // 7 itens, D-6..D (hoje), dia LOCAL do início da viagem fechada
        long dayStartMs; int trips; double km /*Σ fuelKm válidos*/; double liters /*Σ fuelL válidos, inclui marcha lenta*/;
        Double l100 /*null sem km coberto*/; Double kmPerL; Double costKnownBrl /*null sem preço*/; boolean costPartial; int tripsWithoutPrice;
        double coverage; TripStats.Confidence confidence; String sourceLabel; boolean today /*PARCIAL*/;
    }
    public static final class Baseline {       // 7 dias locais COMPLETOS anteriores a hoje (meia-noite D-7 .. meia-noite D)
        boolean valid; String reason /*pt-BR quando inválida*/; Double l100; Double kmPerL; int trips; int days; double km; double liters;
        int excluded; String sourceLabel; long fromMs, toMs; int policyVersion;
    }
    public final List<Day> days; public final Baseline baseline; public final int excludedTrips;
    public static DailyEconomy build(List<MyTrip> closed, long nowMs, TimeZone tz, List<CalibrationLedger.Entry> ledger, EcoPolicy p);
}
```
Regras: `L/100 = 100·ΣL/Σkm`, `km/L = Σkm/ΣL` (nunca média de médias). Dias por `Calendar` no fuso (DST), nunca `n·86.400.000`. Simulado nunca entra.

## EcoScore (A)
```java
public final class EcoScore {
    public enum State { ECO_PLUS, NORMAL, ALTO_CONSUMO, SEM_REFERENCIA, AGUARDANDO_DADOS, AGUARDANDO_DISTANCIA }
    public static final class Result { State state; Double deltaPct; String reason /*pt-BR*/; Double referenceL100; TripStats.Confidence confidence; long displayAgeMs; }
    public static Result evaluate(TripStats.Current cur, long engineMs, double coverage, DailyEconomy.Baseline b, EcoPolicy p);
    /** Histerese de exibição (entra ±5 %, sai ±3 %, 2 amostras estáveis, no máximo 1 troca a cada 20 s). */
    public static final class Display { public Result update(Result raw, long monoMs); }
}
```
Fixture `fixtures/semana_eco_sintetica.csv`: base 10,0583 L/100 km; 9,50 ⇒ ECO_PLUS (−5,55 %), 10,40 ⇒ NORMAL, 11,10 ⇒ ALTO_CONSUMO.

## Apresentação (C) — `screens/DailyConsumptionModel` + `screens/DailyConsumptionChart`
Entrada `DailyEconomy` + unidade (`L100`|`KMPL`). 7 barras, `NaN` = lacuna (nunca 0), linha de referência só com `baseline.valid`, legenda "menor L/100 km é melhor" / "maior km/L é melhor", seleção mostra km, L, viagens, cobertura, origem, custo. Sem alocação em `onDraw`.

## Folha ECO (D) — `widget/EcoLeafView`
Recebe só `EcoScore.Result` (estado + texto + número + origem). Cor nunca é o único indicador. Sem som/vibração/alerta.
