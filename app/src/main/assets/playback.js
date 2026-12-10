(function(){
  if (window.top !== window || window.__ylMediaInstalled) return;
  window.__ylMediaInstalled = true;
  var last = null, bound = null, lastPlaying = false;
  function state() {
    var v = document.querySelector('video');
    var next = !v ? 'empty' : (v.paused || v.ended ? 'paused' : 'playing');
    if (next === last) return;
    last = next;
    lastPlaying = next === 'playing';
    try { if (window.YLMedia) window.YLMedia.postMessage(next); } catch(e) {}
  }
  function bind() {
    var v = document.querySelector('video');
    if (v !== bound) {
      if (bound) ['play','playing','pause','ended','emptied'].forEach(function(e){bound.removeEventListener(e,state);});
      bound = v;
      if (v) ['play','playing','pause','ended','emptied'].forEach(function(e){v.addEventListener(e,state);});
    }
    state();
  }
  var hiddenGetter = Object.getOwnPropertyDescriptor(Document.prototype,'hidden');
  var visibilityGetter = Object.getOwnPropertyDescriptor(Document.prototype,'visibilityState');
  try {
    if(hiddenGetter && hiddenGetter.get) Object.defineProperty(document,'hidden',{configurable:true,get:function(){return window.__ylBackground && lastPlaying ? false : hiddenGetter.get.call(document);}});
    if(visibilityGetter && visibilityGetter.get) Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return window.__ylBackground && lastPlaying ? 'visible' : visibilityGetter.get.call(document);}});
  } catch(e){}
  window.addEventListener('visibilitychange',function(e){
    if(window.__ylBackground && lastPlaying) e.stopImmediatePropagation();
  },true);
  document.addEventListener('yt-navigate-finish',bind);
  document.addEventListener('DOMContentLoaded',bind);
  setInterval(bind,1200);
  if(document.readyState!=='loading') bind();
})();