(function(){
  if (window.top !== window || window.__ylMediaInstalled) return;
  window.__ylMediaInstalled = true;
  var last = null, bound = null, nativeBackground = false, wanted = false;
  var attempts = 0, pending = false, lastInteraction = -100000;
  var miniMode=false, pipMode=false, stableSince=0, recoveryEpoch=0, exhausted=false;
  var mediaProto=window.HTMLMediaElement&&HTMLMediaElement.prototype;
  var nativePause=mediaProto&&mediaProto.pause;
  function compact(){return miniMode||pipMode;}
  function selectedVideo(){if(compact()&&bound&&bound.isConnected!==false)return bound;return document.querySelector("video.html5-main-video")||document.querySelector("video");}
  window.__ylVideo=selectedVideo;
  // Preserve the retained player against responsive/focus-driven page pauses.
  // Native Play/Pause controls explicitly call the original method.
  if(nativePause)mediaProto.pause=function(){
    if(compact()&&wanted&&!this.ended&&this===selectedVideo()&&!this.paused)return;
    return nativePause.apply(this,arguments);
  };
  var hiddenGetter = Object.getOwnPropertyDescriptor(Document.prototype,'hidden');
  var visibilityGetter = Object.getOwnPropertyDescriptor(Document.prototype,'visibilityState');
  function actuallyHidden(){return !!(hiddenGetter && hiddenGetter.get && hiddenGetter.get.call(document));}
  function send(value){try{if(window.YLMedia)window.YLMedia.postMessage(value);}catch(e){}}
  function eligible(){return compact() || (!!window.__ylBackground && (nativeBackground || actuallyHidden()));}
  function resetRecovery(){attempts=0;stableSince=0;exhausted=false;recoveryEpoch++;pending=false;}
  function failRecovery(){wanted=false;exhausted=true;send("recovery-failed");}
  function state(event) {
    var v=selectedVideo();
    var next=!v?'empty':(v.paused||v.ended?'paused':'playing');
    if(next==='playing'){
      if(!stableSince)stableSince=Date.now();
      if(Date.now()-stableSince>=12000){attempts=0;exhausted=false;}
      if(!exhausted)wanted=true;
    }else stableSince=0;
    if(next==='empty' || (v&&v.ended)){wanted=false;resetRecovery();}
    if(next==='paused' && (!eligible() || (!compact()&&!nativeBackground&&Date.now()-lastInteraction<800) || (v&&v.ended))){
      wanted=false;
      if(eligible() && event && event.type==='pause')send('user-paused');
    }
    if(next!==last){last=next;send(next);}
    if(next==='paused'&&wanted&&eligible()&&!pending&&attempts<3){
      pending=true;attempts++;
      var epoch=recoveryEpoch;
      setTimeout(function(){
        if(epoch!==recoveryEpoch)return;
        pending=false;
        if(!wanted||!eligible()||!v||!v.paused||v.ended||v!==bound)return;
        try{Promise.resolve(v.play()).catch(function(){if(epoch===recoveryEpoch&&attempts>=3)failRecovery();});}
        catch(e){if(attempts>=3)failRecovery();}
      },[350,900,1800][attempts-1]);
    } else if(next==='paused'&&wanted&&eligible()&&!pending&&attempts>=3){
      failRecovery();
    }
  }
  function bind(){
    var v=selectedVideo();
    if(v!==bound){
      if(bound)['play','playing','pause','ended','emptied'].forEach(function(e){bound.removeEventListener(e,state);});
      if(bound){wanted=false;resetRecovery();}
      bound=v;
      if(v)['play','playing','pause','ended','emptied'].forEach(function(e){v.addEventListener(e,state);});
    }
    state();
  }
  window.__ylMediaCommand=function(command,value){
    var v=selectedVideo();if(!v)return;
    if(command==='pause'){wanted=false;resetRecovery();if(nativePause)nativePause.call(v);else v.pause();send('user-paused');}
    else if(command==='play'){resetRecovery();wanted=true;Promise.resolve(v.play()).catch(failRecovery);}
    else if(command==='seek'||command==='relative'){
      var pos=command==='relative'?v.currentTime+value:value;
      v.currentTime=Math.max(0,Math.min(Number.isFinite(v.duration)?v.duration:Infinity,pos));
    }
  };
  window.__ylSetNativeBackground=function(enabled){if(nativeBackground===enabled)return;nativeBackground=enabled;if(enabled&&bound&&!bound.paused){wanted=true;resetRecovery();}};
  window.__ylSetMiniMode=function(enabled){if(miniMode===enabled)return;miniMode=enabled;if(enabled&&bound&&!bound.paused){wanted=true;resetRecovery();}};
  window.__ylSetPipMode=function(enabled){if(pipMode===enabled)return;pipMode=enabled;if(enabled&&bound&&!bound.paused){wanted=true;resetRecovery();}};
  var realHasFocus=document.hasFocus;
  if(typeof realHasFocus==='function')document.hasFocus=function(){return compact()&&wanted?true:realHasFocus.call(document);};
  window.addEventListener('blur',function(e){if((compact()||nativeBackground)&&wanted)e.stopImmediatePropagation();},true);
  try{
    if(hiddenGetter&&hiddenGetter.get)Object.defineProperty(document,'hidden',{configurable:true,get:function(){return (window.__ylBackground||compact())&&wanted?false:hiddenGetter.get.call(document);}});
    if(visibilityGetter&&visibilityGetter.get)Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return (window.__ylBackground||compact())&&wanted?'visible':visibilityGetter.get.call(document);}});
  }catch(e){}
  window.addEventListener('visibilitychange',function(e){if((window.__ylBackground||compact())&&wanted)e.stopImmediatePropagation();},true);
  document.addEventListener('pointerdown',function(){lastInteraction=Date.now();},true);
  document.addEventListener('keydown',function(){lastInteraction=Date.now();},true);
  document.addEventListener('yt-navigate-finish',bind);
  document.addEventListener('DOMContentLoaded',bind);
  setInterval(bind,1200);
  if(document.readyState!=='loading')bind();
})();