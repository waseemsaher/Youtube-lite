(function(){
  if(window.top!==window || window.__ylAdsInstalled) return;
  window.__ylAdsInstalled=true;
  function strip(obj){
    if(!obj || typeof obj!=='object') return obj;
    if(obj.videoDetails && obj.playabilityStatus){
      ['adPlacements','playerAds','adSlots'].forEach(function(key){
        if(Object.prototype.hasOwnProperty.call(obj,key)) delete obj[key];
      });
    }
    if(obj.playerResponse && typeof obj.playerResponse==='object') strip(obj.playerResponse);
    return obj;
  }
  var parse=JSON.parse;
  JSON.parse=function(){return strip(parse.apply(this,arguments));};
  try {
    var current=window.ytInitialPlayerResponse;
    Object.defineProperty(window,'ytInitialPlayerResponse',{
      configurable:true,enumerable:true,
      get:function(){return current;},
      set:function(value){current=strip(value);}
    });
    current=strip(current);
  } catch(e){}
  if(window.Response && Response.prototype.json){
    var original=Response.prototype.json;
    Response.prototype.json=function(){
      var p=original.apply(this,arguments);
      return p.then(strip);
    };
  }
})();