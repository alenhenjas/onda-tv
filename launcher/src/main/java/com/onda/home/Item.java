package com.onda.home;

import android.graphics.Bitmap;
import android.graphics.RectF;

/** un elemento selezionabile: app, ingresso o pulsante */
final class Item {
    static final int APP = 0, INPUT = 1, ICON = 2, TILE = 3;

    final int kind;
    final String id;
    String title = "", sub = "";
    int icon;               // risorsa vettoriale per ingressi e pulsanti
    Bitmap art;             // copertina dell'app già pronta
    int glow = 0xFF3A6BFF;  // colore dell'alone quando è selezionata
    boolean noName;         // collegamento mostrato solo con l'icona
    boolean on;             // ingresso con segnale / app presente in home
    final RectF r = new RectF();
    // animazione: selezione 0..1 e posizione disegnata
    float f, x, y;
    boolean placed;

    Item(int kind, String id) { this.kind = kind; this.id = id; }

    String key() { return kind + ":" + id; }
}
