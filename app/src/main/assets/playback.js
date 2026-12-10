(function(){
  if (window.top !== window || window.__ylMediaInstalled) return;
  window.__ylMediaInstalled = true;
  var last = null, bound = null, nativeBackground = false, wanted = false;
  var attempts = 0, pending = false, lastInteraction = -100000;
  var hiddenGetter = Object.getOwnPropertyDescriptor(Document.prototype,'hidden');
  var visibilityGetter = Object.getOwnPropertyDescriptor(Document.prototype,'visibilityState');
  function actuallyHidden(){return !!(hiddenGetter && hiddenGetter.get && hiddenGetter.get.call(document));}
  function send(value){try{if(window.YLMedia)window.YLMedia.postMessage(value);}catch(e){}}
  function eligible(){return !!window.__ylBackground && (nativeBackground || actuallyHidden());}
  function state(event) {
    var v=document.querySelector('video');
    var next=!v?'empty':(v.paused||v.ended?'paused':'playing');
    if(next==='playing'){wanted=true;attempts=0;}
    if(next==='empty' || (v&&v.ended)){wanted=false;}
    if(next==='paused' && (!eligible() || Date.now()-lastInteraction<800 || (v&&v.ended))){
      wanted=false;
      if(eligible() && event && event.type==='pause')send('user-paused');
    }
    if(next!==last){last=next;send(next);}
    if(next==='paused'&&wanted&&eligible()&&!pending&&attempts<3){
      pending=true;attempts++;
      setTimeout(function(){
        pending=false;
        if(!wanted||!eligible()||!v||!v.paused||v.ended)return;
        try{
          Promise.resolve(v.play()).catch(function(){if(attempts>=3){wanted=false;send('recovery-failed');}});
        }catch(e){if(attempts>=3){wanted=false;send('recovery-failed');}}
      },250);
    } else if(next==='paused'&&wanted&&eligible()&&!pending&&attempts>=3){
      wanted=false;send('recovery-failed');
    }
  }
  function bind(){
    var v=document.querySelector('video');
    if(v!==bound){
      if(bound)['play','playing','pause','ended','emptied'].forEach(function(e){bound.removeEventListener(e,state);});
      if(bound)wanted=false;
      bound=v;
      if(v)['play','playing','pause','ended','emptied'].forEach(function(e){v.addEventListener(e,state);});
    }
    state();
  }
  window.__ylMediaCommand=function(command,value){
    var v=document.querySelector('video');if(!v)return;
    if(command==='pause'){wanted=false;attempts=0;v.pause();send('user-paused');}
    else if(command==='play'){wanted=true;attempts=0;Promise.resolve(v.play()).catch(function(){wanted=false;send('recovery-failed');});}
    else if(command==='seek'||command==='relative'){
      var pos=command==='relative'?v.currentTime+value:value;
      v.currentTime=Math.max(0,Math.min(Number.isFinite(v.duration)?v.duration:Infinity,pos));
    }
  };
  window.__ylSetNativeBackground=function(enabled){nativeBackground=enabled; if(!enabled){attempts=0;} if(enabled&&bound&&!bound.paused)wanted=true;};
  try{
    if(hiddenGetter&&hiddenGetter.get)Object.defineProperty(document,'hidden',{configurable:true,get:function(){return window.__ylBackground&&wanted?false:hiddenGetter.get.call(document);}});
    if(visibilityGetter&&visibilityGetter.get)Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return window.__ylBackground&&wanted?'visible':visibilityGetter.get.call(document);}});
  }catch(e){}
  window.addEventListener('visibilitychange',function(e){if(window.__ylBackground&&wanted)e.stopImmediatePropagation();},true);
  document.addEventListener('pointerdown',function(){lastInteraction=Date.now();},true);
  document.addEventListener('keydown',function(){lastInteraction=Date.now();},true);
  document.addEventListener('yt-navigate-finish',bind);
  document.addEventListener('DOMContentLoaded',bind);
  setInterval(bind,1200);
  if(document.readyState!=='loading')bind();
})();