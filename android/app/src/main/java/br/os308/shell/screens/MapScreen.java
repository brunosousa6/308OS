package br.os308.shell.screens;

import android.app.Activity;
import android.app.Application;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.mapsforge.core.graphics.Bitmap;
import org.mapsforge.core.model.LatLong;
import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.android.util.AndroidUtil;
import org.mapsforge.map.android.view.MapView;
import org.mapsforge.map.layer.cache.TileCache;
import org.mapsforge.map.layer.overlay.Marker;
import org.mapsforge.map.layer.renderer.TileRendererLayer;
import org.mapsforge.map.reader.MapFile;
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes;
import org.mapsforge.map.view.InputListener;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Emulator;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.core.UiTokens;
import br.os308.shell.map.MapRegions;
import br.os308.shell.map.PositionTracker;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.MetricCard;

/**
 * Navegar (PDF pág. 5): mapa OFFLINE (Mapsforge 0.25.0, arquivos .map locais) ~2/3 + coluna Carro ~1/3 (consumo médio,
 * velocidade e autonomia da seleção de fonte por métrica, {@link BoardModel}) e botão de tela cheia. Só mapa e posição:
 * NÃO há busca de endereço, rota nem instrução (exigem índice e motor de rotas próprios; use o app de navegação em
 * "Apps").
 *
 * <p>Posição: GPS pelo LocationManager (permissão em tempo de execução). Sem fix atual: mapa em Curitiba + aviso "sem
 * posição" (nenhuma posição é inventada; o marcador só aparece com fix). Mapas: NÃO ficam no APK nem no Git; são lidos de
 * /sdcard/308os/maps, da pasta do app (sem permissão) e de /storage/&lt;volume&gt;/308os/maps; a região é escolhida pela posição
 * ou pelo botão "Mapas" (ver docs/MAPAS_OFFLINE.md). Atribuição "© OpenStreetMap contributors" (ODbL) sempre visível sobre o
 * mapa. Dados simulados (emulador) seguem rotulados SIMULADO nos cartões; um fix de GPS simulado do emulador NÃO é rotulado
 * pelo Shell (o LocationManager não informa): capturas com `emu geo fix` não são evidência da central.
 */
public final class MapScreen extends Screen implements LocationListener {
    public static final String ATTRIBUTION = "© OpenStreetMap contributors";
    private static final String PREF_MAP = "map_selected";
    private static final String PREF_ASKED = "map_perm_asked";
    private static final String FINE = android.Manifest.permission.ACCESS_FINE_LOCATION;
    private static final String STORAGE = android.Manifest.permission.READ_EXTERNAL_STORAGE;
    public static final int REQ_PERMS = 308;
    private static boolean gfxReady;
    /** Fator do usuário do Mapsforge (texto/símbolos): 1,0 é pequeno demais a 1024x600@160 (ajuste visual, NÃO medido no carro). */
    private static final float USER_SCALE = 1.3f;
    private static final long RESCAN_MIN_MS = 5000;

    /** C32 (F18): letras e toque do Mapa — o teste DrivingLegibilityTest varra; manter em sincronia com os tamanhos
     *  usados abaixo. nota >= UiTokens.DRIVE_FONT_NOTE; texto/botão >= UiTokens.DRIVE_FONT_TEXT; botão >= 56 dp. */
    public static final int[] DRIVE_NOTE_SP = {14, 15};                 // aviso de posição, selos Offline/SIMULADO, atribuição, corpo do aviso, rótulo/origem dos cartões do Carro, unidade
    public static final int[] DRIVE_TEXT_SP = {17, 20, 22, 24, 30};     // botões dos controles e do seletor, "Mapas instalados", títulos, +/- do zoom, valores dos cartões
    public static final int[] DRIVE_TOUCH_DP = {56};                    // alturas dos botões que se tocam com pressa (C32: 44/46 -> 56)

    private final PositionTracker tracker = new PositionTracker();
    private final List<MapRegions.Region> regions = new ArrayList<>();
    private final List<String> invalid = new ArrayList<>();

    private FrameLayout stage, mapHolder;
    private LinearLayout column, placeholder, chooser;
    private TextView phTitle, phBody, warn, fullBtn, permBtn, radarNote;
    private volatile br.os308.shell.radar.RadarStore.Base radarBase;   // C22: null = não lida; lida fora da thread da tela
    private boolean radarLoading;
    private MetricCard avg, speed, range;
    private LinearLayout ctrlBox;
    private View[] ctrlOthers = new View[0];
    private View ctrlMaps;
    private MapView mapView;
    private TileCache tileCache;
    private TileRendererLayer tiles;
    private MapFile mapFile;
    private Marker marker;
    private Bitmap markerBitmap;
    private String loadedPath;
    private org.mapsforge.core.model.BoundingBox loadedBox;
    private long lastRescanMs;
    private String loadError;
    private boolean full, follow = true, updating;
    private boolean markerShown;
    private double markerLat, markerLon;
    private LocationManager lm;

    public MapScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Navegar"; }

    // ---------------------------------------------------------------- layout

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        stage = new FrameLayout(ui.ctx());
        stage.setBackground(ui.cardBg(ui.p.surface));
        stage.setClipToOutline(true);
        mapHolder = new FrameLayout(ui.ctx());
        stage.addView(mapHolder, Ui.fill());

        placeholder = ui.col();
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setBackground(ui.cardBg(ui.p.rail));
        placeholder.setPadding(ui.dp(22), ui.dp(16), ui.dp(22), ui.dp(16));
        phTitle = ui.text("Mapa offline não instalado", 22, ui.p.text, true);
        phTitle.setGravity(Gravity.CENTER);
        placeholder.addView(phTitle, ui.matchW());
        phBody = ui.label("");
        phBody.setTextSize(14);
        phBody.setGravity(Gravity.CENTER);
        placeholder.addView(phBody, ui.margins(ui.matchW(), 0, 8, 0, 10));
        LinearLayout phRow = ui.row();
        phRow.setGravity(Gravity.CENTER);
        TextView find = ui.button("Procurar mapas", true, v -> rescan(true));
        find.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        ui.scaleText(find, UiTokens.DRIVE_FONT_TEXT);
        phRow.addView(find, new LinearLayout.LayoutParams(ui.dp(208), ui.dp(UiTokens.DRIVE_TOUCH)));   // C32: 46 -> 56 dp; 170 -> 208 dp para a letra de 17 sp não cortar
        TextView perm = ui.button("Permitir acesso", false, v -> requestPerms(true));
        permBtn = perm;
        perm.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        ui.scaleText(perm, UiTokens.DRIVE_FONT_TEXT);
        phRow.addView(perm, ui.margins(new LinearLayout.LayoutParams(ui.dp(208), ui.dp(UiTokens.DRIVE_TOUCH)), 10, 0, 0, 0));
        placeholder.addView(phRow, ui.wrap());
        stage.addView(placeholder, new FrameLayout.LayoutParams(ui.dp(470), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // faixa superior: aviso de posição (esquerda) e selo Offline (direita)
        warn = ui.chip("", 0xFF1A1A1A, ui.p.warn);
        ui.scaleText(warn, UiTokens.DRIVE_FONT_NOTE);   // C32: aviso lido de relance, 13 -> 14 sp
        warn.setVisibility(View.GONE);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        wl.setMargins(ui.dp(10), ui.dp(10), 0, 0);
        stage.addView(warn, wl);
        LinearLayout badges = ui.row();
        if (Emulator.is()) {
            // regra 3: no emulador o fix de GPS vem de `emu geo fix` e o Shell não consegue rotulá-lo; o selo fica sobre o mapa
            // (também em tela cheia, quando a barra superior com SIMULAÇÃO some)
            TextView sim = ui.chip(ui.theme.text("sim_label").toUpperCase(java.util.Locale.getDefault()), 0xFFFFFFFF, 0xFF8E2DA8);
            ui.scaleText(sim, UiTokens.DRIVE_FONT_NOTE);   // C32: selo no mínimo de nota
            badges.addView(sim, ui.margins(ui.wrap(), 0, 0, 6, 0));
        }
        TextView off = ui.chip("Offline", 0xFFFFFFFF, 0xCC1B6B5C);
        ui.scaleText(off, UiTokens.DRIVE_FONT_NOTE);   // C32
        badges.addView(off);
        FrameLayout.LayoutParams ol = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        ol.setMargins(0, ui.dp(10), ui.dp(10), 0);
        stage.addView(badges, ol);

        // atribuição ODbL sempre visível sobre o mapa
        TextView attr = ui.text(ATTRIBUTION, UiTokens.DRIVE_FONT_NOTE, 0xFF222222, false);   // C32: 11 -> 14 sp (nota sobre o mapa)
        attr.setBackgroundColor(0xB3FFFFFF);
        attr.setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2));
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        stage.addView(attr, al);

        // C22: base de radares (Pardal, ODbL): data, quantidade e atribuição; só com a chave "Radares" ligada e a base no cartão
        radarNote = ui.text("", UiTokens.DRIVE_FONT_NOTE, 0xFF222222, false);
        radarNote.setBackgroundColor(0xB3FFFFFF);
        radarNote.setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2));
        radarNote.setMaxWidth(ui.dp(470));   // não invade a coluna de botões da direita (1024x600)
        radarNote.setVisibility(View.GONE);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        rl.setMargins(0, 0, 0, ui.dp(26));   // logo acima da atribuição do OpenStreetMap
        stage.addView(radarNote, rl);

        // controles (direita, embaixo)
        LinearLayout ctrl = ui.col();
        ctrl.setGravity(Gravity.END);
        TextView zin = ctrlBtn("+", 56, v -> zoom(1));
        TextView zout = ctrlBtn("−", 56, v -> zoom(-1));
        TextView ctr = ctrlBtn("Centralizar", 144, v -> recenter());   // C32: 128 -> 144 dp para a letra de 17 sp não cortar
        TextView maps = ctrlBtn("Mapas", 144, v -> toggleChooser());
        fullBtn = ctrlBtn("Tela cheia", 144, v -> setFull(!full));
        for (TextView b : new TextView[] {zin, zout, ctr, maps, fullBtn}) ctrl.addView(b, ui.margins(b.getLayoutParams() == null
                ? ui.wrap() : (LinearLayout.LayoutParams) b.getLayoutParams(), 0, 6, 0, 0));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        cl.setMargins(0, 0, ui.dp(10), ui.dp(22));
        stage.addView(ctrl, cl);
        ctrlBox = ctrl;
        ctrlOthers = new View[] {zin, zout, ctr, fullBtn};
        ctrlMaps = maps;

        chooser = ui.col();
        chooser.setBackground(ui.cardBg(ui.p.rail));
        chooser.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        chooser.setVisibility(View.GONE);
        stage.addView(chooser, new FrameLayout.LayoutParams(ui.dp(430), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        root.addView(stage, Ui.weight(2f));

        // coluna Carro (~1/3): seleção de fonte por métrica
        column = ui.col();
        column.addView(ui.text("Carro", 22, ui.p.text, true), ui.margins(ui.wrap(), 4, 0, 0, 6));
        avg = new MetricCard(ui, BoardModel.Metric.AVG.label, true);
        speed = new MetricCard(ui, BoardModel.Metric.SPEED.label, true);
        range = new MetricCard(ui, BoardModel.Metric.RANGE.label, true);
        for (MetricCard mc : new MetricCard[] {avg, speed, range}) {   // compacta: sem o espaçador interno; conteúdo centrado no cartão
            mc.view.setGravity(Gravity.CENTER_VERTICAL);
            mc.view.getChildAt(2).setVisibility(View.GONE);
            ui.scaleText((TextView) mc.view.getChildAt(0), UiTokens.DRIVE_FONT_NOTE);   // C32: rótulo (filho 0) no mínimo de nota de quem lê dirigindo
            ui.scaleText((TextView) mc.view.getChildAt(3), UiTokens.DRIVE_FONT_NOTE);   // C32: origem (filho 3); o detalhe fica a um toque
        }
        column.addView(avg.view, ui.margins(Ui.vweight(1), 0, 0, 0, 0));
        column.addView(speed.view, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        column.addView(range.view, ui.margins(Ui.vweight(1), 0, 8, 0, 0));
        root.addView(column, ui.margins(Ui.weight(1f), 10, 0, 0, 0));
        return root;
    }

    private TextView ctrlBtn(String label, int wDp, View.OnClickListener l) {
        TextView b = ui.button(label, false, l);
        b.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));   // C32: 46 -> 56 dp
        ui.scaleText(b, label.length() <= 1 ? 24 : UiTokens.DRIVE_FONT_TEXT);   // C32: 15 -> 17 sp
        b.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        b.setBackground(ui.round(0xE61C2430, 12));
        b.setTextColor(0xFFFFFFFF);
        b.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(wDp), ui.dp(UiTokens.DRIVE_TOUCH)));
        return b;
    }

    // ---------------------------------------------------------------- ciclo de vida

    @Override
    public void onShow() {
        if (!prefsBool(PREF_ASKED)) {                       // 1º uso: pede localização e leitura de armazenamento uma vez
            host.prefs().putBool(PREF_ASKED, true);
            requestPerms(false);
        }
        rescan(false);
        loadRadars(false);
        startLocation();
        refresh();
    }

    /** C22: lê a base de radares do cartão fora da thread da tela. Chave desligada: não lê nada e esconde a nota. */
    private void loadRadars(boolean force) {
        if (!host.prefs().radarEnabled()) {
            radarBase = null;
            radarNote.setVisibility(View.GONE);
            return;
        }
        if (radarLoading || (radarBase != null && !force)) {
            paintRadarNote();
            return;
        }
        radarLoading = true;
        File[] vols = new File("/storage").listFiles();
        br.os308.shell.radar.RadarStore.loadAsync(br.os308.shell.radar.RadarStore.candidateDirs(Environment.getExternalStorageDirectory(), vols),
                new br.os308.shell.radar.RadarStore.Callback() {
                    @Override public void onLoaded(final br.os308.shell.radar.RadarStore.Base b) {
                        host.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                radarLoading = false;
                                radarBase = host.prefs().radarEnabled() ? b : null;
                                paintRadarNote();
                            }
                        });
                    }
                });
    }

    private void paintRadarNote() {
        String t = host.prefs().radarEnabled() ? br.os308.shell.radar.RadarStore.statusLine(radarBase) : "";
        radarNote.setText(t);
        radarNote.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);   // base ausente: a função some, sem erro
    }

    @Override
    public void onHide() {
        stopLocation();
        if (full) setFull(false);
        chooser.setVisibility(View.GONE);
    }

    @Override public void onVehicle(VehicleSnapshot s) { refresh(); }

    /** Resultado do pedido de permissões (MainActivity encaminha). */
    public void onPermissionsResult() {
        rescan(true);
        loadRadars(true);
        startLocation();
        refresh();
    }

    private boolean prefsBool(String k) { return host.prefs().getBool(k, false); }

    private boolean granted(String perm) { return host.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED; }

    private void requestPerms(boolean force) {
        List<String> need = new ArrayList<>();
        if (!granted(FINE)) need.add(FINE);
        if (!granted(STORAGE)) need.add(STORAGE);
        if (need.isEmpty()) {
            if (force) onPermissionsResult();
            return;
        }
        host.requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    // ---------------------------------------------------------------- posição

    private void startLocation() {
        if (updating || !granted(FINE)) return;
        try {
            if (lm == null) lm = (LocationManager) host.getSystemService(android.content.Context.LOCATION_SERVICE);
            if (lm == null || !lm.getAllProviders().contains(LocationManager.GPS_PROVIDER)) return;
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this);
            updating = true;
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            long now = System.currentTimeMillis();
            if (last != null && now - last.getTime() <= PositionTracker.STALE_MS) {
                tracker.onFix(last.getLatitude(), last.getLongitude(), last.getAccuracy(), last.getTime());
            }
        } catch (SecurityException | IllegalArgumentException e) {
            updating = false;
        }
    }

    private void stopLocation() {
        if (lm != null && updating) {
            try { lm.removeUpdates(this); } catch (SecurityException ignored) { }
        }
        updating = false;
    }

    @Override
    public void onLocationChanged(Location l) {
        if (l == null) return;
        long now = System.currentTimeMillis();
        if (tracker.onFix(l.getLatitude(), l.getLongitude(), l.getAccuracy(), now)) {
            // a posição saiu da região carregada: tenta outra região instalada (sem desfazer escolha explícita do usuário)
            if (loadedBox != null && !loadedBox.contains(tracker.lat(), tracker.lon()) && now - lastRescanMs > RESCAN_MIN_MS) rescan(false);
            if (mapView != null && follow) mapView.setCenter(new LatLong(tracker.lat(), tracker.lon()));
            updateMarker();
        }
        refresh();
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }

    @Override public void onProviderEnabled(String provider) { }

    @Override public void onProviderDisabled(String provider) { }

    // ---------------------------------------------------------------- mapas

    private List<File> mapDirs() {
        List<File> d = new ArrayList<>();
        d.add(new File(Environment.getExternalStorageDirectory(), "308os/maps"));
        File app = host.getExternalFilesDir(null);
        if (app != null) d.add(new File(app, MapRegions.APP_SUBDIR));
        File[] vols = new File("/storage").listFiles();           // USB/SD: /storage/<volume>/308os/maps
        if (vols != null) {
            for (File v : vols) {
                String n = v.getName();
                if (!"emulated".equals(n) && !"self".equals(n)) d.add(new File(v, "308os/maps"));
            }
        }
        return d;
    }

    /** Relê as pastas (cabeçalho de cada .map) e carrega a região que cobre a posição ou a escolhida pelo usuário. */
    private void rescan(boolean force) {
        lastRescanMs = System.currentTimeMillis();
        regions.clear();
        invalid.clear();
        for (File f : MapRegions.scan(mapDirs())) {
            try {
                MapFile mf = new MapFile(f);
                org.mapsforge.core.model.BoundingBox bb = mf.boundingBox();
                mf.close();
                regions.add(new MapRegions.Region(MapRegions.nameOf(f), f.getAbsolutePath(), f.length(),
                        bb.minLatitude, bb.minLongitude, bb.maxLatitude, bb.maxLongitude));
            } catch (RuntimeException e) {
                invalid.add(f.getName());
            }
        }
        MapRegions.Region r = MapRegions.pick(regions, tracker.lat(), tracker.lon(), host.prefs().getString(PREF_MAP, null));
        if (r == null) {
            releaseMap();
        } else if (force || !r.path.equals(loadedPath)) {
            loadRegion(r);
        }
        updatePlaceholder();
        buildChooser();
    }

    private void ensureMapView() {
        if (mapView != null) return;
        if (!gfxReady) {
            AndroidGraphicFactory.createInstance(host.getApplication());
            gfxReady = true;
        }
        mapView = new MapView(host);
        mapView.setClickable(true);
        mapView.setBuiltInZoomControls(false);
        mapView.getModel().displayModel.setUserScaleFactor(USER_SCALE);   // rótulos/símbolos maiores para leitura no carro
        mapView.getModel().mapViewPosition.setZoomLevelMin((byte) 6);
        mapView.getModel().mapViewPosition.setZoomLevelMax((byte) 18);
        mapView.addInputListener(new InputListener() {
            @Override public void onMoveEvent() { follow = false; }
            @Override public void onZoomEvent() { }
        });
        mapHolder.addView(mapView, Ui.fill());
        final Application app = host.getApplication();
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityDestroyed(Activity a) {
                if (a != host) return;
                app.unregisterActivityLifecycleCallbacks(this);
                destroyMap();
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityResumed(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    /** Noite: tema escuro próprio; dia (ou falha ao abrir o asset): o padrão do Mapsforge. */
    private org.mapsforge.map.rendertheme.XmlRenderTheme mapTheme() {
        if (!ui.p.night) return MapsforgeThemes.DEFAULT;
        try {
            return new org.mapsforge.map.android.rendertheme.AssetsRenderTheme(host.getAssets(), "map/", "escuro.xml");
        } catch (Exception e) {
            return MapsforgeThemes.DEFAULT;
        }
    }

    private void loadRegion(MapRegions.Region r) {
        releaseMap();
        loadError = null;
        try {
            ensureMapView();
            mapFile = new MapFile(new File(r.path));
            tileCache = AndroidUtil.createTileCache(host, "308os-" + r.name, mapView.getModel().displayModel.getTileSize(), 1f,
                    mapView.getModel().frameBufferModel.getOverdrawFactor(), false);   // memória pequena; não persiste
            tiles = new TileRendererLayer(tileCache, mapFile, mapView.getModel().mapViewPosition, AndroidGraphicFactory.INSTANCE);
            tiles.setXmlRenderTheme(mapTheme());
            mapView.getLayerManager().getLayers().add(0, tiles);
            if (marker == null) {
                if (markerBitmap == null) markerBitmap = AndroidGraphicFactory.convertToBitmap(dot());
                marker = new Marker(new LatLong(tracker.lat(), tracker.lon()), markerBitmap, 0, 0);
            }
            mapView.getLayerManager().getLayers().add(marker);
            mapView.getModel().mapViewPosition.setMapLimit(mapFile.boundingBox());
            mapView.setCenter(new LatLong(tracker.lat(), tracker.lon()));
            mapView.setZoomLevel((byte) PositionTracker.DEFAULT_ZOOM);
            loadedPath = r.path;
            loadedBox = mapFile.boundingBox();
            follow = true;
            updateMarker();
        } catch (RuntimeException | OutOfMemoryError e) {
            loadError = "Arquivo de mapa inválido ou ilegível: " + r.name;
            releaseMap();
        }
    }

    private GradientDrawable dot() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(ui.p.accent);
        g.setStroke(ui.dp(3), 0xFFFFFFFF);
        g.setSize(ui.dp(26), ui.dp(26));
        g.setBounds(0, 0, ui.dp(26), ui.dp(26));
        return g;
    }

    /** Solta camadas, cache de tiles e arquivo (troca de região / sem mapa). */
    private void releaseMap() {
        if (mapView != null) {
            if (tiles != null) mapView.getLayerManager().getLayers().remove(tiles);
            if (marker != null) mapView.getLayerManager().getLayers().remove(marker);
        }
        if (tiles != null) { tiles.onDestroy(); tiles = null; }
        if (tileCache != null) { tileCache.destroy(); tileCache = null; }
        if (mapFile != null) { mapFile.close(); mapFile = null; }
        loadedPath = null;
        loadedBox = null;
    }

    private void destroyMap() {
        releaseMap();
        if (marker != null) { marker.onDestroy(); marker = null; }
        if (mapView != null) {
            mapView.destroyAll();
            mapView = null;
        }
        stopLocation();
    }

    private void updateMarker() {
        if (marker == null || mapView == null) return;
        long now = System.currentTimeMillis();
        boolean show = tracker.hasFix(now);
        double lat = tracker.lat(), lon = tracker.lon();
        // só redesenha se algo mudou (refresh roda a 1 Hz; redrawLayers recompõe o frame buffer inteiro)
        if (show == markerShown && (!show || (lat == markerLat && lon == markerLon))) return;
        markerShown = show;
        markerLat = lat;
        markerLon = lon;
        marker.setVisible(show);
        if (show) marker.setLatLong(new LatLong(lat, lon));
        mapView.getLayerManager().redrawLayers();
    }

    // ---------------------------------------------------------------- controles

    private void zoom(int d) {
        if (mapView == null) return;
        if (d > 0) mapView.getModel().mapViewPosition.zoomIn(); else mapView.getModel().mapViewPosition.zoomOut();
    }

    private void recenter() {
        follow = true;
        if (mapView != null) mapView.setCenter(new LatLong(tracker.lat(), tracker.lon()));
    }

    private void setFull(boolean on) {
        full = on;
        column.setVisibility(on ? View.GONE : View.VISIBLE);
        fullBtn.setText(on ? "Tela normal" : "Tela cheia");
        host.setChromeVisible(!on);
    }

    private void toggleChooser() {
        buildChooser();
        chooser.setVisibility(chooser.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private void buildChooser() {
        chooser.removeAllViews();
        chooser.addView(ui.text("Mapas instalados", 20, ui.p.text, true));
        if (regions.isEmpty()) {
            chooser.addView(ui.label("Nenhum arquivo .map encontrado."), ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        LinearLayout list = ui.col();
        for (final MapRegions.Region r : regions) {
            boolean cur = r.path.equals(loadedPath);
            boolean cover = r.contains(tracker.lat(), tracker.lon());
            TextView b = ui.button(r.name + " · " + r.sizeText() + (cover ? " · cobre a posição" : " · não cobre a posição") + (cur ? "  ✔" : ""), cur, v -> {
                host.prefs().putString(PREF_MAP, r.path);
                chooser.setVisibility(View.GONE);
                loadRegion(r);
                updatePlaceholder();
                buildChooser();
            });
            b.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));   // C32: 46 -> 56 dp
            ui.scaleText(b, UiTokens.DRIVE_FONT_TEXT);     // C32: 15 -> 17 sp
            list.addView(b, ui.margins(ui.matchW(), 0, 6, 0, 0));
        }
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(list);
        chooser.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, regions.size() > 3 ? ui.dp(190) : LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout row = ui.row();
        TextView again = ui.button("Procurar", false, v -> { rescan(true); });
        again.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));   // C32: 44 -> 56 dp
        ui.scaleText(again, UiTokens.DRIVE_FONT_TEXT);    // C32: 15 -> 17 sp
        row.addView(again, Ui.weight(1));
        TextView auto = ui.button("Automático", false, v -> {
            host.prefs().putString(PREF_MAP, "");
            chooser.setVisibility(View.GONE);
            rescan(true);
        });
        auto.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        ui.scaleText(auto, UiTokens.DRIVE_FONT_TEXT);
        row.addView(auto, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        TextView close = ui.button("Fechar", false, v -> chooser.setVisibility(View.GONE));
        close.setMinHeight(ui.dp(UiTokens.DRIVE_TOUCH));
        ui.scaleText(close, UiTokens.DRIVE_FONT_TEXT);
        row.addView(close, ui.margins(Ui.weight(1), 8, 0, 0, 0));
        chooser.addView(row, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(UiTokens.DRIVE_TOUCH)), 0, 8, 0, 0));
    }

    // ---------------------------------------------------------------- estado visível

    private void updatePlaceholder() {
        boolean ok = loadedPath != null;
        placeholder.setVisibility(ok ? View.GONE : View.VISIBLE);
        // sem mapa: zoom/centralizar/tela cheia não têm o que controlar; "Mapas" só aparece se houver arquivo e a caixa sai de baixo dele
        for (View v : ctrlOthers) v.setVisibility(ok ? View.VISIBLE : View.GONE);
        boolean mapsBtn = ok || !regions.isEmpty();
        ctrlMaps.setVisibility(mapsBtn ? View.VISIBLE : View.GONE);
        ctrlBox.setVisibility(mapsBtn ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams plp = (FrameLayout.LayoutParams) placeholder.getLayoutParams();
        int rm = ok || regions.isEmpty() ? 0 : ui.dp(150);
        if (plp.rightMargin != rm) { plp.rightMargin = rm; placeholder.setLayoutParams(plp); }
        if (ok) return;
        StringBuilder sb = new StringBuilder();
        if (loadError != null) {
            phTitle.setText("Mapa não carregado");
            sb.append(loadError);
        } else if (regions.isEmpty()) {
            phTitle.setText("Mapa offline não instalado");
            sb.append("Copie o arquivo .map da sua região (ex.: sul.map, ~387 MB, de download.mapsforge.org) para:\n")
                    .append(MapRegions.PUBLIC_DIR).append("/\nou ").append(appMapsHint()).append("/");
        } else {
            phTitle.setText("Nenhum mapa cobre esta posição");
            sb.append("Mapas instalados: ");
            for (int i = 0; i < regions.size(); i++) sb.append(i > 0 ? ", " : "").append(regions.get(i).name);
            sb.append(".\nToque em Mapas para escolher outro.");
        }
        if (!invalid.isEmpty()) sb.append("\nArquivos ignorados (inválidos): ").append(TextUtils.join(", ", invalid));
        if (!granted(STORAGE)) sb.append("\nSem permissão de armazenamento: só a pasta do app é lida.");
        phBody.setText(sb.toString());
        permBtn.setVisibility(granted(STORAGE) && granted(FINE) ? View.GONE : View.VISIBLE);
    }

    private String appMapsHint() {
        File app = host.getExternalFilesDir(null);
        return (app == null ? "<pasta do app>" : app.getAbsolutePath()) + "/" + MapRegions.APP_SUBDIR;
    }

    private void refresh() {
        if (warn == null) return;
        long now = System.currentTimeMillis();
        String w = tracker.warning(now);
        if (!granted(FINE)) w = "Sem permissão de localização: sem posição";
        else if (lm != null && !tracker.hasFix(now) && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) w = "GPS desligado: sem posição";
        else if (loadedBox != null && tracker.state(now) != PositionTracker.State.NO_FIX
                && !loadedBox.contains(tracker.lat(), tracker.lon())) w = "Posição fora do mapa instalado";
        if (tracker.state(now) == PositionTracker.State.NO_FIX && w.endsWith("sem posição")) w += " · mapa em Curitiba";
        warn.setText(w);
        warn.setVisibility(w.isEmpty() ? View.GONE : View.VISIBLE);
        updateMarker();
        BoardModel m = BoardFeed.get().model();
        avg.bind(m.reading(BoardModel.Metric.AVG), m.raise());
        speed.bind(m.reading(BoardModel.Metric.SPEED));
        range.bind(m.rangeBest(), m.raise());
    }
}
