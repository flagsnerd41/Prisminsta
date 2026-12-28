(function () {
  var config = window.__prismConfig || {
    focusMode: false,
    hideReels: false,
    hideHomeFeed: false,
    hideExplore: false
  };
  window.__prismConfig = config;

  // Inject CSS helper (called once or updated if re-injected)
  window.__prismInjectCss = function (cssText) {
    if (!cssText) return;
    var existing = document.getElementById('pi-ios-dark-style');
    if (existing) {
      if (existing.textContent !== cssText) existing.textContent = cssText;
      return;
    }
    var style = document.createElement('style');
    style.id = 'pi-ios-dark-style';
    style.textContent = cssText;
    (document.head || document.documentElement).appendChild(style);
  };

  if (window.__prismInitialized) {
    if (typeof window.__prismApply === 'function') window.__prismApply();
    return;
  }
  window.__prismInitialized = true;

  // Ensure dark color-scheme meta for native iOS WebView feel
  function ensureDarkMeta() {
    if (!document.head) return;
    var meta = document.querySelector('meta[name="color-scheme"]');
    if (!meta) {
      meta = document.createElement('meta');
      meta.name = 'color-scheme';
      meta.content = 'dark';
      document.head.appendChild(meta);
    }
    var themeMeta = document.querySelector('meta[name="theme-color"]');
    if (!themeMeta) {
      themeMeta = document.createElement('meta');
      themeMeta.name = 'theme-color';
      themeMeta.content = '#000000';
      document.head.appendChild(themeMeta);
    } else {
      themeMeta.content = '#000000';
    }
  }

  // Hide Instagram web's bottom navigation bar reliably (fixed, sticky, or flex-bottom)
  function hideWebBottomBar() {
    var path = location.pathname;
    if (path.indexOf('/stories/') === 0) return;

    var anchors = document.querySelectorAll('a[href="/"], a[href="/explore/"], a[href="/reels/"]');
    var vh = window.innerHeight || document.documentElement.clientHeight;
    var vw = window.innerWidth || document.documentElement.clientWidth;

    for (var i = 0; i < anchors.length; i++) {
      var a = anchors[i];
      var ar = a.getBoundingClientRect();
      if (ar.width === 0 || ar.height === 0) continue;
      // Only consider anchors sitting in the bottom ~110px strip of the viewport
      if (ar.bottom < vh - 10 || ar.top < vh - 110) continue;

      var el = a;
      var bestBar = null;
      for (var d = 0; d < 10 && el && el !== document.body && el !== document.documentElement; d++) {
        var r = el.getBoundingClientRect();
        var hasExplore = el.querySelector('a[href="/explore/"]');
        var hasReelsOrDm = el.querySelector('a[href="/reels/"], a[href="/direct/inbox/"]');
        if (r.height >= 36 && r.height <= 96 && r.width >= vw * 0.7 && (hasExplore || hasReelsOrDm)) {
          bestBar = el;
          var cs = getComputedStyle(el);
          if (cs.position === 'fixed' || cs.position === 'sticky' || cs.position === 'absolute') {
            break;
          }
        }
        el = el.parentElement;
      }
      if (bestBar) {
        bestBar.setAttribute('data-pi-hidden-bar', '1');
        bestBar.style.setProperty('display', 'none', 'important');
        bestBar.style.setProperty('height', '0px', 'important');
        bestBar.style.setProperty('visibility', 'hidden', 'important');
        bestBar.style.setProperty('pointer-events', 'none', 'important');
      }
    }
  }

  // Add subtle iOS dark Focus card when home feed posts are hidden
  function ensureFocusBanner() {
    var path = location.pathname;
    var existing = document.getElementById('pi-focus-banner');
    if (path !== '/') {
      if (existing) existing.remove();
      return;
    }
    if (existing) return;
    var main = document.querySelector('main');
    if (!main) return;

    var card = document.createElement('div');
    card.id = 'pi-focus-banner';
    card.innerHTML =
      '<p class="pi-focus-title">Focus Mode is On</p>' +
      '<p class="pi-focus-sub">Home feed posts and Reels are hidden so you can check Stories and DMs without scrolling.</p>' +
      '<button class="pi-focus-btn" id="pi-focus-show-btn" type="button">Show Feed</button>';
    main.appendChild(card);

    var btn = card.querySelector('#pi-focus-show-btn');
    if (btn) {
      btn.addEventListener('click', function () {
        if (window.PrismBridge && typeof window.PrismBridge.onToggleFocusFromWeb === 'function') {
          window.PrismBridge.onToggleFocusFromWeb();
        }
      });
    }
  }

  // Try to discover the logged-in user's profile path & avatar URL
  var lastProfileUrl = '';
  var lastAvatarUrl = '';
  function detectProfile() {
    try {
      var profileLinks = document.querySelectorAll('a[href^="/"]');
      for (var i = 0; i < profileLinks.length; i++) {
        var a = profileLinks[i];
        var img = a.querySelector('img[alt*="profile picture"], img[alt*="Profile picture"]');
        var href = a.getAttribute('href') || '';
        if (img && /^\/[A-Za-z0-9._]+\/$/.test(href)) {
          if (href !== lastProfileUrl || img.src !== lastAvatarUrl) {
            lastProfileUrl = href;
            lastAvatarUrl = img.src || '';
            if (window.PrismBridge && typeof window.PrismBridge.onProfileDetected === 'function') {
              window.PrismBridge.onProfileDetected(lastProfileUrl, lastAvatarUrl);
            }
          }
          return;
        }
      }
    } catch (_) {}
  }

  // Determine whether current view should hide native chrome (e.g. Stories fullscreen)
  function isFullscreenRoute(path) {
    return path.indexOf('/stories/') === 0 || path.indexOf('/accounts/login') === 0;
  }

  // Report current route to native Android shell
  var lastPath = '';
  function reportRoute() {
    var p = location.pathname;
    if (p !== lastPath) {
      lastPath = p;
      if (window.PrismBridge && typeof window.PrismBridge.onRouteChanged === 'function') {
        window.PrismBridge.onRouteChanged(p, isFullscreenRoute(p));
      }
    }
  }

  function apply() {
    var p = location.pathname;
    var c = document.documentElement.classList;
    var active = !!config.focusMode;

    // Redirect /reels if focus mode + hideReels enabled
    if (active && config.hideReels && p.indexOf('/reels') === 0) {
      location.replace('/');
      return;
    }

    c.toggle('pi-home', p === '/');
    c.toggle('pi-explore', p.indexOf('/explore') === 0);
    c.toggle('pi-reels', p.indexOf('/reels') === 0);
    c.toggle('pi-hide-reels', active && !!config.hideReels);
    c.toggle('pi-hide-home', active && !!config.hideHomeFeed);
    c.toggle('pi-hide-explore', active && !!config.hideExplore);

    // Only hide web header on primary feed/explore/reels pages where native iOS chrome handles it
    var useShellHeader = (p === '/' || p.indexOf('/explore') === 0 || p.indexOf('/reels') === 0);
    c.toggle('pi-shell-header', useShellHeader);
    c.toggle('pi-hide-web-nav', !isFullscreenRoute(p));

    ensureDarkMeta();
    hideWebBottomBar();
    ensureFocusBanner();
    detectProfile();
    reportRoute();
  }

  window.__prismApply = apply;
  window.__prismApplyConfig = function (next) {
    if (!next) return;
    config.focusMode = !!next.focusMode;
    config.hideReels = !!next.hideReels;
    config.hideHomeFeed = !!next.hideHomeFeed;
    config.hideExplore = !!next.hideExplore;
    apply();
  };

  // Report scroll state & iOS 26 shrink-on-scroll collapse state for floating Liquid Glass pill
  var lastScrollY = 0;
  var travelAccum = 0;
  var isCollapsed = false;
  function reportScroll() {
    var y = window.scrollY || document.documentElement.scrollTop || 0;
    var dy = y - lastScrollY;
    lastScrollY = y;

    if (y <= 16) {
      travelAccum = 0;
      if (isCollapsed) {
        isCollapsed = false;
        if (window.PrismBridge && typeof window.PrismBridge.onTabBarCollapse === 'function') {
          window.PrismBridge.onTabBarCollapse(false);
        }
      }
      return;
    }

    if ((dy > 0 && travelAccum < 0) || (dy < 0 && travelAccum > 0)) {
      travelAccum = 0;
    }
    travelAccum += dy;

    if (travelAccum > 75 && !isCollapsed) {
      isCollapsed = true;
      if (window.PrismBridge && typeof window.PrismBridge.onTabBarCollapse === 'function') {
        window.PrismBridge.onTabBarCollapse(true);
      }
    } else if (travelAccum < -45 && isCollapsed) {
      isCollapsed = false;
      if (window.PrismBridge && typeof window.PrismBridge.onTabBarCollapse === 'function') {
        window.PrismBridge.onTabBarCollapse(false);
      }
    }
  }
  window.addEventListener('scroll', reportScroll, { passive: true });

  // Hook SPA History navigation so route changes update native tabs immediately
  var origPush = history.pushState;
  history.pushState = function () {
    var r = origPush.apply(this, arguments);
    setTimeout(apply, 16);
    return r;
  };
  var origReplace = history.replaceState;
  history.replaceState = function () {
    var r = origReplace.apply(this, arguments);
    setTimeout(apply, 16);
    return r;
  };
  window.addEventListener('popstate', function () {
    setTimeout(apply, 16);
  });

  // Observe DOM updates lightly to keep web nav hidden & Focus card attached
  var obsTimer = null;
  var observer = new MutationObserver(function () {
    if (obsTimer) return;
    obsTimer = setTimeout(function () {
      obsTimer = null;
      apply();
    }, 180);
  });
  observer.observe(document.documentElement, { childList: true, subtree: true });

  apply();
  reportScroll();
})();
