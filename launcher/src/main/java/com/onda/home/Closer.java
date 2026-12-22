package com.onda.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * chiusura completa di un'app: android non lo permette alle app normali, quindi si preme
 * "forza interruzione" nella scheda dell'app delle impostazioni, dietro un velo di onda.
 */
final class Closer {
    private final HomeKeyService s;
    private final Skin skin;
    private volatile boolean busy;

    Closer(HomeKeyService s, Skin skin) { this.s = s; this.skin = skin; }

    boolean busy() { return busy; }

    void run(String pkg, String label) {
        busy = true;
        skin.cover("Chiudo " + label + "…");
        new Thread(() -> {
            boolean ok = false;
            try { ok = work(pkg); } catch (Exception ignored) { }
            boolean done = ok;
            // via la scheda delle impostazioni, poi si torna alla home
            for (int i = 0; i < 3 && Skin.isSettings(s.getRootInActiveWindow()); i++) {
                s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                SystemClock.sleep(350);
            }
            skin.post(() -> { s.open("com.onda.home.BACK"); skin.coverText(done ? label + " chiusa" : "Non riesco a chiudere " + label); });
            SystemClock.sleep(done ? 750 : 1600);
            busy = false;
            skin.post(skin::uncover);
        }, "chiusura").start();
    }

    private boolean work(String pkg) {
        String force = text("device_apps_app_management_force_stop", "Forza interruzione");
        String okText = text("settings_ok", "OK");
        s.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        // la scheda giusta riporta il nome del pacchetto: senza quello non si preme nulla
        long end = SystemClock.uptimeMillis() + 12_000, loaded = 0, tapped = 0;
        boolean confirmed = false;
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(90);
            AccessibilityNodeInfo r = s.getRootInActiveWindow();
            if (!Skin.isSettings(r)) continue;
            long now = SystemClock.uptimeMillis();

            // finestra di conferma di "forza interruzione"
            if (!r.findAccessibilityNodeInfosByViewId(Skin.SETTINGS + ":id/guidance_title").isEmpty()) {
                if (find(r, force) == null || now - tapped < 300) continue;
                AccessibilityNodeInfo ok = row(find(r, okText));
                if (ok != null && press(ok)) { confirmed = true; tapped = now; loaded = 0; }
                continue;
            }
            // la scheda giusta riporta il nome del pacchetto: senza quello non si preme nulla
            if (find(r, pkg) == null) continue;
            if (loaded == 0) loaded = now;
            AccessibilityNodeInfo row = row(find(r, force));
            boolean running = row != null && row.isEnabled();
            // voce sparita o spenta per un attimo intero: l'app è chiusa davvero
            if (!running) { if (now - loaded > (confirmed ? 350 : 1500)) return true; continue; }
            // la voce può restare anche dopo la conferma (app con servizi che ripartono da soli)
            if (confirmed) { if (now - loaded > 1100) return true; continue; }
            // appena aperta la scheda ignora i tocchi: si aspetta e, se serve, si riprova
            if (now - loaded > 500 && now - tapped > 1200) { press(row); tapped = now; }
        }
        return false;
    }

    private static boolean press(AccessibilityNodeInfo n) {
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        SystemClock.sleep(60);
        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private String text(String res, String def) {
        try {
            Resources r = s.getPackageManager().getResourcesForApplication(Skin.SETTINGS);
            int id = r.getIdentifier(res, "string", Skin.SETTINGS);
            return id == 0 ? def : r.getString(id);
        } catch (Exception e) { return def; }
    }

    /** nodo con esattamente quel testo */
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo r, String t) {
        for (AccessibilityNodeInfo n : r.findAccessibilityNodeInfosByText(t))
            if (n.getText() != null && n.getText().toString().trim().equalsIgnoreCase(t)) return n;
        return null;
    }

    private static AccessibilityNodeInfo row(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent()) if (n.isClickable()) return n;
        return null;
    }
}
