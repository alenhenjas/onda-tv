/* filtri cosmetici easylist: nasconde i riquadri pubblicitari prima che compaiano */
(function () {
  'use strict';
  var h = location.hostname;
  if (!h || h === 'appassets.androidplatform.net' || /(^|\.)youtube\.com$/.test(h)) return;
  var B = window.OndaBridge;
  if (!B || !B.cosmetic) return;
  var css = '';
  try { css = B.cosmetic(h, window.top === window); } catch (e) { return; }
  if (!css) return;
  var done = false;
  function apply() {
    if (done || !document.documentElement) return;
    done = true;
    try {
      var sh = new CSSStyleSheet();
      sh.replaceSync(css);
      document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sh]);
    } catch (e) {
      var s = document.createElement('style');
      s.textContent = css;
      (document.head || document.documentElement).appendChild(s);
    }
  }
  apply();
  if (!done) document.addEventListener('readystatechange', apply);
})();
