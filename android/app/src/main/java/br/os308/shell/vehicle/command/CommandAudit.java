package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.List;

/** Trilha de auditoria EM MEMÓRIA (limitada): instante monotônico e civil, comando, hash sha256 do contrato, evento e detalhe. */
public final class CommandAudit {
    public static final int CAPACITY = 256;

    public static final class Entry {
        public final long monoMs, wallMs;
        public final CommandId id;
        public final String contractSha256, event, detail;

        Entry(long monoMs, long wallMs, CommandId id, String sha, String event, String detail) {
            this.monoMs = monoMs;
            this.wallMs = wallMs;
            this.id = id;
            this.contractSha256 = sha;
            this.event = event;
            this.detail = detail;
        }
    }

    private final ArrayList<Entry> entries = new ArrayList<>();

    synchronized void record(long monoMs, long wallMs, CommandContract c, String event, String detail) {
        if (entries.size() >= CAPACITY) entries.remove(0);
        entries.add(new Entry(monoMs, wallMs, c.id, c.sha256(), event, detail));
    }

    public synchronized List<Entry> entries() { return new ArrayList<>(entries); }
}
