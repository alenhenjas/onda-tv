/* youtube: rimuove i dati pubblicitari (player ed elenchi) dalle risposte prima che la pagina li legga */
(function () {
  if (!/(^|\.)youtube\.com$/.test(location.hostname)) return;
  var KEYS = ['adPlacements', 'adSlots', 'playerAds', 'adBreakHeartbeatParams', 'adBreakParams'];
  function prune(o, depth) {
    if (!o || typeof o !== 'object' || depth > 6) return o;
    for (var i = 0; i < KEYS.length; i++) if (KEYS[i] in o) { try { delete o[KEYS[i]]; } catch (e) {} }
    if (o.playerResponse) prune(o.playerResponse, depth + 1);
    if (Array.isArray(o)) for (var j = 0; j < o.length && j < 20; j++) prune(o[j], depth + 1);
    return o;
  }
  // elenchi (home, ricerca, consigliati, shorts): via i riquadri sponsorizzati prima che vengano disegnati
  function isAd(x) {
    if (!x || typeof x !== 'object') return false;
    if (x.adSlotRenderer || x.tvMastheadRenderer || x.promotedSparklesWebRenderer) return true;
    var c = x.command || x.navigationEndpoint, r = c && c.reelWatchEndpoint;
    return !!(r && r.adClientParams && r.adClientParams.isAd);
  }
  function emptyShelf(x) {
    var c = x && x.shelfRenderer && x.shelfRenderer.content, l = c && (c.horizontalListRenderer || c.gridRenderer);
    return !!(l && l.items && !l.items.length);
  }
  function feed(o, depth) {
    if (!o || typeof o !== 'object' || depth > 40) return;
    if (Array.isArray(o)) {
      for (var i = o.length - 1; i >= 0; i--) {
        if (isAd(o[i])) { o.splice(i, 1); continue; }
        feed(o[i], depth + 1);
        if (emptyShelf(o[i])) o.splice(i, 1);
      }
      return;
    }
    for (var k in o) if (o[k] && typeof o[k] === 'object') feed(o[k], depth + 1);
  }
  var AD_TEXT = /adSlotRenderer|tvMastheadRenderer|promotedSparklesWebRenderer|"isAd"/;
  // 1) assegnazioni dirette (decoder protobuf/oggetti): setter sul prototipo che ignora il valore
  KEYS.forEach(function (k) {
    try {
      Object.defineProperty(Object.prototype, k, {
        configurable: true,
        get: function () { return undefined; },
        set: function () {}
      });
    } catch (e) {}
  });
  // 2) JSON.parse
  var jp = JSON.parse;
  JSON.parse = function () {
    var r = jp.apply(this, arguments);
    try {
      prune(r, 0);
      // la scansione completa parte solo se nel testo c'è davvero pubblicità
      if (typeof arguments[0] === 'string' && AD_TEXT.test(arguments[0])) feed(r, 0);
    } catch (e) {}
    return r;
  };
  // 3) fetch().json()
  try {
    var rj = Response.prototype.json;
    Response.prototype.json = function () { return rj.apply(this, arguments).then(function (r) { try { prune(r, 0); feed(r, 0); } catch (e) {} return r; }); };
  } catch (e) {}
  // 4) variabili iniziali della pagina desktop
  ['ytInitialPlayerResponse'].forEach(function (n) {
    var v;
    try {
      Object.defineProperty(window, n, { configurable: true, get: function () { return v; }, set: function (x) { v = prune(x, 0); } });
    } catch (e) {}
  });
})();

/* youtube tv all'avvio: se c'è un account salvato lo sceglie, altrimenti entra come ospite.
   si ferma appena premi un tasto, così puoi sempre aprire "Accedi" da youtube */
(function () {
  if (!/(^|\.)youtube\.com$/.test(location.hostname) || location.pathname.indexOf('/tv') !== 0) return;
  function key(k) {
    var t = document.activeElement || document.body;
    ['keydown', 'keyup'].forEach(function (ty) {
      var e = new KeyboardEvent(ty, { bubbles: true, cancelable: true });
      Object.defineProperty(e, 'keyCode', { get: function () { return k; } });
      Object.defineProperty(e, 'which', { get: function () { return k; } });
      t.dispatchEvent(e);
    });
  }
  function focusedText() {
    var a = document.activeElement;
    return a && a !== document.body ? (a.innerText || a.getAttribute('aria-label') || '').trim() : '';
  }
  var GUEST = /(Guarda come ospite|Watch as guest)/i, MORE = /^(Altre opzioni|More options)$/i,
      START = /^(Inizia|Get started)$/i, WELCOME = /(Chiunque può aggiungere un account|Anyone can add an account)/i,
      NOT_ACCOUNT = /(Accedi|Sign in|Aggiungi|Add|bambini|kids|Altre opzioni|More options|Termini|Terms|ospite|guest|Inizia|Get started)/i,
      PICKER = /(Chi sta guardando|Who's watching|Scegli un account|Choose an account|Ti diamo il bentornato|Welcome back)/i;
  var downs = 0, stopped = false, t0 = Date.now();
  document.addEventListener('keydown', function (e) { if (e.isTrusted) stopped = true; }, true);
  function tick() {
    if (stopped || !document.body) return;
    var txt = document.body.innerText || '', f = focusedText();
    // account già collegato: lo seleziona (è la prima voce, già evidenziata)
    if (PICKER.test(txt) && f && !NOT_ACCOUNT.test(f) && f.length < 80) { key(13); stopped = true; return; }
    if (GUEST.test(txt)) {
      if (GUEST.test(f)) { key(13); downs = 0; return; }
      if (MORE.test(f)) { key(13); return; }
      if (downs++ < 8) key(40); else { downs = 0; key(38); }
      return;
    }
    if (/yt\.be\/activate/.test(txt) && MORE.test(f)) { key(13); return; }
    if (WELCOME.test(txt) && START.test(f)) { key(13); return; }
  }
  var iv = setInterval(function () {
    if (stopped || Date.now() - t0 > 30000) { clearInterval(iv); return; }
    try { tick(); } catch (e) {}
  }, 400);
})();

/* youtube desktop/mobile: salta eventuali annunci rimasti e nasconde i riquadri sponsorizzati */
(function () {
  if (!/(^|\.)youtube\.com$/.test(location.hostname) || location.pathname.indexOf('/tv') === 0) return;
  var css = 'ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer,' +
    'ytd-banner-promo-renderer,#masthead-ad,#player-ads,.ytd-merch-shelf-renderer,ytd-rich-item-renderer:has(ytd-ad-slot-renderer),' +
    'ytm-promoted-sparkles-web-renderer,ad-slot-renderer,ytd-enforcement-message-view-model,' +
    'tp-yt-paper-dialog:has(ytd-enforcement-message-view-model){display:none !important;}';
  function addCss() {
    try { var sh = new CSSStyleSheet(); sh.replaceSync(css); document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sh]); }
    catch (e) { var s = document.createElement('style'); s.textContent = css; (document.head || document.documentElement).appendChild(s); }
  }
  if (document.documentElement) addCss(); else document.addEventListener('DOMContentLoaded', addCss);
  setInterval(function () {
    var ad = document.querySelector('.ad-showing, .ad-interrupting');
    var v = document.querySelector('video');
    if (ad && v) {
      v.muted = true;
      try { if (isFinite(v.duration)) v.currentTime = v.duration; } catch (e) {}
      var b = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern, .ytp-ad-skip-button-container button');
      if (b) b.click();
    }
  }, 300);
})();

/* google: niente "accedi con google" (one tap), niente richieste di accesso o di installare app */
(function () {
  var h = location.hostname;
  if (!/(^|\.)google\.[a-z.]+$/.test(h) && !/(^|\.)youtube\.com$/.test(h)) return;
  var css = '#credential_picker_container,#credential_picker_iframe,iframe[src*="accounts.google.com/gsi"],' +
    'div[aria-label="Accedi con Google"],g-bottom-sheet,#Sx9Kwc,div[jsname="sUv3pf"]{display:none !important;}';
  function addCss() {
    try { var sh = new CSSStyleSheet(); sh.replaceSync(css); document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sh]); } catch (e) {}
  }
  if (document.documentElement) addCss(); else document.addEventListener('DOMContentLoaded', addCss);
  var DISMISS = /^(Rimani disconnesso|Stay signed out|Non ora|Not now|No grazie|No, grazie|No thanks|Rifiuta tutto|Reject all|Ignora|Dismiss|Chiudi)$/i;
  var n = 0;
  var iv = setInterval(function () {
    if (++n > 40) { clearInterval(iv); return; }
    var dlg = document.querySelectorAll('[role=dialog], [aria-modal=true], g-bottom-sheet, ytd-popup-container, ytd-consent-bump-v2-lightbox');
    for (var i = 0; i < dlg.length; i++) {
      var bs = dlg[i].querySelectorAll('button, [role=button], a');
      for (var j = 0; j < bs.length; j++) {
        var t = (bs[j].innerText || bs[j].getAttribute('aria-label') || '').trim();
        if (DISMISS.test(t)) { bs[j].click(); return; }
      }
    }
  }, 500);
})();

/* pagina dei consensi google/youtube: rifiuta tutto e prosegui */
(function () {
  if (!/^consent\.(google|youtube)\./.test(location.hostname)) return;
  var n = 0, iv = setInterval(function () {
    if (++n > 30) { clearInterval(iv); return; }
    var bs = document.querySelectorAll('button, [role=button], input[type=submit]');
    for (var i = 0; i < bs.length; i++) {
      var t = (bs[i].innerText || bs[i].value || bs[i].getAttribute('aria-label') || '').trim();
      if (/^(Rifiuta tutto|Reject all)$/i.test(t)) { bs[i].click(); clearInterval(iv); return; }
    }
  }, 300);
})();
