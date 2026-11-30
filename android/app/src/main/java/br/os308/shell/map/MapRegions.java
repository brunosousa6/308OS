package br.os308.shell.map;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Importação por região (lógica pura): acha os arquivos .map do Mapsforge nas pastas de mapas e escolhe qual cobre a
 * posição. Os mapas NÃO fazem parte do APK nem do Git (centenas de MB): o proprietário copia o(s) arquivo(s) da região
 * para uma das pastas (ver docs/MAPAS_OFFLINE.md). Sem Android: a leitura do cabeçalho (limites) fica em MapScreen.
 */
public final class MapRegions {
    private MapRegions() {}

    /** Texto de exibição da pasta pública (a varredura usa Environment); precisa de READ_EXTERNAL_STORAGE. Em USB: /storage/&lt;volume&gt;/308os/maps. */
    @android.annotation.SuppressLint("SdCardPath")
    public static final String PUBLIC_DIR = "/sdcard/308os/maps";
    /** Nome da subpasta dentro do armazenamento externo específico do app (sem permissão). */
    public static final String APP_SUBDIR = "maps";

    /** Uma região instalada (limites lidos do cabeçalho do .map). */
    public static final class Region {
        public final String name;
        public final String path;
        public final long sizeBytes;
        public final double minLat, minLon, maxLat, maxLon;

        public Region(String name, String path, long sizeBytes, double minLat, double minLon, double maxLat, double maxLon) {
            this.name = name;
            this.path = path;
            this.sizeBytes = sizeBytes;
            this.minLat = minLat;
            this.minLon = minLon;
            this.maxLat = maxLat;
            this.maxLon = maxLon;
        }

        public boolean contains(double lat, double lon) {
            return lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon;
        }

        /** Área em graus² (só para comparar regiões: a menor que cobre a posição é a mais detalhada). */
        public double area() { return Math.max(0, maxLat - minLat) * Math.max(0, maxLon - minLon); }

        public String sizeText() { return MapRegions.sizeText(sizeBytes); }
    }

    /** "387 MB" / "1,2 GB" / "850 KB". */
    public static String sizeText(long bytes) {
        if (bytes >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024)).replace('.', ',');
        if (bytes >= 1024L * 1024) return Math.round(bytes / (1024.0 * 1024)) + " MB";
        return Math.max(1, Math.round(bytes / 1024.0)) + " KB";
    }

    /** Nome legível a partir do arquivo: "sul.map" -> "sul". */
    public static String nameOf(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    /** Arquivos *.map (extensão sem diferenciar maiúsculas, tamanho &gt; 0) das pastas, sem repetir caminho; ordem por nome. */
    public static List<File> scan(List<File> dirs) {
        List<File> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (File d : dirs) {
            if (d == null) continue;
            File[] fs = d.listFiles();           // null (sem permissão / inexistente) = pasta ignorada
            if (fs == null) continue;
            Arrays.sort(fs, new Comparator<File>() {
                @Override public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            for (File f : fs) {
                if (!f.isFile() || f.length() <= 0) continue;
                if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".map")) continue;
                String key = f.getAbsolutePath();
                if (seen.contains(key)) continue;
                seen.add(key);
                out.add(f);
            }
        }
        return out;
    }

    /**
     * Escolha: a região de {@code preferredPath} (escolha do usuário) se existir; senão a MENOR região que contém a posição;
     * senão null (nenhum mapa instalado cobre o ponto). Nunca escolhe um mapa que não cobre a posição por conta própria.
     */
    public static Region pick(List<Region> regions, double lat, double lon, String preferredPath) {
        if (regions == null || regions.isEmpty()) return null;
        if (preferredPath != null) {
            for (Region r : regions) if (preferredPath.equals(r.path)) return r;
        }
        List<Region> cover = new ArrayList<>();
        for (Region r : regions) if (r.contains(lat, lon)) cover.add(r);
        if (cover.isEmpty()) return null;
        Collections.sort(cover, new Comparator<Region>() {
            @Override public int compare(Region a, Region b) { return Double.compare(a.area(), b.area()); }
        });
        return cover.get(0);
    }
}
