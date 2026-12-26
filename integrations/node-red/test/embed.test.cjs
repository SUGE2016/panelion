const {test}=require('node:test');
const assert=require('node:assert/strict');
const vm=require('node:vm');
const fs=require('node:fs');
const middleware=require('../embed-settings.js');

test('frame ancestry requires explicit origins and preserves other CSP policies',()=>{
  for(const origins of [['*'],['null'],['https://creator.example/path'],['http://external.example'],['https://user:pass@example.com']])assert.throws(()=>middleware(origins));
  let headers={'Content-Security-Policy':"script-src 'self'"};
  middleware(['https://creator.example'])({}, {getHeader:k=>headers[k],setHeader:(k,v)=>headers[k]=v},()=>{});
  assert.deepEqual(headers['Content-Security-Policy'],["script-src 'self'","frame-ancestors https://creator.example"]);
});

test('editor bridge rejects forged source, origin, nonce, extra keys and mutation commands',async()=>{
  const handlers={},sent=[],parent={postMessage:(message,origin)=>sent.push({message,origin})};
  let banner,allowed=true,tick;
  const window={parent,addEventListener:(name,fn)=>handlers[name]=fn};
  vm.runInNewContext(fs.readFileSync(require.resolve('../editor-bridge.js'),'utf8'),{
    window,document:{getElementById:()=>banner,createElement:()=>({setAttribute(){},style:{}}),body:{appendChild:b=>banner=b}},
    $:{ajax:async()=>{if(!allowed)throw Error('revoked');return {origins:['https://creator.example']};}},
    setInterval:fn=>{tick=fn;},clearInterval(){}
  });
  await new Promise(resolve=>setImmediate(resolve));
  const nonce='a'.repeat(32),hello={type:'panelion:hello',version:1,nonce};
  const event={source:parent,origin:'https://creator.example',data:hello};
  handlers.message({...event,source:{}}); handlers.message({...event,origin:'https://evil.example'});
  handlers.message({...event,data:{...hello,token:'secret'}});assert.equal(sent.length,0);
  handlers.message(event);assert.equal(sent[0].message.type,'panelion:ready');
  const context={type:'panelion:context',version:1,nonce,appId:'app-1',pageId:'page-1'};
  handlers.message({...event,data:{...context,nonce:'b'.repeat(32)}});assert.equal(banner,undefined);
  handlers.message({...event,data:{...context,type:'deploy'}});assert.equal(banner,undefined);
  handlers.message({...event,data:context});assert.match(banner.textContent,/app-1/);
  allowed=false;await tick();assert.equal(sent.at(-1).message.type,'panelion:unauthorized');
  handlers.message(event);assert.equal(sent.length,2);
});
