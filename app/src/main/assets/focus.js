(function () {
  if (window.__ylInstalled) { if (window.__ylApply) window.__ylApply(); return; }
  window.__ylInstalled = true;
  var style = document.createElement('style');
  style.id = 'yl-focus-css';
  (document.head || document.documentElement).appendChild(style);
  var lastPath = '';
  // Keep the existing video element and its decoder; expand its ancestor chain
  // in PiP so player wrappers cannot clip the video to a portrait page.
  var pipMarked=[],pipVideo=null;
  var pipStyle=document.createElement('style');
  pipStyle.textContent='html.yl-pip,html.yl-pip body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;width:100%!important;height:100%!important}'+
    'html.yl-pip .yl-pip-path{position:static!important;display:block!important;overflow:visible!important;clip:auto!important;clip-path:none!important;contain:none!important;transform:none!important;filter:none!important;perspective:none!important;width:auto!important;height:auto!important;max-width:none!important;max-height:none!important;margin:0!important;padding:0!important}'+
    'html.yl-pip .yl-pip-hidden{visibility:hidden!important;pointer-events:none!important}'+
    'html.yl-pip video.yl-pip-video{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;object-fit:contain!important;object-position:center!important;transform:none!important;visibility:visible!important;z-index:2147483647!important;background:black!important}';
  (document.head||document.documentElement).appendChild(pipStyle);
  function clearPip(){pipMarked.forEach(function(x){x.classList.remove('yl-pip-path','yl-pip-hidden','yl-pip-video');});pipMarked=[];}
  window.__ylPipLayout=function(active){
    var v=active?(window.__ylVideo?window.__ylVideo():document.querySelector('video')):null;
    if(active&&v&&pipVideo===v&&document.documentElement.classList.contains('yl-pip'))return;
    clearPip();pipVideo=v;document.documentElement.classList.toggle('yl-pip',active);
    if(!active||!v)return;
    v.classList.add('yl-pip-video');pipMarked.push(v);
    var current=v;
    while(current&&current!==document.body){
      var parent=current.parentElement;if(!parent)break;
      Array.from(parent.children).forEach(function(sibling){if(sibling!==current&&sibling.tagName!=='STYLE'&&sibling.tagName!=='SCRIPT'){sibling.classList.add('yl-pip-hidden');pipMarked.push(sibling);}});
      if(parent!==document.body){parent.classList.add('yl-pip-path');pipMarked.push(parent);}
      current=parent;
    }
  };

  var cssKey = null, lastSkip=null, lastSkipAt=0, lastAd=null, lastAdSrc='', lastAdAt=0;
  function markShortsTabs(enabled){
    if(!document.querySelectorAll)return;
    var tabs=document.querySelectorAll('ytm-pivot-bar-item-renderer,ytm-pivot-bar-renderer [role="tab"],ytm-pivot-bar-renderer [role="link"],ytm-pivot-bar-renderer a,ytm-pivot-bar-renderer button,ytm-bottom-navigation-renderer [role="tab"]');
    Array.prototype.forEach.call(tabs,function(tab){
      var label=(tab.getAttribute('aria-label')||'')+' '+(tab.getAttribute('title')||'')+' '+(tab.getAttribute('tab-identifier')||'')+' '+(tab.textContent||'');
      var link=tab.getAttribute('href')||'';
      var child=tab.querySelector&&tab.querySelector('a[href*="/shorts"],[aria-label*="shorts" i],[tab-identifier*="shorts" i]');
      var shorts=/\bshorts\b/i.test(label)||/شورتس|فيديوهات قصيرة|الفيديوهات القصيرة/.test(label)||/\/shorts(?:[/?#]|$)/.test(link)||!!child;
      if(enabled&&shorts)tab.setAttribute('data-yl-shorts-tab','1');else tab.removeAttribute('data-yl-shorts-tab');
    });
  }
  var navObserver=null, observedNav=null;
  function watchShortsNav(){
    if(typeof MutationObserver==='undefined')return;
    var nav=document.querySelector('ytm-pivot-bar-renderer,ytm-bottom-navigation-renderer');
    if(nav===observedNav)return;
    if(navObserver)navObserver.disconnect();observedNav=nav;
    if(nav){navObserver=new MutationObserver(function(){markShortsTabs(!!(window.__ylOptions||{}).shorts);});navObserver.observe(nav,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:['href','aria-label','tab-identifier']});}
  }
  window.__ylApply = function () {
    var options = window.__ylOptions || {};
    var home = location.pathname === "/" || location.pathname === "/feed/explore";
    var key = [!!options.shorts,!!options.home,!!options.recommendations,!!options.comments,home].join(",");
    if (key !== cssKey) {
    cssKey = key;
    var rules = [];
    rules.push('ytm-app-banner', 'ytm-open-app-button', 'ytm-companion-ad-renderer', 'ytm-promoted-sparkles-web-renderer', 'ytm-display-ad-renderer', 'ytm-ad-slot-renderer', 'ytm-statement-banner-renderer', 'ytm-mealbar-promo-renderer', '.ytm-app-promo', '[class*="open-app-banner"]', '[class*="app-promo"]', 'a[href*="intent://"]');
    if (options.shorts) rules.push(
      'ytm-reel-shelf-renderer', 'ytm-shorts-lockup-view-model',
      'ytm-shorts-lockup-view-model-v2', 'ytm-pivot-bar-item-renderer[tab-identifier*="shorts" i]',
      'ytm-pivot-bar-item-renderer:has(a[href*="/shorts"])', 'ytm-pivot-bar-item-renderer:has([aria-label*="shorts" i])',
      'ytm-pivot-bar-item-renderer[aria-label*="shorts" i]', 'ytm-pivot-bar-item-renderer[id*="shorts" i]',
      'ytm-pivot-bar-item-renderer:has([tab-identifier*="shorts" i])',
      'ytm-pivot-bar-renderer [role="tab"][aria-label*="shorts" i]', 'ytm-pivot-bar-renderer [role="tab"]:has(a[href*="/shorts"])',
      'ytm-pivot-bar-renderer a[href="/shorts"]', 'ytm-pivot-bar-renderer a[href^="/shorts?"]', '[data-yl-shorts-tab]',
      'a[href^="/shorts/"]', 'a[href*="youtube.com/shorts/"]',
      'ytm-rich-item-renderer:has(a[href^="/shorts/"])'
    );
    if (options.home && home) rules.push(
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
    var css = rules.map(function(x){return x+'{display:none!important}';}).join('\n');
    if(style.textContent!==css)style.textContent=css;
    }
    markShortsTabs(!!options.shorts);watchShortsNav();
    var v = window.__ylVideo?window.__ylVideo():document.querySelector('video');
    if (v && window.__ylSpeed && Math.abs(v.playbackRate - window.__ylSpeed) > .01) v.playbackRate = window.__ylSpeed;
    if (options.shorts && location.pathname.indexOf('/shorts/') === 0 && lastPath !== location.pathname) {
      lastPath = location.pathname;
      location.replace('/');
    }
    if (!v) return false;
    // Best-effort ad UI skipping: YouTube can change its player implementation.
    var skip = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[aria-label="Skip Ads"], button[aria-label="Skip ad"]');
    if (skip && (skip!==lastSkip || Date.now()-lastSkipAt>2500)){lastSkip=skip;lastSkipAt=Date.now();skip.click();}
    if(!skip)lastSkip=null;
    var adPlayer = document.querySelector('.html5-video-player.ad-showing, .html5-video-player.ad-interrupting');
    if (!document.documentElement.classList?.contains('yl-pip') && adPlayer && adPlayer.querySelector('.ytp-ad-preview-container, .ytp-ad-text, .ytp-ad-player-overlay, .ytp-ad-skip-button-container')) {
      var adVideo = adPlayer.querySelector('video');
      if (adVideo && Number.isFinite(adVideo.duration) && adVideo.duration > 0 && adVideo.duration <= 120 && adVideo.currentTime < adVideo.duration - 0.2) {
        var src=adVideo.currentSrc||'';
        if(lastAd!==adVideo||lastAdSrc!==src||Date.now()-lastAdAt>5000){lastAd=adVideo;lastAdSrc=src;lastAdAt=Date.now();try{adVideo.currentTime=adVideo.duration;}catch(e){}}
      }
    } else {lastAd=null;lastAdSrc='';}
    if (options.autoplay && !document.documentElement.classList?.contains('yl-pip')) {
      var autoplay = document.querySelector('[aria-label="Autoplay is on"]');
      if (autoplay) autoplay.click();
    }
    return true;
  };
  document.addEventListener('yt-navigate-finish', window.__ylApply);
  // Do not run ad skipping synchronously on play/ratechange events.
  function tick(){
    var active=window.__ylApply();
    setTimeout(tick,active?1200:4000);
  }
  tick();
})();