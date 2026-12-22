package com.onda.home;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import org.json.JSONArray;

/** riceve i collegamenti dal browser onda: accetta solo app con la stessa firma */
public class LinksProvider extends ContentProvider {

    /** avvisa la home aperta che i collegamenti sono cambiati */
    static volatile Runnable changed;
    static volatile String dirty; // copertina da rifare

    @Override
    public Bundle call(String method, String url, Bundle in) {
        if (getContext().getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid())
                != PackageManager.SIGNATURE_MATCH) throw new SecurityException("firma diversa");
        Bundle out = new Bundle();
        if ("list".equals(method)) {
            JSONArray a = new JSONArray();
            for (Links.Link l : Links.all(getContext())) a.put(l.url);
            out.putString("links", a.toString());
            return out;
        }
        if (url == null || !(url.equals(Links.SPEEDTEST) || url.matches("(?i)^https?://.+"))) return out;
        Apps apps = new Apps(getContext());
        if ("add".equals(method)) {
            String id = Links.add(getContext(), in == null ? null : in.getString("name"), url,
                    in == null ? null : in.getByteArray("icon"), in != null && in.getBoolean("hide"));
            if (!apps.inHome(id)) apps.toggle(id);
        } else if ("remove".equals(method)) {
            String id = Links.idOf(url);
            if (apps.inHome(id)) apps.toggle(id);
            Links.remove(getContext(), id);
        } else return out;
        dirty = Links.idOf(url);
        Runnable r = changed;
        if (r != null) r.run();
        out.putBoolean("ok", true);
        return out;
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
