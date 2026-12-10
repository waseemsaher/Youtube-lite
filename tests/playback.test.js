const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const dir='app/src/main/assets/';
const get=n=>fs.readFileSync(dir+n,'utf8');
for(const n of ['ads.js','focus.js','playback.js','browse.js']) new vm.Script(get(n));
const c=vm.createContext({});
vm.runInContext('window=globalThis;top=window;',c);
vm.runInContext(get('ads.js'),c);
assert.equal(vm.runInContext("JSON.parse('{\"videoDetails\":{},\"playabilityStatus\":{},\"adSlots\":[1],\"streamingData\":{}}').adSlots",c),undefined);
assert.equal(vm.runInContext("JSON.parse('{\"adSlots\":[1]}').adSlots.length",c),1);
const msgs=[];
const listeners={};
const video={paused:true,ended:false,addEventListener:(k,v)=>listeners[k]=v,removeEventListener:()=>{}};
const d={readyState:'complete',querySelector:()=>video,addEventListener:()=>{}};
const p=vm.createContext({document:d,Document:function(){},setInterval:()=>{},YLMedia:{postMessage:s=>msgs.push(s)},addEventListener:()=>{}});
vm.runInContext('window=globalThis;top=window;',p);
vm.runInContext(get('playback.js'),p);
assert.deepEqual(msgs,['paused']);
video.paused=false;listeners.play();assert.deepEqual(msgs,['paused','playing']);
video.paused=true;listeners.pause();assert.deepEqual(msgs,['paused','playing','paused']);
const src=fs.readFileSync('app/src/main/java/com/youtubelite/app/MainActivity.java','utf8');
assert.ok(!src.includes('reloadButton'));
assert.ok(src.includes('case 0: web.reload()'));
assert.ok(src.includes('setAutoEnterEnabled'));
// A pause during background transition should try to resume, but never a normal user pause.
const tasks=[];
let resumeCount=0;
video.play=()=>{resumeCount++;video.paused=false;listeners.play();return Promise.resolve();};
p.setTimeout=fn=>{tasks.push(fn);};
p.__ylBackground=true;
video.paused=false;listeners.play();
p.__ylSetNativeBackground(true);
video.paused=true;listeners.pause();
assert.equal(tasks.length,1);
tasks.shift()();
assert.equal(resumeCount,1);
p.__ylSetNativeBackground(false);
video.paused=true;listeners.pause();
assert.equal(tasks.length,0);
assert.ok(src.includes('onPictureInPictureRequested'));
assert.ok(!src.includes('Developer options'));
console.log('JavaScript syntax and playback state, scoped ad metadata and hidden reload tests passed.');

video.pause=()=>{video.paused=true;listeners.pause();};
video.paused=false;listeners.play();p.__ylSetNativeBackground(true);
p.__ylMediaCommand('pause',0);assert.equal(video.paused,true);assert.equal(tasks.length,0);
p.__ylMediaCommand('play',0);assert.equal(video.paused,false);
video.currentTime=20;video.duration=100;p.__ylMediaCommand('relative',-10);assert.equal(video.currentTime,10);
console.log('Native media command regression tests passed.');

assert.ok(src.includes('METADATA_KEY_ALBUM_ART'));assert.ok(src.includes('enterMiniPlayer'));assert.ok(src.includes('destroyBrowse'));console.log('Artwork and mini player integration checks passed.');

assert.ok(src.includes('detailsPending'));assert.ok(src.includes('artworkCache'));assert.ok(src.includes('savePosition(false)'));console.log('Performance integration checks passed.');

// A play event followed immediately by another pause must not refill the recovery budget.
p.__ylSetNativeBackground(false);p.__ylMediaCommand('play',0);p.__ylSetMiniMode(true);
let initialResume=resumeCount;
for(let i=0;i<3;i++){video.paused=true;listeners.pause();assert.equal(tasks.length,1);tasks.shift()();}
video.paused=true;listeners.pause();assert.equal(tasks.length,0);assert.equal(resumeCount-initialResume,3);assert.ok(msgs.includes('recovery-failed'));
p.__ylMediaCommand('pause',0);assert.equal(tasks.length,0);
p.__ylSetMiniMode(false);
assert.ok(src.includes('moveMini('));assert.ok(src.includes('browseOnlyScript'));assert.ok(src.includes('mediaRevision'));
const b=vm.createContext({document:{addEventListener(){},querySelectorAll(){return[]},readyState:'complete'},HTMLMediaElement:function(){}});
vm.runInContext('window=globalThis;top=window;HTMLMediaElement.prototype.play=function(){throw Error("unexpected native playback")}',b);
vm.runInContext(get('browse.js'),b);
assert.doesNotThrow(()=>vm.runInContext('new HTMLMediaElement().play()',b));
console.log('Compact recovery budget, explicit pause, floating controls and browse media isolation tests passed.');

// Page-issued pause and explicit user pause are distinct in compact modes.
const compactEvents={}, compactTasks=[];
function FakeMedia(){this.paused=false;this.ended=false;this.isConnected=true;}
FakeMedia.prototype.pause=function(){this.paused=true;if(compactEvents.pause)compactEvents.pause();};
FakeMedia.prototype.play=function(){this.paused=false;if(compactEvents.play)compactEvents.play();return Promise.resolve();};
FakeMedia.prototype.addEventListener=function(n,f){compactEvents[n]=f;};
FakeMedia.prototype.removeEventListener=function(){};
const mainVideo=new FakeMedia();
const cp=vm.createContext({document:{readyState:'complete',querySelector:()=>mainVideo,addEventListener(){}},Document:function(){},HTMLMediaElement:FakeMedia,setInterval(){},setTimeout(fn){compactTasks.push(fn);},addEventListener(){},YLMedia:{postMessage(){}}});
vm.runInContext('window=globalThis;top=window;__ylBackground=true;',cp);
vm.runInContext(get('playback.js'),cp);
cp.__ylSetPipMode(true);
for(let i=0;i<20;i++)mainVideo.pause();
assert.equal(mainVideo.paused,false);assert.equal(compactTasks.length,0);
cp.__ylMediaCommand('pause',0);assert.equal(mainVideo.paused,true);
cp.__ylMediaCommand('play',0);assert.equal(mainVideo.paused,false);
cp.__ylSetPipMode(false);mainVideo.pause();assert.equal(mainVideo.paused,true);
cp.__ylMediaCommand('play',0);cp.__ylSetMiniMode(true);mainVideo.pause();assert.equal(mainVideo.paused,false);
cp.__ylSetMiniMode(false);mainVideo.pause();assert.equal(mainVideo.paused,true);
assert.ok(src.includes('fitCompactWeb'));assert.ok(src.includes('normalWebWidth'));
console.log('Compact page-pause isolation and normal playback controls passed.');
