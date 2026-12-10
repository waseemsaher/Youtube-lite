(function(){
  if(window.top!==window||window.__ylBrowseOnly)return;
  window.__ylBrowseOnly=true;
  // The browsing view must never compete for media focus with the retained player.
  if(window.HTMLMediaElement){
    var proto=HTMLMediaElement.prototype;
    proto.play=function(){return Promise.resolve();};
  }
  document.addEventListener('play',function(e){
    var v=e.target;if(v&&typeof v.pause==='function'){v.muted=true;v.pause();}
  },true);
  function silence(){
    document.querySelectorAll('video,audio').forEach(function(v){
      if(!v.paused){v.muted=true;v.pause();}
      if(v.autoplay)v.autoplay=false;
    });
  }
  document.addEventListener('DOMContentLoaded',silence);
  document.addEventListener('yt-navigate-finish',silence);
  if(document.readyState!=='loading')silence();
})();