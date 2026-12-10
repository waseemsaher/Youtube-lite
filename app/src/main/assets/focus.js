(function () {
  if (window.__ylInstalled) { if (window.__ylApply) window.__ylApply(); return; }
  window.__ylInstalled = true;
  var style = document.createElement('style');
  style.id = 'yl-focus-css';
  (document.head || document.documentElement).appendChild(style);
  var lastPath = '';
  window.__ylApply = function () {
    var options = window.__ylOptions || {};
    var rules = [];
    if (options.shorts) rules.push(
      'ytm-reel-shelf-renderer', 'ytm-shorts-lockup-view-model',
      'ytm-shorts-lockup-view-model-v2', 'ytm-pivot-bar-item-renderer[tab-identifier="shorts"]',
      'a[href^="/shorts/"]', 'a[href*="youtube.com/shorts/"]',
      'ytm-rich-item-renderer:has(a[href^="/shorts/"])'
    );
    if (options.home && (location.pathname === '/' || location.pathname === '/feed/explore')) rules.push(
      'ytm-rich-grid-renderer', 'ytm-rich-section-renderer', 'ytm-browse[page-subtype="home"] ytm-item-section-renderer'
    );
    if (options.recommendations) rules.push(
      'ytm-item-section-renderer[section-identifier="related-items"]', 'ytm-compact-video-renderer',
      'ytm-watch-next-secondary-results-renderer'
    );
    if (options.comments) rules.push(
      'ytm-comment-section-renderer', 'ytm-comments-entry-point-header-renderer',
      'ytm-comments-entry-point-renderer', 'ytm-engagement-panel-section-list-renderer[target-id*="comments"]'
    );
    rules.push('html.yl-pip body > :not(video):not(.html5-video-player) { visibility:hidden!important }');
    style.textContent = rules.filter(function(x){return x.indexOf('html.yl-pip')!==0;})
      .map(function(x){return x+'{display:none!important}';}).join('\n') +
      '\nhtml.yl-pip video{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;z-index:2147483647!important;object-fit:contain!important;background:black!important}';
    var v = document.querySelector('video');
    if (v && window.__ylSpeed && Math.abs(v.playbackRate - window.__ylSpeed) > .01) v.playbackRate = window.__ylSpeed;
    if (options.shorts && location.pathname.indexOf('/shorts/') === 0 && lastPath !== location.pathname) {
      lastPath = location.pathname;
      location.replace('/');
    }
    if (options.autoplay) {
      var autoplay = document.querySelector('[aria-label="Autoplay is on"]');
      if (autoplay) autoplay.click();
    }
  };
  var scheduled = false;
  new MutationObserver(function() {
    if (scheduled) return;
    scheduled = true;
    setTimeout(function(){scheduled=false;window.__ylApply();}, 450);
  }).observe(document.documentElement, {childList:true, subtree:true});
  document.addEventListener('yt-navigate-finish', window.__ylApply);
  setInterval(window.__ylApply, 2000);
  window.__ylApply();
})();