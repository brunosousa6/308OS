package br.os308.shell.vehicle.command;

/** Identificadores fechados do catálogo. Entradas *_IDEA são só intenção de pesquisa: sem payload e sem caminho de execução. */
public enum CommandId {
    RAISE_TRIP_INSTANT_QUERY, RAISE_TRIP_A_QUERY, RAISE_TRIP_B_QUERY,
    BSI_DOOR_LOCK_IDEA, COURTESY_LIGHTING_IDEA, BSI_COMFORT_SETTINGS_IDEA,
    TRIP_A_RESET;

    /** A consulta Raise correspondente, ou null para as ideias. */
    public RaiseTripQuery raiseQuery() {
        switch (this) {
            case RAISE_TRIP_INSTANT_QUERY: return RaiseTripQuery.TRIP_INSTANT;
            case RAISE_TRIP_A_QUERY: return RaiseTripQuery.TRIP_A;
            case RAISE_TRIP_B_QUERY: return RaiseTripQuery.TRIP_B;
            default: return null;
        }
    }
}
