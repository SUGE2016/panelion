const { test } = require('node:test');
const assert = require('node:assert/strict');
const { EventEmitter } = require('node:events');
const register = require('../panelion.js');

function fixture(eventOverrides = {}) {
  const types = new Map(), nodes = new Map(), sent = [];
  let endpoint, manifest, probe;
  const configs = new Map();
  const admin = new Map();
  const RED = {
    auth: {needsPermission(name) { assert.ok(["flows.write","flows.read"].includes(name)); return (_req,_res,next)=>next(); }},
    httpAdmin: {post(path,guard,handler) {admin.set("POST "+path,handler);}, get(path,guard,handler) {admin.set("GET "+path,handler);}},
    nodes: {
      registerType(name, fn, options) { types.set(name, { fn, options }); },
      getNode(id) { return nodes.get(id); },
      eachNode(fn) { configs.forEach(fn); },
      createNode(node, config) {
        Object.assign(node, { id: config.id, z: config.z, credentials: config.credentials || {} });
        const emitter = new EventEmitter();
        node.on = emitter.on.bind(emitter); node.emit = emitter.emit.bind(emitter);
        node.status = () => {}; node.error = () => {};
        node.send = msg => sent.push(msg);
      },
    },
    httpNode: { get(path, handler) { if (path.endsWith("/status")) probe=handler; else manifest=handler; }, post(path, handler) { assert.equal(path, '/panelion/execute'); endpoint = handler; } },
  };
  register(RED);
  function create(type, config) {
    configs.set(config.id, {...config,type});
    const node = new (types.get(type).fn)(config);
    nodes.set(config.id, node); return node;
  }
  create('panelion-connection', { id: 'conn', baseUrl: 'http://localhost:8010/flexible-kanban', credentials: { ingress: 'ingress-secret', token: 'service-token' } });
  create('panelion-event', { id: 'event', z: 'flow-a', connection: 'conn', ...eventOverrides });
  function start(overrides = {}, authorization = 'Bearer ingress-secret') {
    let status, response;
    const body = { contractVersion: '2', executionId: 'exec-a', requestId: 'request-a', handler: 'flow-a', data: { quantity: 7 }, callbackKey: 'a'.repeat(43), outputs: ['calculated'], deadline: new Date(Date.now() + 60000).toISOString(), ...overrides };
    endpoint({ body, get: () => authorization }, { status(value) { status = value; return this; }, json(value) { response = value; return this; } });
    return { status, response };
  }
  return { create, start, sent, types, endpoint, admin, manifest, probe, configs, RED };
}

test('authenticates ingress, restricts flows and keeps callback secrets off msg', () => {
  const f = fixture();
  assert.equal(f.start({}, 'Bearer wrong').status, 401);
  assert.equal(f.start({ handler: 'unknown' }).status, 404);
  assert.equal(f.start({ deadline: 'invalid' }).status, 400);
  assert.equal(f.start().status, 202);
  assert.equal(f.start().status, 202);
  assert.equal(f.sent.length, 1);
  assert.deepEqual(f.sent[0].payload, { quantity: 7 });
  assert.equal(JSON.stringify(f.sent).includes('a'.repeat(43)), false);
  assert.equal(f.types.get('panelion-connection').options.credentials.token.type, 'password');
});

test('reply uses the bound execution and service identity; rejects wrong flow and output', async () => {
  const f = fixture(); f.start();
  const wrong = f.create('panelion-reply', { id: 'wrong', z: 'other-flow', output: 'calculated' });
  const undeclared = f.create('panelion-reply', { id: 'out', z: 'flow-a', output: 'secret' });
  const reply = f.create('panelion-reply', { id: 'reply', z: 'flow-a', output: 'calculated' });
  function run(node) { return new Promise(resolve => node.emit('input', { payload: { value: 14 }, _panelion: { executionId: 'exec-a' } }, null, resolve)); }
  assert.match((await run(wrong)).message, /unavailable/);
  assert.match((await run(undeclared)).message, /authorized/);
  const previous = global.fetch;
  let captured;
  global.fetch = async (url, options) => { captured = { url, options }; return new Response('{}', { status: 200 }); };
  try {
    assert.equal(await run(reply), undefined);
    assert.match(captured.url, /executions\/exec-a\/results$/);
    assert.equal(captured.options.headers.Authorization, 'Bearer service-token');
    assert.equal(captured.options.headers['X-Panelion-Execution-Key'], 'a'.repeat(43));
    const body = JSON.parse(captured.options.body);
    assert.equal(body.output, 'calculated');
    assert.equal(body.kind, 'COMPLETED');
    assert.equal(body.appId, undefined);
    assert.match((await run(reply)).message, /unavailable/);
  } finally { global.fetch = previous; }
});


test('parses raw HTTP JSON with size and content-type limits', async () => {
  const { Readable } = require('node:stream');
  const f = fixture();
  async function request(text, type = 'application/json') {
    const req = Readable.from([Buffer.from(text)]);
    req.get = name => name === 'Content-Type' ? type : 'Bearer ingress-secret';
    let code;
    await f.endpoint(req, {status(value) { code = value; return this; }, json() { return this; }});
    return code;
  }
  assert.equal(await request('{}', 'text/plain'), 415);
  assert.equal(await request('{broken'), 400);
  assert.equal(await request('x'.repeat(131073)), 413);
  assert.equal(await request(JSON.stringify({contractVersion: '2', executionId: 'raw', requestId: 'raw', handler: 'flow-a', data: {quantity: 7}, callbackKey: 'a'.repeat(43), outputs: ['calculated'], deadline: new Date(Date.now()+60000).toISOString()})), 202);
  assert.deepEqual(f.sent[0].payload, {quantity: 7});
});


test('selected published binding rejects another App, Page, binding or version', () => {
  const f=fixture({sourceRestricted:true,sourceApp:'app-a',sourcePage:'page-a',sourceBinding:'binding-a',sourceRevision:'1'});
  const source={appId:'app-a',pageId:'page-a',bindingId:'binding-a',revision:'1'};
  assert.equal(f.start().status,409);
  for(const key of Object.keys(source)) assert.equal(f.start({source:{...source,[key]:'other'}}).status,409);
  assert.equal(f.sent.length,0);
  assert.equal(f.start({source}).status,202);
  assert.equal(f.sent.length,1);
});

test('editor discovery requires a personal token and never falls back to connection credentials', async () => {
  const f=fixture(), old=global.fetch;let captured, calls=0;
  const get=f.admin.get('GET /panelion/editor/targets');
  async function call(token,query={connection:'conn'}) {
    let code=200,value;const headers={};
    await get({query,get:()=>token},{set(k,v){headers[k]=v;return this;},status(c){code=c;return this;},json(v){value=v;return this;}});
    assert.equal(headers['Cache-Control'],'no-store');return {code,value};
  }
  global.fetch=async (url,options)=>{calls++;captured={url,options};return new Response(JSON.stringify({items:[{id:'app-a'}],nextCursor:''}));};
  try {
    assert.equal((await call(null)).code,401);assert.equal(calls,0);
    assert.equal((await call('editor-token',{connection:'unknown'})).code,404);assert.equal(calls,0);
    assert.equal((await call('editor-token',{connection:'conn',appId:['a','b']})).code,400);
    assert.equal((await call('editor-token',{connection:'conn',appId:'app-a',revision:'1',ignored:'secret'})).code,200);
    assert.equal(captured.options.headers.Authorization,'Bearer editor-token');
    assert.equal(captured.options.redirect,'error');assert.equal(captured.url.includes('ignored'),false);
    global.fetch=async()=>new Response('{}',{status:403});assert.equal((await call('revoked')).code,403);
  } finally {global.fetch=old;}
});

test('editor login returns only the restricted target token and keeps it out of node config', async () => {
  const f=fixture(), old=global.fetch;let captured,value;
  global.fetch=async (url,options)=>{captured={url,options};return new Response(JSON.stringify({code:0,result:{token:'restricted',purpose:'workflow.targets',access_token:'never-return'}}));};
  try {
    await f.admin.get('POST /panelion/editor/login')({body:{connection:'conn',username:'editor',password:'local-test'},query:{}},
      {set(){return this;},status(){return this;},json(v){value=v;return this;}});
    assert.deepEqual(value,{token:'restricted',username:'editor'});
    assert.equal(captured.options.redirect,'error');assert.equal(captured.options.headers.Authorization,undefined);
    assert.equal(JSON.parse(captured.options.body).username,'editor');assert.equal(f.sent.length,0);
    assert.equal(JSON.parse(captured.options.body).purpose,'workflow.targets');
    global.fetch=async()=>new Response(JSON.stringify({code:0,result:{access_token:'legacy'}}));
    let code;
    await f.admin.get('POST /panelion/editor/login')({body:{connection:'conn',username:'editor',password:'local-test'},query:{}},
      {set(){return this;},status(c){code=c;return this;},json(v){value=v;return this;}});
    assert.equal(code,401);assert.equal(value.token,undefined);
  } finally {global.fetch=old;}
});

test('editor scripts parse and credentials are absent from exported property defaults', () => {
  const fs=require('node:fs'), vm=require('node:vm');
  const html=fs.readFileSync(require('node:path').join(__dirname,'../panelion.html'),'utf8');
  const definitions=new Map();
  const window={}; window.parent=window;
  const context=vm.createContext({RED:{nodes:{registerType:(name,definition)=>definitions.set(name,definition)}},window,crypto:global.crypto});
  for(const match of html.matchAll(/<script type="text\/javascript">([\s\S]*?)<\/script>/g)) {
    new vm.Script(match[1]).runInContext(context);
  }
  const event = definitions.get('panelion-event');
  const first = {}, second = {}, imported = {x:100, handlerId:''};
  for (const node of [first, second, imported]) event.onadd.call(node);
  assert.ok(first.handlerId && event.defaults.handlerId.validate(first.handlerId));
  assert.notEqual(first.handlerId, second.handlerId);
  assert.equal(imported.handlerId, '');
  for(const definition of definitions.values()) {
    for(const key of Object.keys(definition.defaults||{})) assert.equal(/password|token|ingress/i.test(key),false);
  }
});

test('deployment digest detects code, wiring, config and subflow drift but ignores layout and selected snapshot', () => {
  const digest = require('../deployment.js');
  const f=fixture();
  const first=digest(f.RED);
  f.configs.get('event').handlerId='';
  f.configs.get('event').x=500;
  f.configs.get('event').sourceRevision='2';
  f.configs.get('conn').credentials.token='rotated';
  assert.equal(digest(f.RED),first);
  f.configs.set('fn',{id:'fn',type:'function',z:'flow-a',func:'return msg;',wires:[['reply']]});
  const code=digest(f.RED); assert.notEqual(code,first);
  f.configs.get('fn').func='msg.payload=2;return msg;'; assert.notEqual(digest(f.RED),code);
  const changed=digest(f.RED); f.configs.get('fn').wires=[]; assert.notEqual(digest(f.RED),changed);
  const wired=digest(f.RED); f.configs.get('conn').baseUrl='https://example.com'; assert.notEqual(digest(f.RED),wired);
  const configured=digest(f.RED); f.configs.set('sub',{id:'sub',type:'subflow',env:[{name:'X',value:'2'}]}); assert.notEqual(digest(f.RED),configured);
});

test('authenticated manifest and execution drift guard reject changes before emitting any message', () => {
  const f=fixture(); let status, value;
  const res={status(n){status=n;return this;},set(){return this;},json(v){value=v;return this;}};
  f.manifest({query:{handler:'flow-a'},get:()=> 'wrong'},res); assert.equal(status,401);
  f.manifest({query:{handler:'flow-a'},get:()=> 'Bearer ingress-secret'},res);
  assert.match(value.revision,/^sha256:[0-9a-f]{64}$/);
  const revision=value.revision;
  assert.equal(f.start({workflowRevision:revision}).status,202);
  f.configs.set('fn',{id:'fn',type:'function',z:'flow-a',func:'return msg;'});
  assert.equal(f.start({executionId:'exec-b',workflowRevision:revision}).status,409);
  assert.equal(f.sent.length,1);
  assert.equal(f.start({executionId:'exec-c',workflowRevision:require('../deployment.js')(f.RED)}).status,202);
});

const firstId = '11111111-1111-4111-8111-111111111111';
const secondId = '22222222-2222-4222-8222-222222222222';

test('events on one tab dispatch independently, including a legacy entry', () => {
  const f = fixture();
  const seen = [];
  function add(id, handlerId) {
    const node = f.create('panelion-event', { id, handlerId, z: 'flow-a', connection: 'conn' });
    node.send = msg => seen.push([id, msg._panelion.executionId]);
    return node;
  }
  const first = add('one', firstId);
  add('two', secondId);
  assert.equal(f.start().status, 202);
  assert.equal(f.start({ handler: firstId, executionId: 'one' }).status, 202);
  assert.equal(f.start({ handler: secondId, executionId: 'one' }).status, 409);
  first.emit('close');
  assert.equal(f.start({ handler: firstId }).status, 404);
  assert.equal(f.start({ handler: secondId, executionId: 'two' }).status, 202);
  assert.equal(f.start().status, 202);
  assert.equal(f.sent.length, 1);
  assert.deepEqual(seen, [['one', 'one'], ['two', 'two']]);
});

test('explicit events reject duplicate UUIDs and never fall back to the tab', () => {
  const f = fixture({handlerId:firstId});
  assert.equal(f.start().status, 404);
  const other = f.create('panelion-event', {id:'duplicate', handlerId:firstId, z:'other', connection:'conn'});
  assert.equal(f.start({handler:firstId}).status, 404);
  assert.equal(f.sent.length, 0);
  other.emit('close');
  let manifest;
  f.manifest({query:{handler:firstId},get:()=> 'Bearer ingress-secret'},
    {set(){return this;},json(v){manifest=v;}});
  assert.equal(manifest.handler, firstId);
  assert.equal(f.start({handler:firstId,workflowRevision:manifest.revision}).status, 202);
});

test('closing a sibling leaves the correct reply context on the same tab', async () => {
  const f = fixture({handlerId:firstId});
  const sibling = f.create('panelion-event', {id:'two', handlerId:secondId, z:'flow-a', connection:'conn'});
  f.start({handler:firstId});
  f.start({handler:secondId,executionId:'exec-b'});
  sibling.emit('close');
  const reply = f.create('panelion-reply', {id:'reply', z:'flow-a', output:'calculated'});
  const run = msg => new Promise(resolve => reply.emit('input', msg, null, resolve));
  const previous = global.fetch;
  global.fetch = async () => new Response('{}');
  try {
    assert.match((await run(f.sent[1])).message, /unavailable/);
    const crossed = { ...f.sent[1]._panelion, executionId:'exec-a' };
    assert.match((await run({...f.sent[0], _panelion:crossed})).message, /unavailable/);
    assert.equal(await run(f.sent[0]), undefined);
  } finally { global.fetch = previous; }
});

test("startup proof is scoped to the original entry and contains no callback key or payload", () => {
  const f = fixture();
  assert.equal(f.start({requestId:{}}).status,400);
  f.start();
  assert.equal(f.start({requestId:"other"}).status,409);
  function check(executionId, auth) {
    let code = 200, data;
    const res = { set() {}, status(n) { code = n; return this; }, json(value) { data = value; } };
    f.probe({query:{handler:"flow-a",executionId},get:()=>auth},res);
    return {code,data};
  }
  assert.equal(check("exec-a","wrong").code,401);
  assert.equal(check("other","Bearer ingress-secret").code,404);
  assert.deepEqual(check("exec-a","Bearer ingress-secret").data,
    {accepted:true, handler:"flow-a", executionId:"exec-a", requestId:"request-a"});
  assert.equal(f.sent.length,1);
});

test("a lost callback response retries the same result once and never restarts the flow", async () => {
  const f = fixture(), original = global.fetch, attempts = [];
  f.start();
  const reply = f.create("panelion-reply", {id:"reply",z:"flow-a",output:"calculated"});
  const run = () => new Promise(resolve => reply.emit("input",f.sent[0],null,resolve));
  global.fetch = async (_url, options) => {
    attempts.push(options.body);
    if (attempts.length === 1) throw new Error("response lost");
    return new Response("{}");
  };
  try {
    const pending = run();
    assert.match((await run()).message,/unavailable/);
    assert.equal(await pending,undefined);
    assert.equal(attempts.length,2);
    assert.equal(attempts[0],attempts[1]);
    assert.equal(f.sent.length,1);
  } finally { global.fetch = original; }
});

test("a rejected callback is not retried", async () => {
  const f = fixture(), original = global.fetch;
  let calls = 0;
  f.start();
  const reply = f.create("panelion-reply", {id:"reply",z:"flow-a",output:"calculated"});
  global.fetch = async () => { calls++; return new Response("{}", {status:409}); };
  try {
    const failure = await new Promise(resolve => reply.emit("input",f.sent[0],null,resolve));
    assert.match(failure.message,/409/);
    assert.equal(calls,1);
  } finally { global.fetch = original; }
});
