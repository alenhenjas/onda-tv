package com.onda.tv;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** dialogo con ONDA TV (la home della tv): aggiunge o toglie collegamenti ai siti */
final class TvHome {
    static final String ACTION_OPEN = "com.onda.tv.OPEN_LINK";
    static final String SPEEDTEST = "onda:speedtest";
    private static final Uri LINKS = Uri.parse("content://com.onda.home.links");

    private TvHome() { }

    /** indirizzi già presenti nella home della tv (json); vuoto se ONDA TV non è installata */
    static String links(Context c) {
        try {
            Bundle b = c.getContentResolver().call(LINKS, "list", null, null);
            return b == null ? "" : b.getString("links", "[]");
        } catch (Exception e) { return ""; }
    }

    /** da chiamare fuori dal thread grafico: scarica anche l'icona del sito */
    static boolean set(Context c, String name, String url, boolean add, boolean hide, boolean keepIcon) {
        try {
            Bundle in = new Bundle();
            in.putString("name", name);
            in.putBoolean("hide", hide);
            if (add && !keepIcon && url.startsWith("http")) in.putByteArray("icon", icon(Uri.parse(url).getHost()));
            Bundle b = c.getContentResolver().call(LINKS, add ? "add" : "remove", url, in);
            return b != null && b.getBoolean("ok");
        } catch (Exception e) { return false; }
    }

    private static byte[] icon(String host) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL("https://www.google.com/s2/favicons?domain=" + Uri.encode(host) + "&sz=128").openConnection();
            h.setConnectTimeout(4000);
            h.setReadTimeout(4000);
            if (h.getResponseCode() != 200) return null;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try (InputStream s = h.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = s.read(buf)) > 0 && o.size() < 300_000; ) o.write(buf, 0, n);
            }
            return o.toByteArray();
        } catch (Exception e) { return null; }
        finally { if (h != null) h.disconnect(); }
    }
}
