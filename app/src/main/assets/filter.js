(function () {
  if (window.__prism) return;
  window.__prism = true;
  var style = document.createElement('style');
  style.textContent =
    'a[href="/reels/"]{display:none!important}' +
    'html.pi-home article{display:none!important}' +
    'html.pi-explore main a[href*="/p/"],html.pi-explore main a[href*="/reel/"]{display:none!important}';
  document.head.appendChild(style);
  function apply() {
    var p = location.pathname;
    if (p.indexOf('/reels') === 0) { location.replace('/'); return; }
    var c = document.documentElement.classList;
    c.toggle('pi-home', p === '/');
    c.toggle('pi-explore', p === '/explore/');
  }
  apply();
  setInterval(apply, 300);
})();
