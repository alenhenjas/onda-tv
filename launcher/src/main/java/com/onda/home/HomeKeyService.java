package com.onda.home;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * porta il tasto home su onda tv senza toccare la home di google:
 * pressione breve = onda tv, pressione lunga = pannello rapido di google tv (come prima).
 * riapre onda tv a ogni accensione e disegna le impostazioni in stile onda.
 * se il servizio viene spento la tv torna da sola al comportamento originale.
 */
public class HomeKeyService extends AccessibilityService {

    static final int EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_VIEW_FOCUSED
            | AccessibilityEvent.TYPE_VIEW_SELECTED | AccessibilityEvent.TYPE_VIEW_SCROLLED
            | AccessibilityEvent.TYPE_VIEW_CLICKED;

    /** true quando l'utente ha chiesto apposta la home originale: vale fino al prossimo tasto home */
    static volatile boolean originalHome;

    private static HomeKeyService self;

    /** pannello rapido originale: lo può aprire solo il sistema, quindi si passa dal servizio */
    static boolean quickPanel() {
        if (self == null) return false;
        self.quickAt = SystemClock.uptimeMillis();
        return self.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    /** chiude del tutto un'app con "forza interruzione" delle impostazioni */
    static boolean close(String pkg, String label) {
        if (self == null || self.closer.busy()) return self != null;
        self.closer.run(pkg, label);
        return true;
    }

    /** copre subito lo schermo mentre le impostazioni si aprono */
    static void settingsComing(String title) { if (self != null) self.skin.expect(title); }

    static boolean closing() { return self != null && self.closer.busy(); }

    static void homeShown(boolean visible) { if (self != null) self.skin.home(visible); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private Skin skin;
    private Closer closer;
    private boolean longDone;
    private long lastOpen, quickAt;

    private final Runnable onLong = () -> {
        longDone = true;
        Panels.quick(this);
    };

    /** la tv si riaccende: se davanti c'è la home di google si torna su onda tv */
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                originalHome = false;
                quickAt = 0;
                for (long t : new long[]{300, 900, 1800, 3000, 5000, 8000, 12000}) main.postDelayed(HomeKeyService.this::ensureHome, t);
            } else skin.leave();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        skin = new Skin(this);
        closer = new Closer(this, skin);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, f);
    }

    @Override
    protected void onServiceConnected() {
        self = this;
        // dopo un aggiornamento dell'app il sistema può non riavvisare la home di google che il servizio
        // è attivo: cambiare e rimettere gli eventi richiesti obbliga il sistema a rimandare l'avviso
        for (long t : new long[]{400, 4000, 20000}) main.postDelayed(this::announce, t);
        // all'accensione la home di google può essere già davanti
        if (SystemClock.elapsedRealtime() < 180_000) open();
        for (long t : new long[]{1500, 4000, 9000, 20000, 40000}) main.postDelayed(this::ensureHome, t);
    }

    private void announce() {
        if (self != this) return;
        listen(AccessibilityEvent.TYPE_ANNOUNCEMENT);
        main.postDelayed(() -> { if (self == this) listen(EVENTS); }, 250);
    }

    private void listen(int types) {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        i.eventTypes = types;
        setServiceInfo(i);
    }

    private void ensureHome() {
        if (self != this || originalHome || closer.busy()) return;
        if (SystemClock.uptimeMillis() - quickAt < 15_000 && quickAt > 0) return;
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (r != null && Panels.GOOGLE.contentEquals(String.valueOf(r.getPackageName()))) open();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (closer.busy()) return true; // durante la chiusura i tasti non devono finire nelle impostazioni
        if (e.getKeyCode() != KeyEvent.KEYCODE_HOME) {
            skin.key(e);
            return false;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                longDone = false;
                main.removeCallbacks(onLong);
                main.postDelayed(onLong, 550);
            }
        } else {
            main.removeCallbacks(onLong);
            if (!longDone && !e.isCanceled()) {
                originalHome = false;
                open();
            }
        }
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        if (Skin.SETTINGS.contentEquals(pkg)) { skin.event(); return; }
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || originalHome) return;
        String c = String.valueOf(e.getClassName());
        if (c.endsWith(".home.HomeActivity") || c.endsWith(".home.VanillaModeHomeActivity")) {
            // evita rimbalzi se la home di google si riapre a raffica
            long now = SystemClock.uptimeMillis();
            if (now - lastOpen > 300) open();
        }
    }

    void open() { open("com.onda.home.HOME_KEY"); }

    void open(String action) {
        lastOpen = SystemClock.uptimeMillis();
        startActivity(new Intent(this, HomeActivity.class)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    public void onDestroy() {
        self = null;
        unregisterReceiver(screen);
        skin.destroy();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() { }
}
