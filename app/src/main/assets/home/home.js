/* ONDA — home: ricerca, preferiti, impostazioni. navigazione col telecomando gestita qui */
(function () {
  'use strict';
  var B = window.OndaBridge || null;
  // la home si usa solo col telecomando: i clic "veri" (tocco/mouse, es. dal cursore dei siti
  // rimasto fermo su un riquadro) vengono ignorati; passano solo quelli generati da ok()
  document.addEventListener('click', function (e) {
    if (e.isTrusted) { e.preventDefault(); e.stopImmediatePropagation(); }
  }, true);
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  var ICON = {
    search: '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.6-3.6"/></svg>',
    globe: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/></svg>',
    plus: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg>',
    minus: '<svg viewBox="0 0 24 24"><path d="M6 12h12"/></svg>',
    open: '<svg viewBox="0 0 24 24"><path d="M14 4h6v6M20 4l-9 9"/><path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/></svg>',
    pen: '<svg viewBox="0 0 24 24"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z"/></svg>',
    left: '<svg viewBox="0 0 24 24"><path d="M15 18l-6-6 6-6"/></svg>',
    right: '<svg viewBox="0 0 24 24"><path d="M9 18l6-6-6-6"/></svg>',
    trash: '<svg viewBox="0 0 24 24"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3"/></svg>',
    tv: '<svg viewBox="0 0 24 24"><rect x="2.5" y="5" width="19" height="12.5" rx="2.5"/><path d="M8.5 21h7M12 8.2v6M9 11.2h6"/></svg>',
    label: '<svg viewBox="0 0 24 24"><path d="M4 7V5h16v2M12 5v14M9 19h6"/></svg>',
    check: '<svg viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>'
  };

  var DEFAULTS = [
    { name: 'YouTube', url: 'https://www.youtube.com/tv' },
    { name: 'Google', url: 'https://www.google.com/' },
    { name: 'Wikipedia', url: 'https://it.wikipedia.org/' },
    { name: 'RaiPlay', url: 'https://www.raiplay.it/' }
  ];
  var QUICK = [
    { name: 'YouTube', url: 'https://www.youtube.com/tv' },
    { name: 'Google', url: 'https://www.google.com/' },
    { name: 'Wikipedia', url: 'https://it.wikipedia.org/' },
    { name: 'RaiPlay', url: 'https://www.raiplay.it/' },
    { name: 'Twitch', url: 'https://www.twitch.tv/' },
    { name: '3BMeteo', url: 'https://www.3bmeteo.com/' }
  ];
  var ENGINES = {
    google: { name: 'Google', url: 'https://www.google.com/search?q=' },
    duckduckgo: { name: 'DuckDuckGo', url: 'https://duckduckgo.com/?q=' },
    bing: { name: 'Bing', url: 'https://www.bing.com/search?q=' }
  };

  // ---------------- dati (SharedPreferences tramite l'app, localStorage nei test) ----------------
  function loadJSON(k, def) {
    try {
      var s = B ? (k === 'favs' ? B.getFavs() : B.getPrefs()) : localStorage.getItem('onda_' + k);
      return s ? JSON.parse(s) : def;
    } catch (e) { return def; }
  }
  function saveFavs() {
    var s = JSON.stringify(favs);
    if (B) B.setFavs(s); else localStorage.setItem('onda_favs', s);
  }
  function setPref(k, v) {
    prefs[k] = v;
    if (B) B.setPref(k, String(v)); else localStorage.setItem('onda_prefs', JSON.stringify(prefs));
  }
  var favs = loadJSON('favs', null) || DEFAULTS.slice();
  var prefs = Object.assign({ engine: 'google', adblock: 'true', desktop: 'true', smarttube: 'true', cursor: 'true', intro: 'true' }, loadJSON('prefs', {}));

  // ---------------- utilità ----------------
  function hostOf(u) { try { return new URL(u).hostname.replace(/^www\./, ''); } catch (e) { return u; } }
  function normUrl(t) {
    t = (t || '').trim();
    if (!t) return null;
    if (/^[a-z][a-z0-9+.-]*:\/\//i.test(t)) return t;
    if (!/\s/.test(t) && /^([\w-]+\.)+[a-z]{2,}(:\d+)?(\/.*)?$/i.test(t)) return 'https://' + t;
    if (/^localhost(:\d+)?(\/.*)?$/i.test(t) || /^\d{1,3}(\.\d{1,3}){3}(:\d+)?(\/.*)?$/.test(t)) return 'http://' + t;
    return null;
  }
  function searchUrl(q) { return (ENGINES[prefs.engine] || ENGINES.google).url + encodeURIComponent(q); }
  function go(u) { if (B) B.open(u); else location.href = u; }
  function esc(s) { return String(s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  function hue(s) { var h = 0; for (var i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) % 360; return h; }
  function toast(msg) {
    var t = $('#toast'); t.textContent = msg; t.classList.add('show');
    clearTimeout(toast.t); toast.t = setTimeout(function () { t.classList.remove('show'); }, 2200);
  }

  // ---------------- orologio ----------------
  function tick() {
    var d = new Date();
    $('#time').textContent = d.toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' });
    $('#date').textContent = d.toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long' });
  }
  tick(); setInterval(tick, 10000);

  // ---------------- preferiti ----------------
  var editing = false;
  function iconHtml(f) {
    var h = hostOf(f.url), letter = (f.name || h).trim().charAt(0).toUpperCase(), c = hue(h);
    return '<div class="mono" style="background:linear-gradient(145deg,hsl(' + c + ',78%,58%),hsl(' + ((c + 45) % 360) + ',80%,40%))">' + esc(letter) + '</div>' +
      '<img alt="" src="https://www.google.com/s2/favicons?domain=' + encodeURIComponent(h) + '&sz=128">';
  }
  function renderGrid() {
    var g = $('#grid');
    g.innerHTML = favs.map(function (f, i) {
      return '<button class="tile f" data-i="' + i + '"><div class="ic glass">' + iconHtml(f) +
        '<div class="badge">' + ICON.minus + '</div></div><div class="lbl">' + (f.hide ? '&nbsp;' : esc(f.name || hostOf(f.url))) + '</div></button>';
    }).join('') +
      '<button class="tile fixed f" data-speed="1"><div class="ic glass speed"><svg viewBox="0 0 24 24"><path d="M4.5 17a8.5 8.5 0 1 1 15 0"/><path d="M12 13.5l4-5"/><circle cx="12" cy="14" r="1.6"/></svg></div><div class="lbl">Speedtest</div></button>' +
      '<button class="tile add f" data-add="1"><div class="ic glass">' + ICON.plus + '</div><div class="lbl">Aggiungi</div></button>';
    $$('.tile img', g).forEach(function (img) {
      img.addEventListener('load', function () {
        // favicon troppo piccola o generica: resta il monogramma colorato
        if (img.naturalWidth < 48) { img.remove(); return; }
        img.previousElementSibling.style.background = 'linear-gradient(145deg, rgba(255,255,255,.22), rgba(255,255,255,.06))';
        img.previousElementSibling.textContent = '';
      });
      img.addEventListener('error', function () { img.remove(); });
    });
    $$('.tile', g).forEach(function (t) { t.addEventListener('click', function () { onTile(t); }); });
  }
  function onTile(t) {
    if (t.dataset.add) return openAdd();
    if (t.dataset.speed) { location.href = 'speedtest.html'; return; }
    var i = +t.dataset.i, f = favs[i];
    if (!f) return;
    if (editing) return openTileActions(i);
    go(f.url);
  }

  // ---------------- ricerca e suggerimenti ----------------
  var q = $('#q'), sugg = $('#sugg'), suggT = 0;
  function submitSearch(text) {
    text = (text == null ? q.value : text).trim();
    if (!text) return;
    var u = normUrl(text);
    q.blur();
    go(u || searchUrl(text));
  }
  function renderSugg(list) {
    var v = q.value.trim();
    if (!v) { sugg.innerHTML = ''; return; }
    var items = [];
    var u = normUrl(v);
    if (u) items.push({ t: 'Apri ' + hostOf(u), go: u, ic: ICON.globe });
    (list || []).slice(0, 7).forEach(function (s) { items.push({ t: s, go: null, ic: ICON.search }); });
    sugg.innerHTML = items.map(function (it, i) {
      return '<button class="chip glass f" data-i="' + i + '">' + it.ic + '<span>' + esc(it.t) + '</span></button>';
    }).join('');
    $$('.chip', sugg).forEach(function (c) {
      c.addEventListener('click', function () {
        var it = items[+c.dataset.i];
        if (it.go) go(it.go); else submitSearch(it.t);
      });
    });
  }
  q.addEventListener('input', function () {
    clearTimeout(suggT);
    var v = q.value.trim();
    if (!v) { renderSugg([]); return; }
    renderSugg(null);
    suggT = setTimeout(function () { if (B) B.suggest(v); }, 160);
  });
  window.ondaOnSuggest = function (forQuery, list) { if (forQuery === q.value.trim()) renderSugg(list); };
  q.addEventListener('keydown', function (e) {
    // invio dalla tastiera a schermo
    if (e.key === 'Enter' || e.keyCode === 13) { e.preventDefault(); submitSearch(); }
  });
  function engineBadge() { $('#engineBadge').textContent = (ENGINES[prefs.engine] || ENGINES.google).name; }

  // ---------------- sheet (modali) ----------------
  var scrim = $('#scrim'), sheet = $('#sheet'), sheetOnClose = null;
  function openSheet(html, after, onClose) {
    sheet.innerHTML = html;
    scrim.classList.add('open');
    sheetOnClose = onClose || null;
    if (after) after(sheet);
    var first = $('.autof', sheet) || $$('.f', sheet)[0];
    if (first) setFocus(first);
  }
  function closeSheet() {
    if (!scrim.classList.contains('open')) return;
    if (document.activeElement && document.activeElement.blur) document.activeElement.blur();
    scrim.classList.remove('open');
    var cb = sheetOnClose; sheetOnClose = null;
    if (cb) cb(); else setFocus(lastMainFocus && document.contains(lastMainFocus) ? lastMainFocus : $('#searchForm'));
  }

  function openAdd(prefill) {
    openSheet(
      '<h3>Nuovo preferito</h3><p class="sub">Comparirà nella schermata iniziale di ONDA.</p>' +
      '<label class="field"><span>Indirizzo</span><input class="f autof" id="fUrl" type="text" inputmode="url" spellcheck="false" autocapitalize="off" placeholder="es. youtube.com" value="' + esc(prefill ? prefill.url : '') + '"></label>' +
      '<label class="field"><span>Nome</span><input class="f" id="fName" type="text" spellcheck="false" placeholder="Facoltativo" value="' + esc(prefill ? prefill.name : '') + '"></label>' +
      '<div class="field"><span>Suggeriti</span><div class="chips">' +
      QUICK.map(function (x, i) { return '<button class="chip f" data-q="' + i + '">' + esc(x.name) + '</button>'; }).join('') + '</div></div>' +
      '<div class="row end"><button class="action f" id="bCancel">Annulla</button><button class="action primary f" id="bSave">Salva</button></div>',
      function (s) {
        $$('[data-q]', s).forEach(function (c) {
          c.addEventListener('click', function () {
            var x = QUICK[+c.dataset.q];
            $('#fUrl').value = x.url; $('#fName').value = x.name;
            setFocus($('#bSave'));
          });
        });
        $('#bCancel').addEventListener('click', closeSheet);
        $('#bSave').addEventListener('click', function () {
          var u = normUrl($('#fUrl').value) || (($('#fUrl').value.trim()) ? searchUrl($('#fUrl').value.trim()) : null);
          if (!u) { toast('Inserisci un indirizzo'); setFocus($('#fUrl')); return; }
          var n = $('#fName').value.trim() || prettyName(u);
          favs.push({ name: n, url: u });
          saveFavs(); renderGrid(); closeSheet();
          setFocus($$('.tile')[favs.length - 1]);
          toast('Aggiunto ' + n);
        });
        chainFields(['#fUrl', '#fName'], '#bSave');
      });
  }
  function prettyName(u) {
    var h = hostOf(u).split('.');
    var base = h.length > 1 ? h[h.length - 2] : h[0];
    return base.charAt(0).toUpperCase() + base.slice(1);
  }
  // invio dalla tastiera: passa al campo successivo, poi al pulsante
  function chainFields(ids, finalBtn) {
    ids.forEach(function (id, i) {
      $(id).addEventListener('keydown', function (e) {
        if (e.key !== 'Enter' && e.keyCode !== 13) return;
        e.preventDefault();
        $(id).blur();
        setFocus(i + 1 < ids.length ? $(ids[i + 1]) : $(finalBtn));
      });
    });
  }

  // ---------------- home della tv (ONDA TV) ----------------
  var SPEED = { name: 'Speedtest', url: 'onda:speedtest' };
  function tvLinks() {
    try { var s = B && B.tvHomeLinks ? B.tvHomeLinks() : ''; return s ? JSON.parse(s) : null; } catch (e) { return null; }
  }
  function tvButton(f) {
    var l = tvLinks();
    if (!l) return ''; // ONDA TV non installata
    var on = l.indexOf(f.url) >= 0;
    return '<button class="action f" data-tv="' + (on ? 0 : 1) + '">' + (on ? ICON.minus + 'Togli dalla home della TV' : ICON.tv + 'Aggiungi alla home della TV') + '</button>';
  }
  function bindTv(s, f) {
    var b = $('[data-tv]', s);
    if (b) b.addEventListener('click', function () { closeSheet(); B.tvHomeSet(f.name, f.url, b.dataset.tv === '1', !!f.hide, false); });
  }
  // nome mostrato o nascosto: se il collegamento è già nella home della tv si aggiorna anche lì
  function syncTv(f) {
    var l = tvLinks();
    if (l && l.indexOf(f.url) >= 0) B.tvHomeSet(f.name, f.url, true, !!f.hide, true);
  }
  window.ondaTvHome = function (add, ok) {
    toast(!ok ? 'Non riuscito, riprova' : add ? 'Aggiunto alla home della TV' : 'Tolto dalla home della TV');
  };
  function openSpeedActions(tile) {
    openSheet('<h3>Speedtest</h3><p class="sub">Velocità della connessione</p><div class="list">' +
      '<button class="action f" data-a="open">' + ICON.open + 'Apri</button>' + tvButton(SPEED) + '</div>',
      function (s) {
        $('[data-a]', s).addEventListener('click', function () { closeSheet(); onTile(tile); });
        bindTv(s, SPEED);
      }, function () { setFocus(tile); });
  }
  // ok tenuto premuto su un collegamento
  window.ondaHold = function () {
    if (voiceOpen || activeInput() || scrim.classList.contains('open') || !cur) return;
    if (!cur.classList.contains('tile') || cur.dataset.add) return;
    if (cur.dataset.speed) openSpeedActions(cur); else openTileActions(+cur.dataset.i);
  };

  function openTileActions(i) {
    var f = favs[i];
    openSheet(
      '<h3>' + esc(f.name) + '</h3><p class="sub">' + esc(hostOf(f.url)) + '</p><div class="list">' +
      '<button class="action f" data-a="open">' + ICON.open + 'Apri</button>' + tvButton(f) +
      '<button class="action f" data-a="edit">' + ICON.pen + 'Modifica nome e indirizzo</button>' +
      '<button class="action f" data-a="name">' + ICON.label + (f.hide ? 'Mostra il nome' : 'Nascondi il nome (solo icona)') + '</button>' +
      '<div class="row"><button class="action f" data-a="left" style="flex:1">' + ICON.left + 'Sposta a sinistra</button>' +
      '<button class="action f" data-a="right" style="flex:1">' + ICON.right + 'Sposta a destra</button></div>' +
      '<button class="action danger f" data-a="del">' + ICON.trash + 'Elimina</button></div>',
      function (s) {
        bindTv(s, f);
        $$('[data-a]', s).forEach(function (b) {
          b.addEventListener('click', function () {
            var a = b.dataset.a;
            if (a === 'open') { closeSheet(); go(f.url); }
            else if (a === 'name') {
              f.hide = !f.hide; saveFavs(); renderGrid(); syncTv(f); closeSheet(); setFocus($$('.tile')[i]);
              toast(f.hide ? 'Nome nascosto' : 'Nome visibile');
            } else if (a === 'del') {
              favs.splice(i, 1); saveFavs(); renderGrid();
              closeSheet(); setFocus($$('.tile')[Math.min(i, favs.length)]); toast('Eliminato');
            } else if (a === 'left' || a === 'right') {
              var j = a === 'left' ? i - 1 : i + 1;
              if (j < 0 || j >= favs.length) return;
              var t = favs[i]; favs[i] = favs[j]; favs[j] = t;
              saveFavs(); renderGrid(); closeSheet(); setFocus($$('.tile')[j]);
            } else if (a === 'edit') openEdit(i);
          });
        });
      }, function () { setFocus($$('.tile')[i]); });
  }
  function openEdit(i) {
    var f = favs[i];
    openSheet(
      '<h3>Modifica preferito</h3><p class="sub">Lascia vuoto il nome per vedere solo l’icona.</p>' +
      '<label class="field"><span>Nome</span><input class="f autof" id="eName" type="text" spellcheck="false" value="' + (f.hide ? '' : esc(f.name)) + '"></label>' +
      '<label class="field"><span>Indirizzo</span><input class="f" id="eUrl" type="text" inputmode="url" spellcheck="false" autocapitalize="off" value="' + esc(f.url) + '"></label>' +
      '<div class="row end"><button class="action f" id="bCancel">Annulla</button><button class="action primary f" id="bSave">Salva</button></div>',
      function () {
        $('#bCancel').addEventListener('click', closeSheet);
        $('#bSave').addEventListener('click', function () {
          var u = normUrl($('#eUrl').value);
          if (!u) { toast('Indirizzo non valido'); setFocus($('#eUrl')); return; }
          var nm = $('#eName').value.trim();
          favs[i] = { name: nm || f.name || prettyName(u), url: u, hide: !nm };
          syncTv(favs[i]);
          saveFavs(); renderGrid(); closeSheet(); setFocus($$('.tile')[i]);
        });
        chainFields(['#eName', '#eUrl'], '#bSave');
      }, function () { setFocus($$('.tile')[i]); });
  }

  function openSettings() {
    function seg(key, opts) {
      return '<div class="seg" data-k="' + key + '">' + opts.map(function (o) {
        return '<button class="f' + (String(prefs[key]) === o[0] ? ' on' : '') + '" data-v="' + o[0] + '">' + o[1] + '</button>';
      }).join('') + '</div>';
    }
    openSheet(
      '<h3>Impostazioni</h3><p class="sub">ONDA Browser 1.3 · blocco pubblicità e popup integrato</p>' +
      '<div class="setrow"><span>Motore di ricerca</span>' + seg('engine', [['google', 'Google'], ['duckduckgo', 'DuckDuckGo'], ['bing', 'Bing']]) + '</div>' +
      '<div class="setrow"><span>Blocco pubblicità</span>' + seg('adblock', [['true', 'Attivo'], ['false', 'Disattivato']]) + '</div>' +
      (prefs.hasSmarttube === 'true' ? '<div class="setrow"><span>YouTube si apre con</span>' + seg('smarttube', [['true', 'SmartTube 4K'], ['false', 'ONDA']]) + '</div>' : '') +
      '<div class="setrow"><span>Navigazione nei siti</span>' + seg('cursor', [['true', 'Cursore'], ['false', 'Frecce']]) + '</div>' +
      '<div class="setrow"><span>Versione dei siti</span>' + seg('desktop', [['true', 'Computer'], ['false', 'Mobile']]) + '</div>' +
      '<div class="setrow"><span>Animazione all\'avvio</span>' + seg('intro', [['true', 'Sì'], ['false', 'No']]) + '</div>' +
      '<div class="row end"><button class="action f" id="bReset">Ripristina preferiti</button>' +
      '<button class="action danger f" id="bClear">Cancella dati di navigazione</button><button class="action primary f" id="bClose">Fine</button></div>',
      function (s) {
        $$('.seg', s).forEach(function (sg) {
          $$('button', sg).forEach(function (b) {
            b.addEventListener('click', function () {
              $$('button', sg).forEach(function (x) { x.classList.remove('on'); });
              b.classList.add('on');
              setPref(sg.dataset.k, b.dataset.v);
              engineBadge();
            });
          });
        });
        $('#bClose').addEventListener('click', closeSheet);
        $('#bClear').addEventListener('click', function () { if (B) B.clearData(); toast('Cronologia, cookie e cache cancellati'); });
        $('#bReset').addEventListener('click', function () { favs = DEFAULTS.slice(); saveFavs(); renderGrid(); toast('Preferiti ripristinati'); });
      }, function () { setFocus($('#btnSettings')); });
  }

  // ---------------- focus e telecomando ----------------
  var cur = null, lastMainFocus = null;
  function layer() { return scrim.classList.contains('open') ? sheet : $('main').parentNode; }
  function candidates() {
    var inSheet = scrim.classList.contains('open');
    return $$('.f').filter(function (e) {
      if (inSheet !== sheet.contains(e)) return false;
      var r = e.getBoundingClientRect();
      return r.width > 0 && r.height > 0;
    });
  }
  function setFocus(el) {
    if (!el) return;
    if (cur) cur.classList.remove('focused');
    cur = el;
    el.classList.add('focused');
    if (!sheet.contains(el)) lastMainFocus = el;
    var ae = document.activeElement;
    if (ae && ae.tagName === 'INPUT' && ae !== el && !el.contains(ae)) ae.blur();
    keepVisible(el);
  }
  var shift = 0;
  function keepVisible(el) {
    if (sheet.contains(el)) return;
    var m = $('main'), r = el.getBoundingClientRect();
    var top = r.top + shift, bottom = r.bottom + shift; // posizione senza spostamento
    var want = shift;
    if (bottom - shift > 1010) want = shift + (bottom - shift - 990);
    if (top - shift < 200) want = Math.max(0, shift - (200 - (top - shift)));
    if (el.closest('header') || el.id === 'searchForm') want = 0;
    if (want !== shift) { shift = want; m.style.transform = 'translateY(' + (-shift) + 'px)'; }
  }
  $('main').style.transition = 'transform .2s cubic-bezier(.2,.8,.2,1)';

  function score(a, b, dir) {
    var ca = { x: (a.left + a.right) / 2, y: (a.top + a.bottom) / 2 }, cb = { x: (b.left + b.right) / 2, y: (b.top + b.bottom) / 2 };
    var ok, primary, gap, cd;
    if (dir === 'right') { ok = cb.x > ca.x + 1 && b.right > a.right; primary = Math.max(0, b.left - a.right); gap = Math.max(0, b.top - a.bottom, a.top - b.bottom); cd = Math.abs(cb.y - ca.y); }
    else if (dir === 'left') { ok = cb.x < ca.x - 1 && b.left < a.left; primary = Math.max(0, a.left - b.right); gap = Math.max(0, b.top - a.bottom, a.top - b.bottom); cd = Math.abs(cb.y - ca.y); }
    else if (dir === 'down') { ok = cb.y > ca.y + 1 && b.bottom > a.bottom; primary = Math.max(0, b.top - a.bottom); gap = Math.max(0, b.left - a.right, a.left - b.right); cd = Math.abs(cb.x - ca.x); }
    else { ok = cb.y < ca.y - 1 && b.top < a.top; primary = Math.max(0, a.top - b.bottom); gap = Math.max(0, b.left - a.right, a.left - b.right); cd = Math.abs(cb.x - ca.x); }
    return ok ? primary + gap * 2.5 + cd * 0.3 : Infinity;
  }
  function move(dir) {
    var list = candidates();
    if (!cur || list.indexOf(cur) < 0) { setFocus(list[0]); return; }
    var a = cur.getBoundingClientRect(), best = null, bs = Infinity;
    list.forEach(function (e) {
      if (e === cur) return;
      var s = score(a, e.getBoundingClientRect(), dir);
      if (s < bs) { bs = s; best = e; }
    });
    if (best) setFocus(best);
  }
  function activeInput() {
    var ae = document.activeElement;
    return ae && ae.tagName === 'INPUT' ? ae : null;
  }
  function ok() {
    if (!cur) return;
    var inp = cur.tagName === 'INPUT' ? cur : (cur.id === 'searchForm' ? q : null);
    if (inp) {
      lastInput = inp;
      inp.focus();
      try { inp.setSelectionRange(inp.value.length, inp.value.length); } catch (e) {}
      if (B) B.showKeyboard();
      return;
    }
    cur.click();
  }

  window.ondaKey = function (k) {
    if (voiceOpen) { if (k === 'ok') startVoice(); return; }
    var inp = activeInput();
    if (inp && (k === 'left' || k === 'right')) {
      // cursore nel testo
      var p = inp.selectionStart || 0;
      p = Math.max(0, Math.min(inp.value.length, p + (k === 'left' ? -1 : 1)));
      try { inp.setSelectionRange(p, p); } catch (e) {}
      return;
    }
    if (k === 'ok') return ok();
    if (inp && (k === 'up' || k === 'down')) inp.blur();
    move(k);
  };
  window.ondaBack = function () {
    if (voiceOpen) { clearTimeout(voiceT); voiceUi(false); if (B && B.voiceStop) B.voiceStop(); setFocus($('#btnMic')); return true; }
    if (activeInput()) { activeInput().blur(); return true; }
    if (scrim.classList.contains('open')) { closeSheet(); return true; }
    if (editing) { toggleEdit(); return true; }
    if (q.value) { q.value = ''; renderSugg([]); setFocus($('#searchForm')); return true; }
    return false;
  };
  window.ondaRefresh = function () { favs = loadJSON('favs', null) || favs; prefs = Object.assign(prefs, loadJSON('prefs', {})); renderGrid(); engineBadge(); };

  // senza app (test nel browser): tastiera fisica
  if (!B) {
    document.addEventListener('keydown', function (e) {
      var m = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' }[e.key];
      if (m) { e.preventDefault(); window.ondaKey(m); }
      else if (e.key === 'Enter' && !activeInput()) { e.preventDefault(); window.ondaKey('ok'); }
      else if (e.key === 'Escape') window.ondaBack();
    });
  }

  var HINT = 'Tieni premuto <b>OK</b> su un preferito per le opzioni · <b>Indietro</b> durante la navigazione per il menu';
  $('#hint').innerHTML = HINT;
  function toggleEdit() {
    editing = !editing;
    document.body.classList.toggle('editing', editing);
    $('#btnEdit span').textContent = editing ? 'Fine' : 'Modifica';
    $('#hint').innerHTML = editing ? 'Premi <b>OK</b> su un preferito per spostarlo, rinominarlo o eliminarlo'
      : HINT;
  }

  // ---------------- ricerca vocale ----------------
  var vs = $('#vscrim'), voiceOpen = false, voiceT = 0;
  function voiceUi(open) {
    voiceOpen = open;
    vs.classList.toggle('open', open);
    if (!open) { vs.classList.remove('thinking', 'error'); $('#btnMic').classList.remove('listening'); }
  }
  function startVoice() {
    if (!B || !B.voice) { toast('Ricerca vocale non disponibile'); return; }
    clearTimeout(voiceT);
    vs.classList.remove('thinking', 'error');
    $('#vstate').textContent = 'Un attimo…';
    $('#vtext').textContent = 'Parla nel microfono del telecomando'; $('#vtext').className = 'vtext dim';
    $('#orb').style.setProperty('--l', 0);
    voiceUi(true);
    $('#btnMic').classList.add('listening');
    B.voice();
  }
  window.ondaVoice = function (state, text) {
    if (state !== 'error' && state !== 'final' && !voiceOpen) voiceUi(true);
    if (state === 'starting') return;
    if (state === 'listening') { $('#vstate').textContent = 'Ti ascolto…'; return; }
    if (state === 'level') { $('#orb').style.setProperty('--l', text); return; }
    if (state === 'partial') { $('#vtext').textContent = text; $('#vtext').className = 'vtext'; return; }
    if (state === 'thinking') { vs.classList.add('thinking'); $('#vstate').textContent = 'Cerco…'; return; }
    if (state === 'final') {
      voiceUi(true);
      vs.classList.add('thinking');
      $('#vstate').textContent = 'Cerco'; $('#vtext').textContent = text; $('#vtext').className = 'vtext';
      voiceT = setTimeout(function () { voiceUi(false); q.value = text; submitSearch(text); }, 550);
      return;
    }
    if (state === 'error') {
      voiceUi(true);
      vs.classList.add('error'); vs.classList.remove('thinking');
      $('#vstate').textContent = 'Ops'; $('#vtext').textContent = text; $('#vtext').className = 'vtext dim';
      voiceT = setTimeout(function () { voiceUi(false); setFocus($('#btnMic')); }, 1800);
    }
  };
  window.ondaOnVoice = function (text) { if (text) window.ondaVoice('final', text); };
  $('#btnMic').addEventListener('click', startVoice);
  if (/[?&]voice=1/.test(location.search)) {
    try { history.replaceState(null, '', 'index.html'); } catch (e) {}
    setTimeout(startVoice, 350);
  }

  // dopo che l'app ha dato il focus alla webview, il campo viene rifocalizzato: così il testo scritto compare subito
  var lastInput = null;
  window.ondaRefocus = function () {
    var el = lastInput || q;
    el.focus();
    try { el.setSelectionRange(el.value.length, el.value.length); } catch (e) {}
    return true;
  };

  $('#btnEdit').addEventListener('click', toggleEdit);
  $('#btnSettings').addEventListener('click', openSettings);
  $('#searchForm').addEventListener('click', function () { setFocus($('#searchForm')); ok(); });

  engineBadge();
  renderGrid();
  setFocus($('#searchForm'));
})();
