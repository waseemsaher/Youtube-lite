const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict'),{performance}=require('node:perf_hooks');
function run(path,playing){
 const script=fs.readFileSync(path,'utf8');let queries=0,cssWrites=0,intervals=[],timeouts=[],time=0,ticks=0;
 const v={playbackRate:1};
 const style={get textContent(){return this._text||''},set textContent(x){this._text=x;cssWrites++}};
 const document={createElement:()=>Object.create(style),head:{appendChild(){}},documentElement:{},addEventListener(){},querySelector(sel){queries++;return sel==='video'&&playing?v:null}};
 const c=vm.createContext({document,location:{pathname:playing?'/watch':'/'},setInterval(fn,delay){intervals.push({fn,delay,next:delay})},setTimeout(fn,delay){timeouts.push({fn,delay,next:time+delay})}});
 vm.runInContext('window=globalThis;__ylOptions={shorts:true,home:true,recommendations:true,comments:true,autoplay:true};__ylSpeed=1;',c);
 vm.runInContext(script,c);
 const start=performance.now();
 for(time=1;time<=60000;time++){
  for(const q of intervals){if(q.next===time){q.fn();q.next+=q.delay;ticks++;}}
  const due=timeouts.filter(q=>q.next===time);timeouts=timeouts.filter(q=>q.next!==time);
  for(const q of due){q.fn();ticks++;}
 }
 return {scenario:playing?'video':'idle',periodic_ticks:ticks,dom_queries:queries,css_writes:cssWrites,vm_elapsed_ms:+(performance.now()-start).toFixed(2)};
}
const base=process.argv[2],next=process.argv[3];const results=[];
for(const video of [false,true]){const a=run(base,video),b=run(next,video);results.push({before:a,after:b});assert.ok(b.dom_queries<=a.dom_queries);}
console.log(JSON.stringify(results,null,2));