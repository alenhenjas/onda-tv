package com.onda.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * disegna una pagina delle impostazioni in stile onda.
 * ogni riga viene preparata una volta sola (normale e selezionata) e poi solo spostata dalla gpu:
 * durante le animazioni non si misura testo e non si crea nulla.
 */
final class SkinView extends View {
    private static final int DARK = 0xFF0B1020, BLUE = 0xFF2F7BFF;

    /** riga (o testo libero) già pronta */
    private static final class Block {
        String key;
        Skin.Row row;
        final List<Skin.El> moving = new ArrayList<>(); // interruttori e cursori: si animano
        List<Skin.El> els;
        String sign;
        RenderNode normal, focused; // la versione selezionata si prepara solo quando serve
        final Rect r = new Rect(); // posizione di arrivo
        Rect clip;
        float y;                   // posizione disegnata
        boolean preview, enabled = true, seen;
    }

    private final Typeface regular, medium, semibold;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF q = new RectF();
    private final Path path = new Path();
    private static volatile Bitmap bg;
    private Shader panel;

    private Skin.Page page;
    private List<Block> blocks = new ArrayList<>();
    private String cover, waiting;
    private float ox;
    private float offset;                      // scorrimento dell'elenco ancora da completare
    private float slide, in = 1;               // cambio pagina: scorrimento e dissolvenza
    private long last;
    private final RectF hl = new RectF(), hlTo = new RectF();
    private boolean hlOn, scrolls;
    private Block sel;
    private String guess;                      // riga prevista dopo un tasto, in attesa di conferma
    private long guessUntil;
    private final Map<String, Float> vals = new HashMap<>();
    /** disegni già pronti: valgono finché il contenuto della riga non cambia */
    private final Map<String, RenderNode> nodes = new LinkedHashMap<String, RenderNode>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, RenderNode> e) { return size() > 160; }
    };

    SkinView(Context c) {
        super(c);
        regular = HomeView.face(c, 400); medium = HomeView.face(c, 500); semibold = HomeView.face(c, 600);
    }

    void origin(float x) { ox = x; }

    void clear() {
        page = null; cover = null; waiting = null; blocks = new ArrayList<>();
        hlOn = false; sel = null; guess = null; vals.clear(); slide = 0; offset = 0; in = 1; last = 0;
    }

    void waiting(String title) { clear(); waiting = title; invalidate(); }

    void cover(String s) { if (cover == null) clear(); cover = s; invalidate(); }

    // ---- nuova pagina ----

    void page(Skin.Page n) {
        Skin.Page old = page;
        boolean change = old == null || !old.title.equals(n.title) || old.mode != n.mode;
        if (change) {
            boolean fromWait = waiting != null && waiting.equals(n.title);
            slide = old == null ? 0 : n.title.equals(old.next) ? 1 : old.title.equals(n.next) ? -1 : n.mode == Skin.Page.SIDE ? .35f : 0;
            in = fromWait ? .6f : .25f;
            hlOn = false; guess = null; scrolls = false; vals.clear();
        }
        cover = null; waiting = null;
        page = n;

        Map<String, Block> before = new HashMap<>();
        if (!change) for (Block b : blocks) before.put(b.key, b);
        List<Block> out = new ArrayList<>();
        Map<Skin.Row, Block> byRow = new HashMap<>();
        Map<Block, List<Skin.El>> parts = new LinkedHashMap<>();
        Map<String, Integer> count = new HashMap<>();
        for (Skin.El e : n.els) {
            Block b = e.row == null ? null : byRow.get(e.row);
            if (b == null) {
                b = new Block();
                b.row = e.row;
                b.r.set(e.row == null ? e.r : e.row.r);
                b.clip = e.clip;
                b.enabled = e.row == null || e.row.enabled;
                b.preview = n.mode == Skin.Page.FULL && b.r.left > 1000;
                String k = (b.preview ? "a" : "p") + (e.row == null ? "t" + e.text : "r" + e.row.name);
                b.key = k + "#" + count.merge(k, 1, Integer::sum);
                if (e.row != null) byRow.put(e.row, b);
                parts.put(b, new ArrayList<>());
                out.add(b);
            }
            parts.get(b).add(e);
        }
        sel = null;
        // l'elenco scorre tutto insieme, con un solo spostamento: le righe non possono mai accavallarsi
        Map<Integer, Integer> votes = new HashMap<>();
        int best = 0, shift = 0, shared = 0;
        for (Block b : out) {
            Block o = before.get(b.key);
            if (o == null || b.preview || b.row == null || b.clip == null) continue;
            shared++;
            int d = o.r.top - b.r.top, v = votes.merge(d, 1, Integer::sum);
            if (v > best) { best = v; shift = d; }
        }
        if (change || shared == 0) offset = 0;
        else if (best * 2 <= shared) offset = 0; // righe inserite o tolte: si mostra subito la posizione giusta
        else if (shift != 0) {
            offset = Math.max(-260, Math.min(260, offset + shift));
            if (Math.abs(shift) > 4) scrolls = true;
        }
        for (Block b : out) {
            b.y = b.r.top;
            build(b, parts.get(b));
            if (b.row != null && b.row.focused) sel = b;
        }
        blocks = out;

        // la previsione resta finché la lettura non la conferma o scade
        if (guess != null) {
            Block g = null;
            for (Block b : out) if (b.key.equals(guess)) g = b;
            if (g == null || g == sel || SystemClock.uptimeMillis() > guessUntil) guess = null;
            else sel = g;
        }
        invalidate();
    }

    /** la selezione si muove subito al tasto; la lettura successiva conferma o corregge */
    void predict(int dy) {
        if (page == null || sel == null || scrolls || slide != 0) return;
        Block best = null;
        for (Block b : blocks) {
            if (b.row == null || b.row.bare || b.preview != sel.preview || b == sel) continue;
            int d = (b.r.top - sel.r.top) * dy;
            if (d > 10 && (best == null || d < (best.r.top - sel.r.top) * dy)) best = b;
        }
        // vicino al bordo l'elenco scorrerà: meglio aspettare la posizione vera
        if (best == null || best.clip != null && (best.r.top < best.clip.top || best.r.bottom > best.clip.bottom - 4)) return;
        sel = best;
        guess = best.key;
        guessUntil = SystemClock.uptimeMillis() + 260;
        invalidate();
    }

    // ---- preparazione delle righe ----

    private void build(Block b, List<Skin.El> els) {
        StringBuilder k = new StringBuilder();
        k.append(b.key).append(' ').append(b.r.width()).append('x').append(b.r.height()).append(b.row == null ? 't' : b.row.bare ? 'b' : 'r').append(b.enabled);
        for (Skin.El e : els) {
            boolean moves = e.kind == Skin.El.SWITCH || e.kind == Skin.El.TOGGLE || e.kind == Skin.El.SLIDER;
            if (moves) { b.moving.add(e); continue; }
            k.append('|').append(e.kind).append(e.id).append(e.text).append(e.r.left - b.r.left).append(',').append(e.r.top - b.r.top)
                    .append(',').append(e.r.width()).append(',').append(e.r.height()).append(e.on).append(e.enabled)
                    .append(e.img == null ? 0 : System.identityHashCode(e.img)).append(e.tint);
        }
        // una riga tagliata dal bordo va disegnata come se fosse intera
        if (b.clip != null) k.append(b.r.top <= b.clip.top).append(b.r.bottom >= b.clip.bottom);
        String key = k.toString();
        b.normal = node(key + "N", b, els, 0);
        b.els = els;
        b.sign = key;
    }

    private RenderNode node(String key, Block b, List<Skin.El> els, float f) {
        RenderNode n = nodes.get(key);
        if (n != null && n.hasDisplayList()) return n;
        n = new RenderNode("riga");
        int m = 60, w = b.r.width() + 2 * m, h = b.r.height() + 2 * m;
        if (b.row == null) w = Math.max(w, 760);
        n.setPosition(0, 0, w, h);
        n.setClipToBounds(false);
        n.setHasOverlappingRendering(false);
        Canvas c = n.beginRecording(w, h);
        try {
            c.translate(m, m);
            if (f == 0 && b.row != null && !b.row.bare) card(c, 0, 3, b.r.width(), b.r.height() - 3, 0, b.enabled ? 1 : .5f);
            c.translate(-b.r.left, -b.r.top);
            int fg = f == 0 ? 0xFFFFFFFF : DARK;
            for (Skin.El e : els) fixed(c, e, els, fg, f, e.enabled ? 1 : .42f);
        } finally { n.endRecording(); }
        nodes.put(key, n);
        return n;
    }

    private void draw(Canvas c, RenderNode n, Block b, float a) {
        if (n == null) return;
        n.setAlpha(a);
        n.setTranslationX(b.r.left - 60);
        n.setTranslationY(b.y - 60);
        c.drawRenderNode(n);
    }

    // ---- fotogramma ----

    private static float to(float v, float target, float dt, float speed, float eps) {
        float n = v + (target - v) * (1 - (float) Math.exp(-speed * dt));
        return Math.abs(target - n) < eps ? target : n;
    }

    private RectF box(float l, float t, float r, float b) { q.set(l, t, r, b); return q; }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = last == 0 ? 1 / 60f : Math.min(.04f, (now - last) / 1e9f);
        float k = getResources().getDisplayMetrics().widthPixels / 1920f;
        c.save();
        c.scale(k, k);
        c.translate(-ox, 0);
        boolean busy = false;
        if (cover != null) { back(c); drawCover(c); busy = true; }
        else if (page == null) { back(c); if (waiting != null) skeleton(c); }
        else busy = drawPage(c, dt);
        c.restore();
        last = busy ? now : 0;
        if (busy) postInvalidateOnAnimation();
    }

    static void prepare() { if (bg == null) bg = HomeView.gpu(HomeView.background()); }

    private void back(Canvas c) {
        prepare();
        p.setShader(null); p.setAlpha(255);
        c.drawBitmap(bg, 0, 0, p);
    }

    /** struttura della pagina mentre l'app originale si apre */
    private void skeleton(Canvas c) {
        t.setTypeface(semibold); t.setTextSize(48); t.setColor(0xFFFFFFFF);
        c.drawText(waiting, 260, 181, t);
        if (!waiting.isEmpty()) for (int i = 0; i < 6; i++) card(c, 220, 322 + i * 129, 900, 322 + i * 129 + 114, 0, .8f - i * .11f);
    }

    private boolean drawPage(Canvas c, float dt) {
        boolean busy = false;
        Skin.Page g = page;
        if (g.mode == Skin.Page.SIDE) {
            if (panel == null) panel = new LinearGradient(0, 0, 0, 1080, new int[]{0xFF0A1C52, 0xFF070D2A, 0xFF05202F}, null, Shader.TileMode.CLAMP);
            p.setAlpha(255); p.setShader(panel);
            c.drawRect(g.panel.left, 0, g.panel.right, 1080, p);
            p.setShader(null);
            p.setColor(0x40FFFFFF);
            float x = g.panel.left == 0 ? g.panel.right - 1.5f : g.panel.left;
            c.drawRect(x, 0, x + 1.5f, 1080, p);
        } else back(c);
        slide = to(slide, 0, dt, 15, .003f);
        in = to(in, 1, dt, 14, .01f);
        busy |= slide != 0 || in != 1;
        c.save();
        c.translate(slide * (g.mode == Skin.Page.SIDE ? 70 : 260), 0);

        offset = to(offset, 0, dt, 20, .4f);
        busy |= offset != 0;
        for (Block b : blocks) b.y = b.r.top + (b.preview || b.clip == null ? 0 : offset);

        if (sel != null) {
            hlTo.set(sel.r.left, sel.y + 3, sel.r.right, sel.y + sel.r.height() - 3);
            if (!hlOn) { hl.set(hlTo); hlOn = true; }
            else {
                hl.left = to(hl.left, hlTo.left, dt, 26, .4f); hl.right = to(hl.right, hlTo.right, dt, 26, .4f);
                hl.top = to(hl.top, hlTo.top, dt, 26, .4f); hl.bottom = to(hl.bottom, hlTo.bottom, dt, 26, .4f);
                busy |= !hl.equals(hlTo);
            }
        }

        Rect clip = null;
        boolean clipped = false, light = false;
        // prima le righe ferme, poi l'evidenziazione, poi la riga selezionata (stesso ritaglio dell'elenco)
        for (int pass = 0; pass < 2; pass++) {
            for (Block b : blocks) {
                float near = b.row == null || b.preview != (sel != null && sel.preview) || sel == null ? 0 : near(b);
                if (pass == 1 && near <= 0) continue;
                if (!clipped || clip != b.clip) {
                    if (clipped) c.restore();
                    c.save();
                    clip = b.clip; clipped = true;
                    if (clip != null) c.clipRect(clip.left - 40, clip.top > 60 ? clip.top : 0, clip.right + 40, clip.bottom);
                }
                if (pass == 1 && !light && sel != null) { card(c, hl.left, hl.top, hl.right, hl.bottom, 1, in); light = true; }
                float a = in * (b.preview && (sel == null || !sel.preview) ? .5f : 1);
                // android butta il contenuto di un disegno rimasto fuori anche per un solo fotogramma: si resta sempre
                // nell'albero (trasparenti) e, se è successo, si prepara di nuovo
                if (pass == 0 && !b.normal.hasDisplayList()) b.normal = node(b.sign + "N", b, b.els, 0);
                if (pass == 0) { draw(c, b.normal, b, a * (1 - near)); if (near == 0) busy |= widgets(c, b, 0, a, dt); }
                else { if (b.focused == null || !b.focused.hasDisplayList()) b.focused = node(b.sign + "F", b, b.els, 1);
                    draw(c, b.focused, b, a * near); busy |= widgets(c, b, near, a, dt); }
            }
            if (clipped) { c.restore(); clipped = false; }
        }
        c.restore();
        return busy;
    }

    /** quanto l'evidenziazione copre già la riga: il testo cambia colore insieme a lei */
    private float near(Block b) {
        float h = b.r.height() - 6, o = Math.min(hl.bottom, b.y + b.r.height() - 3) - Math.max(hl.top, b.y + 3);
        float v = Math.max(0, Math.min(1, o / Math.max(1, h)));
        return v > .97f ? 1 : v < .03f ? 0 : v;
    }

    private void drawCover(Canvas c) {
        t.setTypeface(medium); t.setTextSize(34);
        float w = Math.max(460, t.measureText(cover) + 120);
        c.save();
        c.translate(960, 540);
        card(c, -w / 2, -110, w / 2, 110, 0, 1);
        t.setColor(0xFFFFFFFF);
        c.drawText(cover, -t.measureText(cover) / 2, 62, t);
        float a = (System.nanoTime() / 1_000_000L) % 1000 * .36f;
        stroke(0x33FFFFFF, 5, 1);
        c.drawCircle(0, -28, 30, p);
        stroke(0xFFFFFFFF, 5, 1);
        c.drawArc(box(-30, -58, 30, 2), a, 90, false, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private void card(Canvas c, float l, float tp, float r, float b, float f, float a) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(f > 0 ? 0xFFF6F8FF : 0x1CFFFFFF);
        p.setAlpha((int) (p.getAlpha() * a));
        c.drawRoundRect(box(l, tp, r, b), 26, 26, p);
        if (f == 0) {
            stroke(0xFFFFFFFF, 1.4f, .18f * a);
            c.drawRoundRect(box(l + .7f, tp + .7f, r - .7f, b - .7f), 26, 26, p);
            p.setStyle(Paint.Style.FILL);
        }
        p.setAlpha(255);
    }

    // ---- interruttori e cursori ----

    private boolean widgets(Canvas c, Block b, float f, float a, float dt) {
        if (b.moving.isEmpty()) return false;
        boolean busy = false;
        c.save();
        c.translate(0, b.y - b.r.top);
        for (Skin.El e : b.moving) {
            Rect r = e.r;
            float al = a * (e.enabled ? 1 : .42f);
            if (e.kind == Skin.El.SLIDER) {
                if (e.frac < 0 || e.cut) continue;
                float v = anim(e.key, e.frac, dt), cy = r.exactCenterY(), l = r.left + 4, w = r.width() - 8;
                fill(HomeView.mix(0x33FFFFFF, 0x26000000, f), al);
                c.drawRoundRect(box(l, cy - 4, l + w, cy + 4), 4, 4, p);
                fill(HomeView.mix(0xFFFFFFFF, BLUE, f), al);
                c.drawRoundRect(box(l, cy - 4, l + w * v, cy + 4), 4, 4, p);
                float kx = l + 13 + (w - 26) * v;
                c.drawCircle(kx, cy, 14, p);
                if (f > 0) { fill(0xFFFFFFFF, al * f); c.drawCircle(kx, cy, 9, p); }
                busy |= v != e.frac;
            } else {
                float v = anim(e.key, e.on ? 1 : 0, dt), w = 74, h = 42, l = r.right - w - 2, tp = r.exactCenterY() - h / 2;
                fill(HomeView.mix(HomeView.mix(0x40FFFFFF, 0x33000000, f), 0xFF34C759, v), al);
                c.drawRoundRect(box(l, tp, l + w, tp + h), h / 2, h / 2, p);
                fill(0xFFFFFFFF, al);
                c.drawCircle(l + h / 2 + (w - h) * v, tp + h / 2, h / 2 - 4, p);
                busy |= v != (e.on ? 1 : 0);
            }
        }
        c.restore();
        p.setAlpha(255);
        return busy;
    }

    private void fill(int color, float a) {
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(color); p.setAlpha((int) (p.getAlpha() * a));
    }

    private void stroke(int color, float w, float a) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(w); p.setShader(null);
        p.setColor(color); p.setAlpha((int) (p.getAlpha() * a));
    }

    private float anim(String k, float target, float dt) {
        Float v = vals.get(k);
        if (v != null && v == target) return target;
        float n = v == null ? target : to(v, target, dt, 22, .004f);
        vals.put(k, n);
        return n;
    }

    // ---- parti fisse della riga ----

    private void fixed(Canvas c, Skin.El e, List<Skin.El> els, int fg, float f, float a) {
        Rect r = e.r;
        switch (e.kind) {
            case Skin.El.TEXT: text(c, e, els, fg, f, a); return;
            case Skin.El.IMAGE: {
                boolean circle = r.width() >= 60 && r.width() <= 90 && e.row != null;
                if (circle && (e.img == null || e.tint)) {
                    fill(f > 0 ? 0x1F2F7BFF : 0x24FFFFFF, a);
                    c.drawCircle(r.exactCenterX(), r.exactCenterY(), r.width() / 2f - 2, p);
                }
                if (e.img == null) return;
                fill(0xFF000000, a);
                if (e.tint) p.setColorFilter(new PorterDuffColorFilter(f > 0 ? 0xFF1656E0 : 0xFFFFFFFF, PorterDuff.Mode.SRC_IN));
                c.save();
                if (!e.tint) { path.rewind(); path.addRoundRect(box(r.left, r.top, r.right, r.bottom), r.height() * .22f, r.height() * .22f, Path.Direction.CW); c.clipPath(path); }
                c.drawBitmap(e.img, null, box(r.left, r.top, r.right, r.bottom), p);
                c.restore();
                p.setColorFilter(null); p.setAlpha(255);
                return;
            }
            case Skin.El.RADIO: case Skin.El.CHECK: {
                float cx = r.exactCenterX(), cy = r.exactCenterY();
                if (e.on) {
                    fill(BLUE, a);
                    c.drawCircle(cx, cy, 21, p);
                    stroke(0xFFFFFFFF, 4, a);
                    c.drawLines(new float[]{cx - 9, cy + 1, cx - 3, cy + 7, cx - 3, cy + 7, cx + 9, cy - 7}, p);
                } else { stroke(f > 0 ? 0x59000000 : 0x80FFFFFF, 2.5f, a); c.drawCircle(cx, cy, 19, p); }
                break;
            }
            case Skin.El.LEFT: case Skin.El.RIGHT: {
                float d = e.kind == Skin.El.LEFT ? 1 : -1, cx = r.exactCenterX(), cy = r.exactCenterY();
                stroke(fg, 3.4f, a * .75f);
                c.drawLines(new float[]{cx + 4 * d, cy - 8, cx - 4 * d, cy, cx - 4 * d, cy, cx + 4 * d, cy + 8}, p);
                break;
            }
        }
        p.setStyle(Paint.Style.FILL); p.setAlpha(255);
    }

    private void text(Canvas c, Skin.El e, List<Skin.El> els, int fg, float f, float a) {
        Rect r = e.r;
        String id = e.id;
        boolean heading = id.equals("decor_title") || id.equals("page_title") || id.equals("guidance_title");
        boolean minor = id.contains("summary") || id.contains("description") || id.contains("breadcrumb") || id.contains("info");
        boolean section = !heading && e.row == null && !minor && r.height() < 32;
        float size, line;
        if (heading) { size = id.equals("page_title") ? 42 : 48; line = id.equals("page_title") ? 57 : 78; t.setTypeface(semibold); }
        else if (section) { size = 20; line = 26; t.setTypeface(semibold); }
        else if (minor) { size = 23; line = 34; t.setTypeface(regular); }
        else { size = r.height() < 37 && !e.cut ? 25 : 28; line = 41; t.setTypeface(medium); }
        t.setTextSize(size);
        t.setColor(heading ? 0xFFFFFFFF : section ? 0x99FFFFFF : minor ? (f > 0 ? 0xA60B1020 : 0xA6FFFFFF) : fg);
        t.setAlpha((int) (t.getAlpha() * a));

        // riga tagliata dal bordo dell'elenco: si ricostruisce la posizione intera
        float top = r.top, h = r.height();
        if (e.clip != null && h < line * .8f && !section) {
            if (r.top <= e.clip.top + 1) top = r.bottom - line;
            h = line;
        }
        int lines = Math.max(1, Math.round(h / line));
        boolean end = id.contains("right_text"), mid = id.equals("tv_element_switch_text") || id.equals("title") && centered(e);
        float w = r.width();
        // primo spazio occupato a destra: interruttori, valori, icone
        float limit = e.row == null ? r.left + w * 1.14f + 8 : e.row.r.right - 26;
        if (e.row != null) for (Skin.El o : els) if (o != e && o.r.left > r.left + 40 && o.r.left >= r.right - w * .3f && o.r.top < r.bottom && o.r.bottom > r.top)
            limit = Math.min(limit, (o.kind == Skin.El.SWITCH || o.kind == Skin.El.TOGGLE ? o.r.right - 76 : o.r.left) - 16);
        if (lines == 1) {
            float max = end || mid ? w + 30 : Math.max(60, limit - r.left);
            float tw = t.measureText(e.text);
            while (tw > max && t.getTextSize() > size * .82f) { t.setTextSize(t.getTextSize() - 1); tw = t.measureText(e.text); }
            String s = tw > max ? TextUtils.ellipsize(e.text, t, max, TextUtils.TruncateAt.END).toString() : e.text;
            tw = t.measureText(s);
            float x = end ? r.right - tw : mid ? r.exactCenterX() - tw / 2 : r.left;
            c.drawText(s, x, top + h / 2 + t.getTextSize() * .36f, t);
        } else {
            float z = size * .96f;
            int lw = (int) Math.max(120, Math.min(w * 1.06f + 8, limit - r.left));
            StaticLayout l;
            do {
                t.setTextSize(z);
                l = StaticLayout.Builder.obtain(e.text, 0, e.text.length(), t, lw).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setMaxLines(lines + 1).setEllipsize(TextUtils.TruncateAt.END).build();
                z -= 1;
            } while (l.getHeight() > h + 4 && z > size * .72f);
            c.save();
            c.translate(r.left, top + Math.max(0, (h - l.getHeight()) / 2));
            l.draw(c);
            c.restore();
        }
    }

    /** testo di un pulsante centrato nella riga */
    private static boolean centered(Skin.El e) {
        return e.row != null && e.r.left - e.row.r.left > 150 && Math.abs(e.r.exactCenterX() - e.row.r.exactCenterX()) < 24;
    }
}
