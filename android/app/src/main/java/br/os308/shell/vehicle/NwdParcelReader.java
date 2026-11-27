package br.os308.shell.vehicle;

/**
 * Abstração mínima de leitura sequencial de um Parcel (sem android.*), para decodificar o CarInfo da NWD na JVM.
 * Semântica de android.os.Parcel: readByte lê UM int (4 bytes) e converte para byte; readString lê int de tamanho
 * (-1 = null) + caracteres. Implementações lançam {@link NwdParseException} se faltarem dados.
 */
public interface NwdParcelReader {
    int readInt();

    byte readByte();

    float readFloat();

    /** null quando o Parcel carrega a marca de string nula. */
    String readString();

    /** Bytes (ou unidades) ainda não lidos; 0 = payload consumido por completo. */
    int remaining();
}
