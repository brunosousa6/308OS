package br.os308.shell.radar;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Radares do CSV do projeto Pardal (lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg) em grade de 0,01 grau. */
public final class RadarIndex {
    public static final class Radar {
        public final double lat, lng;
        public final String kind, source;
        public final int limitKmh;        // 0 = não informado
        public final int directionDeg;    // -1 = não informado
        Radar(double lat, double lng, String kind, int limit, String source, int dir) {
            this.lat = lat; this.lng = lng; this.kind = kind; this.limitKmh = limit; this.source = source; this.directionDeg = dir;
        }
    }

    private static final double CELL = 0.01;
    private final Map<Long, List<Radar>> grid = new HashMap<>();
    private int size, rejected;

    public int size() { return size; }
    public int rejected() { return rejected; }

    public static RadarIndex read(Reader csv) throws IOException {
        RadarIndex x = new RadarIndex();
        BufferedReader r = new BufferedReader(csv);
        String h = r.readLine();
        if (h == null || !h.replace("\uFEFF", "").startsWith("lat,lng,kind,limit_kmh,source,active")) throw new IOException("cabeçalho do CSV mudou");
        for (String line; (line = r.readLine()) != null; ) {
            String[] f = line.split(",", -1);
            try {
                double la = Double.parseDouble(f[0]), lo = Double.parseDouble(f[1]);
                if (!(la > -34 && la < 6 && lo > -75 && lo < -28)) throw new NumberFormatException("fora do Brasil");
                if (!"1".equals(f[5])) continue;
                int dir = f.length > 8 && !f[8].isEmpty() ? (int) Double.parseDouble(f[8]) % 360 : -1;
                Radar k = new Radar(la, lo, f[2], f[3].isEmpty() ? 0 : (int) Double.parseDouble(f[3]), f[4], dir);
                long key = key(cell(la), cell(lo));
                List<Radar> l = x.grid.get(key);
                if (l == null) x.grid.put(key, l = new ArrayList<>(2));
                l.add(k);
                x.size++;
            } catch (RuntimeException bad) { x.rejected++; }
        }
        return x;
    }

    private static int cell(double v) { return (int) Math.floor(v / CELL); }
    private static long key(int a, int b) { return ((long) a << 32) ^ (b & 0xffffffffL); }

    /** Radares a até 1 célula (cerca de 1 km) da posição. */
    public List<Radar> near(double lat, double lng) {
        List<Radar> r = new ArrayList<>();
        int a = cell(lat), b = cell(lng);
        for (int i = a - 1; i <= a + 1; i++) for (int j = b - 1; j <= b + 1; j++) {
            List<Radar> l = grid.get(key(i, j));
            if (l != null) r.addAll(l);
        }
        return r;
    }

    public static double meters(double la1, double lo1, double la2, double lo2) {
        double y = Math.toRadians(la2 - la1) * 6371000, x = Math.toRadians(lo2 - lo1) * 6371000 * Math.cos(Math.toRadians((la1 + la2) / 2));
        return Math.sqrt(x * x + y * y);
    }

    public static double bearing(double la1, double lo1, double la2, double lo2) {
        double y = la2 - la1, x = (lo2 - lo1) * Math.cos(Math.toRadians((la1 + la2) / 2));
        return (Math.toDegrees(Math.atan2(x, y)) + 360) % 360;
    }

    public static double angle(double a, double b) { double d = Math.abs(a - b) % 360; return d > 180 ? 360 - d : d; }
}
