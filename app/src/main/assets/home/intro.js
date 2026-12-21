/* ONDA — animazione di avvio (≈3,7 s): TV anni '50 che si accende → lo schermo diventa un globo →
   il puntatore del browser lo "clicca" → onde → logo ONDA → home.
   Parte solo all'avvio dell'app (index.html?intro=1) e si può saltare con qualsiasi tasto. */
(function () {
  var params = location.search;
  var wanted = /[?&]intro=1/.test(params);
  var preview = /[?&]intro=preview/.test(params);
  if (!wanted && !preview) return;
  try { history.replaceState(null, '', 'index.html'); } catch (e) {}

  // impostazione "Animazione all'avvio" (predefinita: sì)
  var enabled = true;
  try {
    var B = window.OndaBridge;
    var p = JSON.parse((B ? B.getPrefs() : localStorage.getItem('onda_prefs')) || '{}');
    enabled = p.intro !== 'false';
  } catch (e) {}
  if (!enabled && !preview) return;

  var root = document.createElement('div');
  root.id = 'intro';
  root.innerHTML =
    '<div class="ibg"></div>' +
    '<div class="stage">' +
      '<div class="tv">' +
        '<div class="ant a1"></div><div class="ant a2"></div><div class="base"></div>' +
        '<div class="cab"><div class="panel"><div class="knob k1"></div><div class="knob k2"></div><div class="grille"></div></div></div>' +
        '<div class="leg l"></div><div class="leg r"></div>' +
      '</div>' +
      '<div class="scr"><div class="on"></div><div class="lines"></div><div class="spec"></div></div>' +
      '<svg class="globe" viewBox="0 0 300 300">' +
        '<circle class="gl" cx="150" cy="150" r="138"/>' +
        '<ellipse class="gl thin m1" cx="150" cy="150" rx="66" ry="138"/>' +
        '<line class="gl thin" x1="150" y1="12" x2="150" y2="288"/>' +
        '<line class="gl" x1="12" y1="150" x2="288" y2="150"/>' +
        '<path class="gl thin" d="M34 80 Q150 110 266 80"/>' +
        '<path class="gl thin" d="M34 220 Q150 190 266 220"/>' +
      '</svg>' +
      '<div class="wave"></div><div class="wave"></div><div class="wave"></div>' +
      '<svg class="ptr" viewBox="0 0 92 120"><defs><linearGradient id="pg" x1="0" y1="0" x2="1" y2="1">' +
        '<stop offset="0" stop-color="#ffffff"/><stop offset="1" stop-color="#cfe0ff"/></linearGradient></defs>' +
        '<path d="M6 6 L6 96 L30 74 L46 112 L62 105 L46 68 L80 68 Z" fill="url(#pg)" stroke="#0b1a3d" stroke-width="5" stroke-linejoin="round"/></svg>' +
      '<div class="brandI"><img class="lg" src="logo.png" alt=""><img class="wm" src="wordmark.png" alt=""></div>' +
    '</div>';
  document.body.appendChild(root);

  var $ = function (s) { return root.querySelector(s); };
  var TOTAL = 3700;
  var all = [];
  var E = 'cubic-bezier(.22,.9,.25,1)', EIO = 'cubic-bezier(.65,0,.35,1)';
  // una sola animazione per elemento sull'intera durata: [tempo ms, proprietà, easing del tratto successivo]
  function tl(el, steps) {
    var kf = [];
    if (steps[0][0] > 0) kf.push(Object.assign({ offset: 0 }, steps[0][1]));
    steps.forEach(function (st) { var k = Object.assign({ offset: st[0] / TOTAL }, st[1]); if (st[2]) k.easing = st[2]; kf.push(k); });
    var last = steps[steps.length - 1];
    if (last[0] < TOTAL) kf.push(Object.assign({ offset: 1 }, last[1]));
    var a = el.animate(kf, { duration: TOTAL, fill: 'both' });
    all.push(a); return a;
  }
  var tv = $('.tv'), scr = $('.scr'), on = $('.on'), ptr = $('.ptr'), brand = $('.brandI'), lg = $('.lg'), wm = $('.wm');

  // 1) la TV compare  3) e poi si dissolve verso l'esterno
  tl(tv, [[0, { opacity: 0, transform: 'translateY(30px) scale(.92)' }, E], [450, { opacity: 1, transform: 'none' }],
          [1080, { opacity: 1, transform: 'none' }, EIO], [1500, { opacity: 0, transform: 'scale(1.18)' }]]);
  // schermo: compare con la TV, diventa un cerchio (il globo), poi si rimpicciolisce nel logo
  var R0 = { left: '-230px', top: '-160px', width: '440px', height: '320px', borderRadius: '70px / 56px', borderColor: 'rgba(255,255,255,.35)' };
  var R1 = { left: '-150px', top: '-150px', width: '300px', height: '300px', borderRadius: '150px / 150px', borderColor: 'rgba(255,255,255,0)' };
  tl(scr, [[0, Object.assign({ opacity: 0, transform: 'translateY(30px) scale(.92)' }, R0), E],
           [450, Object.assign({ opacity: 1, transform: 'none' }, R0)],
           [1100, Object.assign({ opacity: 1, transform: 'none' }, R0), EIO],
           [1580, Object.assign({ opacity: 1, transform: 'none' }, R1)],
           [2260, Object.assign({ opacity: 1, transform: 'scale(1)' }, R1), EIO],
           [2620, Object.assign({ opacity: 0, transform: 'scale(.55)' }, R1)]]);
  // 2) accensione del tubo catodico: riga orizzontale → schermo pieno → sfarfallio
  tl(on, [[420, { opacity: 0, transform: 'scale(.02,.006)' }, 'ease-out'], [580, { opacity: 1, transform: 'scale(1,.006)' }, E],
          [800, { opacity: 1, transform: 'scale(1,1)' }, 'linear'], [870, { opacity: .75, transform: 'scale(1,1)' }, 'linear'],
          [930, { opacity: 1, transform: 'scale(1,1)' }, 'linear'], [990, { opacity: .88, transform: 'scale(1,1)' }, 'linear'],
          [1060, { opacity: 1, transform: 'scale(1,1)' }]]);
  tl($('.spec'), [[420, { opacity: 0 }], [800, { opacity: 1 }]]);
  tl($('.lines'), [[1150, { opacity: 1 }], [1530, { opacity: 0 }]]);
  // 4) le linee del globo si disegnano, il meridiano "ruota"
  var lines = root.querySelectorAll('.globe .gl');
  for (var i = 0; i < lines.length; i++) {
    var L = Math.ceil(lines[i].getTotalLength ? lines[i].getTotalLength() : 900) + 2;
    lines[i].style.strokeDasharray = L + ' ' + L;
    var t0 = 1380 + i * 55;
    tl(lines[i], [[t0, { strokeDashoffset: L }, EIO], [t0 + 460, { strokeDashoffset: 0 }]]);
  }
  tl($('.m1'), [[1800, { transform: 'scaleX(1)' }, EIO], [2250, { transform: 'scaleX(.45)' }]]);
  tl($('.globe'), [[2260, { opacity: 1, transform: 'scale(1)' }, EIO], [2620, { opacity: 0, transform: 'scale(.55)' }]]);
  // 5) arriva il puntatore del browser e "clicca" il globo
  var P1 = 'translate(70px,48px)';
  tl(ptr, [[1650, { opacity: 0, transform: 'translate(560px,380px) rotate(-8deg) scale(1)' }, E],
           [2080, { opacity: 1, transform: P1 + ' rotate(0deg) scale(1)' }, 'ease-in-out'],
           [2180, { opacity: 1, transform: P1 + ' rotate(0deg) scale(.8)' }, 'ease-in-out'],
           [2300, { opacity: 1, transform: P1 + ' rotate(0deg) scale(1)' }],
           [2400, { opacity: 1, transform: P1 + ' rotate(0deg) scale(1)' }],
           [2640, { opacity: 0, transform: 'translate(110px,90px) rotate(0deg) scale(1)' }]]);
  // 6) onde dal clic (ONDA = onda)
  var waves = root.querySelectorAll('.wave');
  for (var w = 0; w < waves.length; w++) {
    var tw = 2180 + w * 150;
    tl(waves[w], [[tw, { opacity: 0, transform: 'scale(.95)' }], [tw + 1, { opacity: .95, transform: 'scale(.95)' }, 'cubic-bezier(.2,.7,.3,1)'],
                  [tw + 760, { opacity: 0, transform: 'scale(2.7)' }]]);
  }
  // 7) nasce il logo, poi scorre a sinistra ed entra la scritta
  tl(lg, [[2380, { opacity: 0, transform: 'scale(.5) rotate(-20deg)' }, 'cubic-bezier(.2,1.25,.35,1)'], [2900, { opacity: 1, transform: 'scale(1) rotate(0deg)' }]]);
  var shift = 263;
  function brandAnim() {
    return [[2820, { transform: 'translate(calc(-50% + ' + shift + 'px), -50%)' }, EIO], [3340, { transform: 'translate(-50%, -50%)' }]];
  }
  var bA = tl(brand, brandAnim());
  tl(wm, [[2880, { opacity: 0, transform: 'translateX(-40px)', clipPath: 'inset(0 100% 0 0)' }, E], [3400, { opacity: 1, transform: 'none', clipPath: 'inset(0 0 0 0)' }]]);
  function setShift() {
    var w2 = wm.naturalWidth ? wm.naturalWidth * (74 / wm.naturalHeight) : 0;
    if (w2) { shift = Math.round((w2 + 34) / 2); var t = bA.currentTime; bA.cancel(); all.splice(all.indexOf(bA), 1); bA = tl(brand, brandAnim()); bA.currentTime = t; if (paused) bA.pause(); }
  }
  var paused = false;
  if (wm.complete) setShift(); else wm.addEventListener('load', setShift);

  var done = false;
  function finish(fast) {
    if (done) return; done = true;
    root.classList.add('out');
    if (fast) root.style.transitionDuration = '.2s';
    setTimeout(function () { if (root.parentNode) root.parentNode.removeChild(root); }, fast ? 220 : 480);
    window.__introActive = false;
  }
  window.__introActive = true;

  if (preview) {
    // anteprima/registrazione: tempo controllato dall'esterno
    paused = true; all.forEach(function (a) { a.pause(); });
    window.__introSeek = function (t) { all.forEach(function (a) { a.currentTime = t; }); };
    window.__introTotal = TOTAL;
    return;
  }
  var timer = setTimeout(function () { finish(false); }, TOTAL - 450);

  // qualsiasi tasto salta l'animazione (e non arriva alla home)
  var prevKey = window.ondaKey;
  window.ondaKey = function (k) {
    if (window.__introActive) { clearTimeout(timer); finish(true); return true; }
    return prevKey ? prevKey(k) : false;
  };
})();
