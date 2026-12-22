package com.onda.tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.speech.RecognizerIntent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    static final String HOME = ORIGIN + "/assets/home/index.html";
    static final String MENU = ORIGIN + "/assets/home/menu.html";

    static final String DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    // user agent di una TV: youtube.com/tv mostra l'interfaccia "YouTube per TV" (navigazione a riquadri col telecomando)
    static final String TV_UA =
            "Mozilla/5.0 (Linux; Android 12; TCL Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Safari/537.36 "
                    + "Cobalt/25.lts.30.1034943-gold (unlike Gecko) v8/8.8.278.17-jit gles Starboard/15, "
                    + "TCL_TV_MT9216/0.0 (TCL, 50Q7C, Wireless) com.google.android.youtube.tv/5.10.1";
    static final String DEFAULT_FAVS = "[{\"name\":\"YouTube\",\"url\":\"https://www.youtube.com/tv\"},"
            + "{\"name\":\"Google\",\"url\":\"https://www.google.com/\"},"
            + "{\"name\":\"Wikipedia\",\"url\":\"https://it.wikipedia.org/\"},"
            + "{\"name\":\"RaiPlay\",\"url\":\"https://www.raiplay.it/\"}]";

    enum Mode { HOME, YT, WEB }

    private OndaWebView web, overlay;
    private ImageView snapshot;
    private FrameLayout root;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private SharedPreferences prefs;
    private AdBlocker ad;
    private Filters filters;
    private WebViewAssetLoader assets;
    private String navJs, sitesJs, cosmeticJs, defaultUa;
    private boolean docStart;
    private volatile String currentUrl = HOME;
    private volatile boolean inputFocused;
    private volatile long lastOk;
    private long lastBack;
    private boolean menuOpen;
    private CursorView cursor;
    private volatile boolean videoMode;          // un video a schermo intero: i tasti vanno al telecomando video
    private boolean kUp, kDown, kLeft, kRight;
    private long holdStart, lastHover;
    private final android.view.Choreographer choreo = android.view.Choreographer.getInstance();
    private boolean looping;
    private long lastFrameNs;
    // il cursore sparisce dopo 3 s fermo e riappare dove era al primo movimento
    private final Runnable hideCursor = () -> { if (cursor != null) cursor.animate().alpha(0f).setDuration(260).start(); };
    private void cursorAwake() {
        ui.removeCallbacks(hideCursor);
        if (cursor.getAlpha() < 1f) { cursor.animate().cancel(); cursor.animate().alpha(1f).setDuration(90).start(); }
        ui.postDelayed(hideCursor, 3000);
    }
    private OndaWebView popup; // finestra di login (google, twitch, ...)
    private final Map<String, Long> visited = new HashMap<>();
    private static final Pattern AUTH_HOST = Pattern.compile(
            "^(accounts\\.google\\.[a-z.]+|accounts\\.youtube\\.com|appleid\\.apple\\.com|login\\.microsoftonline\\.com|login\\.live\\.com|"
            + "(www\\.|m\\.)?facebook\\.com|id\\.twitch\\.tv|passport\\.twitch\\.tv|accounts\\.spotify\\.com|github\\.com|discord\\.com|"
            + "api\\.twitter\\.com|x\\.com|twitter\\.com|auth\\.[a-z0-9.-]+|login\\.[a-z0-9.-]+|sso\\.[a-z0-9.-]+|id\\.[a-z0-9.-]+)$");
    private static final Pattern AUTH_PATH = Pattern.compile("(?i)(oauth|authorize|signin|sign-in|sign_in|login|logon|sso|/auth)");
    private final Handler ui = new Handler(Looper.getMainLooper());

    // =====================================================================
    // =====================================================================
    // collegamenti dalla home della tv (ONDA Home): aprono qui dentro il sito scelto,
    // quindi con lo stesso blocco pubblicità, gli stessi accessi salvati e lo stesso cursore
    // =====================================================================
    static final String SPEEDTEST = ORIGIN + "/assets/home/speedtest.html";
    private String tvLink;        // collegamento aperto dalla home della tv, null se si naviga da onda
    private boolean tvLinkFresh;  // alla prima pagina caricata la cronologia precedente va tolta
    private boolean okHeld, okLong;

    private static boolean isTvLink(Intent i) {
        String u = i == null ? null : i.getStringExtra("url");
        return i != null && TvHome.ACTION_OPEN.equals(i.getAction()) && u != null
                && (u.equals(TvHome.SPEEDTEST) || u.matches("(?i)^https?://.+"));
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (isTvLink(i)) {
            String u = i.getStringExtra("url");
            if (u.equals(tvLink)) return; // è già aperto: si riprende da dove eri
            hideMenu();
            if (customView != null) hideCustom();
            closePopup();
            openTvLink(u);
        } else if (tvLink != null && Intent.ACTION_MAIN.equals(i.getAction())) {
            tvLink = null;                // icona di onda: si torna alla home del browser
            openUrl(HOME);
        }
    }

    private void openTvLink(String u) {
        String url = u.equals(TvHome.SPEEDTEST) ? SPEEDTEST : rewriteYouTube(u);
        if (isYtTv(url) && openInSmartTube(url)) { // scelta "youtube si apre con smarttube"
            if (web.getUrl() == null) openUrl(HOME);
            moveTaskToBack(true);
            return;
        }
        tvLink = u;
        tvLinkFresh = true;
        applyMode(url);
        currentUrl = url;
        web.loadUrl(url);
        web.requestFocus();
    }

    /** indietro dalla prima pagina del collegamento: si torna alla home della tv */
    private boolean leaveTvLink() {
        if (tvLink == null) return false;
        tvLink = null;
        tvLinkFresh = false;
        moveTaskToBack(true);
        openUrl(HOME); // la prossima volta onda riparte dalla sua home
        return true;
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.rgb(5, 6, 13)));
        prefs = getSharedPreferences("onda", MODE_PRIVATE);
        ad = AdBlocker.get(this);
        filters = Filters.get(this);
        navJs = readAsset("js/nav.js");
        cosmeticJs = readAsset("js/cosmetic.js");
        sitesJs = readAsset("js/sites.js");
        assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        setConsentCookies();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(5, 6, 13));
        web = new OndaWebView(this);
        web.setBackgroundColor(Color.rgb(5, 6, 13));
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        cursor = new CursorView(this);
        cursor.setVisibility(View.GONE);
        root.addView(cursor, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.post(() -> cursor.moveTo(root.getWidth() / 2f, root.getHeight() / 2f));

        snapshot = new ImageView(this);
        snapshot.setScaleType(ImageView.ScaleType.FIT_XY);
        snapshot.setVisibility(View.GONE);
        root.addView(snapshot, new FrameLayout.LayoutParams(-1, -1));

        overlay = new OndaWebView(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        hideSystemUi();

        setupWeb();
        setupOverlay();

        if (b != null) web.restoreState(b);
        else if (isTvLink(getIntent())) openTvLink(getIntent().getStringExtra("url"));
        else openUrl(prefs.getBoolean("intro", true) ? HOME + "?intro=1" : HOME); // animazione solo all'avvio a freddo
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupWeb() {
        defaultUa = WebSettings.getDefaultUserAgent(this);
        configure(web);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
    }

    /** impostazioni comuni: js, storage persistente, cookie, script, adblock */
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void configure(WebView v) {
        WebSettings s = v.getSettings();
        // fluidità: rendering in hardware, priorità alta al motore della pagina, pre-rendering per lo scorrimento
        if (Build.VERSION.SDK_INT >= 26) v.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        // cookie persistenti (anche di terze parti): gli accessi restano salvati tra un avvio e l'altro
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(v, true);
        // niente header X-Requested-With: alcuni login (google) rifiutano le webview riconoscibili
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST))
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, Collections.emptySet());

        v.addJavascriptInterface(new Bridge(), "OndaBridge");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // script in tutti i frame (anche negli iframe dei player), prima degli script della pagina
            WebViewCompat.addDocumentStartJavaScript(v, cosmeticJs, Collections.singleton("*"));
            WebViewCompat.addDocumentStartJavaScript(v, sitesJs, Collections.singleton("*"));
            WebViewCompat.addDocumentStartJavaScript(v, navJs, Collections.singleton("*"));
            docStart = true;
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupOverlay() {
        WebSettings s = overlay.getSettings();
        s.setJavaScriptEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false);
        overlay.addJavascriptInterface(new MenuBridge(), "OndaMenu");
        overlay.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return assets.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        overlay.loadUrl(MENU);
    }

    // =====================================================================
    // modalità e navigazione
    // =====================================================================
    static boolean isHome(String u) { return u != null && u.startsWith(ORIGIN + "/assets/home/"); }

    static boolean isYtTv(String u) {
        if (u == null) return false;
        Uri p = Uri.parse(u);
        String h = p.getHost(), path = p.getPath();
        return h != null && (h.equals("youtube.com") || h.endsWith(".youtube.com")) && path != null && path.startsWith("/tv");
    }

    private Mode mode() {
        String u = currentUrl;
        if (isHome(u)) return Mode.HOME;
        if (isYtTv(u)) return Mode.YT;
        return Mode.WEB;
    }

    /** qualsiasi link a youtube diventa la versione TV */
    static String rewriteYouTube(String url) {
        try {
            Uri u = Uri.parse(url);
            String h = u.getHost();
            if (h == null) return url;
            h = h.toLowerCase();
            boolean yt = h.equals("youtube.com") || h.equals("www.youtube.com") || h.equals("m.youtube.com");
            if (h.equals("youtu.be")) {
                String id = u.getLastPathSegment();
                return id == null ? "https://www.youtube.com/tv" : "https://www.youtube.com/tv#/watch?v=" + id;
            }
            if (!yt) return url;
            String path = u.getPath() == null ? "/" : u.getPath();
            if (path.startsWith("/tv") || path.startsWith("/embed") || path.startsWith("/api") || path.startsWith("/s/")
                    || path.startsWith("/youtubei")) return url;
            if (path.startsWith("/watch") && u.getQueryParameter("v") != null)
                return "https://www.youtube.com/tv#/watch?v=" + u.getQueryParameter("v");
            if (path.startsWith("/shorts/")) return "https://www.youtube.com/tv#/watch?v=" + u.getLastPathSegment();
            if (path.startsWith("/results") && u.getQueryParameter("search_query") != null)
                return "https://www.youtube.com/tv#/search?q=" + Uri.encode(u.getQueryParameter("search_query"));
            return "https://www.youtube.com/tv";
        } catch (Exception e) {
            return url;
        }
    }

    /** imposta lo user agent giusto per l'indirizzo che sta per essere caricato */
    private void applyMode(String url) {
        String ua = isYtTv(url) ? TV_UA : (prefs.getBoolean("desktop", true) ? DESKTOP_UA : defaultUa);
        WebSettings s = web.getSettings();
        if (!ua.equals(s.getUserAgentString())) s.setUserAgentString(ua);
    }

    static final String[] SMARTTUBE = {"org.smarttube.stable", "org.smarttube.beta", "com.teamsmart.videomanager.tv"};

    /** youtube con smarttube (player nativo: 4k, hdr, 60 fps, senza pubblicità) se installato */
    private boolean openInSmartTube(String url) {
        if (!prefs.getBoolean("smarttube", true)) return false;
        for (String pkg : SMARTTUBE) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (launch == null) continue;
            try {
                int w = url.indexOf("watch?v=");
                int sq = url.indexOf("#/search?q=");
                if (w >= 0) {
                    String id = url.substring(w + 8).split("[&#?]")[0];
                    Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id)).setPackage(pkg);
                    startActivity(v);
                } else if (sq >= 0) {
                    String q = url.substring(sq + 11);
                    Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + q)).setPackage(pkg);
                    startActivity(v);
                } else startActivity(launch);
                return true;
            } catch (Exception e) {
                try { startActivity(launch); return true; } catch (Exception ignored) { }
            }
        }
        return false;
    }

    void openUrl(String url) {
        url = rewriteYouTube(url);
        if (isYtTv(url) && openInSmartTube(url)) return;
        applyMode(url);
        currentUrl = url;
        web.loadUrl(url);
        web.requestFocus();
    }

    void goHome() {
        tvLink = null;
        // se la home è già nella cronologia ci si torna, altrimenti si carica
        WebBackForwardList l = web.copyBackForwardList();
        for (int i = l.getCurrentIndex() - 1; i >= 0; i--) {
            if (isHome(l.getItemAtIndex(i).getUrl())) { historyGo(i - l.getCurrentIndex()); return; }
        }
        openUrl(HOME);
    }

    private void historyGo(int steps) {
        WebBackForwardList l = web.copyBackForwardList();
        int t = l.getCurrentIndex() + steps;
        if (t < 0 || t >= l.getSize()) return;
        applyMode(l.getItemAtIndex(t).getUrl());
        web.goBackOrForward(steps);
    }

    /** prima di youtube c'è un'altra pagina a cui tornare */
    private boolean hasOtherPages() {
        WebBackForwardList l = web.copyBackForwardList();
        for (int i = l.getCurrentIndex() - 1; i >= 0; i--) if (!isYtTv(l.getItemAtIndex(i).getUrl())) return true;
        return false;
    }

    /** uscita da youtube tv: torna all'ultima pagina che non è youtube (di solito la home) */
    private void leaveYouTube() {
        if (tvLink != null && !hasOtherPages()) { leaveTvLink(); return; }
        WebBackForwardList l = web.copyBackForwardList();
        for (int i = l.getCurrentIndex() - 1; i >= 0; i--) {
            if (!isYtTv(l.getItemAtIndex(i).getUrl())) { historyGo(i - l.getCurrentIndex()); return; }
        }
        openUrl(HOME);
    }

    String resolveInput(String text) {
        String t = text.trim();
        if (t.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) return t;
        if (!t.contains(" ") && t.matches("(?i)^([\\w-]+\\.)+[a-z]{2,}(:\\d+)?(/.*)?$")) return "https://" + t;
        String engine = prefs.getString("engine", "google");
        String base = "duckduckgo".equals(engine) ? "https://duckduckgo.com/?q="
                : "bing".equals(engine) ? "https://www.bing.com/search?q=" : "https://www.google.com/search?q=";
        try { return base + URLEncoder.encode(t, "UTF-8"); } catch (Exception e) { return base + Uri.encode(t); }
    }

    // =====================================================================
    // WebViewClient: pagine locali, adblock, controllo dei reindirizzamenti
    // =====================================================================
    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            try { return intercept(r); } catch (Exception e) { return null; }
        }

        private WebResourceResponse intercept(WebResourceRequest r) {
            Uri u = r.getUrl();
            if (ORIGIN.equals(u.getScheme() + "://" + u.getHost())) return assets.shouldInterceptRequest(u);
            String scheme = u.getScheme();
            if (scheme == null || !scheme.startsWith("http")) return null;
            String host = u.getHost();
            if (r.isForMainFrame() || !prefs.getBoolean("adblock", true)) return null;
            if (ad.isBlocked(host)) return empty();
            // regole easylist sul percorso (youtube escluso: lì agisce lo script dedicato)
            if (!isGoogleMedia(host) && filters.blocks(u.toString(), host, Uri.parse(currentUrl).getHost())) return empty();
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (!r.isForMainFrame()) return false;
            String url = r.getUrl().toString();
            String scheme = r.getUrl().getScheme();
            if (scheme == null) return true;
            if (scheme.equals("intent")) {
                // link "apri nell'app": si usa l'indirizzo web di riserva se c'è
                int i = url.indexOf("S.browser_fallback_url=");
                if (i > 0) {
                    String fb = url.substring(i + 23);
                    int e = fb.indexOf(';');
                    if (e > 0) fb = fb.substring(0, e);
                    openUrl(Uri.decode(fb));
                }
                return true;
            }
            if (!scheme.equals("http") && !scheme.equals("https")) return true;
            String host = r.getUrl().getHost();
            if (prefs.getBoolean("adblock", true) && ad.isBlocked(host)) {
                toast("Bloccato " + host);
                return true;
            }
            String rw = rewriteYouTube(url);
            if (!rw.equals(url) || isYtTv(url) != isYtTv(currentUrl)) { openUrl(rw); return true; }
            if (isHome(currentUrl)) return false;
            String curHost = Uri.parse(currentUrl).getHost();
            if (curHost == null || AdBlocker.baseDomain(curHost).equals(AdBlocker.baseDomain(host))) return false;
            // cambio di sito: consentito se nasce da un tuo click, da un redirect del server,
            // da un login o verso un sito già aperto di recente; bloccati solo i salti automatici
            if (r.hasGesture() || r.isRedirect()) return false;
            if (SystemClock.uptimeMillis() - lastOk < 8000) return false;
            if (isAuth(r.getUrl()) || recentlyVisited(host)) return false;
            return true; // salto automatico verso un altro sito senza tuo click: ignorato
        }

        @Override
        public void onPageStarted(WebView v, String url, Bitmap f) {
            currentUrl = url;
            videoMode = false;
            ui.post(() -> updateCursor());
            String h = Uri.parse(url).getHost();
            if (h != null) visited.put(AdBlocker.baseDomain(h), SystemClock.uptimeMillis());
            inputFocused = false;
            if (!docStart) { v.evaluateJavascript(cosmeticJs, null); v.evaluateJavascript(sitesJs, null); v.evaluateJavascript(navJs, null); }
        }

        @Override
        public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            currentUrl = url;
        }

        @Override
        public void onPageFinished(WebView v, String url) {
            if (!docStart) { v.evaluateJavascript(sitesJs, null); v.evaluateJavascript(navJs, null); }
            if (tvLinkFresh) { tvLinkFresh = false; v.clearHistory(); }
            CookieManager.getInstance().flush(); // salva subito eventuali accessi
            if (isYtTv(url) || isHome(url)) v.requestFocus();
            updateCursor();
            if (isHome(url)) v.evaluateJavascript("window.ondaRefresh&&window.ondaRefresh()", null);
        }
    }

    private static boolean isGoogleMedia(String h) {
        return h != null && (h.endsWith("youtube.com") || h.endsWith("googlevideo.com") || h.endsWith("ytimg.com")
                || h.endsWith("ggpht.com") || h.equals("appassets.androidplatform.net"));
    }

    private static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    // =====================================================================
    // WebChromeClient: popup e video a schermo intero
    // =====================================================================
    private class Chrome extends WebChromeClient {
        @Override
        public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
            // come chrome: popup automatici bloccati; quelli nati da un tuo click si aprono come nuova "scheda"
            // sopra la pagina (Indietro la chiude), tranne quelli verso domini pubblicitari, bloccati in silenzio
            if (!gesture) return false;
            OndaWebView child = new OndaWebView(MainActivity.this);
            configure(child);
            child.getSettings().setUserAgentString(web.getSettings().getUserAgentString());
            child.setBackgroundColor(Color.WHITE);
            child.setWebViewClient(new WebViewClient() {
                boolean decided;
                volatile String pageHost; // letto dal thread di rete: mai chiamare metodi della webview da lì

                @Override
                public void onPageStarted(WebView t, String url, Bitmap f) { pageHost = Uri.parse(url).getHost(); }

                @Override
                public WebResourceResponse shouldInterceptRequest(WebView t, WebResourceRequest r) {
                    try {
                        if (r.isForMainFrame() || !prefs.getBoolean("adblock", true)) return null;
                        String h = r.getUrl().getHost();
                        if (ad.isBlocked(h)) return empty();
                        if (!isGoogleMedia(h) && filters.blocks(r.getUrl().toString(), h, pageHost)) return empty();
                    } catch (Exception ignored) { }
                    return null;
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView t, WebResourceRequest r) {
                    Uri u = r.getUrl();
                    String sc = u.getScheme();
                    if (sc == null || !(sc.equals("http") || sc.equals("https"))) return true;
                    String h = u.getHost();
                    boolean adHost = h == null || (prefs.getBoolean("adblock", true) && ad.isBlocked(h));
                    if (!decided) {
                        decided = true;
                        if (adHost) { t.destroy(); return true; }               // pubblicità: niente scheda
                        String curHost = Uri.parse(currentUrl).getHost();
                        boolean same = curHost != null && AdBlocker.baseDomain(curHost).equals(AdBlocker.baseDomain(h));
                        if (same && !isAuth(u)) { openUrl(u.toString()); t.destroy(); return true; }
                        if (isYtTv(rewriteYouTube(u.toString()))) { openUrl(u.toString()); t.destroy(); return true; }
                        showPopup((OndaWebView) t);
                        return false;
                    }
                    // la scheda finisce su un dominio pubblicitario dopo dei redirect: si chiude da sola
                    if (adHost) { if (t == popup) closePopup(); return true; }
                    return false;
                }

                @Override
                public void onPageFinished(WebView t, String url) { CookieManager.getInstance().flush(); }
            });
            child.setWebChromeClient(new WebChromeClient() {
                @Override
                public boolean onCreateWindow(WebView w, boolean d, boolean g, Message m) { return false; }

                @Override
                public void onCloseWindow(WebView w) { closePopup(); }
            });
            ((WebView.WebViewTransport) msg.obj).setWebView(child);
            msg.sendToTarget();
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = view;
            customCb = cb;
            root.addView(view, 1, new FrameLayout.LayoutParams(-1, -1));
            hideSystemUi();
            videoMode = true;
            updateCursor();
        }

        @Override
        public void onHideCustomView() { hideCustom(); }

        @Override
        public Bitmap getDefaultVideoPoster() { return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); }
    }

    private void showPopup(OndaWebView w) {
        if (popup != null) closePopup();
        popup = w;
        root.addView(w, 1, new FrameLayout.LayoutParams(-1, -1));
        w.requestFocus();
        inputFocused = false;
        cursor.bringToFront();
        updateCursor();
    }

    private void closePopup() {
        if (popup == null) return;
        OndaWebView w = popup;
        popup = null;
        root.removeView(w);
        w.destroy();
        inputFocused = false;
        CookieManager.getInstance().flush();
        web.requestFocus();
        updateCursor();
    }

    private WebView active() { return popup != null ? popup : web; }

    private boolean isAuth(Uri u) {
        String h = u.getHost();
        if (h == null) return false;
        h = h.toLowerCase();
        return AUTH_HOST.matcher(h).matches() || AUTH_PATH.matcher(u.getPath() == null ? "" : u.getPath()).find();
    }

    private boolean recentlyVisited(String host) {
        if (host == null) return false;
        Long t = visited.get(AdBlocker.baseDomain(host));
        return t != null && SystemClock.uptimeMillis() - t < 30 * 60 * 1000;
    }

    private void hideCustom() {
        if (customView == null) return;
        root.removeView(customView);
        customView = null;
        WebChromeClient.CustomViewCallback cb = customCb;
        customCb = null;
        if (cb != null) cb.onCustomViewHidden();
        hideSystemUi();
        videoMode = false;
        updateCursor();
        // il player potrebbe essere ancora in riproduzione: lo stato lo riaggiorna la pagina
        web.evaluateJavascript("window.__stm&&window.__stm.report&&window.__stm.report()", null);
    }

    private void confirmOpen(String url) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Aprire un altro sito?")
                .setMessage(Uri.parse(url).getHost())
                .setPositiveButton("Apri", (d, w) -> openUrl(url))
                .setNegativeButton("Blocca", null)
                .show();
    }

    // =====================================================================
    // bridge JS -> app
    // =====================================================================
    private class Bridge {
        // ---- per tutte le pagine ----
        @JavascriptInterface
        public void tap(float x, float y) {
            // accettato solo subito dopo un OK del telecomando: una pagina non può "cliccare" da sola
            if (SystemClock.uptimeMillis() - lastOk > 1500) return;
            ui.post(() -> dispatchTap(x, y));
        }

        @JavascriptInterface
        public void inputFocus(boolean f) { inputFocused = f; }

        @JavascriptInterface
        public void videoMode(boolean on) { videoMode = on; ui.post(() -> updateCursor()); }

        @JavascriptInterface
        public String cosmetic(String host, boolean top) {
            if (!prefs.getBoolean("adblock", true) || host == null) return "";
            if (host.endsWith("youtube.com") || host.equals("appassets.androidplatform.net")) return "";
            return filters.css(host, top);
        }

        @JavascriptInterface
        public void netInfo() {
            if (!home()) return;
            new Thread(() -> {
                String j = fetchNetInfo();
                ui.post(() -> { if (isHome(currentUrl)) web.evaluateJavascript("window.ondaOnNetInfo&&window.ondaOnNetInfo(" + j + ")", null); });
            }).start();
        }

        // ---- solo per la home (pagina locale dell'app) ----
        private boolean home() { return isHome(currentUrl); }

        @JavascriptInterface
        public String getFavs() { return home() ? prefs.getString("favs", DEFAULT_FAVS) : "[]"; }

        @JavascriptInterface
        public void setFavs(String json) {
            if (!home()) return;
            try { new JSONArray(json); prefs.edit().putString("favs", json).apply(); } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public String getPrefs() {
            if (!home()) return "{}";
            try {
                JSONObject o = new JSONObject();
                o.put("engine", prefs.getString("engine", "google"));
                o.put("adblock", String.valueOf(prefs.getBoolean("adblock", true)));
                o.put("desktop", String.valueOf(prefs.getBoolean("desktop", true)));
                o.put("smarttube", String.valueOf(prefs.getBoolean("smarttube", true)));
                o.put("cursor", String.valueOf(prefs.getBoolean("cursor", true)));
                o.put("intro", String.valueOf(prefs.getBoolean("intro", true)));
                o.put("hasSmarttube", String.valueOf(hasSmartTube()));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void setPref(String k, String v) {
            if (!home()) return;
            SharedPreferences.Editor e = prefs.edit();
            if ("engine".equals(k)) e.putString(k, v);
            else if ("adblock".equals(k) || "desktop".equals(k) || "smarttube".equals(k) || "cursor".equals(k) || "intro".equals(k)) e.putBoolean(k, "true".equals(v));
            e.apply();
        }

        // ---- home della tv (ONDA Home), se installata ----
        @JavascriptInterface
        public String tvHomeLinks() { return home() ? TvHome.links(MainActivity.this) : ""; }

        @JavascriptInterface
        public void tvHomeSet(String name, String url, boolean add, boolean hide, boolean quiet) {
            if (!home() || url == null) return;
            new Thread(() -> {
                boolean ok = TvHome.set(MainActivity.this, name, url, add, hide, quiet);
                if (!quiet) ui.post(() -> { if (isHome(currentUrl)) web.evaluateJavascript("window.ondaTvHome&&window.ondaTvHome(" + add + "," + ok + ")", null); });
            }).start();
        }

        @JavascriptInterface
        public void open(String url) {
            if (!home()) return;
            ui.post(() -> openUrl(url));
        }

        @JavascriptInterface
        public void showKeyboard() {
            ui.post(() -> {
                WebView v = active();
                v.requestFocus();
                // rifocalizza il campo dopo che la webview ha il focus android, poi apre la tastiera
                v.evaluateJavascript("window.ondaRefocus&&window.ondaRefocus()", r -> ui.postDelayed(() -> {
                    InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    imm.restartInput(v);
                    if (!imm.showSoftInput(v, 0)) imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
                }, 150));
            });
        }

        @JavascriptInterface
        public void voiceStop() { ui.post(() -> stopVoice()); }

        @JavascriptInterface
        public void voice() { if (home()) ui.post(() -> startVoice()); }

        @JavascriptInterface
        public void clearData() {
            if (!home()) return;
            ui.post(() -> {
                CookieManager.getInstance().removeAllCookies(v -> setConsentCookies());
                WebStorage.getInstance().deleteAllData();
                web.clearCache(true);
                web.clearFormData();
            });
        }

        @JavascriptInterface
        public void suggest(String q) {
            if (!home()) return;
            new Thread(() -> {
                String arr = fetchSuggestions(q);
                ui.post(() -> {
                    if (isHome(currentUrl))
                        web.evaluateJavascript("window.ondaOnSuggest&&window.ondaOnSuggest(" + JSONObject.quote(q.trim()) + "," + arr + ")", null);
                });
            }).start();
        }
    }

    /** provider, ip, città e server più vicino (cloudflare, stesso server usato per il test) */
    private boolean hasSmartTube() {
        for (String p : SMARTTUBE) if (getPackageManager().getLaunchIntentForPackage(p) != null
                || getPackageManager().getLeanbackLaunchIntentForPackage(p) != null) return true;
        return false;
    }

    private String fetchNetInfo() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://speed.cloudflare.com/meta").openConnection();
            c.setRequestProperty("Referer", "https://speed.cloudflare.com/");
            c.setRequestProperty("User-Agent", DESKTOP_UA);
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8)).toString();
        } catch (Exception e) {
            return "{}";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private String fetchSuggestions(String q) {
        HttpURLConnection c = null;
        try {
            URL u = new URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=it&q=" + URLEncoder.encode(q, "UTF-8"));
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String charset = "UTF-8";
            String ct = c.getContentType();
            if (ct != null && ct.toLowerCase().contains("charset=")) charset = ct.substring(ct.toLowerCase().indexOf("charset=") + 8).trim();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), charset));
            return a.getJSONArray(1).toString();
        } catch (Exception e) {
            return "[]";
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private class MenuBridge {
        @JavascriptInterface
        public void action(String a, String arg) { ui.post(() -> menuAction(a, arg)); }

        @JavascriptInterface
        public void showKeyboard() { ui.post(() -> showIme(overlay)); }
    }

    static final int REQ_VOICE = 41, REQ_MIC = 42;
    private android.speech.SpeechRecognizer recognizer;
    private int voiceAttempt;
    private long lastRms;

    private void voiceJs(String state, String text) {
        web.evaluateJavascript("window.ondaVoice&&window.ondaVoice('" + state + "'," + JSONObject.quote(text == null ? "" : text) + ")", null);
    }

    /** ricerca vocale: la schermata è quella di ONDA, l'audio arriva dal microfono del telecomando */
    void startVoice() {
        if (!(isHome(currentUrl) && currentUrl.contains("index.html"))) { openUrl(HOME + "?voice=1"); return; }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        voiceAttempt = 0;
        listen();
    }

    private void listen() {
        stopVoice();
        android.content.ComponentName svc = voiceAttempt == 0
                ? new android.content.ComponentName("com.google.android.katniss", "com.google.android.apps.tvsearch.voice.recognition.KatnissRecognitionService")
                : null;
        try {
            recognizer = svc != null ? android.speech.SpeechRecognizer.createSpeechRecognizer(this, svc)
                    : android.speech.SpeechRecognizer.createSpeechRecognizer(this);
        } catch (Exception e) { voiceFallback(); return; }
        recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { voiceJs("listening", ""); }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float db) {
                long t = SystemClock.uptimeMillis();
                if (t - lastRms < 90) return;
                lastRms = t;
                voiceJs("level", String.valueOf(Math.max(0f, Math.min(1f, (db + 2f) / 12f))));
            }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { voiceJs("thinking", ""); }
            @Override public void onError(int err) {
                boolean serviceProblem = err == android.speech.SpeechRecognizer.ERROR_CLIENT || err == android.speech.SpeechRecognizer.ERROR_SERVER
                        || err == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || err == 10 /* ERROR_TOO_MANY_REQUESTS */ || err == 11 || err == 12 || err == 13;
                if (serviceProblem && voiceAttempt == 0) { voiceAttempt = 1; listen(); return; }
                if (serviceProblem && voiceAttempt == 1) { stopVoice(); voiceFallback(); return; }
                stopVoice();
                voiceJs("error", err == android.speech.SpeechRecognizer.ERROR_NO_MATCH || err == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        ? "Non ho sentito nulla, riprova" : "Ricerca vocale non riuscita, riprova");
            }
            @Override public void onResults(Bundle r) {
                java.util.ArrayList<String> l = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                stopVoice();
                if (l != null && !l.isEmpty()) voiceJs("final", l.get(0)); else voiceJs("error", "Non ho capito, riprova");
            }
            @Override public void onPartialResults(Bundle r) {
                java.util.ArrayList<String> l = r.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) voiceJs("partial", l.get(0));
            }
            @Override public void onEvent(int t, Bundle p) { }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        voiceJs("starting", "");
        recognizer.startListening(i);
    }

    void stopVoice() {
        if (recognizer != null) {
            try { recognizer.cancel(); recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
    }

    /** ultima spiaggia: schermata vocale di sistema */
    private void voiceFallback() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        for (String pkg : new String[]{"com.google.android.katniss", "com.google.android.googlequicksearchbox"}) {
            Intent t = new Intent(i).setPackage(pkg);
            if (t.resolveActivity(getPackageManager()) != null) { i = t; break; }
        }
        try { startActivityForResult(i, REQ_VOICE); }
        catch (ActivityNotFoundException e) { voiceJs("error", "Ricerca vocale non disponibile su questa TV"); }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req != REQ_MIC) return;
        if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) { voiceAttempt = 0; listen(); }
        else voiceFallback();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE) return;
        String text = "";
        if (res == RESULT_OK && data != null) {
            java.util.ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) text = r.get(0);
        }
        if (text.isEmpty()) voiceJs("error", "Non ho sentito nulla, riprova");
        else voiceJs("final", text);
    }

    private void showIme(View v) {
        v.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (!imm.showSoftInput(v, 0)) imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
    }

    private void dispatchTap(float x, float y) {
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        active().dispatchTouchEvent(down);
        down.recycle();
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        active().dispatchTouchEvent(up);
        up.recycle();
    }

    // =====================================================================
    // telecomando
    // =====================================================================
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) return handleBack(e);
        if (code == KeyEvent.KEYCODE_SEARCH || code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_ASSIST) {
            if (e.getAction() == KeyEvent.ACTION_UP) { if (menuOpen) hideMenu(); if (isHome(currentUrl) && currentUrl.contains("index.html")) startVoice(); else openUrl(HOME + "?voice=1"); }
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS || code == KeyEvent.KEYCODE_INFO
                || code == KeyEvent.KEYCODE_GUIDE) {
            if (e.getAction() == KeyEvent.ACTION_UP) { if (menuOpen) hideMenu(); else showMenu(); }
            return true;
        }
        String k = keyName(code);
        if (k == null) return super.dispatchKeyEvent(e);

        if (menuOpen) return jsKey(overlay, e, k, false);
        if (popup != null) {
            if (inputFocused && (k.equals("left") || k.equals("right"))) return super.dispatchKeyEvent(e);
            if (inputFocused && k.equals("ok")) { if (e.getAction() == KeyEvent.ACTION_UP) showIme(popup); return true; }
            if (cursorActive()) return cursorKey(e, k);
            return jsKey(popup, e, k, true);
        }
        if (customView != null && mode() == Mode.YT) return super.dispatchKeyEvent(e);
        switch (mode()) {
            case YT:
                return super.dispatchKeyEvent(e); // youtube tv gestisce da sé il telecomando
            case HOME:
                if (k.equals("ok")) return homeOk(e);
                return jsKey(web, e, k, false);
            default:
                if (inputFocused && (k.equals("left") || k.equals("right"))) return super.dispatchKeyEvent(e);
                if (inputFocused && k.equals("ok")) {
                    if (e.getAction() == KeyEvent.ACTION_UP) showIme(web);
                    return true;
                }
                if (cursorActive()) return cursorKey(e, k);
                return jsKey(web, e, k, true);
        }
    }

    private static String keyName(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: return "up";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "down";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "left";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "right";
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: return "ok";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return "playpause";
            case KeyEvent.KEYCODE_MEDIA_PLAY: return "play";
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_STOP: return "pause";
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_NEXT: return "ff";
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: return "rew";
            default: return null;
        }
    }

    // =====================================================================
    // cursore (siti web): fluido, accelera tenendo premuto, scorre la pagina ai bordi
    // =====================================================================
    private boolean cursorActive() {
        return prefs.getBoolean("cursor", true) && !menuOpen && !videoMode
                && (popup != null || customView != null || mode() == Mode.WEB);
    }

    void updateCursor() {
        boolean show = cursorActive();
        cursor.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) cursorAwake();
        else {
            // cursore spento (home, menu, youtube tv): ferma il movimento, annulla l'OK in corso
            // e porta il "mouse" fuori dalla pagina, così nulla resta sotto un puntatore invisibile
            ui.removeCallbacks(hideCursor);
            kUp = kDown = kLeft = kRight = false;
            okDownAt = 0;
            MotionEvent ex = mouseEvent(MotionEvent.ACTION_HOVER_EXIT, -1, -1, 0);
            web.dispatchGenericMotionEvent(ex);
            ex.recycle();
        }
        // spatial nav: niente evidenziazione azzurra quando c'è il cursore
        active().evaluateJavascript("window.__stm&&window.__stm.cursor&&window.__stm.cursor(" + show + ")", null);
    }

    private boolean hiddenOnOk;
    private long okDownAt;

    // velocità del cursore (dp/s): fase precisa iniziale, poi accelerazione lineare fino al massimo
    private static final float SPEED_MIN = 140f, SPEED_MAX = 1200f, ACCEL = 1800f, PRECISE_S = 0.25f;

    private boolean cursorKey(KeyEvent e, String k) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case "up": case "down": case "left": case "right":
                if (down && e.getRepeatCount() > 0) return true;
                if (k.equals("up")) kUp = down;
                if (k.equals("down")) kDown = down;
                if (k.equals("left")) kLeft = down;
                if (k.equals("right")) kRight = down;
                if (down) {
                    // ogni nuova pressione riparte lenta: le correzioni su/giù restano precise
                    holdStart = SystemClock.uptimeMillis();
                    if (!looping) { lastFrameNs = 0; looping = true; choreo.postFrameCallback(frame); }
                }
                cursorAwake();
                return true;
            case "ok":
                if (down) {
                    if (e.getRepeatCount() == 0) {
                        okDownAt = SystemClock.uptimeMillis();
                        // cursore nascosto: il primo OK lo fa solo ricomparire (niente clic "alla cieca")
                        hiddenOnOk = cursor.getAlpha() < 0.5f;
                        if (!hiddenOnOk) cursor.pressAnim();
                    }
                    cursorAwake();
                    return true;
                }
                if (hiddenOnOk) { hiddenOnOk = false; return true; }
                // OK premuto su un sito ma rilasciato dopo il passaggio alla home: nessun clic
                if (okDownAt == 0 || SystemClock.uptimeMillis() - okDownAt > 3000) return true;
                okDownAt = 0;
                lastOk = SystemClock.uptimeMillis();
                clickAt(cursor.hotX(), cursor.hotY());
                return true;
            default:
                // tasti media: telecomando video
                return jsKey(active(), e, k, true);
        }
    }

    private final android.view.Choreographer.FrameCallback frame = new android.view.Choreographer.FrameCallback() {
        @Override public void doFrame(long t) {
            if (!(kUp || kDown || kLeft || kRight) || !cursorActive()) { looping = false; return; }
            float held = (SystemClock.uptimeMillis() - holdStart) / 1000f;
            float d = getResources().getDisplayMetrics().density;
            float dt = lastFrameNs == 0 ? 1f / 60f : Math.min(0.05f, (t - lastFrameNs) / 1e9f);
            lastFrameNs = t;
            // dp al secondo: 0,25 s lenti e precisi, poi accelera fino a 1200 dp/s (attraversa lo schermo in ~1,3 s)
            float v = held < PRECISE_S ? SPEED_MIN : Math.min(SPEED_MAX, SPEED_MIN + (held - PRECISE_S) * ACCEL);
            float speed = v * d * dt;
            float dx = (kRight ? 1 : 0) - (kLeft ? 1 : 0), dy = (kDown ? 1 : 0) - (kUp ? 1 : 0);
            if (dx != 0 && dy != 0) { dx *= 0.7071f; dy *= 0.7071f; }
            float x = cursor.hotX() + dx * speed, y = cursor.hotY() + dy * speed;
            float W = root.getWidth() - 1, H = root.getHeight() - 1, m = 2;
            // ai bordi: rotella del mouse sotto il cursore (scorre pagina, liste orizzontali, riquadri annidati)
            float sx = 0, sy = 0, wheel = Math.min(2.4f, 0.5f + held * 1.6f);
            if (x < m && dx < 0) sx = -wheel;
            if (x > W - m && dx > 0) sx = wheel;
            if (y < m && dy < 0) sy = wheel;
            if (y > H - m && dy > 0) sy = -wheel;
            x = Math.max(0, Math.min(W, x));
            y = Math.max(0, Math.min(H, y));
            cursor.moveTo(x, y);
            if (sx != 0 || sy != 0) wheelAt(x, y, sx, sy);
            long now = SystemClock.uptimeMillis();
            if (now - lastHover > 33) { lastHover = now; hoverAt(x, y); }
            choreo.postFrameCallback(this);
        }
    };

    private MotionEvent mouseEvent(int action, float x, float y, int buttons) {
        long t = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0;
        pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = x; pc[0].y = y; pc[0].pressure = buttons != 0 ? 1f : 0f; pc[0].size = 1f;
        return MotionEvent.obtain(t, t, action, 1, pp, pc, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
    }

    /** passaggio del mouse: fa comparire i controlli dei player e i menu "a comparsa" (anche dentro gli iframe) */
    private void hoverAt(float x, float y) {
        MotionEvent ev = mouseEvent(MotionEvent.ACTION_HOVER_MOVE, x, y, 0);
        target().dispatchGenericMotionEvent(ev);
        ev.recycle();
    }

    /** dove arrivano clic/rotella: il video a schermo intero se c'è, altrimenti la pagina */
    private View target() { return customView != null ? customView : active(); }

    private void wheelAt(float x, float y, float h, float v) {
        MotionEvent ev = mouseEvent(MotionEvent.ACTION_SCROLL, x, y, 0);
        MotionEvent.PointerCoords pc = new MotionEvent.PointerCoords();
        ev.getPointerCoords(0, pc);
        pc.setAxisValue(MotionEvent.AXIS_VSCROLL, v);
        pc.setAxisValue(MotionEvent.AXIS_HSCROLL, h);
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        ev.getPointerProperties(0, pp[0]);
        MotionEvent w = MotionEvent.obtain(ev.getDownTime(), ev.getEventTime(), MotionEvent.ACTION_SCROLL, 1, pp,
                new MotionEvent.PointerCoords[]{pc}, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        target().dispatchGenericMotionEvent(w);
        ev.recycle();
        w.recycle();
    }

    /** clic: tocco vero sullo schermo nel punto del cursore (gesto fidato: apre link, schermo intero, ecc.) */
    private void clickAt(float x, float y) {
        if (!cursorActive()) return; // mai clic dal cursore su home, menu o youtube tv
        View v = target();
        long t = SystemClock.uptimeMillis();
        MotionEvent dn = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        dn.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        v.dispatchTouchEvent(dn);
        dn.recycle();
        MotionEvent up = MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        v.dispatchTouchEvent(up);
        up.recycle();
        ui.postDelayed(() -> { if (cursorActive()) hoverAt(x, y); }, 60);
    }

    /** home: ok breve = apri, ok tenuto premuto = opzioni del collegamento */
    private boolean homeOk(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) { okHeld = true; okLong = false; }
            else if (okHeld && !okLong && (e.isLongPress() || e.getEventTime() - e.getDownTime() > 450)) {
                okLong = true;
                web.evaluateJavascript("window.ondaHold&&window.ondaHold()", null);
            }
        } else if (okHeld) {
            okHeld = false;
            if (!okLong) {
                lastOk = SystemClock.uptimeMillis();
                web.evaluateJavascript("window.ondaKey&&window.ondaKey('ok')", null);
            }
        }
        return true;
    }

    /** invia il tasto alla pagina: ondaKey() per home/menu, __stm.key() per i siti */
    private boolean jsKey(WebView target, KeyEvent e, String k, boolean site) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean nav = k.equals("up") || k.equals("down") || k.equals("left") || k.equals("right");
        if (!nav && e.getRepeatCount() > 0) return true; // OK e tasti media: niente ripetizione
        if (k.equals("ok")) lastOk = SystemClock.uptimeMillis();
        if (site) target.evaluateJavascript("window.__stm&&window.__stm.key('" + k + "')", null);
        else if (nav || k.equals("ok")) target.evaluateJavascript("window.ondaKey&&window.ondaKey('" + k + "')", null);
        return true;
    }

    private boolean handleBack(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) e.startTracking();
            else if (e.getRepeatCount() == 8 && mode() != Mode.HOME && !menuOpen) showMenu(); // pressione lunga
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_UP || e.isCanceled()) return true;
        if (e.getEventTime() - e.getDownTime() > 450) return true; // era una pressione lunga

        if (menuOpen) {
            overlay.evaluateJavascript("window.ondaBack?window.ondaBack():false", r -> { if (!"true".equals(r)) hideMenu(); });
            return true;
        }
        if (customView != null) { hideCustom(); return true; }
        if (popup != null) {
            if (popup.canGoBack()) popup.goBack(); else closePopup();
            return true;
        }
        switch (mode()) {
            case HOME:
                if (currentUrl.startsWith(SPEEDTEST) && leaveTvLink()) break;
                web.evaluateJavascript("window.ondaBack?window.ondaBack():false", r -> {
                    if ("true".equals(r)) return;
                    long now = SystemClock.uptimeMillis();
                    if (now - lastBack < 2000) finish();
                    else { lastBack = now; toast("Premi di nuovo Indietro per uscire"); }
                });
                break;
            case YT:
                web.evaluateJavascript("location.hash", r -> {
                    String h = r == null ? "" : r.replace("\"", "");
                    if (h.isEmpty() || h.equals("#/") || h.startsWith("#/browse")) leaveYouTube();
                    else {
                        // "indietro" di youtube tv = tasto Esc
                        long t = SystemClock.uptimeMillis();
                        web.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE, 0));
                        web.dispatchKeyEvent(new KeyEvent(t, t + 50, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE, 0));
                    }
                });
                break;
            default:
                web.evaluateJavascript("window.__stm?window.__stm.key('back'):false", r -> {
                    if ("true".equals(r)) return;
                    if (web.canGoBack()) historyGo(-1);
                    else if (!leaveTvLink()) goHome();
                });
        }
        return true;
    }

    // =====================================================================
    // menu "liquid glass" sopra la pagina
    // =====================================================================
    private void showMenu() {
        if (menuOpen || mode() == Mode.HOME) return;
        menuOpen = true;
        updateCursor();
        // il menu si prepara SUBITO: i tasti premuti mentre si calcola lo sfondo sfocato arrivano
        // al menu dopo menuInit (stessa coda JS), quindi non vengono più annullati dal fuoco iniziale
        overlay.evaluateJavascript("window.menuInit&&window.menuInit(" + menuState() + ")", null);
        captureBlur(() -> {
            if (!menuOpen) return;
            snapshot.setVisibility(View.VISIBLE);
            overlay.setVisibility(View.VISIBLE);
            overlay.requestFocus();
        });
    }

    private void hideMenu() {
        menuOpen = false;
        ui.post(() -> updateCursor());
        overlay.evaluateJavascript("document.activeElement&&document.activeElement.blur()", null);
        overlay.setVisibility(View.GONE);
        snapshot.setVisibility(View.GONE);
        snapshot.setImageBitmap(null);
        web.requestFocus();
    }

    private void captureBlur(Runnable then) {
        int w = root.getWidth(), h = root.getHeight();
        if (Build.VERSION.SDK_INT >= 26 && w > 0 && h > 0) {
            Bitmap full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(getWindow(), full, res -> {
                    if (res == PixelCopy.SUCCESS) {
                        Bitmap small = Bitmap.createScaledBitmap(full, Math.max(1, w / 12), Math.max(1, h / 12), true);
                        snapshot.setImageBitmap(Blur.apply(small, 4));
                        snapshot.setColorFilter(Color.argb(70, 0, 0, 0));
                    } else snapshot.setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.argb(200, 8, 10, 20)));
                    full.recycle();
                    then.run();
                }, ui);
                return;
            } catch (Exception ignored) { }
        }
        snapshot.setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.argb(210, 8, 10, 20)));
        then.run();
    }

    private String menuState() {
        try {
            JSONObject o = new JSONObject();
            String u = web.getUrl() == null ? currentUrl : web.getUrl();
            o.put("title", web.getTitle() == null ? "" : web.getTitle());
            o.put("url", u);
            o.put("host", Uri.parse(u).getHost());
            o.put("canBack", web.canGoBack());
            o.put("canFwd", web.canGoForward());
            o.put("fav", favIndex(u) >= 0);
            o.put("adblock", prefs.getBoolean("adblock", true));
            o.put("desktop", prefs.getBoolean("desktop", true));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private int favIndex(String url) {
        try {
            JSONArray a = new JSONArray(prefs.getString("favs", DEFAULT_FAVS));
            String key = favKey(url);
            for (int i = 0; i < a.length(); i++) if (favKey(a.getJSONObject(i).getString("url")).equals(key)) return i;
        } catch (Exception ignored) { }
        return -1;
    }

    private static String favKey(String u) {
        if (isYtTv(u)) return "youtube-tv";
        String s = u.replaceFirst("(?i)^https?://(www\\.)?", "");
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private void menuAction(String a, String arg) {
        switch (a) {
            case "home": hideMenu(); goHome(); break;
            case "back": hideMenu(); if (web.canGoBack()) historyGo(-1); break;
            case "forward": hideMenu(); if (web.canGoForward()) historyGo(1); break;
            case "reload": hideMenu(); web.reload(); break;
            case "go": hideMenu(); openUrl(resolveInput(arg)); break;
            case "voice": hideMenu(); openUrl(HOME + "?voice=1"); break;
            case "fullscreen":
                hideMenu();
                web.evaluateJavascript("window.__stm&&window.__stm.media('fs')", null);
                break;
            case "fav": {
                String u = isYtTv(currentUrl) ? "https://www.youtube.com/tv" : (web.getUrl() == null ? currentUrl : web.getUrl());
                try {
                    JSONArray arr = new JSONArray(prefs.getString("favs", DEFAULT_FAVS));
                    int i = favIndex(u);
                    if (i >= 0) { arr.remove(i); toast("Rimosso dai preferiti"); }
                    else {
                        String t = web.getTitle();
                        if (t == null || t.trim().isEmpty() || t.length() > 28) t = prettyHost(u);
                        arr.put(new JSONObject().put("name", t.trim()).put("url", u));
                        toast("Aggiunto ai preferiti");
                    }
                    prefs.edit().putString("favs", arr.toString()).apply();
                } catch (Exception ignored) { }
                overlay.evaluateJavascript("window.menuInit&&window.menuInit(" + menuState() + ")", null);
                break;
            }
            case "desktop": {
                boolean d = !prefs.getBoolean("desktop", true);
                prefs.edit().putBoolean("desktop", d).apply();
                hideMenu();
                applyMode(currentUrl);
                web.reload();
                toast(d ? "Versione computer" : "Versione mobile");
                break;
            }
            case "adblock": {
                boolean on = !prefs.getBoolean("adblock", true);
                prefs.edit().putBoolean("adblock", on).apply();
                hideMenu();
                web.reload();
                toast(on ? "Blocco annunci attivo" : "Blocco annunci disattivato");
                break;
            }
        }
    }

    private static String prettyHost(String u) {
        String h = Uri.parse(u).getHost();
        if (h == null) return u;
        String[] p = h.replaceFirst("^www\\.", "").split("\\.");
        String base = p.length > 1 ? p[p.length - 2] : p[0];
        return base.isEmpty() ? h : Character.toUpperCase(base.charAt(0)) + base.substring(1);
    }

    // =====================================================================
    // varie
    // =====================================================================
    /** consenso cookie google/youtube già "rifiutato": niente pagina dei consensi all'apertura */
    private void setConsentCookies() {
        CookieManager cm = CookieManager.getInstance();
        String[] hosts = {"https://www.google.com", "https://www.google.it", "https://www.youtube.com"};
        String[] doms = {".google.com", ".google.it", ".youtube.com"};
        for (int i = 0; i < hosts.length; i++) {
            cm.setCookie(hosts[i], "SOCS=CAI; Domain=" + doms[i] + "; Path=/; Max-Age=34560000; Secure");
            cm.setCookie(hosts[i], "CONSENT=PENDING+987; Domain=" + doms[i] + "; Path=/; Max-Age=34560000; Secure");
        }
        cm.flush();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void toast(String m) { ui.post(() -> Toast.makeText(this, m, Toast.LENGTH_SHORT).show()); }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onStop() {
        super.onStop();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        hideSystemUi();
        if (isHome(currentUrl)) web.evaluateJavascript("window.ondaRefresh&&window.ondaRefresh()", null);
    }

    @Override
    protected void onDestroy() {
        closePopup();
        stopVoice();
        for (WebView v : new WebView[]{overlay, web}) {
            ((ViewGroup) v.getParent()).removeView(v);
            v.destroy();
        }
        super.onDestroy();
    }
}
