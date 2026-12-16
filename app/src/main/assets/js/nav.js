/* onda: navigazione a sezioni con il telecomando, anti-popup, pulizia overlay.
   iniettato in tutti i frame all'avvio del documento */
(function () {
  'use strict';
  if (window.__stm) return;
  // pagine gestite a parte: home/menu dell'app e youtube tv (che ha già la sua navigazione col telecomando)
  if (location.hostname === 'appassets.androidplatform.net') return;
  if (/(^|\.)youtube\.com$/.test(location.hostname) && location.pathname.indexOf('/tv') === 0) return;
  var TOP = window.top === window;
  var FC = '__stm_f', PFS = '__stm_pfs';
  var cur = null;    // elemento evidenziato in questo frame
  var child = null;  // iframe a cui stiamo inoltrando i tasti
  var bridge = window.OndaBridge;

  // ---------- stile ----------
  function addStyle() {
    if (document.getElementById('__stm_css')) return;
    var root = document.head || document.documentElement;
    if (!root) return;
    var s = document.createElement('style');
    s.id = '__stm_css';
    s.textContent =
      '.' + FC + '{outline:3px solid rgba(255,255,255,.95) !important;outline-offset:4px !important;' +
      'box-shadow:0 0 0 10px rgba(120,170,255,.35),0 12px 40px rgba(0,0,0,.45) !important;border-radius:12px !important;' +
      'transition:outline-offset .15s ease, box-shadow .15s ease !important;}' +
      'ins.adsbygoogle,[id^="google_ads_"],[id^="div-gpt-ad"],iframe[id^="google_ads_iframe"]{display:none !important;}' +
      '.' + PFS + '{position:fixed !important;left:0 !important;top:0 !important;right:0 !important;bottom:0 !important;' +
      'width:100vw !important;height:100vh !important;max-width:none !important;max-height:none !important;' +
      'z-index:2147483647 !important;background:#000 !important;margin:0 !important;border:0 !important;transform:none !important;}' +
      'video.' + PFS + '{object-fit:contain !important;}';
    root.appendChild(s);
  }

  // ---------- anti popup lato pagina ----------
  try {
    window.open = function () { return null; };
  } catch (e) {}

  // ---------- utilità ----------
  function vis(el) {
    if (!el || !el.getBoundingClientRect) return false;
    var r = el.getBoundingClientRect();
    if (r.width < 6 || r.height < 6) return false;
    var cs = getComputedStyle(el);
    if (cs.visibility === 'hidden' || cs.display === 'none' || cs.pointerEvents === 'none') return false;
    if (el.disabled) return false;
    if (el.tagName === 'IFRAME' && (r.width < 200 || r.height < 120)) return false;
    return true;
  }

  var SEL = 'a[href],button,input:not([type=hidden]),select,textarea,video,iframe,summary,' +
    '[tabindex]:not([tabindex="-1"]),[role=button],[role=link],[role=tab],[role=menuitem],[role=option],' +
    '[role=checkbox],[role=slider],[role=switch],[onclick],[contenteditable=""],[contenteditable=true]';

  // classi tipiche di elementi cliccabili fatti su misura (voci, episodi, stagioni, schede...)
  var CLS = /(^|[\s_-])(item|option|opt|episode|episodio|season|stagione|ep|btn|button|tab|card|tile|link|select|dropdown|menu-item|list-item|choice|chip|server|lang|quality)([\s_-]|\d|$)/i;

  function clickable(e, cs) {
    if (cs.cursor === 'pointer') return true;
    if (e.hasAttribute('data-value') || e.hasAttribute('data-id') && e.tagName === 'LI') return true;
    var c = typeof e.className === 'string' ? e.className : '';
    if (c && CLS.test(c) && e.childElementCount < 12) return true;
    if (e.tagName === 'LI') { var p = e.parentElement; if (p && /^(listbox|menu|tablist)$/.test(p.getAttribute('role') || '')) return true; }
    return false;
  }

  function cands() {
    var set = new Set(document.querySelectorAll(SEL));
    // elementi cliccabili "custom": si prende solo la radice della zona cliccabile
    var extra = document.querySelectorAll('div,span,li,img,svg,i,label,p,h1,h2,h3,h4,h5,figure,article,td,dt,dd');
    var n = Math.min(extra.length, 6000), vh0 = innerHeight;
    for (var i = 0; i < n; i++) {
      var e = extra[i];
      if (set.has(e)) continue;
      var rr = e.getBoundingClientRect();
      if (rr.width < 6 || rr.height < 6 || rr.bottom < -vh0 || rr.top > vh0 * 2) continue;
      var cs = getComputedStyle(e);
      if (clickable(e, cs)) {
        var p = e.parentElement;
        if (!(p && getComputedStyle(p).cursor === 'pointer' && cs.cursor === 'pointer')) set.add(e);
      }
    }
    var arr = [], vh = innerHeight, sc = scopeEl();
    set.forEach(function (e) {
      if (sc && !sc.contains(e)) return;
      var r = e.getBoundingClientRect();
      if (r.bottom < -vh * 1.5 || r.top > vh * 2.5) return; // solo vicino allo schermo
      if (vis(e)) arr.push(e);
    });
    var inSet = new Set(arr);
    var big = innerWidth * innerHeight * 0.4;
    var out = [];
    arr.forEach(function (e) {
      // scarta i figli di un elemento cliccabile non enorme (es. img dentro una card <a>)
      var a = e.parentElement;
      while (a && a !== document.body) {
        if (inSet.has(a)) {
          var r = a.getBoundingClientRect();
          if (r.width * r.height < big || a.tagName === 'A') return;
        }
        a = a.parentElement;
      }
      out.push(e);
    });
    // scarta contenitori enormi che contengono altri candidati (es. tutto il player cliccabile)
    return out.filter(function (e) {
      if (e.tagName === 'VIDEO' || e.tagName === 'IFRAME' || e.tagName === 'A') return true;
      var r = e.getBoundingClientRect();
      if (r.width * r.height < big) return true;
      for (var k = 0; k < out.length; k++) if (out[k] !== e && e.contains(out[k])) return false;
      return true;
    });
  }

  // ---------- "ambito": tendine, menu e finestre aperte catturano le frecce ----------
  var scope = null, preTap = null, tapAt0 = 0;
  function visibleBox(e) { var r = e.getBoundingClientRect(); return r.width > 8 && r.height > 8 && r.bottom > 0 && r.top < innerHeight && vis(e); }
  function scopeEl() {
    if (scope && (!document.contains(scope) || !visibleBox(scope))) scope = null;
    if (scope) return scope;
    // finestre e menu dichiarati
    var q = document.querySelectorAll('[role=dialog],[aria-modal="true"],[role=listbox],[role=menu],dialog[open]');
    for (var i = q.length - 1; i >= 0; i--) {
      var d = q[i];
      if (!visibleBox(d)) continue;
      if (d.querySelector(SEL + ',li,[role=option],[role=menuitem]')) return d;
    }
    return null;
  }
  // dopo un OK: se compaiono nuovi elementi cliccabili raggruppati (una tendina), le frecce restano lì
  function snapshotBeforeTap() { preTap = new Set(cands()); tapAt0 = Date.now(); }
  function detectPopup() {
    if (!preTap || Date.now() - tapAt0 > 4000) { preTap = null; return; }
    var now = cands(), fresh = now.filter(function (e) { return !preTap.has(e); });
    preTap = null;
    if (fresh.length < 2) return;
    // antenato comune più piccolo che contiene i nuovi elementi
    var anc = fresh[0];
    while (anc && anc !== document.body) {
      var all = true;
      for (var i = 1; i < fresh.length; i++) if (!anc.contains(fresh[i])) { all = false; break; }
      if (all) break;
      anc = anc.parentElement;
    }
    if (!anc || anc === document.body || anc === document.documentElement) return;
    var r = anc.getBoundingClientRect();
    if (r.width * r.height > innerWidth * innerHeight * 0.85) return; // è cambiata la pagina, non è una tendina
    // deve sembrare un riquadro sovrapposto (tendina/menu/finestra), non una lista che si è solo allungata
    var overlay = false, x = anc;
    for (var d = 0; x && x !== document.body && d < 5; d++, x = x.parentElement) {
      var cs = getComputedStyle(x), role = x.getAttribute('role') || '';
      if (cs.position === 'absolute' || cs.position === 'fixed' || /^(listbox|menu|dialog)$/.test(role)) { overlay = true; break; }
    }
    if (!overlay) return;
    scope = anc;
    setFocus(fresh[0]);
  }
  function closeScope() {
    var s0 = scope || scopeEl();
    if (!s0) return false;
    // come un utente: Esc, poi clic fuori
    try {
      var ev = new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true });
      (document.activeElement || document.body).dispatchEvent(ev);
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true }));
    } catch (e) {}
    scope = null;
    setTimeout(function () {
      if (s0 && document.contains(s0) && visibleBox(s0)) {
        // ancora aperta: chiude toccando la pagina in un punto vuoto
        var opener = lastTapped && document.contains(lastTapped) ? lastTapped : null;
        if (opener) { try { opener.click(); } catch (e) {} }
      }
      if (lastTapped && document.contains(lastTapped) && vis(lastTapped)) setFocus(lastTapped);
    }, 150);
    return true;
  }
  var lastTapped = null;

  // ---------- scelta direzionale (fascio + distanza, come la navigazione di android tv) ----------
  function covered(e) {
    var r = e.getBoundingClientRect();
    var x = Math.min(Math.max(r.left + r.width / 2, 1), innerWidth - 2), y = Math.min(Math.max(r.top + r.height / 2, 1), innerHeight - 2);
    if (r.top + r.height / 2 < 0 || r.top + r.height / 2 > innerHeight) return false; // fuori schermo: non verificabile
    var t = document.elementFromPoint(x, y);
    if (!t || t === e || e.contains(t) || t.contains(e)) return false;
    if (host && (t === host)) return false;
    return true;
  }
  function pick(a, list, dir, exclude) {
    var ca = { x: (a.left + a.right) / 2, y: (a.top + a.bottom) / 2 };
    var scored = [];
    for (var i = 0; i < list.length; i++) {
      var e = list[i];
      if (e === exclude || (exclude && (e.contains(exclude) || exclude.contains(e)))) continue;
      var b = e.getBoundingClientRect();
      var cb = { x: (b.left + b.right) / 2, y: (b.top + b.bottom) / 2 };
      var ok, primary, overlap, cdiff, span;
      if (dir === 'right' || dir === 'left') {
        ok = dir === 'right' ? (b.left >= a.right - 2 || (cb.x > ca.x + 4 && b.right > a.right)) : (b.right <= a.left + 2 || (cb.x < ca.x - 4 && b.left < a.left));
        primary = dir === 'right' ? Math.max(0, b.left - a.right) : Math.max(0, a.left - b.right);
        overlap = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top); span = Math.min(a.height, b.height);
        cdiff = Math.abs(cb.y - ca.y);
      } else {
        ok = dir === 'down' ? (b.top >= a.bottom - 2 || (cb.y > ca.y + 4 && b.bottom > a.bottom)) : (b.bottom <= a.top + 2 || (cb.y < ca.y - 4 && b.top < a.top));
        primary = dir === 'down' ? Math.max(0, b.top - a.bottom) : Math.max(0, a.top - b.bottom);
        overlap = Math.min(a.right, b.right) - Math.max(a.left, b.left); span = Math.min(a.width, b.width);
        cdiff = Math.abs(cb.x - ca.x);
      }
      if (!ok) continue;
      // nel "fascio" (si sovrappone sull'asse perpendicolare): fortemente preferito
      var inBeam = overlap > Math.min(8, span * 0.2);
      var gap = inBeam ? 0 : -overlap;
      var s = (inBeam ? 0 : 100000) + primary * (inBeam ? 1 : 1.5) + gap * 3 + cdiff * (inBeam ? 0.05 : 0.4);
      scored.push([s, e]);
    }
    scored.sort(function (x, y) { return x[0] - y[0]; });
    // il primo elemento non coperto da altri riquadri
    for (var k = 0; k < scored.length && k < 6; k++) if (!covered(scored[k][1])) return scored[k][1];
    return scored.length ? scored[0][1] : null;
  }

  // ---------- tendine native (<select>): selettore in vetro di ONDA ----------
  var picker = null;
  function openSelect(sel) {
    var items = [];
    for (var i = 0; i < sel.options.length; i++) {
      var o = sel.options[i];
      if (o.disabled || o.hidden) continue;
      items.push({ label: (o.textContent || o.label || '').trim() || '—', v: i });
    }
    if (!items.length) return;
    var idx = 0;
    for (var j = 0; j < items.length; j++) if (items[j].v === sel.selectedIndex) idx = j;
    picker = { sel: sel, items: items, i: idx };
    drawPicker();
  }
  function drawPicker() {
    var r = ui();
    var old = r.querySelector('.pk'); if (old) old.remove();
    if (!picker) return;
    var el = document.createElement('div'); el.className = 'ls g pk';
    el.style.cssText = 'top:50%;bottom:auto;transform:translate(-50%,-50%);max-height:70vh;min-width:40vh';
    var from = Math.max(0, Math.min(picker.i - 6, picker.items.length - 12));
    var lab = (picker.sel.getAttribute('aria-label') || (picker.sel.labels && picker.sel.labels[0] && picker.sel.labels[0].textContent) || 'Scegli').trim();
    el.innerHTML = '<h4>' + lab.replace(/</g, '&lt;') + '</h4>' + picker.items.slice(from, from + 12).map(function (o, k) {
      var i = from + k;
      return '<div class="it' + (i === picker.i ? ' f' : '') + (o.v === picker.sel.selectedIndex ? ' on' : '') + '">' + o.label.replace(/</g, '&lt;') + '</div>';
    }).join('');
    r.appendChild(el);
  }
  function pickerKey(k) {
    if (k === 'up') picker.i = Math.max(0, picker.i - 1);
    else if (k === 'down') picker.i = Math.min(picker.items.length - 1, picker.i + 1);
    else if (k === 'ok') {
      var s = picker.sel;
      s.selectedIndex = picker.items[picker.i].v;
      try {
        s.dispatchEvent(new Event('input', { bubbles: true }));
        s.dispatchEvent(new Event('change', { bubbles: true }));
      } catch (e) {}
      picker = null; drawPicker();
      setTimeout(function () { if (document.contains(s)) setFocus(s); }, 50);
      return true;
    } else if (k === 'back' || k === 'left' || k === 'right') { picker = null; drawPicker(); return true; }
    drawPicker();
    return true;
  }

  function wake(el) {
    // fa riapparire i controlli dei player che si nascondono senza movimento del mouse
    try {
      var r = el.getBoundingClientRect();
      var o = { bubbles: true, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
      el.dispatchEvent(new MouseEvent('mousemove', o));
      el.dispatchEvent(new MouseEvent('mouseover', o));
    } catch (e) {}
  }

  function setFocus(el) {
    if (cur && cur.classList) cur.classList.remove(FC);
    cur = el;
    var ae = document.activeElement;
    if (ae && ae !== el && /^(INPUT|TEXTAREA|SELECT)$/.test(ae.tagName)) ae.blur();
    el.classList.add(FC);
    try { el.focus({ preventScroll: true }); } catch (e) {}
    try { el.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'smooth' }); } catch (e) {}
    wake(el);
  }

  function clearFocus() {
    if (cur && cur.classList) cur.classList.remove(FC);
    cur = null;
  }

  function move(dir, fromRect) {
    var list = cands();
    if (!list.length) { return scrollOrExit(dir); }
    var hasCur = cur && document.contains(cur) && vis(cur);
    var scNow = scopeEl();
    if (scNow && hasCur && !scNow.contains(cur)) hasCur = false;
    // l'elemento scelto è sparito (es. voce di una tendina chiusa): si riparte da chi l'aveva aperta
    if (!hasCur && !scNow && !fromRect && lastTapped && document.contains(lastTapped) && vis(lastTapped) && lastTapped !== cur) {
      setFocus(lastTapped); hasCur = true;
    }
    if (!hasCur && !fromRect) {
      // primo elemento visibile in alto a sinistra
      var best = null, bs = Infinity;
      list.forEach(function (e) {
        var r = e.getBoundingClientRect();
        if (r.bottom < 0 || r.top > innerHeight) return;
        var s = Math.max(0, r.top) * 2 + Math.max(0, r.left);
        if (s < bs) { bs = s; best = e; }
      });
      setFocus(best || list[0]);
      return true;
    }
    var a = fromRect || cur.getBoundingClientRect();
    var nx = pick(a, list, dir, hasCur ? cur : null);
    if (nx) { setFocus(nx); return true; }
    if (scopeEl()) {
      // dentro una tendina lunga: scorre la tendina stessa
      var sc = scopeEl();
      if (dir === 'down' || dir === 'up') try { sc.scrollBy(0, (dir === 'down' ? 1 : -1) * sc.clientHeight * 0.6); } catch (e) {}
      return true;
    }
    return scrollOrExit(dir);
  }

  function scrollOrExit(dir) {
    if (!TOP) {
      clearFocus();
      parent.postMessage({ __stm: 'exit', dir: dir }, '*');
      return true;
    }
    if (dir === 'down') window.scrollBy({ top: innerHeight * 0.6, behavior: 'smooth' });
    if (dir === 'up') window.scrollBy({ top: -innerHeight * 0.6, behavior: 'smooth' });
    return true;
  }

  // ---------- tap "vero" tramite l'app (gesto utente fidato: serve per fullscreen, play, ecc.) ----------
  function tapAt(x, y) {
    if (TOP) {
      var vv = window.visualViewport;
      var sc = (vv ? vv.scale : 1) * (window.devicePixelRatio || 1);
      var px = (x - (vv ? vv.offsetLeft : 0)) * sc;
      var py = (y - (vv ? vv.offsetTop : 0)) * sc;
      if (bridge) bridge.tap(px, py);
    } else {
      parent.postMessage({ __stm: 'tap', x: x, y: y }, '*');
    }
  }

  function tapEl(el) {
    try { el.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch (e) {}
    var r = el.getBoundingClientRect();
    var x = Math.min(Math.max(r.left + r.width / 2, 1), innerWidth - 1);
    var y = Math.min(Math.max(r.top + r.height / 2, 1), innerHeight - 1);
    tapAt(x, y);
  }

  // ---------- video ----------
  function mainVideo() {
    var vs = document.querySelectorAll('video'), best = null, ba = 0;
    for (var i = 0; i < vs.length; i++) {
      var r = vs[i].getBoundingClientRect(), a = r.width * r.height;
      if (a > ba) { ba = a; best = vs[i]; }
    }
    return best;
  }

  function pfs(el, on) {
    if (on) el.classList.add(PFS); else el.classList.remove(PFS);
    if (!TOP) parent.postMessage({ __stm: 'pfs', on: on }, '*');
  }

  function frameOf(src) {
    var fr = document.querySelectorAll('iframe');
    for (var i = 0; i < fr.length; i++) if (fr[i].contentWindow === src) return fr[i];
    return null;
  }

  function broadcast(msg) {
    var fr = document.querySelectorAll('iframe');
    for (var i = 0; i < fr.length; i++) { try { fr[i].contentWindow.postMessage(msg, '*'); } catch (e) {} }
  }

  function media(k) {
    var v = mainVideo();
    if (v) {
      try {
        if (k === 'playpause') { if (v.paused) v.play(); else v.pause(); }
        else if (k === 'play') v.play();
        else if (k === 'pause') v.pause();
        else if (k === 'ff') v.currentTime = Math.min(v.duration || 1e9, v.currentTime + 30);
        else if (k === 'rew') v.currentTime = Math.max(0, v.currentTime - 10);
        else if (k === 'fs') pfs(v, !v.classList.contains(PFS));
        else if (k === 'fsoff') pfs(v, false);
      } catch (e) {}
      wake(v);
    }
    broadcast({ __stm: 'media', k: k });
  }


  // =====================================================================
  // telecomando video universale: funziona su qualsiasi player html5
  // OK play/pausa · ←/→ ±10 s (accelera tenendo premuto) · ↓ pannello · ↑ controlli del sito
  // =====================================================================
  var vmode = false, vid = null, panel = null, seekN = 0, seekT = 0, osdT = 0, hlsList = [];

  // aggancio ai player più diffusi per qualità / audio / sottotitoli
  (function hookHls() {
    var H;
    function wrap(C) {
      if (!C || !C.prototype || C.__stmHooked) return C;
      C.__stmHooked = true;
      var am = C.prototype.attachMedia;
      if (am) C.prototype.attachMedia = function () { if (hlsList.indexOf(this) < 0) hlsList.push(this); return am.apply(this, arguments); };
      return C;
    }
    try {
      if (window.Hls) wrap(window.Hls);
      else Object.defineProperty(window, 'Hls', { configurable: true, get: function () { return H; }, set: function (v) { H = wrap(v); } });
    } catch (e) {}
  })();

  function adapter() {
    var a = { quality: null, audio: null, subs: null };
    try {
      var h = null;
      for (var i = hlsList.length - 1; i >= 0; i--) if (hlsList[i].media === vid || !h) h = hlsList[i];
      if (h && h.levels && h.levels.length) {
        a.quality = { list: function () { return [{ label: 'Automatica', v: -1 }].concat(h.levels.map(function (l, i) { return { label: l.height ? l.height + 'p' : Math.round((l.bitrate || 0) / 1000) + ' kbps', v: i }; }).reverse()); },
          cur: function () { return h.autoLevelEnabled ? -1 : h.currentLevel; }, set: function (v) { h.currentLevel = v; } };
        if (h.audioTracks && h.audioTracks.length > 1) a.audio = { list: function () { return h.audioTracks.map(function (t, i) { return { label: t.name || t.lang || ('Traccia ' + (i + 1)), v: i }; }); }, cur: function () { return h.audioTrack; }, set: function (v) { h.audioTrack = v; } };
        if (h.subtitleTracks && h.subtitleTracks.length) a.subs = { list: function () { return [{ label: 'Disattivati', v: -1 }].concat(h.subtitleTracks.map(function (t, i) { return { label: t.name || t.lang || ('Sottotitoli ' + (i + 1)), v: i }; })); }, cur: function () { return h.subtitleDisplay === false ? -1 : h.subtitleTrack; }, set: function (v) { h.subtitleTrack = v; h.subtitleDisplay = v >= 0; } };
      }
    } catch (e) {}
    try {
      if (window.jwplayer) {
        var p = window.jwplayer();
        if (p && p.getQualityLevels) {
          var q = p.getQualityLevels() || [];
          if (q.length > 1 && !a.quality) a.quality = { list: function () { return p.getQualityLevels().map(function (l, i) { return { label: l.label || ('Livello ' + (i + 1)), v: i }; }); }, cur: function () { return p.getCurrentQuality(); }, set: function (v) { p.setCurrentQuality(v); } };
          var at = p.getAudioTracks && p.getAudioTracks() || [];
          if (at.length > 1 && !a.audio) a.audio = { list: function () { return p.getAudioTracks().map(function (t, i) { return { label: t.name || t.language || ('Traccia ' + (i + 1)), v: i }; }); }, cur: function () { return p.getCurrentAudioTrack(); }, set: function (v) { p.setCurrentAudioTrack(v); } };
          var cl = p.getCaptionsList && p.getCaptionsList() || [];
          if (cl.length > 1 && !a.subs) a.subs = { list: function () { return p.getCaptionsList().map(function (t, i) { return { label: i === 0 ? 'Disattivati' : (t.label || ('Sottotitoli ' + i)), v: i }; }); }, cur: function () { return p.getCurrentCaptions(); }, set: function (v) { p.setCurrentCaptions(v); } };
        }
      }
    } catch (e) {}
    try {
      if (window.videojs && window.videojs.getPlayers) {
        var ps = window.videojs.getPlayers(), vp = null;
        for (var k in ps) if (ps[k]) { vp = ps[k]; break; }
        if (vp) {
          var ql = vp.qualityLevels && vp.qualityLevels();
          if (ql && ql.length > 1 && !a.quality) a.quality = { list: function () { var r = [{ label: 'Automatica', v: -1 }]; for (var i = 0; i < ql.length; i++) r.push({ label: (ql[i].height || '?') + 'p', v: i }); return r; },
            cur: function () { var n = 0, idx = -1; for (var i = 0; i < ql.length; i++) if (ql[i].enabled) { n++; idx = i; } return n === 1 ? idx : -1; },
            set: function (v) { for (var i = 0; i < ql.length; i++) ql[i].enabled = v < 0 || i === v; } };
          var vat = vp.audioTracks && vp.audioTracks();
          if (vat && vat.length > 1 && !a.audio) a.audio = { list: function () { var r = []; for (var i = 0; i < vat.length; i++) r.push({ label: vat[i].label || vat[i].language || ('Traccia ' + (i + 1)), v: i }); return r; },
            cur: function () { for (var i = 0; i < vat.length; i++) if (vat[i].enabled) return i; return 0; }, set: function (v) { for (var i = 0; i < vat.length; i++) vat[i].enabled = i === v; } };
        }
      }
    } catch (e) {}
    // sottotitoli nativi del tag <video>
    try {
      if (!a.subs && vid && vid.textTracks && vid.textTracks.length) {
        var tt = vid.textTracks;
        a.subs = { list: function () { var r = [{ label: 'Disattivati', v: -1 }]; for (var i = 0; i < tt.length; i++) if (tt[i].kind !== 'metadata') r.push({ label: tt[i].label || tt[i].language || ('Sottotitoli ' + (i + 1)), v: i }); return r; },
          cur: function () { for (var i = 0; i < tt.length; i++) if (tt[i].mode === 'showing') return i; return -1; },
          set: function (v) { for (var i = 0; i < tt.length; i++) tt[i].mode = i === v ? 'showing' : 'disabled'; } };
      }
    } catch (e) {}
    return a;
  }

  // ---------- grafica: shadow dom (lo stile del sito non lo tocca) ----------
  var UICSS =
    ':host{all:initial}*{box-sizing:border-box;font-family:Inter,system-ui,-apple-system,Roboto,sans-serif}' +
    '.g{background:linear-gradient(145deg,rgba(70,85,120,.78),rgba(25,30,48,.82));' +
    'border:1.5px solid rgba(255,255,255,.28);box-shadow:inset 0 1.5px 0 rgba(255,255,255,.4),0 18px 50px rgba(0,0,0,.45);color:#fff}' +
    '.osd{position:fixed;left:50%;top:4vh;transform:translateX(-50%);padding:1.1vh 2.4vh;border-radius:99px;font-size:2.4vh;font-weight:600;letter-spacing:.01em;white-space:nowrap;transition:opacity .25s;display:flex;gap:1.4vh;align-items:center;background:rgba(20,24,40,.55)}' +
    '.osd .bar{width:22vh;height:.6vh;border-radius:9px;background:rgba(255,255,255,.25);overflow:hidden}.osd .bar i{display:block;height:100%;background:#fff;border-radius:9px}' +
    '.pn{position:fixed;left:50%;bottom:5vh;transform:translateX(-50%);padding:1.6vh;border-radius:5vh;display:flex;gap:1.2vh;align-items:flex-end;background:rgba(18,22,38,.5)}' +
    '.b{display:flex;flex-direction:column;align-items:center;gap:.8vh;width:10.5vh}.b .c{width:7.6vh;height:7.6vh;border-radius:50%;display:grid;place-items:center;background:rgba(255,255,255,.12);border:1px solid rgba(255,255,255,.18);transition:transform .12s}' +
    '.b svg{width:3.4vh;height:3.4vh;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}.b .l{font-size:1.45vh;font-weight:600;color:rgba(235,235,245,.7);text-align:center;line-height:1.15;max-width:10.5vh}' +
    '.b.f .c{background:#fff;color:#0b0b12;transform:scale(1.12);box-shadow:0 0 3vh rgba(140,190,255,.55)}.b.f .l{color:#fff}.b.off{opacity:.35}' +
    '.ls{position:fixed;left:50%;bottom:20vh;transform:translateX(-50%);min-width:34vh;max-height:52vh;overflow:hidden;border-radius:3.2vh;padding:1.2vh;background:rgba(18,22,38,.6)}' +
    '.ls h4{margin:.6vh 1.4vh 1vh;font-size:1.6vh;font-weight:700;letter-spacing:.1em;text-transform:uppercase;color:rgba(235,235,245,.6)}' +
    '.it{padding:1.2vh 1.8vh;border-radius:1.8vh;font-size:2.1vh;font-weight:500;display:flex;justify-content:space-between;gap:3vh}.it.on::after{content:"✓";font-weight:700}.it.f{background:#fff;color:#0b0b12}';
  var IC = {
    play: '<path d="M7 5v14l11-7z" fill="currentColor"/>', pause: '<path d="M8 5v14M16 5v14" stroke-width="3"/>',
    back: '<path d="M11 7l-5 5 5 5M6 12h8a4 4 0 0 1 0 8"/>', fwd: '<path d="M13 7l5 5-5 5M18 12h-8a4 4 0 0 0 0 8"/>',
    speed: '<path d="M4.5 17a8.5 8.5 0 1 1 15 0"/><path d="M12 13.5l4-5"/>', hq: '<rect x="3" y="6" width="18" height="12" rx="2.5"/><path d="M7 10v4M10 10v4M7 12h3M14 10h2a2 2 0 0 1 0 4h-2z"/>',
    audio: '<path d="M4 10v4h3l5 4V6L7 10z"/><path d="M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"/>', cc: '<rect x="3" y="6" width="18" height="12" rx="2.5"/><path d="M10 10.5a2 2 0 1 0 0 3M16.5 10.5a2 2 0 1 0 0 3"/>',
    fs: '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>', site: '<rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M3 9h18M8 14h8"/>'
  };
  var host = null, root = null;
  function ui() {
    var fsEl = document.fullscreenElement || document.webkitFullscreenElement;
    var parentEl = fsEl && fsEl.tagName !== 'VIDEO' ? fsEl : document.documentElement;
    if (!host) {
      host = document.createElement('div');
      host.style.cssText = 'position:fixed;inset:0;z-index:2147483647;pointer-events:none;';
      root = host.attachShadow({ mode: 'closed' });
      var st = document.createElement('style'); st.textContent = UICSS; root.appendChild(st);
    }
    if (host.parentNode !== parentEl) parentEl.appendChild(host);
    return root;
  }
  function fmtT(t) { if (!isFinite(t)) return '--:--'; t = Math.max(0, Math.floor(t)); var h = Math.floor(t / 3600), m = Math.floor(t % 3600 / 60), s = t % 60; return (h ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (s < 10 ? '0' : '') + s; }
  function osd(text) {
    var r = ui(), o = r.querySelector('.osd');
    if (!o) { o = document.createElement('div'); o.className = 'osd g'; r.appendChild(o); }
    var p = vid && isFinite(vid.duration) && vid.duration > 0 ? vid.currentTime / vid.duration * 100 : 0;
    o.innerHTML = '<span>' + text + '</span><span class="bar"><i style="width:' + p.toFixed(1) + '%"></i></span><span>' + (vid ? fmtT(vid.currentTime) + ' / ' + fmtT(vid.duration) : '') + '</span>';
    o.style.opacity = 1;
    clearTimeout(osdT); osdT = setTimeout(function () { o.style.opacity = 0; }, 1800);
  }

  // ---------- pannello ----------
  var SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 2];
  function panelItems() {
    var a = adapter();
    return [
      { id: 'pp', ic: vid.paused ? IC.play : IC.pause, l: vid.paused ? 'Riproduci' : 'Pausa' },
      { id: 'rw', ic: IC.back, l: '−10 s' }, { id: 'fw', ic: IC.fwd, l: '+10 s' },
      { id: 'sp', ic: IC.speed, l: 'Velocità ' + vid.playbackRate + 'x' },
      { id: 'q', ic: IC.hq, l: 'Qualità', off: !a.quality, ad: a.quality },
      { id: 'au', ic: IC.audio, l: 'Lingua audio', off: !a.audio, ad: a.audio },
      { id: 'cc', ic: IC.cc, l: 'Sottotitoli', off: !a.subs, ad: a.subs },
      { id: 'fs', ic: IC.fs, l: 'Schermo intero' }, { id: 'site', ic: IC.site, l: 'Cursore' }
    ];
  }
  function openPanel() {
    panel = { items: panelItems(), i: 0, list: null };
    drawPanel();
  }
  function closePanel() {
    panel = null;
    if (root) { var a = root.querySelectorAll('.pn,.ls'); for (var i = 0; i < a.length; i++) a[i].remove(); }
    report();
  }
  function drawPanel() {
    var r = ui();
    var old = r.querySelectorAll('.pn,.ls'); for (var i = 0; i < old.length; i++) old[i].remove();
    if (!panel) return;
    var pn = document.createElement('div'); pn.className = 'pn g';
    pn.innerHTML = panel.items.map(function (it, i) {
      return '<div class="b' + (i === panel.i && !panel.list ? ' f' : '') + (it.off ? ' off' : '') + '"><div class="c"><svg viewBox="0 0 24 24">' + it.ic + '</svg></div><div class="l">' + it.l + '</div></div>';
    }).join('');
    r.appendChild(pn);
    if (panel.list) {
      var ls = document.createElement('div'); ls.className = 'ls g';
      ls.innerHTML = '<h4>' + panel.list.title + '</h4>' + panel.list.items.map(function (o, i) {
        return '<div class="it' + (i === panel.list.i ? ' f' : '') + (o.v === panel.list.cur ? ' on' : '') + '">' + o.label + '</div>';
      }).join('');
      r.appendChild(ls);
    }
    report();
  }
  function openList(title, items, cur, onPick) {
    var idx = 0;
    for (var i = 0; i < items.length; i++) if (items[i].v === cur) idx = i;
    panel.list = { title: title, items: items, i: idx, cur: cur, pick: onPick };
    drawPanel();
  }
  function act(it) {
    if (it.off) return;
    if (it.id === 'pp') { try { if (vid.paused) vid.play(); else vid.pause(); } catch (e) {} }
    else if (it.id === 'rw' || it.id === 'fw') seek(it.id === 'fw' ? 10 : -10);
    else if (it.id === 'sp') openList('Velocità', SPEEDS.map(function (v) { return { label: v === 1 ? 'Normale' : v + 'x', v: v }; }), vid.playbackRate, function (v) { vid.playbackRate = v; });
    else if (it.ad) openList(it.l, it.ad.list(), it.ad.cur(), function (v) { it.ad.set(v); });
    else if (it.id === 'fs') { closePanel(); fullscreen(); return; }
    else if (it.id === 'site') { closePanel(); siteControls(); return; }
    if (panel && !panel.list) { panel.items = panelItems(); drawPanel(); }
  }
  function panelKey(k) {
    if (panel.list) {
      var L = panel.list;
      if (k === 'up') L.i = Math.max(0, L.i - 1);
      else if (k === 'down') L.i = Math.min(L.items.length - 1, L.i + 1);
      else if (k === 'ok') { try { L.pick(L.items[L.i].v); } catch (e) {} panel.list = null; panel.items = panelItems(); }
      else if (k === 'left' || k === 'right') panel.list = null;
      drawPanel();
      return true;
    }
    if (k === 'left') panel.i = Math.max(0, panel.i - 1);
    else if (k === 'right') panel.i = Math.min(panel.items.length - 1, panel.i + 1);
    else if (k === 'up') { closePanel(); return true; }
    else if (k === 'down') { closePanel(); return true; }
    else if (k === 'ok') { act(panel.items[panel.i]); return true; }
    drawPanel();
    return true;
  }

  function seek(d) {
    try { vid.currentTime = Math.max(0, Math.min((vid.duration || 1e9) - 1, vid.currentTime + d)); } catch (e) {}
    osd((d > 0 ? '+' : '−') + Math.abs(d) + ' s');
  }
  var armedFs = null;
  function fsTarget(v) {
    // contenitore del player grande quanto il video (così restano visibili sottotitoli e pannello)
    var r = v.getBoundingClientRect(), e = v, best = v;
    for (var i = 0; i < 4 && e.parentElement && e.parentElement !== document.body; i++) {
      e = e.parentElement;
      var q = e.getBoundingClientRect();
      if (Math.abs(q.width - r.width) < 12 && Math.abs(q.height - r.height) < 12) best = e; else break;
    }
    return best === v && v.parentElement ? v.parentElement : best;
  }
  function onArmed(ev) {
    if (!armedFs) return;
    var t = armedFs; armedFs = null;
    ev.stopImmediatePropagation(); ev.preventDefault();
    try { (t.requestFullscreen || t.webkitRequestFullscreen).call(t); } catch (e) { pfs(vid, true); }
  }
  ['click', 'touchend', 'pointerup', 'mouseup', 'pointerdown', 'touchstart', 'mousedown'].forEach(function (n) {
    window.addEventListener(n, function (ev) { if (armedFs) { if (n === 'click' || n === 'touchend') onArmed(ev); else { ev.stopImmediatePropagation(); } } }, true);
  });
  function fullscreen() {
    if (document.fullscreenElement) { try { document.exitFullscreen(); } catch (e) {} return; }
    if (vid.classList.contains(PFS)) { pfs(vid, false); osd('Finestra'); return; }
    armedFs = fsTarget(vid);
    tapEl(vid);
    setTimeout(function () { if (armedFs) { armedFs = null; pfs(vid, true); report(); osd('Schermo intero'); } }, 1200);
  }
  function siteControls() {
    vmode = false;
    closePanel();
    report();
    try { if (bridge && bridge.videoMode) bridge.videoMode(false); } catch (e) {}
    wake(vid);
    // primo controllo del player in basso a sinistra
    var vr = vid.getBoundingClientRect(), best = null, bs = Infinity;
    cands().forEach(function (e) {
      if (e === vid) return;
      var r = e.getBoundingClientRect();
      if (r.top < vr.top || r.bottom > vr.bottom + 4 || r.left < vr.left - 4 || r.right > vr.right + 4) return;
      var s = (vr.bottom - r.bottom) * 3 + (r.left - vr.left);
      if (s < bs) { bs = s; best = e; }
    });
    if (best) setFocus(best); else setFocus(vid);
  }
  function videoKey(k) {
    if (!vid || !document.contains(vid)) { vmode = false; vid = null; return false; }
    if (panel) return panelKey(k);
    if (k === 'ok' || k === 'playpause') { try { if (vid.paused) vid.play(); else vid.pause(); } catch (e) {} osd(vid.paused ? '❚❚  Pausa' : '▶  Riproduci'); return true; }
    if (k === 'left' || k === 'right' || k === 'ff' || k === 'rew') {
      var now = Date.now();
      seekN = now - seekT < 450 ? seekN + 1 : 0; seekT = now;
      var step = seekN < 3 ? 10 : seekN < 8 ? 30 : 60;
      seek((k === 'right' || k === 'ff') ? step : -step);
      return true;
    }
    if (k === 'play') { vid.play(); return true; }
    if (k === 'pause') { vid.pause(); return true; }
    if (k === 'down') { openPanel(); return true; }
    if (k === 'up') { siteControls(); return true; }
    if (k === 'fs') { fullscreen(); return true; }
    return false;
  }
  function bigVideo(v) {
    var r = v.getBoundingClientRect();
    return r.width * r.height >= innerWidth * innerHeight * 0.2;
  }
  // stato verso la pagina principale (serve per Indietro col pannello aperto)
  function fullish() {
    if (!vid || !document.contains(vid)) return false;
    if (document.fullscreenElement || document.webkitFullscreenElement || vid.classList.contains(PFS)) return true;
    if (!TOP) return false;
    var r = vid.getBoundingClientRect();
    return r.width * r.height >= innerWidth * innerHeight * 0.6;
  }
  function report() {
    if (!TOP) parent.postMessage({ __stm: 'vstate', vmode: vmode, panel: !!panel }, '*');
    else { topV = { vmode: vmode, panel: !!panel }; }
    try { if (bridge && bridge.videoMode) bridge.videoMode(!!(vmode && fullish()) || !!panel); } catch (e) {}
  }
  document.addEventListener('fullscreenchange', function () { setTimeout(report, 50); }, true);
  document.addEventListener('ended', function (e) { if (e.target === vid) { vmode = false; closePanel(); report(); } }, true);
  var topV = { vmode: false, panel: false };
  document.addEventListener('playing', function (e) {
    var v = e.target;
    if (!v || v.tagName !== 'VIDEO' || !bigVideo(v)) return;
    if (vid === v && vmode) return;
    vid = v; vmode = true;
    clearFocus();
    if (!TOP) parent.postMessage({ __stm: 'claim' }, '*');
    report();
    if (fullish()) osd('▶  OK pausa · ←→ salta · ↓ menu · ↑ cursore');
  }, true);

  // ---------- gestione tasti ----------
  var childV = { vmode: false, panel: false };
  function key(k) {
    if (picker) return pickerKey(k);
    if (preTap && k !== 'back' && k !== 'ok') detectPopup();
    if (k === 'back') {
      if (!child && closeScope()) return true;
      if (child && childV.panel) { child.contentWindow.postMessage({ __stm: 'key', k: 'back' }, '*'); return true; }
      if (panel) { closePanel(); return true; }
      var p = document.querySelectorAll('.' + PFS);
      if (p.length) { for (var i = 0; i < p.length; i++) p[i].classList.remove(PFS); broadcast({ __stm: 'media', k: 'fsoff' }); return true; }
      if (child) { try { child.contentWindow.postMessage({ __stm: 'blur' }, '*'); } catch (e) {} child = null; return true; }
      return false;
    }
    if (child) {
      if (!document.contains(child)) { child = null; }
      else { child.contentWindow.postMessage({ __stm: 'key', k: k }, '*'); return true; }
    }
    if (vmode && videoKey(k)) return true;
    if (k === 'playpause' || k === 'play' || k === 'pause' || k === 'ff' || k === 'rew' || k === 'fs') { media(k); return true; }

    var isVid = cur && cur.tagName === 'VIDEO' && document.contains(cur);
    if (isVid && (k === 'left' || k === 'right')) {
      try { cur.currentTime = Math.max(0, cur.currentTime + (k === 'right' ? 10 : -10)); } catch (e) {}
      wake(cur);
      return true;
    }
    if (k === 'ok') {
      if (!cur || !document.contains(cur)) return move('down');
      if (cur.tagName === 'IFRAME') {
        child = cur;
        cur.contentWindow.postMessage({ __stm: 'enter' }, '*');
        return true;
      }
      if (isVid) { vid = cur; vmode = true; clearFocus(); report(); videoKey('ok'); return true; }
      if (cur.tagName === 'SELECT') { openSelect(cur); return true; }
      var inScope = scopeEl() && scopeEl().contains(cur);
      if (!inScope) lastTapped = cur;   // dentro una tendina si ricorda chi l'ha aperta
      else scope = null;                // scegliere una voce di solito chiude la tendina
      snapshotBeforeTap();
      tapEl(cur);
      // la tendina compare dopo l'animazione: controllo poco dopo, così il focus ci entra da solo
      setTimeout(function () { if (preTap) detectPopup(); }, 450);
      return true;
    }
    if (k === 'up' || k === 'down' || k === 'left' || k === 'right') return move(k);
    return false;
  }

  function enter() {
    var v = mainVideo();
    if (v && vis(v)) { setFocus(v); return; }
    clearFocus();
    move('down');
  }

  window.addEventListener('message', function (ev) {
    var d = ev.data;
    if (!d || typeof d !== 'object' || !d.__stm) return;
    if (d.__stm === 'key' && ev.source === parent) {
      if (d.k === 'back') { if (child && childV.panel) child.contentWindow.postMessage({ __stm: 'key', k: 'back' }, '*'); else if (panel) closePanel(); }
      else key(d.k);
    }
    else if (d.__stm === 'enter' && ev.source === parent) enter();
    else if (d.__stm === 'media' && ev.source === parent) media(d.k);
    else if (d.__stm === 'blur' && ev.source === parent) { if (child) { try { child.contentWindow.postMessage({ __stm: 'blur' }, '*'); } catch (e) {} child = null; } clearFocus(); }
    else if (d.__stm === 'claim') {
      var fc = frameOf(ev.source);
      if (fc) { child = fc; clearFocus(); if (!TOP) parent.postMessage({ __stm: 'claim' }, '*'); }
    } else if (d.__stm === 'vstate') {
      var fv = frameOf(ev.source);
      if (fv && fv === child) childV = { vmode: !!d.vmode, panel: !!d.panel };
      if (!TOP) parent.postMessage({ __stm: 'vstate', vmode: !!d.vmode, panel: !!d.panel }, '*');
    } else if (d.__stm === 'exit') {
      var f = frameOf(ev.source);
      if (!f) return;
      child = null;
      setFocus(f);
      if (d.dir) {
        var nx = pick(f.getBoundingClientRect(), cands(), d.dir, f);
        if (nx) setFocus(nx);
      }
    } else if (d.__stm === 'tap') {
      var f2 = frameOf(ev.source);
      if (!f2) return;
      var r = f2.getBoundingClientRect();
      tapAt(r.left + f2.clientLeft + d.x, r.top + f2.clientTop + d.y);
    } else if (d.__stm === 'pfs') {
      var f3 = frameOf(ev.source);
      if (f3) pfs(f3, !!d.on);
    }
  });

  // ---------- campi di testo: l'app deve sapere quando c'è un input attivo ----------
  function isText(el) {
    if (!el) return false;
    if (el.isContentEditable || el.tagName === 'TEXTAREA') return true;
    if (el.tagName !== 'INPUT') return false;
    return !/^(button|submit|reset|checkbox|radio|range|file|image|color)$/i.test(el.type || '');
  }
  document.addEventListener('focusin', function (e) { if (bridge && isText(e.target)) bridge.inputFocus(true); }, true);
  document.addEventListener('focusout', function (e) { if (bridge && isText(e.target)) bridge.inputFocus(false); }, true);

  // ---------- rimozione overlay trasparenti a schermo intero (click-jacking pubblicitario) ----------
  function sweep() {
    if (!document.body) return;
    var vw = innerWidth, vh = innerHeight;
    var kids = document.body.children;
    for (var i = kids.length - 1; i >= 0; i--) {
      var e = kids[i];
      if (e.classList.contains(PFS) || e.id === '__stm_css') continue;
      var cs = getComputedStyle(e);
      if (cs.position !== 'fixed' && cs.position !== 'absolute') continue;
      var z = parseInt(cs.zIndex, 10) || 0;
      if (z < 100) continue;
      var r = e.getBoundingClientRect();
      if (r.width * r.height < vw * vh * 0.6) continue;
      if (e.tagName === 'IFRAME' || e.tagName === 'A') { e.remove(); continue; }
      var content = e.querySelector('video,img,canvas,input,button,select,textarea,svg') || ((e.innerText || '').trim().length > 0);
      if (!content) e.remove();
    }
  }
  var sweepT = 0;
  function sweepSoon() { if (sweepT || (vid && !vid.paused)) return; sweepT = setTimeout(function () { sweepT = 0; sweep(); }, 400); }

  function init() {
    addStyle();
    sweep();
    if (document.body) new MutationObserver(sweepSoon).observe(document.body, { childList: true });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
  addStyle();

  window.__stm = { key: key, move: move, media: media, report: function () { report(); return true; },
    cursor: function (on) { if (on) clearFocus(); return true; } };
})();
