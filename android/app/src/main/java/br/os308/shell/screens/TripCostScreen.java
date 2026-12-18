package br.os308.shell.screens;

/**
 * "Viagens e Custos" deixou de ser tela própria (C34): ela e a antiga "Minhas viagens" mostravam quase o mesmo e viraram
 * UMA tela, "Viagens" ({@link HistoryScreen}), com as páginas Viagem atual | Lista | Resumo | Gráficos. Esta classe só guarda
 * a rota antiga, para que atalhos, a Home e perfis gravados que ainda abrem {@value #ROUTE} continuem valendo: a MainActivity
 * redireciona a rota para {@link #TARGET_SCREEN} (veja {@link HistoryScreen#routeScreen}).
 *
 * <p>Onde ficou cada informação da tela antiga: filtro Hoje|7|30|Tudo, cartões, diário de abastecimentos (C24), notas do
 * período e KPIs dos 7 dias na página Resumo; o diário de 7 barras e os 6 gráficos na página Gráficos (toque numa barra mostra
 * dia, km, km/L e custo; deslizar muda o período); a lista ordenável e o detalhe com exclusão na página Lista; o CSV do
 * período no botão "Exportar CSV" das páginas Resumo e Gráficos.
 */
public final class TripCostScreen {
    /** Rota antiga da tela "Viagens e Custos". */
    public static final String ROUTE = "tripcost";
    /** Tela que atende a rota antiga: a tela única Viagens (rota {@code "history"}). */
    public static final String TARGET_SCREEN = "history";

    private TripCostScreen() { }
}
