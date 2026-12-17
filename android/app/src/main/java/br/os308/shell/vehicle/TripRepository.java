package br.os308.shell.vehicle;

import java.util.List;

/**
 * Armazenamento das viagens ("Minha viagem"). A lógica (gravador, resumos, CSV, migração) só conhece esta interface:
 * {@link MemoryTripRepository} nos testes JVM e {@link SqliteTripRepository} no aparelho.
 */
public interface TripRepository {
    /** Confirmação de escrita assíncrona (pode vir em outra thread). */
    interface Done { void done(boolean ok); }

    /** Grava (insere ou atualiza) a viagem e acrescenta os trechos, atomicamente, NA thread do chamador. @return true só se gravou. */
    boolean commit(MyTrip trip, List<TripSegment> newSegments);

    /** Como {@link #commit}, mas em thread de fundo quando o repositório for assíncrono; {@code cb} recebe o resultado REAL. */
    void commitAsync(MyTrip trip, List<TripSegment> newSegments, Done cb);

    /** false depois de uma escrita que falhou (armazenamento indisponível): a UI avisa que o histórico não é persistente. */
    boolean healthy();

    /**
     * Motivo da última falha de LEITURA/abertura (null = a última leitura funcionou). Permite à UI distinguir "histórico vazio"
     * de "histórico ilegível" (P2-10): uma lista vazia com {@code readError() != null} NÃO é "nenhuma viagem".
     */
    String readError();

    /** Motivo da última falha de ESCRITA/migração (null = nenhuma). Uma escrita que falhou nunca é "salva". */
    String writeError();

    /** Apaga a viagem e seus trechos. */
    void delete(String id);

    void deleteAll();

    /**
     * Apaga as viagens FECHADAS cujos ids estão em {@code ids} (com os trechos), numa transação só: falha no meio NÃO apaga
     * pela metade. Viagem aberta/em andamento nunca é apagada (filtro {@code closed=1}). Executa NA thread do chamador
     * (a tela chama de thread de fundo). O que mostrar ANTES de confirmar vem de {@link TripPurge#select}.
     * @return resultado REAL: quantas saíram de fato e o erro, se houve (null = sem erro).
     */
    TripPurge.Result deleteClosed(List<String> ids);

    boolean exists(String id);

    /** Viagens fechadas e reais (simuladas ficam fora), da mais recente para a mais antiga. */
    List<MyTrip> listClosed();

    /** Viagens abertas (órfãs após queda de energia), da mais antiga para a mais recente. */
    List<MyTrip> listOpen();

    MyTrip get(String id);

    List<TripSegment> segments(String tripId);

    /** Contador que muda a cada escrita concluída (a UI só reconstrói a lista quando muda). */
    long version();
}
