package com.onda.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/** la home: collega dati della tv e disegno */
public class HomeActivity extends Activity implements HomeView.Host {

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread worker;
    private Handler bg;
    private Apps apps;
    private HomeView view;
    private TvInputManager tv;
    private ConnectivityManager net;

    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Uri d = i.getData();
            reload(d == null ? null : d.getSchemeSpecificPart());
        }
    };
    private final BroadcastReceiver clock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { view.tick(); }
    };
    private final TvInputManager.TvInputCallback inputs = new TvInputManager.TvInputCallback() {
        @Override public void onInputStateChanged(String id, int state) { showInputs(); }
        @Override public void onInputAdded(String id) { showInputs(); }
        @Override public void onInputRemoved(String id) { showInputs(); }
        @Override public void onInputUpdated(String id) { showInputs(); }
        @Override public void onTvInputInfoUpdated(TvInputInfo info) { showInputs(); }
    };
    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities k) {
            boolean wire = k.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            main.post(() -> view.setNetwork(wire ? R.drawable.ic_wired : R.drawable.ic_wifi));
        }
        @Override public void onLost(Network n) { main.post(() -> view.setNetwork(R.drawable.ic_offline)); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        view = new HomeView(this, this);
        setContentView(view);
        getWindow().setBackgroundDrawable(null); // lo sfondo lo disegna già la vista
        worker = new HandlerThread("apps");
        worker.start();
        bg = new Handler(worker.getLooper());
        apps = new Apps(getApplicationContext());
        reload(null);
        LinksProvider.changed = () -> reload(LinksProvider.dirty);

        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packages, f);

        tv = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tv != null) tv.registerCallback(inputs, main);
        showInputs();

        net = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (net.getActiveNetwork() == null) view.setNetwork(R.drawable.ic_offline);
        net.registerDefaultNetworkCallback(network);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(clock, f);
        view.tick();
        showInputs();
        view.enter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        HomeKeyService.homeShown(true);
    }

    @Override
    protected void onPause() {
        HomeKeyService.homeShown(false);
        super.onPause();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(clock);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        LinksProvider.changed = null;
        unregisterReceiver(packages);
        if (tv != null) tv.unregisterCallback(inputs);
        net.unregisterNetworkCallback(network);
        worker.quitSafely();
        super.onDestroy();
    }

    /** tasto home mentre siamo già qui: si torna all'inizio */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!"com.onda.home.BACK".equals(i.getAction())) view.reset();
    }

    private void reload(String changed) {
        bg.post(() -> {
            apps.load(changed);
            main.post(this::showApps);
        });
    }

    private void showApps() {
        List<Item> home = apps.home(), all = apps.all();
        for (Item i : all) i.on = apps.inHome(i.id);
        for (Item i : home) i.on = true;
        view.setApps(home, all);
    }

    private void showInputs() {
        List<Item> out = new ArrayList<>();
        if (tv != null) {
            List<TvInputInfo> list = tv.getTvInputList();
            Item tuner = null;
            for (TvInputInfo in : list) {
                if (in.getType() == TvInputInfo.TYPE_TUNER && in.getId().contains("/HW")) {
                    tuner = new Item(Item.INPUT, "tuner");
                    tuner.title = "TV";
                    tuner.sub = "Antenna";
                    tuner.icon = R.drawable.ic_tv;
                }
                if (in.getType() != TvInputInfo.TYPE_HDMI || in.getParentId() != null) continue;
                Item it = new Item(Item.INPUT, in.getId());
                String port = String.valueOf(in.loadLabel(this)).trim();
                CharSequence custom = in.loadCustomLabel(this);
                String name = custom == null ? "" : custom.toString().trim();
                // il nome del dispositivo arriva via hdmi-cec
                for (TvInputInfo ch : list) {
                    if (name.isEmpty() && in.getId().equals(ch.getParentId())) {
                        name = String.valueOf(ch.loadLabel(this)).trim();
                    }
                }
                it.on = state(in.getId()) == TvInputManager.INPUT_STATE_CONNECTED;
                boolean known = !name.isEmpty() && !name.equalsIgnoreCase(port);
                it.title = known ? name : port;
                it.sub = known ? port : it.on ? "Attivo" : "Ingresso";
                it.icon = name.toLowerCase().matches(".*(playstation|ps\\d|xbox|switch|nintendo).*")
                        ? R.drawable.ic_game : R.drawable.ic_hdmi;
                out.add(it);
            }
            out.sort((a, b) -> port(a).compareTo(port(b)));
            if (tuner != null) out.add(tuner);
        }
        Item more = new Item(Item.INPUT, "more");
        more.title = "Altri";
        more.sub = "AirPlay e altro";
        more.icon = R.drawable.ic_inputs;
        out.add(more);
        view.setInputs(out);
    }

    private static String port(Item i) { return i.title.startsWith("HDMI") ? i.title : i.sub; }

    private int state(String id) {
        try { return tv.getInputState(id); } catch (Exception e) { return -1; }
    }

    // ---- azioni richieste dalla vista ----

    @Override
    public void open(Item it) {
        boolean ok = true;
        if (it.kind == Item.APP) {
            Intent i = apps.launch(it.id);
            ok = i != null && Panels.start(this, i);
        } else if (it.kind == Item.INPUT) {
            if (it.id.equals("more")) ok = Panels.inputs(this);
            else if (it.id.equals("tuner")) {
                Intent i = apps.launch("com.tcl.tv");
                ok = i != null ? Panels.start(this, i) : Panels.inputs(this);
            } else ok = Panels.input(this, it.id);
        } else switch (it.id) {
            case "net": ok = Panels.network(this); break;
            case "quick": ok = Panels.quick(this); break;
            case "gear": ok = Panels.settings(this); break;
            case "google": ok = Panels.google(this); break;
            case "skin": Skin.setEnabled(this, !Skin.enabled(this)); view.refreshLabels(); break;
        }
        if (!ok) view.toast("Non riesco ad aprire " + it.title);
    }

    @Override
    public void toggle(Item it) {
        apps.toggle(it.id);
        if (Links.is(it.id)) Links.remove(this, it.id); // un collegamento tolto dalla home si rimette da onda
        showApps();
    }

    @Override
    public void hideName(Item it) {
        Links.hideName(this, it.id, !it.noName);
        reload(it.id);
    }

    /** chiusura completa: un collegamento gira dentro onda browser, quindi si chiude quello */
    @Override
    public void close(Item it) {
        boolean link = Links.is(it.id);
        if (!HomeKeyService.close(link ? Links.BROWSER : it.id, link ? "ONDA Browser" : it.title))
            view.toast("Attiva ONDA TV in Impostazioni › Accessibilità");
    }

    @Override public String skinLabel() {
        return Skin.enabled(this) ? "Impostazioni: stile ONDA" : "Impostazioni: stile originale";
    }

    @Override public void move(Item it, Item target) { apps.move(it.id, target.id); showApps(); }

    @Override public boolean removable(Item it) { return !Links.is(it.id) && !apps.system(it.id); }

    @Override
    public void info(Item it) {
        Panels.start(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + it.id)));
    }

    @Override
    public void uninstall(Item it) {
        Panels.start(this, new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + it.id)));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (HomeKeyService.closing()) return true; // tasti generati dalla chiusura di un'app
        return view.key(e) || super.dispatchKeyEvent(e);
    }
}
