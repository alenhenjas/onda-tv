package com.onda.tv;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * filtri in stile EasyList oltre al blocco per dominio:
 * - regole di rete sul percorso (es. "/banner-ads-", "/pubblicita/")
 * - filtri cosmetici: css che nasconde i riquadri pubblicitari (generici + specifici per sito)
 */
final class Filters {
    private static Filters instance;

    private static final class Rule {
        final boolean allow; final char party; final String literal; final Pattern re;
        Rule(boolean a, char p, String lit, Pattern r) { allow = a; party = p; literal = lit; re = r; }
    }

    private final List<Rule> rules = new ArrayList<>();
    private String genericCss = "";
    private final Map<String, StringBuilder> specific = new HashMap<>();
    private final Map<String, Set<String>> exceptions = new HashMap<>();
    private final CountDownLatch ready = new CountDownLatch(1);

    static synchronized Filters get(Context c) {
        if (instance == null) instance = new Filters(c.getApplicationContext());
        return instance;
    }

    private Filters(Context ctx) {
        new Thread(() -> {
            try {
                genericCss = read(ctx, "filters/cosmetic_generic.css");
                for (String l : read(ctx, "filters/cosmetic_specific.txt").split("\n")) {
                    int t = l.indexOf('\t');
                    if (t <= 0) continue;
                    String d = l.substring(0, t);
                    StringBuilder sb = specific.get(d);
                    if (sb == null) specific.put(d, sb = new StringBuilder());
                    sb.append(l.substring(t + 1)).append("{display:none!important}\n");
                }
                for (String l : read(ctx, "filters/cosmetic_exceptions.txt").split("\n")) {
                    int t = l.indexOf('\t');
                    if (t <= 0) continue;
                    String d = l.substring(0, t);
                    Set<String> s = exceptions.get(d);
                    if (s == null) exceptions.put(d, s = new HashSet<>());
                    s.add(l.substring(t + 1));
                }
                for (String l : read(ctx, "filters/net_rules.txt").split("\n")) {
                    if (l.length() < 4 || l.charAt(2) != '\t') continue;
                    String pat = l.substring(3);
                    boolean literal = pat.indexOf('*') < 0 && pat.indexOf('^') < 0 && pat.indexOf('|') < 0;
                    try {
                        rules.add(new Rule(l.charAt(0) == 'A', l.charAt(1), literal ? pat : null, literal ? null : Pattern.compile(toRegex(pat))));
                    } catch (Exception ignored) { }
                }
            } catch (Exception ignored) {
            } finally {
                ready.countDown();
            }
        }, "filters-load").start();
    }

    /** pattern adblock -> regex java */
    private static String toRegex(String p) {
        StringBuilder r = new StringBuilder();
        int i = 0;
        if (p.startsWith("||")) { r.append("^[a-z][a-z0-9+.-]*://([^/?#]*\\.)?"); i = 2; }
        else if (p.startsWith("|")) { r.append('^'); i = 1; }
        boolean endAnchor = p.endsWith("|") && p.length() > i + 1;
        int end = endAnchor ? p.length() - 1 : p.length();
        for (; i < end; i++) {
            char c = p.charAt(i);
            if (c == '*') r.append(".*");
            else if (c == '^') r.append("(?:[^a-z0-9_.%-]|$)");
            else if ("\\.+?()[]{}$|/".indexOf(c) >= 0) r.append('\\').append(c);
            else r.append(c);
        }
        if (endAnchor) r.append('$');
        return r.toString();
    }

    /** true se la richiesta (sotto-risorsa) va bloccata */
    boolean blocks(String url, String reqHost, String pageHost) {
        try { ready.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        if (reqHost == null) return false;
        String u = url.toLowerCase();
        boolean third = pageHost == null || !AdBlocker.baseDomain(reqHost).equals(AdBlocker.baseDomain(pageHost));
        boolean blocked = false;
        for (Rule r : rules) {
            if (r.party == 'T' && !third) continue;
            if (r.party == 'F' && third) continue;
            boolean m = r.literal != null ? u.contains(r.literal) : r.re.matcher(u).find();
            if (!m) continue;
            if (r.allow) return false;
            blocked = true;
        }
        return blocked;
    }

    /** css cosmetico per un sito: generico solo nella pagina principale, specifico ovunque */
    String css(String host, boolean top) {
        try { ready.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        if (host == null) return "";
        StringBuilder out = new StringBuilder();
        Set<String> exc = new HashSet<>();
        String h = host.toLowerCase();
        while (true) {
            StringBuilder s = specific.get(h);
            if (s != null) out.append(s);
            Set<String> e = exceptions.get(h);
            if (e != null) exc.addAll(e);
            int dot = h.indexOf('.');
            if (dot < 0) break;
            h = h.substring(dot + 1);
        }
        if (top) {
            if (exc.isEmpty()) out.append(genericCss);
            else for (String line : genericCss.split("\n")) {
                int b = line.lastIndexOf("{display");
                if (b > 0 && exc.contains(line.substring(0, b))) continue;
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }

    private static String read(Context c, String name) throws Exception {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

}
