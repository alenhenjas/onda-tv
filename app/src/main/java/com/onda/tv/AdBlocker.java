package com.onda.tv;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** blocco a livello di dominio: un host è bloccato se lui o un suo dominio padre è in lista */
final class AdBlocker {
    private static AdBlocker instance;
    private final HashSet<String> hosts = new HashSet<>(300_000);
    private final CountDownLatch ready = new CountDownLatch(1);

    static synchronized AdBlocker get(Context ctx) {
        if (instance == null) instance = new AdBlocker(ctx.getApplicationContext());
        return instance;
    }

    private AdBlocker(Context ctx) {
        new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(ctx.getAssets().open("adhosts.txt")), 1 << 16)) {
                String l;
                while ((l = r.readLine()) != null) if (!l.isEmpty()) hosts.add(l);
            } catch (Exception ignored) {
            } finally {
                ready.countDown();
            }
        }, "adblock-load").start();
    }

    boolean isBlocked(String host) {
        if (host == null || host.isEmpty()) return false;
        try {
            // al primo avvio aspetta il caricamento della lista (max 3 s), poi non blocca mai il thread
            ready.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        String h = host.toLowerCase();
        while (true) {
            if (hosts.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false;
            h = h.substring(dot + 1);
        }
    }

    /** dominio "base" approssimato: example.com, example.co.uk */
    static String baseDomain(String host) {
        if (host == null) return "";
        String[] p = host.toLowerCase().split("\\.");
        int n = p.length;
        if (n <= 2) return host.toLowerCase();
        boolean sld = p[n - 1].length() == 2 && p[n - 2].length() <= 3;
        int k = sld ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        for (int i = n - k; i < n; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(p[i]);
        }
        return sb.toString();
    }
}
