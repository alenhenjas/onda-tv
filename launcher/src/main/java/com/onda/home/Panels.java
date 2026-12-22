package com.onda.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;
import android.provider.Settings;
import android.util.Log;

/** collegamenti alle funzioni originali della tv */
final class Panels {
    static final String GOOGLE = "com.google.android.apps.tv.launcherx";

    private Panels() { }

    static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            Log.w("OndaHome", "non apribile: " + i, e);
            return false;
        }
    }

    /** pannello laterale di google tv: immagine, audio, wi-fi, bluetooth, input */
    static boolean quick(Context c) {
        return HomeKeyService.quickPanel() || settings(c);
    }

    static boolean settings(Context c) {
        HomeKeyService.settingsComing("Impostazioni");
        return start(c, new Intent(Settings.ACTION_SETTINGS));
    }

    static boolean network(Context c) {
        HomeKeyService.settingsComing("Rete e Internet");
        return start(c, new Intent(Settings.ACTION_WIFI_SETTINGS)) || settings(c);
    }

    /** selettore sorgenti originale tcl */
    static boolean inputs(Context c) {
        return start(c, new Intent("com.android.tv.action.VIEW_INPUTS")) || quick(c);
    }

    static boolean input(Context c, String inputId) {
        return start(c, new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(inputId)));
    }

    /** la home originale resta raggiungibile */
    static boolean google(Context c) {
        HomeKeyService.originalHome = true;
        boolean ok = start(c, new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(GOOGLE, GOOGLE + ".home.HomeActivity")));
        if (!ok) HomeKeyService.originalHome = false;
        return ok;
    }
}
