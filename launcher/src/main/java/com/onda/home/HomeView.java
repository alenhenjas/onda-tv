package com.onda.home;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.PixelCopy;
import android.view.SoundEffectConstants;
import android.view.View;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * tutta la home in una sola vista: le copertine e le ombre sono immagini già pronte,
 * a ogni fotogramma la gpu deve solo spostarle. a schermo fermo non viene ridisegnato nulla.
 */
final class HomeView extends View {

    interface Host {
        void open(Item it);
        void toggle(Item it);
        void move(Item it, Item target);
        void info(Item it);
        void uninstall(Item it);
        boolean removable(Item it);
        void close(Item it);
        void hideName(Item it);
        String skinLabel();
    }

    // misure pensate su 1920x1080
    private static final float W = 1920, H = 1080, M = 96;
    private static final float APP_W = 320, APP_H = 180;
    private static final float TOP = 244, IN_H = 124, IN_GAP = 24;

    private final Host host;
    private final Typeface regular, medium, semibold, light;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint img = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF q = new RectF();
    private final Map<Integer, Drawable> icons = new HashMap<>();
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.ITALIAN);
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE d MMMM", Locale.ITALIAN);

    private final Map<String, Bitmap[]> glasses = new HashMap<>();
    private Bitmap bg, shadow, glow, logo, word, frost;
    private String clock = "", day = "";

    private final List<Item> top = new ArrayList<>();
    private List<Item> home = new ArrayList<>(), all = new ArrayList<>(), inputs = new ArrayList<>();
    private final Item allApps = new Item(Item.TILE, "all");
    private final Item google = new Item(Item.ICON, "google");
    private final Item skin = new Item(Item.ICON, "skin");
    private final Item netIcon = new Item(Item.ICON, "net");

    private boolean allPage;
    private String focus;                 // chiave dell'elemento selezionato
    private String homeFocus, allFocus;   // ultima posizione nelle due pagine
    private boolean ready;
    private Item moving;
    private float scroll, scrollTo, in = 0, glowA;
    private int glowColor = 0xFF3A6BFF, glowNext = 0xFF3A6BFF;
    private float glowX = W / 2, glowY = H / 2;
    private long last;

    // menu di vetro
    private Item menuFor;
    private final List<String> menu = new ArrayList<>();
    private int menuSel;
    private float menuA, menuY;
    private String toast;
    private long toastEnd;
    private boolean okDown, okLong;

    HomeView(Context c, Host h) {
        super(c);
        host = h;
        setFocusable(true);
        setSoundEffectsEnabled(true);
        regular = face(c, 400); medium = face(c, 500); semibold = face(c, 600); light = face(c, 300);
        logo = asset(c, "logo.png");
        word = asset(c, "wordmark.png");
        allApps.title = "Tutte le app";
        allApps.icon = R.drawable.ic_grid;
        netIcon.title = "Rete"; netIcon.icon = R.drawable.ic_wifi;
        Item quick = new Item(Item.ICON, "quick");
        quick.title = "Pannello rapido"; quick.icon = R.drawable.ic_sliders;
        Item gear = new Item(Item.ICON, "gear");
        gear.title = "Impostazioni TV"; gear.icon = R.drawable.ic_gear;
        top.add(netIcon); top.add(quick); top.add(gear);
        google.title = "Home originale di Google TV"; google.icon = R.drawable.ic_tv;
        skin.icon = R.drawable.ic_gear;
        skin.title = h.skinLabel();
        layoutItems();
        tick();
    }

    static Typeface face(Context c, int w) {
        return new Typeface.Builder(c.getAssets(), "inter.ttf")
                .setFontVariationSettings("'wght' " + w).build();
    }

    private static Bitmap asset(Context c, String n) {
        try (InputStream s = c.getAssets().open(n)) { return BitmapFactory.decodeStream(s); }
        catch (Exception e) { return null; }
    }

    // ---- dati ----

    void setApps(List<Item> h, List<Item> a) {
        keep(home, h);
        if (!allPage) for (Item i : a) i.placed = false;
        home = h; all = a;
        ready = true;
        if (moving != null) for (Item i : h) if (i.id.equals(moving.id)) moving = i;
        layoutItems();
        fixFocus();
        invalidate();
    }

    void setInputs(List<Item> l) {
        keep(inputs, l);
        inputs = l;
        layoutItems();
        fixFocus();
        invalidate();
    }

    void setNetwork(int icon) { netIcon.icon = icon; invalidate(); }

    /** conserva l'animazione in corso quando l'elenco viene rigenerato */
    private static void keep(List<Item> old, List<Item> now) {
        for (Item n : now) for (Item o : old) if (o != n && o.id.equals(n.id)) {
            n.f = o.f; n.x = o.x; n.y = o.y; n.placed = o.placed;
        }
    }

    void tick() {
        Date d = new Date();
        clock = time.format(d);
        String s = date.format(d);
        day = s.substring(0, 1).toUpperCase(Locale.ITALIAN) + s.substring(1);
        invalidate();
    }

    void enter() { in = 0; last = 0; okDown = false; invalidate(); }

    void reset() {
        menuFor = null; moving = null;
        allPage = false;
        homeFocus = null; focus = null; scrollTo = 0;
        layoutItems();
        fixFocus();
        invalidate();
    }

    void refreshLabels() { skin.title = host.skinLabel(); invalidate(); }

    void toast(String s) { toast = s; toastEnd = System.currentTimeMillis() + 2600; invalidate(); }

    // ---- disposizione ----

    private void layoutItems() {
        float x = W - M;
        for (int i = top.size() - 1; i >= 0; i--) {
            top.get(i).r.set(x - 72, 60, x, 132);
            x -= 72 + 20;
        }
        if (allPage) {
            cols = 5;
            grid(all, TOP);
            float y = TOP + rows(all.size()) * rowH() + 10;
            google.r.set(M, y, M + 560, y + 88);
            skin.r.set(M + 592, y, M + 592 + 560, y + 88);
        } else {
            List<Item> l = new ArrayList<>(home);
            l.add(allApps);
            cols = l.size() > 10 ? 6 : 5;   // fino a 18 riquadri gli ingressi restano a schermo
            grid(l, TOP);
            float y = inputsY();
            int n = Math.max(1, inputs.size());
            float w = Math.min(330, (W - 2 * M - IN_GAP * (n - 1)) / n);
            for (int i = 0; i < inputs.size(); i++) {
                float l0 = M + i * (w + IN_GAP);
                inputs.get(i).r.set(l0, y, l0 + w, y + IN_H);
            }
        }
    }

    private float inputsY() {
        // con una o due righe di app tutto resta in una schermata
        return TOP + Math.max(2, rows(home.size() + 1)) * rowH() + (rows(home.size() + 1) > 2 ? 48 : 62);
    }

    private int cols = 5;

    private int rows(int n) { return (n + cols - 1) / cols; }

    private float tileW() { return cols == 5 ? APP_W : 264; }

    private float tileH() { return tileW() * APP_H / APP_W; }

    private float rowH() { return tileH() + (cols == 5 ? 66 : 58); }

    private void grid(List<Item> l, float y0) {
        float w = tileW(), gap = (W - 2 * M - cols * w) / (cols - 1);
        for (int i = 0; i < l.size(); i++) {
            float x = M + (i % cols) * (w + gap), y = y0 + (i / cols) * rowH();
            l.get(i).r.set(x, y, x + w, y + tileH());
        }
    }

    private List<Item> visible() {
        List<Item> l = new ArrayList<>();
        if (allPage) { l.addAll(all); l.add(google); l.add(skin); }
        else { l.addAll(top); l.addAll(home); l.add(allApps); l.addAll(inputs); }
        return l;
    }

    private Item focused() {
        for (Item i : visible()) if (i.key().equals(focus)) return i;
        return null;
    }

    private void fixFocus() {
        if (!ready || focused() != null) return;
        List<Item> l = allPage ? all : home;
        setFocus(l.isEmpty() ? (allPage ? google : allApps) : l.get(0));
    }

    private void setFocus(Item it) {
        focus = it.key();
        if (allPage) allFocus = focus; else homeFocus = focus;
        // scorre solo quando serve, lasciando aria sopra e sotto
        float bottom = it.r.bottom + (it.kind == Item.INPUT ? 60 : 100), topY = it.r.top - TOP;
        float s = scrollTo;
        if (bottom - s > H) s = bottom - H;
        if (topY - s < 0) s = topY;
        if (it.kind == Item.ICON && !allPage || it.r.top <= TOP) s = 0;
        scrollTo = Math.max(0, s);
        if (it.kind == Item.APP) glowNext = it.glow;
        else glowNext = 0xFF3A6BFF;
    }

    // ---- telecomando ----

    boolean key(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
        if (ok) {
            if (down) {
                if (e.getRepeatCount() == 0) { okDown = true; okLong = false; }
                else if (okDown && !okLong && menuFor == null && moving == null
                        && (e.isLongPress() || e.getEventTime() - e.getDownTime() > 450)) {
                    okLong = true;
                    openMenu();
                }
            } else if (okDown) {
                okDown = false;
                if (!okLong) press();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
            if (!down) back();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            if (!down && menuFor == null) openMenu();
            return true;
        }
        int dx = k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        int dy = k == KeyEvent.KEYCODE_DPAD_UP ? -1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (dx == 0 && dy == 0) return false;
        if (down) { go(dx, dy); invalidate(); }
        return true;
    }

    private void go(int dx, int dy) {
        if (menuFor != null) {
            menuSel = Math.max(0, Math.min(menu.size() - 1, menuSel + dy));
            return;
        }
        Item cur = focused();
        if (cur == null) { fixFocus(); return; }
        Item best = null;
        float score = Float.MAX_VALUE;
        for (Item i : moving != null ? home : visible()) {
            if (i == cur) continue;
            float ax = i.r.centerX() - cur.r.centerX(), ay = i.r.centerY() - cur.r.centerY();
            float s;
            if (dx != 0) {
                if (ax * dx <= 1 || Math.abs(ay) > 40) continue;  // in orizzontale si resta sulla riga
                s = Math.abs(ax);
            } else {
                if (ay * dy <= 40) continue;
                s = Math.abs(ay) * 8 + Math.abs(ax);              // prima la riga più vicina
            }
            if (s < score) { score = s; best = i; }
        }
        if (best == null) return;
        playSoundEffect(dx < 0 ? SoundEffectConstants.NAVIGATION_LEFT : dx > 0 ? SoundEffectConstants.NAVIGATION_RIGHT
                : dy < 0 ? SoundEffectConstants.NAVIGATION_UP : SoundEffectConstants.NAVIGATION_DOWN);
        if (moving != null) {
            host.move(moving, best);   // l'app scorre al suo nuovo posto
            Item f = focused();
            if (f != null) setFocus(f);
        } else setFocus(best);
    }

    private void press() {
        if (menuFor != null) { choose(menu.get(menuSel)); return; }
        if (moving != null) { moving = null; invalidate(); return; }
        Item it = focused();
        if (it == null) return;
        playSoundEffect(SoundEffectConstants.CLICK);
        if (it == allApps) page(true);
        else host.open(it);
    }

    private void back() {
        if (menuFor != null) menuFor = null;
        else if (moving != null) moving = null;
        else if (allPage) page(false);
        else if (!home.isEmpty()) setFocus(home.get(0));
        invalidate();
    }

    private void page(boolean a) {
        allPage = a;
        focus = a ? allFocus : homeFocus;
        in = 0; scroll = scrollTo = 0;
        for (Item i : all) i.placed = false;
        layoutItems();
        fixFocus();
        Item f = focused();
        if (f != null) setFocus(f);
        scroll = scrollTo;
        invalidate();
    }

    private void openMenu() {
        Item it = focused();
        if (it == null || it.kind != Item.APP) return;
        menu.clear();
        menu.add(Links.is(it.id) ? "Chiudi ONDA Browser" : "Chiudi app");
        if (!allPage) menu.add("Sposta");
        menu.add(it.on ? "Togli dalla home" : "Aggiungi alla home");
        if (Links.is(it.id)) menu.add(it.noName ? "Mostra nome" : "Nascondi nome");
        else menu.add("Informazioni app");
        if (host.removable(it)) menu.add("Disinstalla");
        // la gpu copia lo schermo già rimpicciolito; il menu si apre appena la copia è pronta
        Bitmap b = Bitmap.createBitmap(240, 135, Bitmap.Config.ARGB_8888);
        PixelCopy.request(((Activity) getContext()).getWindow(), b, res -> {
            if (focused() != it) return;
            frost = res == PixelCopy.SUCCESS ? frosted(b) : null;
            menuFor = it; menuSel = 0; menuA = 0; menuY = 0;
            invalidate();
        }, getHandler());
    }

    private void choose(String s) {
        Item it = menuFor;
        menuFor = null;
        switch (s) {
            case "Sposta": moving = it; break;
            case "Chiudi app": case "Chiudi ONDA Browser": host.close(it); break;
            case "Nascondi nome": case "Mostra nome": host.hideName(it); break;
            case "Togli dalla home": case "Aggiungi alla home": host.toggle(it); break;
            case "Informazioni app": host.info(it); break;
            case "Disinstalla": host.uninstall(it); break;
        }
        invalidate();
    }

    // ---- disegno ----

    /** avvicinamento esponenziale: identico a 50, 60 o 120 hz */
    private static float to(float v, float target, float dt, float speed) {
        float n = v + (target - v) * (1 - (float) Math.exp(-speed * dt));
        return Math.abs(target - n) < .002f * Math.max(1, Math.abs(target)) ? target : n;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (bg == null) prepare();
        long now = System.nanoTime();
        float dt = last == 0 ? 1 / 60f : Math.min(.04f, (now - last) / 1e9f);
        boolean busy = false;

        float s = getWidth() / W;
        c.save();
        c.scale(s, s);
        boolean covered = menuA == 1 && menuFor != null && frost != null;
        if (!covered) c.drawBitmap(bg, null, box(0, 0, W, H), img);

        if (ready) { in = to(in, 1, dt, 9); busy |= in < 1; }
        scroll = to(scroll, scrollTo, dt, 13); busy |= scroll != scrollTo;

        Item cur = focused();
        // alone del colore dell'app selezionata
        if (glowColor != glowNext) {
            glowA = to(glowA, 0, dt, 14);
            if (glowA == 0) glowColor = glowNext;
            busy = true;
        } else { glowA = to(glowA, 1, dt, 6); busy |= glowA < 1; }
        if (cur != null) {
            glowX = to(glowX, cur.r.centerX(), dt, 8);
            glowY = to(glowY, cur.r.centerY() - scrollTo, dt, 8);
            busy |= glowX != cur.r.centerX() || glowY != cur.r.centerY() - scrollTo;
        }
        if (!covered) {
        img.setColorFilter(new PorterDuffColorFilter(glowColor, PorterDuff.Mode.SRC_IN));
        img.setAlpha((int) (105 * glowA * in));
        c.drawBitmap(glow, null, box(glowX - 520, glowY - 380, glowX + 520, glowY + 380), img);
        img.setColorFilter(null);
        img.setAlpha(255);

        c.save();
        c.translate(0, (1 - in) * 26);

        c.save();
        c.translate(0, -scroll);
        if (scroll < TOP) header(c);
        List<Item> l = visible();
        if (!allPage) label(c, "Ingressi", M, inputsY() - 26);
        for (Item i : l) {
            boolean sel = i == cur && menuFor == null;
            i.f = to(i.f, sel ? 1 : 0, dt, sel ? 16 : 11);
            busy |= i.f != (sel ? 1 : 0);
            if (!i.placed) { i.x = i.r.left; i.y = i.r.top; i.placed = true; }
            i.x = to(i.x, i.r.left, dt, 14); i.y = to(i.y, i.r.top, dt, 14);
            busy |= i.x != i.r.left || i.y != i.r.top;
        }
        for (Item i : l) if (i != cur) item(c, i);
        if (cur != null) item(c, cur);
        c.restore();
        c.restore();
        if (in < 1) {
            img.setAlpha((int) (255 * (1 - in)));
            c.drawBitmap(bg, null, box(0, 0, W, H), img);
            img.setAlpha(255);
        }
        }

        if (moving != null) pill(c, "Sposta con le frecce, OK per confermare");
        else if (toast != null) {
            long left = toastEnd - System.currentTimeMillis();
            if (left > 0) { pill(c, toast); postInvalidateDelayed(left + 20); } else toast = null;
        }

        menuA = to(menuA, menuFor != null ? 1 : 0, dt, 15);
        busy |= menuA != (menuFor != null ? 1 : 0);
        if (menuA > 0) busy |= menu(c, dt);
        else if (frost != null) frost = null;

        c.restore();
        last = busy ? now : 0;
        if (busy) postInvalidateOnAnimation();
    }

    private RectF box(float l, float t, float r, float b) { q.set(l, t, r, b); return q; }

    private void header(Canvas c) {
        text(c, light, 76, 0xFFFFFFFF, clock, M - 4, 122, 500);
        text(c, medium, 25, 0xB3FFFFFF, allPage ? "Tutte le app" : day, M, 164, 600);
        if (allPage) {
            String s = "Tieni premuto OK su un’app per aggiungerla alla home";
            t.setTextSize(23); t.setTypeface(regular);
            text(c, regular, 23, 0x99FFFFFF, s, W - M - t.measureText(s), 106, 900);
            return;
        }
        if (logo != null && word != null) {
            t.setTypeface(light); t.setTextSize(41); t.setLetterSpacing(.12f);
            float tw = t.measureText("TV"), lw = 74, lh = 60, ww = 200, wh = 30, x = (W - lw - 20 - ww - 22 - tw) / 2;
            t.setColor(0xCCFFFFFF);
            c.drawText("TV", x + lw + 20 + ww + 22, 112, t);
            t.setLetterSpacing(0);
            c.drawBitmap(logo, null, box(x, 66, x + lw, 66 + lh), img);
            c.drawBitmap(word, null, box(x + lw + 20, 82, x + lw + 20 + ww, 82 + wh), img);
        }
    }

    private void label(Canvas c, String s, float x, float y) { text(c, semibold, 27, 0xE6FFFFFF, s, x, y, 800); }

    private void text(Canvas c, Typeface f, float size, int color, String s, float x, float y, float max) {
        t.setTypeface(f); t.setTextSize(size); t.setColor(color);
        if (t.measureText(s) > max) s = TextUtils.ellipsize(s, t, max, TextUtils.TruncateAt.END).toString();
        c.drawText(s, x, y, t);
    }

    private void item(Canvas c, Item i) {
        float w = i.r.width(), h = i.r.height();
        if (i.y + h - scroll < -80 || i.y - scroll > H + 40) return;
        boolean app = i.kind == Item.APP || i.kind == Item.TILE;
        float z = 1 + i.f * (app ? .105f : i.kind == Item.ICON ? .10f : .055f);
        if (i == moving) z += .04f;
        c.save();
        c.translate(i.x + w / 2, i.y + h / 2);
        c.save();
        c.scale(z, z);
        if (app && i.f > 0) {
            img.setAlpha((int) (190 * i.f));
            c.drawBitmap(shadow, null, box(-w / 2 - 48, -h / 2 - 30, w / 2 + 48, h / 2 + 66), img);
            img.setAlpha(255);
        }
        c.restore();
        if (i.kind == Item.APP && i.f > 0 && !i.noName) {
            // titolo sotto la copertina
            t.setTypeface(medium); t.setTextSize(25);
            String s = i.title;
            if (t.measureText(s) > w + 20) s = TextUtils.ellipsize(s, t, w + 20, TextUtils.TruncateAt.END).toString();
            t.setColor(0xFFFFFFFF); t.setAlpha((int) (255 * i.f));
            c.drawText(s, -t.measureText(s) / 2, h / 2 + 32 + 12 * i.f, t);
        }
        c.scale(z, z);
        if (i.kind == Item.APP) {
            if (i.art != null) {
                img.setAlpha((int) (225 + 30 * i.f));
                c.drawBitmap(i.art, null, box(-w / 2, -h / 2, w / 2, h / 2), img);
                img.setAlpha(255);
            }
            if (i.f > 0) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.5f);
                p.setColor(0xFFFFFFFF); p.setAlpha((int) (235 * i.f));
                float k = 28 * w / APP_W + 4;
                c.drawRoundRect(box(-w / 2 - 4, -h / 2 - 4, w / 2 + 4, h / 2 + 4), k, k, p);
                p.setStyle(Paint.Style.FILL); p.setAlpha(255);
            }
            if (allPage && i.on) {
                p.setColor(0xF2FFFFFF);
                c.drawCircle(w / 2 - 26, -h / 2 + 26, 7, p);
            }
        } else {
            float rad = i.kind == Item.ICON && i != google && i != skin ? h / 2 : 28;
            glass(c, w, h, rad, i.f);
            int fg = mix(0xFFFFFFFF, 0xFF0B1020, i.f);
            if (i.kind == Item.TILE) {
                icon(c, i.icon, 0, -22, 50, fg);
                t.setTypeface(medium); t.setTextSize(24); t.setColor(fg);
                c.drawText(i.title, -t.measureText(i.title) / 2, 46, t);
            } else if (i.kind == Item.INPUT || i == google || i == skin) {
                icon(c, i.icon, -w / 2 + 48, 0, 42, fg);
                float x = -w / 2 + 86, max = w - 86 - 18;
                if (i == google || i == skin) text(c, medium, 25, fg, i.title, x, 9, max);
                else {
                    text(c, semibold, 25, fg, i.title, x, -4, max);
                    text(c, regular, 20, (fg & 0xFFFFFF) | 0xA6000000, i.sub, x, 26, max);
                }
                if (i.on) { p.setColor(0xFF34D17A); c.drawCircle(w / 2 - 22, -h / 2 + 22, 6, p); }
            } else icon(c, i.icon, 0, 0, 34, fg);
        }
        c.restore();
    }

    /** vetro: velo chiaro, riflesso in alto e bordo di luce; bianco pieno quando è selezionato */
    private void glass(Canvas c, float w, float h, float r, float f) {
        String k = (int) w + "x" + (int) h + "/" + (int) r;
        Bitmap[] g = glasses.get(k);
        if (g == null) {
            g = new Bitmap[]{pane(w, h, r, 0x33FFFFFF, 0x14FFFFFF), pane(w, h, r, 0xFFFFFFFF, 0xF0EEF3FF)};
            glasses.put(k, g);
        }
        RectF b = box(-w / 2, -h / 2, w / 2, h / 2);
        if (f < 1) c.drawBitmap(g[0], null, b, img);
        if (f > 0) {
            img.setAlpha((int) (255 * f));
            c.drawBitmap(g[1], null, b, img);
            img.setAlpha(255);
        }
    }

    private static Bitmap pane(float w, float h, float r, int top, int bottom) {
        float k = 1.1f; // margine per l'ingrandimento
        Bitmap o = Bitmap.createBitmap(Math.round(w * k), Math.round(h * k), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(o);
        c.scale(o.getWidth() / w, o.getHeight() / h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        RectF b = new RectF(0, 0, w, h);
        p.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(b, r, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f);
        p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0x99FFFFFF, 0x1FFFFFFF, 0x59FFFFFF}, null, Shader.TileMode.CLAMP));
        b.inset(.8f, .8f);
        c.drawRoundRect(b, r, r, p);
        return gpu(o);
    }

    /** sposta l'immagine nella memoria della gpu: nessun caricamento durante le animazioni */
    static Bitmap gpu(Bitmap b) {
        Bitmap h = b.copy(Bitmap.Config.HARDWARE, false);
        if (h == null) return b;
        b.recycle();
        return h;
    }

    private void icon(Canvas c, int res, float cx, float cy, float size, int color) {
        Drawable d = icons.get(res);
        if (d == null) { d = getContext().getDrawable(res).mutate(); icons.put(res, d); }
        d.setTintList(ColorStateList.valueOf(color));
        d.setBounds((int) (cx - size / 2), (int) (cy - size / 2), (int) (cx + size / 2), (int) (cy + size / 2));
        d.draw(c);
    }

    private void pill(Canvas c, String s) {
        t.setTypeface(medium); t.setTextSize(25);
        float w = t.measureText(s) + 80;
        c.save();
        c.translate(W / 2, H - 62);
        p.setColor(0xE6141A2E);
        c.drawRoundRect(box(-w / 2, -32, w / 2, 32), 32, 32, p);
        glass(c, w, 64, 32, 0);
        t.setColor(0xFFFFFFFF);
        c.drawText(s, -w / 2 + 40, 9, t);
        c.restore();
    }

    private boolean menu(Canvas c, float dt) {
        if (frost != null) {
            img.setAlpha((int) (255 * menuA));
            c.drawBitmap(frost, null, box(0, 0, W, H), img);
            img.setAlpha(255);
        }
        float w = 520, row = 78, h = 128 + menu.size() * row + 22;
        c.save();
        c.translate(W / 2, H / 2);
        float z = .94f + .06f * menuA;
        c.scale(z, z);
        int layer = menuA < 1 ? c.saveLayerAlpha(-w / 2, -h / 2, w / 2, h / 2, (int) (255 * menuA)) : c.save();
        p.setColor(0x73182038);
        c.drawRoundRect(box(-w / 2, -h / 2, w / 2, h / 2), 44, 44, p);
        glass(c, w, h, 44, 0);
        Item it = menuFor != null ? menuFor : focused();
        if (it != null) {
            if (it.art != null) c.drawBitmap(it.art, null, box(-w / 2 + 30, -h / 2 + 30, -w / 2 + 30 + 121, -h / 2 + 98), img);
            text(c, semibold, 30, 0xFFFFFFFF, it.title, -w / 2 + 174, -h / 2 + 75, w - 204);
        }
        float y0 = -h / 2 + 122;
        menuY = to(menuY, menuSel, dt, 18);
        p.setColor(0xF5FFFFFF);
        c.drawRoundRect(box(-w / 2 + 20, y0 + menuY * row + 4, w / 2 - 20, y0 + menuY * row + row - 4), 26, 26, p);
        for (int i = 0; i < menu.size(); i++) {
            float near = Math.max(0, 1 - Math.abs(menuY - i));
            int col = mix(menu.get(i).equals("Disinstalla") ? 0xFFFF7A85 : 0xFFFFFFFF,
                    menu.get(i).equals("Disinstalla") ? 0xFFD7263D : 0xFF0B1020, near);
            text(c, medium, 28, col, menu.get(i), -w / 2 + 48, y0 + i * row + row / 2 + 10, w - 96);
        }
        c.restoreToCount(layer);
        c.restore();
        return menuY != menuSel;
    }

    static int mix(int a, int b, float f) {
        int r = 0;
        for (int s = 0; s <= 24; s += 8) {
            int x = a >>> s & 255, y = b >>> s & 255;
            r |= Math.round(x + (y - x) * f) << s;
        }
        return r;
    }

    // ---- immagini preparate una volta sola ----

    private void prepare() {
        bg = gpu(background());

        int w = (int) APP_W + 96, h = (int) APP_H + 96;
        shadow = Bitmap.createBitmap(w / 2, h / 2, Bitmap.Config.ARGB_8888);
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setColor(0xFF000000);
        s.setMaskFilter(new BlurMaskFilter(18, BlurMaskFilter.Blur.NORMAL));
        new Canvas(shadow).drawRoundRect(24, 24, w / 2f - 24, h / 2f - 24, 14, 14, s);

        glow = Bitmap.createBitmap(260, 190, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(glow);
        g.scale(1, 190 / 260f);
        Paint gp = new Paint(Paint.DITHER_FLAG);
        gp.setShader(new RadialGradient(130, 130, 130,
                new int[]{0xFFFFFFFF, 0x8CFFFFFF, 0x2EFFFFFF, 0}, new float[]{0, .35f, .7f, 1}, Shader.TileMode.CLAMP));
        g.drawRect(0, 0, 260, 260, gp);
        glow = gpu(glow);
        shadow = gpu(shadow);
    }

    /** sfondo di tutto il sistema onda */
    static Bitmap background() {
        Bitmap b = Bitmap.createBitmap((int) W, (int) H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF03040E);
        blob(c, 300, 190, 900, 0xFF0F3EA8, .85f);
        blob(c, 1650, 60, 760, 0xFF3A2590, .60f);
        blob(c, 1560, 1010, 860, 0xFF05607F, .75f);
        blob(c, 330, 1080, 760, 0xFF152C6E, .60f);
        blob(c, 960, 520, 700, 0xFF101C5A, .45f);

        b.setHasAlpha(false);
        return b;
    }

    private static void blob(Canvas c, float x, float y, float r, int color, float a) {
        Paint b = new Paint(Paint.DITHER_FLAG);
        int k = color & 0xFFFFFF, m = (int) (255 * a);
        b.setShader(new RadialGradient(x, y, r,
                new int[]{m << 24 | k, (int) (m * .55f) << 24 | k, (int) (m * .16f) << 24 | k, k},
                new float[]{0, .4f, .75f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(Math.max(0, x - r), Math.max(0, y - r), Math.min(W, x + r), Math.min(H, y + r), b);
    }

    /** sfocatura dello sfondo del menu: si calcola una volta sola, all'apertura */
    private static Bitmap frosted(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] a = new int[w * h], o = new int[w * h];
        b.getPixels(a, 0, w, 0, 0, w, h);
        for (int n = 0; n < 3; n++) { blur(a, o, w, h, 5); blur(o, a, h, w, 5); }
        for (int i = 0; i < a.length; i++) a[i] = mix(a[i], 0xFF05070F, .42f) | 0xFF000000;
        b.setPixels(a, 0, w, 0, 0, w, h);
        return b;
    }

    /** sfocatura a scatola su una riga con trasposizione */
    private static void blur(int[] src, int[] dst, int w, int h, int r) {
        int n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int sr = 0, sg = 0, sb = 0, row = y * w;
            for (int i = -r; i <= r; i++) {
                int p = src[row + Math.max(0, Math.min(w - 1, i))];
                sr += p >> 16 & 255; sg += p >> 8 & 255; sb += p & 255;
            }
            for (int x = 0; x < w; x++) {
                dst[x * h + y] = 0xFF000000 | sr / n << 16 | sg / n << 8 | sb / n;
                int a = src[row + Math.min(w - 1, x + r + 1)], b = src[row + Math.max(0, x - r)];
                sr += (a >> 16 & 255) - (b >> 16 & 255);
                sg += (a >> 8 & 255) - (b >> 8 & 255);
                sb += (a & 255) - (b & 255);
            }
        }
    }
}
