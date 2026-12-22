package com.onda.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * impostazioni della tv in stile onda: sotto resta l'app originale, che riceve i tasti e fa tutto il lavoro;
 * sopra si ridisegnano le stesse voci, nella stessa posizione. nulla può mancare perché nulla viene riscritto.
 * se una pagina non è riconosciuta (o chiede una password) il velo sparisce e si vede l'originale.
 */
final class Skin {
    static final String SETTINGS = "com.android.tv.settings";

    private static final boolean LOG = Log.isLoggable("OndaSkin", Log.DEBUG); // adb shell setprop log.tag.OndaSkin DEBUG
    private String why = "";

    /** elemento da disegnare */
    static final class El {
        static final int TEXT = 0, IMAGE = 1, SWITCH = 2, RADIO = 3, CHECK = 4, SLIDER = 5, TOGGLE = 6, LEFT = 7, RIGHT = 8;
        int kind;
        String id = "", text = "";
        final Rect r = new Rect(), src = new Rect(); // posizione disegnata e posizione nella finestra originale
        boolean cut;                                 // tagliato dal bordo dell'elenco
        boolean on, enabled = true;
        float frac = -1;
        Bitmap img;
        boolean tint;
        Row row;
        Rect clip;
        String key;
    }

    static final class Row {
        final Rect r = new Rect();
        Rect clip;
        boolean focused, enabled = true;
        boolean bare; // testo informativo: niente riquadro
        String name = "";
    }

    static final class Page {
        static final int FULL = 0, SIDE = 1, GUIDE = 2;
        int mode = FULL, window;
        String title = "", next = ""; // pagina attiva e anteprima a destra
        Rect active;
        final Rect panel = new Rect(0, 0, 1920, 1080);
        final List<El> els = new ArrayList<>();
        final List<Row> rows = new ArrayList<>();
        final List<Rect> lists = new ArrayList<>();
        boolean secret, focus;
        int nodes;
        boolean ready;  // completa: si può mostrare
        boolean moving; // riconosciuta ma a metà di uno scorrimento
        final Map<String, Rect> spots = new HashMap<>(); // posizioni originali, per capire se è ferma
    }

    private final AccessibilityService s;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("lettura"), shots = new HandlerThread("immagini", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler bg, shotBg;
    private final WindowManager wm;
    /** due finestre opache: a schermo pieno e pannello laterale. opache = il sistema non compone ciò che sta sotto */
    private final Layer full, side;

    private volatile boolean active, covering, homeVisible;
    /** cambia ogni volta che le impostazioni si chiudono: le letture iniziate prima vengono scartate */
    private volatile int epoch;
    /** ultima vista della prima pagina: alla riapertura compare subito, poi si aggiorna */
    private volatile Page opening, lastFull;
    private volatile boolean live;
    private volatile long expectUntil, backUntil, lastKey;
    private long badSince, movingSince;
    private Page previous;

    private final class Layer {
        final SkinView view = new SkinView(s);
        final WindowManager.LayoutParams lp;
        boolean added;

        Layer(String name) {
            lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.windowAnimations = R.style.SkinWindow; // dissolvenza solo in uscita
            lp.setTitle(name);
        }

        void place(int l, int r) {
            float k = s.getResources().getDisplayMetrics().widthPixels / 1920f;
            int x = Math.round(l * k), w = Math.round((r - l) * k), h = Math.round(1080 * k);
            boolean same = added && lp.x == x && lp.width == w && lp.height == h;
            lp.x = x; lp.y = 0; lp.width = w; lp.height = h;
            view.origin(l);
            try {
                if (!added) { wm.addView(view, lp); added = true; }
                else if (!same) wm.updateViewLayout(view, lp);
            } catch (Exception e) { Log.w("OndaSkin", "finestra", e); }
        }

        void remove() {
            if (!added) return;
            added = false;
            try { wm.removeView(view); } catch (Exception ignored) { }
            view.clear();
        }
    }

    Skin(AccessibilityService s) {
        this.s = s;
        thread.start();
        shots.start();
        bg = new Handler(thread.getLooper());
        shotBg = new Handler(shots.getLooper());
        shotBg.post(SkinView::prepare); // sfondo pronto prima della prima apertura
        wm = (WindowManager) s.getSystemService(Context.WINDOW_SERVICE);
        full = new Layer("ONDA TV");
        side = new Layer("ONDA TV pannello");
    }

    static boolean enabled(Context c) { return c.getSharedPreferences("home", Context.MODE_PRIVATE).getBoolean("skin", true); }

    static void setEnabled(Context c, boolean on) {
        c.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("skin", on).apply();
    }

    static boolean isSettings(AccessibilityNodeInfo r) { return r != null && SETTINGS.contentEquals(String.valueOf(r.getPackageName())); }

    void post(Runnable r) { main.post(r); }

    void destroy() {
        bg.removeCallbacksAndMessages(null);
        main.removeCallbacks(removal);
        thread.quitSafely();
        shots.quitSafely();
        active = false;
        full.remove();
        side.remove();
    }

    // ---- quando leggere ----
    // ogni lettura impegna anche l'app originale: se ne fanno poche, subito dopo i tasti e i cambiamenti

    private static final int SPACING = 100;
    private long pendingAt, lastEnd;

    private synchronized void request(long d) {
        long now = SystemClock.uptimeMillis(), at = Math.max(now + d, lastEnd + SPACING);
        if (pendingAt > now && pendingAt <= at) return; // ce n'è già una in arrivo
        pendingAt = at;
        bg.removeCallbacks(scan);
        bg.postAtTime(scan, at);
    }

    void event() { if (!covering && enabled(s)) request(35); }

    void key(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE || covering) return;
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (active) {
            lastKey = SystemClock.uptimeMillis();
            tries = 0;
            SkinView v = side.added ? side.view : full.view;
            if (down && live && k == KeyEvent.KEYCODE_DPAD_UP) v.predict(-1);
            if (down && live && k == KeyEvent.KEYCODE_DPAD_DOWN) v.predict(1);
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) toggleDirty = true;
            request(45);
            for (long t : new long[]{170, 340, 600}) bg.postDelayed(again, t);
        } else if (!down && enabled(s)) {
            // un tasto può aver aperto le impostazioni: si guarda solo quale app è davanti
            bg.removeCallbacks(probe);
            for (long t : new long[]{120, 400, 1000, 2000}) bg.postDelayed(probe, t);
        }
    }

    private final Runnable again = () -> request(0), late = () -> request(0);

    private AccessibilityNodeInfo root(int prefetch) {
        return Build.VERSION.SDK_INT >= 33 ? s.getRootInActiveWindow(prefetch) : s.getRootInActiveWindow();
    }

    private final Runnable probe = new Runnable() {
        @Override public void run() {
            if (active || covering) return;
            try { if (isSettings(root(0))) request(0); } catch (Exception ignored) { }
        }
    };

    /** a pagina ferma: controlla solo che le impostazioni siano ancora davanti */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (!active || covering) return;
            boolean ok = false;
            try { ok = isSettings(root(0)); } catch (Exception ignored) { }
            if (!ok) request(0);
            bg.postDelayed(this, 600);
        }
    };

    /** le impostazioni stanno per aprirsi da onda tv: titolo e struttura subito, poi i contenuti veri */
    void expect(String title) {
        if (!enabled(s)) return;
        expectUntil = SystemClock.uptimeMillis() + 3000;
        epoch++;
        main.removeCallbacks(removal);
        Page known = opening;
        live = false; // finché l'originale non è pronta la selezione non si muove
        if (known != null && known.title.equals(title)) full.view.page(known); else full.view.waiting(title);
        full.place(0, 1920);
        active = true;
        startWatch();
        for (long t : new long[]{150, 300, 500, 800, 1200, 1800, 2500, 3050}) bg.postDelayed(again, t);
    }

    private void startWatch() {
        bg.removeCallbacks(watch);
        bg.postDelayed(watch, 600);
    }

    /** onda tv torna davanti (o se ne va) */
    void home(boolean visible) {
        homeVisible = visible;
        if (covering) return;
        if (visible && active && !side.added) {
            int ep = epoch;
            for (long t : new long[]{20, 110, 220}) bg.postDelayed(again, t);
            main.postDelayed(() -> { if (ep == epoch && homeVisible && active && !side.added) close(0); }, 450);
        }
        // dal pannello laterale si torna alle impostazioni a schermo intero: si copre subito il cambio
        if (!visible && side.added && enabled(s)) {
            expectUntil = SystemClock.uptimeMillis() + 700;
            backUntil = expectUntil - 100;
            Page back = lastFull;
            if (back != null) full.view.page(back); else full.view.waiting("");
            live = false;
            full.place(0, 1920);
            for (long t : new long[]{80, 200, 350, 550, 720}) bg.postDelayed(again, t);
        }
    }

    void leave() { if (!covering && active) close(0); }

    private final Runnable removal = this::removeAll;

    private void removeAll() { full.remove(); side.remove(); }

    /** chiusura: si resta coperti finché la finestra originale non ha finito la sua animazione */
    private void close(long delay) {
        epoch++;
        active = false;
        expectUntil = 0;
        bg.removeCallbacks(watch);
        bg.removeCallbacks(again);
        main.removeCallbacks(removal);
        if (delay == 0) removal.run(); else main.postDelayed(removal, delay);
    }

    private boolean isHomeFull(Page p) { return homeVisible && p.mode != Page.SIDE; }

    private final Runnable scan = new Runnable() {
        @Override public void run() {
            synchronized (Skin.this) { pendingAt = 0; }
            if (covering) return;
            int ep = epoch;
            long t0 = SystemClock.uptimeMillis();
            Page p = null;
            boolean settings = false;
            try {
                if (Build.VERSION.SDK_INT >= 33) s.clearCache();
                AccessibilityNodeInfo r = root(Build.VERSION.SDK_INT >= 33 ? AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID : 0);
                settings = isSettings(r);
                if (settings) p = read(r);
            } catch (Exception e) { Log.w("OndaSkin", "lettura", e); }
            long now = SystemClock.uptimeMillis();
            synchronized (Skin.this) { lastEnd = now; }
            if (LOG) Log.d("OndaSkin", (now - t0) + " ms impostazioni=" + settings + " " + why);
            if (ep != epoch) return;

            if (p != null && p.ready && p.moving) {
                // si tiene la pagina precedente finché quella nuova non è al suo posto
                if (movingSince == 0) movingSince = now;
                if (now - movingSince < 1200) { if (active || !isHomeFull(p)) request(25); return; }
            }
            // elenco incompleto (buchi, righe sparite): si mostra solo se due letture di seguito sono identiche
            if (p != null && p.ready && partial(p)) {
                if (partialSince == 0) partialSince = now;
                boolean still = same(p, lastPartial) && now - partialSince > 160;
                lastPartial = p;
                if (!still && now - partialSince < 600) { if (active || !isHomeFull(p)) request(40); return; }
            }
            if (p != null && p.ready) {
                partialSince = 0; lastPartial = null;
                movingSince = 0;
                badSince = 0;
                if (!p.title.equals(lastTitle) || p.window != lastWindow) { lastTitle = p.title; lastWindow = p.window; titleAt = now; tries = 0; }
                fill(p);
                Page page = p;
                main.post(() -> { if (ep == epoch) show(page); });
                pictures(p, now);
                previous = p;
                if (LOG) for (Row x : p.rows) if (x.focused) Log.d("OndaSkin", "PAGINA [" + p.title + "] RIGA [" + x.name + "]");
                return;
            }
            if (!active) return;
            if (!settings && homeVisible && now > expectUntil) { main.post(() -> { if (ep == epoch) close(40); }); return; }
            if (p != null && p.secret) { main.post(() -> { if (ep == epoch) close(0); }); return; } // password: si vede l'originale
            // pagina a metà: si tiene quella precedente ancora un attimo, poi si lascia vedere l'originale
            if (badSince == 0) badSince = now;
            long limit = now < expectUntil ? expectUntil - now + 1 : settings ? 700 : 160;
            if (now < expectUntil || now - badSince < limit) { request(settings ? 90 : 60); return; }
            badSince = 0;
            boolean gone = !settings;
            main.post(() -> { if (ep == epoch) close(gone ? 60 : 0); });
        }
    };

    // ---- lettura della pagina ----

    private Page read(AccessibilityNodeInfo root) {
        Page p = new Page();
        p.window = root.getWindowId();
        walk(root, null, null, p, 0);
        why = p.title + " righe=" + p.rows.size() + " nodi=" + p.nodes + (p.secret ? " riservata" : "");
        if (p.secret) return p;
        for (El e : p.els) {
            e.src.set(e.r);
            e.cut = e.clip != null && (e.r.top < e.clip.top || e.r.bottom > e.clip.bottom);
        }
        // righe ancora vuote: la pagina si sta riempiendo
        java.util.Set<Row> used = new java.util.HashSet<>();
        for (El e : p.els) if (e.row != null) used.add(e.row);
        p.rows.removeIf(x -> !used.contains(x));
        for (Row x : p.rows) p.focus |= x.focused;
        if (p.rows.isEmpty()) return p;
        if (p.mode == Page.SIDE) {
            int l = 1920, r = 0;
            for (Rect x : p.lists) { l = Math.min(l, x.left); r = Math.max(r, x.right); }
            if (r == 0 || r - l > 1100) return null;
            p.panel.set(l < 200 ? 0 : l - 48, 0, r > 1720 ? 1920 : r + 48, 1080);
            p.active = p.lists.get(0);
        } else if (p.mode == Page.FULL && !columns(p)) return p;
        p.ready = !p.title.isEmpty();
        p.moving |= overlaps(p);

        // icone che il sistema non elenca: si deducono dallo spazio lasciato prima del titolo
        List<El> extra = new ArrayList<>();
        for (Row row : p.rows) {
            El first = null; boolean has = false;
            for (El e : p.els) if (e.row == row) {
                if (e.kind == El.TEXT && first == null) first = e;
                has |= e.kind == El.IMAGE && e.r.left < row.r.left + 80;
            }
            if (first == null) continue;
            row.name = first.text;
            row.bare = first.r.left - row.r.left < 12 && !row.focused;
            if (p.mode == Page.FULL && !has && first.r.left - row.r.left > 110) {
                El i = new El();
                i.kind = El.IMAGE; i.row = row; i.clip = row.clip; i.enabled = row.enabled; i.id = "auto";
                int cy = row.r.centerY(), cx = first.r.left - 64;
                i.r.set(cx - 40, cy - 40, cx + 40, cy + 40);
                i.src.set(i.r);
                i.src.offset(first.src.left - first.r.left, 0);
                i.cut = row.clip != null && (i.r.top < row.clip.top || i.r.bottom > row.clip.bottom);
                extra.add(i);
            }
        }
        p.els.addAll(extra);
        Map<String, Integer> seen = new HashMap<>();
        for (El e : p.els) {
            String k = e.kind + "|" + (e.kind == El.TEXT ? e.text : e.id + (e.row == null ? "" : e.row.name)) + "|" + (e.r.left > 1000);
            Integer n = seen.merge(k, 1, Integer::sum);
            e.key = k + n;
            p.spots.put(e.key, e.src);
        }
        return p;
    }

    /** righe accavallate: l'elenco è stato letto mentre si riposizionava */
    private static boolean overlaps(Page p) {
        for (Row a : p.rows) for (Row b : p.rows)
            if (a != b && a.clip == b.clip && b.r.top >= a.r.top && b.r.top < a.r.bottom - 14 && b.r.left < a.r.right && a.r.left < b.r.right
                    && (b.r.top > a.r.top || p.rows.indexOf(b) > p.rows.indexOf(a))) return true;
        return false;
    }

    private long partialSince;
    private Page lastPartial;

    /** elenco letto mentre l'app originale lo stava riempiendo: un vuoto tra le righe o molte righe in meno di prima */
    private boolean partial(Page p) {
        // riga già spostata ma contenuto ancora al posto di prima
        for (El e : p.els) if (e.row != null && e.row.clip == p.active && !e.cut && e.row.r.top > p.active.top && e.row.r.bottom < p.active.bottom
                && (e.r.centerY() < e.row.r.top - 4 || e.r.centerY() > e.row.r.bottom + 4)) return true;
        List<Rect> in = new ArrayList<>();
        for (Row x : p.rows) if (x.clip == p.active) in.add(x.r);
        int rows = in.size();
        for (El e : p.els) if (e.row == null && e.clip == p.active) in.add(e.r);
        in.sort((a, b) -> a.top - b.top);
        int end = -1;
        for (Rect r : in) {
            if (end < 0 ? p.mode == Page.FULL && r.top > 420 : r.top - end > 100) return true;
            end = Math.max(end, r.bottom);
        }
        Page o = previous;
        if (o == null || o.window != p.window || !o.title.equals(p.title)) return false;
        int before = 0;
        for (Row x : o.rows) if (x.clip == o.active) before++;
        return rows < before - 1;
    }

    private static boolean same(Page a, Page b) {
        return a != null && b != null && a.window == b.window && a.title.equals(b.title) && a.spots.equals(b.spots);
    }

    /**
     * impostazioni google: le pagine scorrono in orizzontale. si tengono solo quella attiva e la sua anteprima
     * e si mettono sempre nella stessa posizione: lo scorrimento lo anima onda, senza stati intermedi.
     */
    private static boolean columns(Page p) {
        Rect a = null;
        for (Row x : p.rows) if (x.focused && x.clip != null) a = x.clip;
        if (a == null) for (Rect l : p.lists) if (a == null || Math.abs(l.left - 220) < Math.abs(a.left - 220)) a = l;
        if (a == null || a.width() < 640) return false;
        Rect b = null;
        for (Rect l : p.lists) if (l != a && l.left - a.left > 900 && l.left - a.left < 1100) b = l;
        p.moving = Math.abs(a.left - 220) > 3; // la pagina sta ancora entrando
        Rect fa = a, fb = b;
        p.rows.removeIf(x -> x.clip != fa && (fb == null || x.clip != fb));
        String title = "", next = "";
        for (java.util.Iterator<El> i = p.els.iterator(); i.hasNext(); ) {
            El e = i.next();
            boolean inA = e.clip == fa || e.clip == null && e.r.left >= fa.left && e.r.left < fa.right;
            boolean inB = !inA && fb != null && (e.clip == fb || e.clip == null && e.r.left >= fb.left);
            if (!inA && !inB) { i.remove(); continue; }
            if (e.id.equals("decor_title")) { if (inA) title = e.text; else next = e.text; }
            e.r.offset(inA ? 220 - fa.left : 1228 - fb.left, 0);
        }
        for (Row x : p.rows) x.r.offset(x.clip == fa ? 220 - fa.left : 1228 - fb.left, 0);
        fa.offsetTo(220, fa.top);
        if (fb != null) fb.offsetTo(1228, fb.top);
        p.title = title; p.next = next; p.active = fa;
        return !title.isEmpty();
    }

    private void walk(AccessibilityNodeInfo n, Row row, Rect clip, Page p, int depth) {
        if (n == null || depth > 40 || ++p.nodes > 900 || !n.isVisibleToUser()) return;
        String cls = String.valueOf(n.getClassName());
        String id = n.getViewIdResourceName();
        id = id == null ? "" : id.substring(id.indexOf('/') + 1);
        // i pulsanti delle pagine di conferma sono tecnicamente campi di testo, e solo mentre si scrive hanno il focus
        boolean button = id.startsWith("guidedactions_item") && !n.isPassword() && !n.isFocused();
        if (n.isPassword() || !button && (n.isEditable() || cls.endsWith("EditText")) || cls.endsWith("WebView")) { p.secret = true; return; }
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        int kids = n.getChildCount();
        boolean list = cls.endsWith("RecyclerView") || cls.endsWith(".ScrollView") || cls.endsWith("ListView") || n.isScrollable() && !cls.endsWith("HorizontalScrollView");
        if (list) {
            clip = r;
            if (r.height() > 60 && r.width() > 60) p.lists.add(r);
        }
        if (row == null && !list && r.height() < 460 && r.width() < 1200 && kids > 0 && (n.isClickable() || n.isFocusable())) {
            row = new Row();
            row.r.set(r); row.clip = clip; row.enabled = n.isEnabled();
            p.rows.add(row);
        }
        if (row != null && (n.isFocused() || depth > 0 && n.isSelected() && p.mode == Page.SIDE)) row.focused = true;

        CharSequence tx = n.getText();
        El e = null;
        boolean slider = id.startsWith("progress_bar_element"), toggle = id.equals("list_switch") && !hasText(n, 0);
        if (kids == 0 || n.isCheckable() || slider || toggle) {
            if (n.isCheckable()) {
                e = el(cls.endsWith("RadioButton") ? El.RADIO : cls.endsWith("CheckBox") || cls.endsWith("CheckedTextView") ? El.CHECK : El.SWITCH);
                e.on = n.isChecked();
            } else if (slider || cls.endsWith("SeekBar") || cls.endsWith("ProgressBar") && r.width() > 150) {
                e = el(El.SLIDER);
                AccessibilityNodeInfo.RangeInfo ri = n.getRangeInfo();
                if (ri != null && ri.getMax() > ri.getMin()) e.frac = (ri.getCurrent() - ri.getMin()) / (ri.getMax() - ri.getMin());
            } else if (toggle) e = el(El.TOGGLE);
            else if (id.equals("view_element_switch_left")) e = el(El.LEFT);
            else if (id.equals("view_element_switch_right")) e = el(El.RIGHT);
            else if (tx != null && tx.toString().trim().length() > 0) { e = el(El.TEXT); e.text = tx.toString().trim(); }
            else if (cls.endsWith("ImageView") && r.width() >= 16 && r.height() >= 16) e = el(El.IMAGE);
        }
        if (e != null) {
            e.id = id; e.r.set(r); e.row = row; e.clip = clip;
            e.enabled = n.isEnabled() && (row == null || row.enabled);
            if (e.kind == El.TEXT) {
                if (id.equals("page_title") && p.title.isEmpty()) { p.mode = Page.SIDE; p.title = e.text; }
                else if (id.equals("guidance_title")) { p.mode = Page.GUIDE; p.title = e.text; }
                
            }
            p.els.add(e);
        }
        if (slider || toggle || n.isCheckable() && kids > 0 && e != null) return;
        for (int i = 0; i < kids; i++) walk(n.getChild(i), row, clip, p, depth + 1);
    }

    /** selettore tcl con frecce e valore (ha del testo) oppure interruttore (non ne ha) */
    private static boolean hasText(AccessibilityNodeInfo n, int d) {
        if (n == null || d > 4) return false;
        if (n.getText() != null && n.getText().length() > 0) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (hasText(n.getChild(i), d + 1)) return true;
        return false;
    }

    private static El el(int kind) { El e = new El(); e.kind = kind; return e; }

    // ---- parti che non sono testo: icone, cursori e interruttori tcl letti dall'immagine della finestra ----

    private final Map<String, Bitmap> icons = new ConcurrentHashMap<>();
    private final Map<String, Boolean> tints = new ConcurrentHashMap<>();
    private final Map<String, Float> sliders = new ConcurrentHashMap<>();
    private final Map<String, float[]> ranges = new ConcurrentHashMap<>();
    private final Map<String, Boolean> dims = new ConcurrentHashMap<>();
    private final Map<String, Boolean> toggles = new ConcurrentHashMap<>();
    private final Map<String, Integer> blank = new ConcurrentHashMap<>(); // zone lette senza trovare un'icona
    private volatile int tries; // letture extra per le immagini, azzerate a ogni tasto o cambio pagina
    private volatile boolean toggleDirty;
    private volatile long lastShot;
    private long titleAt;             // da quando è aperta la pagina: le icone si leggono ad animazione finita
    private String lastTitle = "";
    private int lastWindow;
    private final Map<String, Long> iconAt = new ConcurrentHashMap<>();

    private static String imgKey(Page p, El e) { return (p.mode == Page.FULL && e.r.left > 1000 ? p.next : p.title) + "|" + (e.row == null ? e.r.left + "," + e.r.top : e.row.name) + "|" + e.id; }

    private static String value(Page p, El e) {
        for (El x : p.els) if (x.row == e.row && x.kind == El.TEXT && x.id.contains("right_text")) return x.text;
        return "";
    }

    private void fill(Page p) {
        for (El e : p.els) {
            if (e.kind == El.IMAGE) {
                String k = imgKey(p, e);
                e.img = icons.get(k);
                e.tint = Boolean.TRUE.equals(tints.get(k));
            } else if (e.kind == El.SLIDER && e.frac < 0) {
                String k = imgKey(p, e);
                float[] g = ranges.get(k);
                try {
                    if (g != null) { e.frac = clamp((Float.parseFloat(value(p, e)) - g[0]) / (g[1] - g[0])); continue; }
                } catch (NumberFormatException ignored) { }
                Float f = sliders.get(k);
                e.frac = f == null ? -1 : f;
            } else if (e.kind == El.TEXT && e.row != null && !e.row.focused && p.mode == Page.SIDE) {
                if (Boolean.TRUE.equals(dims.get(p.title + "|" + e.row.name))) e.enabled = false;
            } else if (e.kind == El.TOGGLE) e.on = Boolean.TRUE.equals(toggles.get(imgKey(p, e)));
        }
    }

    private static float clamp(float f) { return Math.max(0, Math.min(1, f)); }

    /** una foto della finestra originale costa molto: solo a pagina ferma e solo se manca qualcosa */
    private void pictures(Page p, long now) {
        if (Build.VERSION.SDK_INT < 34) return;
        boolean need = false;
        for (El e : p.els) {
            if (e.cut) continue;
            String k = imgKey(p, e);
            if (e.kind == El.IMAGE) need |= blank.getOrDefault(k, 0) < 2 && (!icons.containsKey(k) || iconAt.getOrDefault(k, 9999L) < 900 && now - titleAt < 4000);
            else if (e.kind == El.SLIDER) need |= e.frac < 0 || !ranges.containsKey(k) && lastKey > lastShot;
            else if (e.kind == El.TOGGLE) need |= toggleDirty || !toggles.containsKey(k);
            else if (e.kind == El.TEXT && p.mode == Page.SIDE && e.row != null && !e.row.focused && e.text.equals(e.row.name)) need |= !dims.containsKey(p.title + "|" + e.row.name);
        }
        if (!need || tries >= 12) return;
        long wait = Math.max(Math.max(lastKey + 330, titleAt + 480), lastShot + 420) - now;
        if (wait <= 0 && !same(p, previous)) wait = 130; // deve risultare identica in due letture di seguito
        tries++;
        if (wait > 0) { bg.removeCallbacks(late); bg.postDelayed(late, wait + 5); return; }
        shoot(p);
    }

    private void shoot(Page p) {
        long at = lastShot = SystemClock.uptimeMillis();
        s.takeScreenshotOfWindow(p.window, shotBg::post, new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult res) {
                try {
                    Bitmap hw = Bitmap.wrapHardwareBuffer(res.getHardwareBuffer(), res.getColorSpace());
                    if (hw == null || lastKey > at) { res.getHardwareBuffer().close(); return; } // nel frattempo la pagina si è mossa
                    Bitmap b = hw.copy(Bitmap.Config.ARGB_8888, false);
                    res.getHardwareBuffer().close();
                    if (b.getWidth() != 1920) return;
                    // la foto vale solo se intanto non si è mosso nulla
                    AccessibilityNodeInfo r = root(AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID);
                    Page after = isSettings(r) ? read(r) : null;
                    if (lastKey > at || !same(p, after)) { b.recycle(); request(150); return; }
                    toggleDirty = false;
                    for (El e : p.els) if (!e.cut) sample(p, e, b);
                    b.recycle();
                    request(0);
                } catch (Exception e) { Log.w("OndaSkin", "immagini", e); }
            }
            @Override public void onFailure(int code) { }
        });
    }

    private void sample(Page p, El e, Bitmap b) {
        Rect r = new Rect(e.src);
        if (!r.intersect(0, 0, b.getWidth(), b.getHeight())) return;
        String k = imgKey(p, e);
        if (e.kind == El.TEXT) {
            // tcl non segnala le voci disattivate: si riconoscono dal testo spento
            if (p.mode != Page.SIDE || e.row == null || e.row.focused || !e.text.equals(e.row.name)) return;
            int m = 0;
            for (int y = r.top; y < r.bottom; y += 2) for (int x = r.left; x < Math.min(r.right, r.left + 120); x++) m = Math.max(m, Color.green(b.getPixel(x, y)));
            dims.put(p.title + "|" + e.row.name, m < 140);
            return;
        }
        if (e.kind == El.SLIDER && r.width() > 100) {
            // il pomello è più alto della barra: si cerca dove cambia il colore appena sopra la barra
            int y = r.centerY() - 7, bgc = b.getPixel(r.left + 2, Math.max(0, r.top - 3)), first = -1, lastX = -1;
            for (int x = r.left; x < r.right; x++) if (diff(b.getPixel(x, y), bgc) > 60) { if (first < 0) first = x; lastX = x; }
            if (first < 0 || lastX - first > 60) return;
            float half = (lastX - first) / 2f, f = clamp((first - r.left) / (float) Math.max(1, r.width() - 2 * half));
            sliders.put(k, f);
            try {
                float v = Float.parseFloat(value(p, e));
                for (float[] g : new float[][]{{0, 100}, {-50, 50}, {0, 50}, {0, 20}, {-20, 20}, {0, 10}, {-10, 10}, {-5, 5}, {0, 5}, {0, 3}})
                    if (v >= g[0] && v <= g[1] && Math.abs((v - g[0]) / (g[1] - g[0]) - f) < .025f) { ranges.put(k, g); return; }
                ranges.remove(k);
            } catch (NumberFormatException ignored) { }
        } else if (e.kind == El.TOGGLE) {
            toggles.put(k, lum(b, r, .68f, .92f) > lum(b, r, .08f, .32f));
        } else if (e.kind == El.IMAGE && (!icons.containsKey(k) || iconAt.getOrDefault(k, 0L) < 900)) {
            // una lettura troppo vicina all'apertura viene rifatta a pagina ferma
            iconAt.put(k, SystemClock.uptimeMillis() - titleAt);
            icon(k, b, r, e.row != null && e.row.focused);
        }
    }

    private static int diff(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b));
    }

    private static float lum(Bitmap b, Rect r, float x0, float x1) {
        float t = 0; int n = 0, y = r.centerY();
        for (int x = r.left + (int) (r.width() * x0); x < r.left + r.width() * x1; x++) { int c = b.getPixel(x, y); t += Color.red(c) + Color.green(c) + Color.blue(c); n++; }
        return n == 0 ? 0 : t / n;
    }

    /** ritaglia un'icona: se è a un solo colore si tiene la forma e la si ricolora, altrimenti resta com'è */
    private void icon(String k, Bitmap b, Rect r, boolean focused) {
        int w = r.width(), h = r.height();
        int[] a = new int[w * h];
        b.getPixels(a, 0, w, r.left, r.top, w, h);
        boolean small = w < 60; // icone piccole: nessun cerchio attorno
        int base = small ? a[0] : a[(int) (h * .14f) * w + w / 2];
        int max = 0, blue = 0; long sat = 0, n = 0;
        float[] hsv = new float[3];
        float rad = small ? w + h : Math.min(w, h) / 2f - 3;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (Math.hypot(x - w / 2f, y - h / 2f) > rad) continue;
            int c = a[y * w + x], d = diff(c, base);
            max = Math.max(max, d);
            if (d > 90) { Color.colorToHSV(c, hsv); sat += (long) (hsv[1] * 100); n++; if (hsv[0] > 195 && hsv[0] < 240) blue++; }
        }
        if (max < 60 || n < 12) { blank.merge(k, 1, Integer::sum); return; } // niente da mostrare (o pagina non ancora pronta)
        // sulla voce selezionata l'originale colora l'icona di blu: è comunque a un solo colore
        int bl = Color.red(base) + Color.green(base) + Color.blue(base);
        Color.colorToHSV(base, hsv);
        boolean plain = bl < 270 || focused && bl > 600 && hsv[1] < .3f; // fondo delle icone di sistema
        boolean mono = plain && (sat / n < 34 || focused && blue > n * .93f);
        if (mono) for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            boolean in = Math.hypot(x - w / 2f, y - h / 2f) <= rad;
            a[i] = in ? Math.min(255, Math.max(0, (diff(a[i], base) - 14) * 255 / Math.max(1, max - 14))) << 24 | 0xFFFFFF : 0;
        }
        tints.put(k, mono);
        icons.put(k, HomeView.gpu(Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888)));
        if (icons.size() > 400) { icons.clear(); tints.clear(); }
    }

    // ---- finestre ----

    private void show(Page p) {
        if (covering || !enabled(s)) return;
        if (p.mode == Page.SIDE && SystemClock.uptimeMillis() < backUntil) return; // pannello che si sta chiudendo
        // con onda tv in primo piano può esserci solo un pannello laterale: una pagina intera è già vecchia
        if (homeVisible && p.mode != Page.SIDE && SystemClock.uptimeMillis() > expectUntil) return;
        main.removeCallbacks(removal);
        live = true;
        if (p.mode == Page.FULL && p.title.equals("Impostazioni") && !p.rows.isEmpty() && p.rows.get(0).focused) opening = p;
        if (p.mode == Page.FULL) lastFull = p;
        boolean first = !active;
        active = true;
        if (first) startWatch();
        if (p.mode == Page.SIDE) {
            side.view.page(p);
            side.place(p.panel.left, p.panel.right);
            full.remove();
        } else {
            full.view.page(p);
            full.place(0, 1920);
            side.remove();
        }
    }

    // ---- velo durante la chiusura di un'app ----

    void cover(String text) {
        covering = true;
        epoch++;
        main.removeCallbacks(removal);
        full.view.cover(text);
        full.place(0, 1920);
        side.remove();
    }

    void coverText(String t) { full.view.cover(t); }

    void uncover() { covering = false; active = false; removal.run(); }
}
