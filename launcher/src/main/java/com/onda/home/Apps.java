package com.onda.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** elenco delle app installate e scelta di quelle in home */
final class Apps {
    /** proposta iniziale: compaiono solo quelle davvero installate */
    private static final String[] DEFAULTS = {
            "com.onda.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "it.rainet.androidtv", "com.mtssi.supernovabih",
            "com.plexapp.android", "org.smarttube.stable", "com.android.vending"};

    static final int ART_W = 360, ART_H = 202; // 1,12 volte il riquadro: resta nitida anche ingrandita

    private final Context c;
    private final SharedPreferences prefs;
    private final Map<String, Bitmap> cache = new HashMap<>();
    private final Map<String, Integer> glows = new HashMap<>();
    private final Map<String, Item> links = new HashMap<>();
    private Map<String, Item> all = new LinkedHashMap<>();
    private Map<String, ComponentName> comps = new HashMap<>();

    Apps(Context c) {
        this.c = c;
        prefs = c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    /** da chiamare fuori dal thread grafico */
    synchronized void load(String changed) {
        if (changed != null) cache.remove(changed);
        PackageManager pm = c.getPackageManager();
        Map<String, ComponentName> cs = new HashMap<>();
        List<Item> list = new ArrayList<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                ActivityInfo ai = ri.activityInfo;
                if (cs.containsKey(ai.packageName) || ai.packageName.equals(c.getPackageName())) continue;
                cs.put(ai.packageName, new ComponentName(ai.packageName, ai.name));
                Item it = new Item(Item.APP, ai.packageName);
                it.title = String.valueOf(ri.loadLabel(pm)).trim();
                if (!cache.containsKey(ai.packageName)) cache.put(ai.packageName, art(pm, ai, it.title));
                it.art = cache.get(ai.packageName);
                it.glow = glows.get(ai.packageName);
                list.add(it);
            }
        }
        links.clear();
        if (cs.containsKey(Links.BROWSER)) for (Links.Link l : Links.all(c)) {
            Item it = new Item(Item.APP, l.id);
            it.title = l.name;
            it.noName = l.hide;
            if (l.id.equals(changed) || !cache.containsKey(l.id)) cache.put(l.id, linkArt(l));
            it.art = cache.get(l.id);
            it.glow = glows.get(l.id);
            links.put(l.id, it);
        }
        Collator col = Collator.getInstance(Locale.ITALIAN);
        list.sort((a, b) -> col.compare(a.title, b.title));
        Map<String, Item> m = new LinkedHashMap<>();
        for (Item i : list) m.put(i.id, i);
        all = m;
        comps = cs;
        cache.keySet().removeIf(k -> !cs.containsKey(k) && !links.containsKey(k));
    }

    synchronized List<Item> all() { return new ArrayList<>(all.values()); }

    synchronized List<Item> home() {
        List<Item> out = new ArrayList<>();
        for (String p : order()) {
            if (all.containsKey(p)) out.add(all.get(p));
            else if (links.containsKey(p)) out.add(links.get(p));
        }
        return out;
    }

    private List<String> order() {
        String s = prefs.getString("order", null);
        if (s == null) return new ArrayList<>(Arrays.asList(DEFAULTS));
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    private void save(List<String> l) { prefs.edit().putString("order", TextUtils.join(",", l)).apply(); }

    boolean inHome(String p) { return order().contains(p); }

    void toggle(String p) {
        List<String> l = order();
        if (!l.remove(p)) l.add(p);
        save(l);
    }

    /** sposta un'app nella posizione dell'altra; le app non installate restano in elenco */
    void move(String p, String target) {
        List<String> l = order();
        int to = l.indexOf(target);
        if (to < 0 || !l.remove(p)) return;
        l.add(to, p);
        save(l);
    }

    synchronized Intent launch(String p) {
        if (Links.is(p)) return Links.open(c, p);
        ComponentName cn = comps.get(p);
        return cn == null ? null : new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    boolean system(String p) {
        try {
            return (c.getPackageManager().getApplicationInfo(p, 0).flags
                    & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) { return true; }
    }

    // ---- copertine ----

    private Bitmap art(PackageManager pm, ActivityInfo ai, String title) {
        Bitmap flat = Bitmap.createBitmap(ART_W, ART_H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(flat);
        Drawable banner = null;
        try {
            banner = ai.loadBanner(pm);
            if (banner == null) banner = ai.applicationInfo.loadBanner(pm);
        } catch (Exception ignored) { }
        int glow;
        if (banner != null) {
            float iw = Math.max(1, banner.getIntrinsicWidth()), ih = Math.max(1, banner.getIntrinsicHeight());
            float s = Math.max(ART_W / iw, ART_H / ih);
            int w = Math.round(iw * s), h = Math.round(ih * s);
            cv.drawColor(0xFF1B2136);
            banner.setBounds((ART_W - w) / 2, (ART_H - h) / 2, (ART_W + w) / 2, (ART_H + h) / 2);
            banner.setFilterBitmap(true);
            banner.draw(cv);
            glow = dominant(flat);
        } else {
            // senza banner: icona su un fondo del suo colore
            Drawable icon = ai.loadIcon(pm);
            Bitmap ib = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, 120, 120);
            icon.draw(new Canvas(ib));
            glow = dominant(ib);
            float[] hsv = new float[3];
            Color.colorToHSV(glow, hsv);
            hsv[1] = Math.min(hsv[1], .7f);
            hsv[2] = .5f; int a = Color.HSVToColor(hsv);
            hsv[2] = .2f; int b = Color.HSVToColor(hsv);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
            p.setShader(new LinearGradient(0, 0, ART_W, ART_H, a, b, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, ART_W, ART_H, p);
            cv.drawBitmap(ib, (ART_W - 120) / 2f, (ART_H - 120) / 2f, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        glows.put(ai.packageName, glow);
        return round(flat);
    }

    /** copertina di un sito: icona e nome su un fondo scuro tinto del suo colore */
    private Bitmap linkArt(Links.Link l) {
        Bitmap flat = Bitmap.createBitmap(ART_W, ART_H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(flat);
        boolean speed = l.url.equals(Links.SPEEDTEST);
        Bitmap ic = speed ? null : Links.icon(c, l.id);
        int glow = ic != null ? dominant(ic) : 0xFF2E8BFF;
        float[] hsv = new float[3];
        Color.colorToHSV(glow, hsv);
        hsv[1] = Math.min(hsv[1], .62f);
        hsv[2] = .40f; int a = Color.HSVToColor(hsv);
        hsv[2] = .13f; int b = Color.HSVToColor(hsv);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(new LinearGradient(0, 0, ART_W, ART_H, a, b, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, ART_W, ART_H, p);
        p.setShader(null);
        if (l.hide) {
            RectF big = new RectF(ART_W / 2f - 62, ART_H / 2f - 62, ART_W / 2f + 62, ART_H / 2f + 62);
            linkIcon(cv, p, l, ic, speed, big);
            glows.put(l.id, glow);
            return round(flat);
        }

        android.text.TextPaint t = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTypeface(HomeView.face(c, 600));
        t.setColor(Color.WHITE);
        t.setTextSize(36);
        float box = 84, gap = 20, max = ART_W - 48 - box - gap;
        while (t.measureText(l.name) > max && t.getTextSize() > 25) t.setTextSize(t.getTextSize() - 1);
        String name = TextUtils.ellipsize(l.name, t, max, TextUtils.TruncateAt.END).toString();
        float x = (ART_W - box - gap - t.measureText(name)) / 2, y = (ART_H - box) / 2f;
        RectF r = new RectF(x, y, x + box, y + box);
        linkIcon(cv, p, l, ic, speed, r);
        cv.drawText(name, x + box + gap, ART_H / 2f + t.getTextSize() * .36f, t);
        glows.put(l.id, glow);
        return round(flat);
    }

    private void linkIcon(Canvas cv, Paint p, Links.Link l, Bitmap ic, boolean speed, RectF r) {
        float box = r.width(), rad = box * .26f;
        if (ic != null) {
            // tessera bianca dietro l'icona: resta leggibile qualunque sia il colore
            p.setColor(Color.WHITE);
            cv.drawRoundRect(r, rad, rad, p);
            float k = Math.min(box * .72f / ic.getWidth(), box * .72f / ic.getHeight());
            float w = ic.getWidth() * k / 2, h = ic.getHeight() * k / 2;
            cv.drawBitmap(ic, null, new RectF(r.centerX() - w, r.centerY() - h, r.centerX() + w, r.centerY() + h), p);
            return;
        }
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, 0xFF5CC8FF, 0xFF1A4DFF, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, rad, rad, p);
        p.setShader(null);
        if (speed) {
            Drawable d = c.getDrawable(R.drawable.ic_speed);
            int m = Math.round(box * .16f);
            d.setBounds((int) r.left + m, (int) r.top + m, (int) r.right - m, (int) r.bottom - m);
            d.draw(cv);
        } else {
            android.text.TextPaint m = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            m.setTypeface(HomeView.face(c, 600));
            m.setColor(Color.WHITE);
            m.setTextSize(box * .57f);
            String s = l.name.substring(0, 1).toUpperCase(Locale.ITALIAN);
            cv.drawText(s, r.centerX() - m.measureText(s) / 2, r.centerY() + box * .2f, m);
        }
    }

    /** angoli arrotondati e bordo di luce */
    private static Bitmap round(Bitmap flat) {
        Bitmap out = Bitmap.createBitmap(ART_W, ART_H, Bitmap.Config.ARGB_8888);
        Canvas o = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(flat, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        RectF r = new RectF(0, 0, ART_W, ART_H);
        o.drawRoundRect(r, 31, 31, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setShader(new LinearGradient(0, 0, 0, ART_H,
                new int[]{0x66FFFFFF, 0x1AFFFFFF, 0x26FFFFFF}, null, Shader.TileMode.CLAMP));
        r.inset(1, 1);
        o.drawRoundRect(r, 30, 30, p);
        flat.recycle();
        return HomeView.gpu(out);
    }

    /** colore medio pesato sulla saturazione */
    private static int dominant(Bitmap b) {
        double r = 0, g = 0, bl = 0, w = 0;
        float[] hsv = new float[3];
        for (int y = 4; y < b.getHeight(); y += 8) for (int x = 4; x < b.getWidth(); x += 8) {
            int c = b.getPixel(x, y);
            if (Color.alpha(c) < 128) continue;
            Color.colorToHSV(c, hsv);
            double k = hsv[1] * hsv[2] * hsv[1] + .0005;
            r += Color.red(c) * k; g += Color.green(c) * k; bl += Color.blue(c) * k; w += k;
        }
        if (w == 0) return 0xFF5A78C8;
        int c = Color.rgb((int) (r / w), (int) (g / w), (int) (bl / w));
        Color.colorToHSV(c, hsv);
        if (hsv[1] < .15f) return 0xFF6E86B8;
        hsv[2] = Math.max(hsv[2], .75f);
        return Color.HSVToColor(hsv);
    }
}
