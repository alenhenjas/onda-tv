package com.onda.home;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** collegamenti ai siti scelti dal browser onda: nome, indirizzo e icona salvati qui */
final class Links {
    static final String BROWSER = "com.onda.tv", SPEEDTEST = "onda:speedtest";
    private static final String PREFIX = "web:";

    static final class Link {
        String id, name, url;
        boolean hide; // solo icona, senza nome
    }

    private Links() { }

    static boolean is(String id) { return id.startsWith(PREFIX); }

    private static String id(String url) {
        return PREFIX + UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("home", Context.MODE_PRIVATE); }

    private static File file(Context c, String id) { return new File(c.getFilesDir(), id.substring(PREFIX.length()) + ".png"); }

    static synchronized List<Link> all(Context c) {
        List<Link> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("links", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Link l = new Link();
                l.url = o.getString("url");
                l.name = o.getString("name");
                l.hide = o.optBoolean("hide");
                l.id = id(l.url);
                out.add(l);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void save(Context c, List<Link> l) {
        JSONArray a = new JSONArray();
        try {
            for (Link x : l) a.put(new JSONObject().put("url", x.url).put("name", x.name).put("hide", x.hide));
        } catch (Exception ignored) { }
        prefs(c).edit().putString("links", a.toString()).apply();
    }

    static synchronized String add(Context c, String name, String url, byte[] icon, boolean hide) {
        List<Link> l = all(c);
        String id = id(url);
        l.removeIf(x -> x.id.equals(id));
        Link n = new Link();
        n.id = id;
        n.url = url;
        n.hide = hide;
        n.name = name == null || name.trim().isEmpty() ? url : name.trim();
        l.add(n);
        if (icon != null) try (FileOutputStream o = new FileOutputStream(file(c, id))) { o.write(icon); }
        catch (Exception ignored) { }
        save(c, l);
        return id;
    }

    static synchronized void remove(Context c, String id) {
        List<Link> l = all(c);
        l.removeIf(x -> x.id.equals(id));
        save(c, l);
        file(c, id).delete();
    }

    static synchronized void hideName(Context c, String id, boolean hide) {
        List<Link> l = all(c);
        for (Link x : l) if (x.id.equals(id)) x.hide = hide;
        save(c, l);
    }

    static String idOf(String url) { return id(url); }

    static Bitmap icon(Context c, String id) {
        Bitmap b = BitmapFactory.decodeFile(file(c, id).getPath());
        return b != null && b.getWidth() >= 32 ? b : null;
    }

    static Intent open(Context c, String id) {
        for (Link l : all(c)) if (l.id.equals(id)) return new Intent("com.onda.tv.OPEN_LINK")
                .setClassName(BROWSER, BROWSER + ".MainActivity").putExtra("url", l.url);
        return null;
    }
}
