'use strict';
const {test}=require('node:test');const assert=require('node:assert/strict');const {createStore}=require('../lib/store');const {createApi,ORIGIN}=require('../lib/api');const coord=require('../lib/coordinates');const pres=require('../lib/presentation');
function fixture(){const disk={};let calls=[];const wx={getStorageSync:k=>disk[k],setStorageSync:(k,v)=>disk[k]=JSON.parse(JSON.stringify(v))};const api={request(op,body,c){return new Promise((resolve,reject)=>calls.push({op,body,c,resolve,reject}));}};const store=createStore({wx,api});return{store,calls,disk,wx,api};}
async function login(f,id='P1'){const p=f.store.login('13800000101','123456');f.calls.at(-1).resolve({token:'private-'+id,passenger:{id},orders:[]});await p;}
test('旧GET和旧401不覆盖新快照或新登录',async()=>{const f=fixture();await login(f);const a=f.store.refresh();const b=f.store.refresh();f.calls.at(-1).resolve({orders:[{id:'new'}]});await b;f.calls.at(-2).resolve({orders:[{id:'old'}]});await a;assert.equal(f.store.snapshot().data.orders[0].id,'new');const c=f.store.refresh();await login(f,'P2');f.calls.at(-2).reject(Object.assign(new Error('old401'),{status:401}));await assert.rejects(c);assert.equal(f.store.snapshot().authenticated,true);assert.equal(f.store.snapshot().data.passenger.id,'P2');});
test('不确定结果持久恢复同一id及payload，会话隔离',async()=>{const f=fixture();await login(f);const a=f.store.action('favorite.add',{address:'宜昌'});const first=f.calls.at(-1).body;f.calls.at(-1).reject(Object.assign(new Error('timeout'),{uncertain:true}));await assert.rejects(a);const restored=createStore({wx:f.wx,api:f.api});const retry=restored.retry(first.requestId);assert.deepEqual(f.calls.at(-1).body,first);f.calls.at(-1).resolve({orders:[]});await retry;assert.equal(restored.snapshot().pending.length,0);const out=f.store.logout();f.calls.at(-1).resolve({loggedOut:true});await out;assert.equal(f.store.snapshot().pending.length,0);});
test('ABA费用确认保持冻结版本并交由服务端拒绝',async()=>{const f=fixture();await login(f);let r=f.store.refresh();f.calls.at(-1).resolve({orders:[{id:'o',fare:1200,fareVersion:1,kind:'STANDARD'}]});await r;const confirmation=f.store.confirmPayment('o');r=f.store.refresh();f.calls.at(-1).resolve({orders:[{id:'o',fare:1200,fareVersion:3,kind:'STANDARD'}]});await r;const a=f.store.action('order.pay',confirmation);assert.equal(f.calls.at(-1).body.payload.fareVersion,1);f.calls.at(-1).reject(Object.assign(new Error('stale'),{status:409}));await assert.rejects(a);assert.equal(f.store.snapshot().pending.length,0);});
test('接口路径及域名限制且不将秘密放入URL或匿名Authorization',async()=>{let req;const api=createApi({request:r=>{req=r;r.success({statusCode:200,data:{code:0,data:{ok:true}}});}});await api.request('code',{mobile:'13800000101'},{baseUrl:ORIGIN,access:'user-access',token:'private'});assert.equal(req.header.Authorization,undefined);assert.ok(!req.url.includes('user-access'));await assert.rejects(api.request('https://evil.example',{},{}));await assert.rejects(api.request('state',{}, {baseUrl:'https://evil.example',access:'a',token:'p'}));});
test('宜昌坐标往返、境外不变、缺失拒绝',()=>{const w={latitude:30.69186,longitude:111.28645};const g=coord.wgs84ToGcj02(w.latitude,w.longitude);assert.ok(Math.abs(g.longitude-w.longitude)>.001);const back=coord.gcj02ToWgs84(g.latitude,g.longitude);assert.ok(Math.abs(back.latitude-w.latitude)<1e-7);assert.ok(Math.abs(back.longitude-w.longitude)<1e-7);assert.deepEqual(coord.wgs84ToGcj02(51.5,-.12),{latitude:51.5,longitude:-.12});for(const x of [0,NaN,undefined,Infinity])assert.throws(()=>coord.wgs84ToGcj02(x,111));});
test('整数分解析',()=>{assert.equal(pres.parseMoney('0.29'),29);assert.equal(pres.money(1001),'10.01');assert.throws(()=>pres.parseMoney('1.001'));assert.throws(()=>pres.money(1.5));});
test('跨会话旧操作成功响应不得覆盖新乘客',async()=>{const f=fixture();await login(f);const action=f.store.action('favorite.add',{address:'宜昌'});const old=f.calls.at(-1);await login(f,'P2');old.resolve({passenger:{id:'P1'},orders:[]});await assert.rejects(action);assert.equal(f.store.snapshot().data.passenger.id,'P2');assert.equal(f.store.snapshot().pending.length,0);});
test('新GET进行中收到旧401不得清除会话',async()=>{const f=fixture();await login(f);const a=f.store.refresh();const old=f.calls.at(-1);const b=f.store.refresh();old.reject(Object.assign(new Error('old'),{status:401}));await assert.rejects(a);assert.equal(f.store.snapshot().authenticated,true);f.calls.at(-1).resolve({orders:[]});await b;});

test('read-only refresh keeps controls available and an in-flight mutation keeps them locked', async () => {
  const f = fixture();
  await login(f);
  const refresh = f.store.refresh();
  const read = f.calls.at(-1);
  assert.equal(f.store.snapshot().refreshing, true);
  assert.equal(f.store.snapshot().busy, false);
  const action = f.store.action('order.remark', { id: 'test-order', remark: '体验' });
  const write = f.calls.at(-1);
  assert.equal(f.store.snapshot().busy, true);
  await assert.rejects(f.store.action('order.remark', { id: 'test-order', remark: '体验' }), /操作正在确认/);
  write.resolve({ orders: [{ id: 'test-order', remark: '体验' }] });
  await action;
  assert.equal(f.store.snapshot().busy, false);
  assert.equal(f.store.snapshot().refreshing, true);
  read.resolve({ orders: [{ id: 'test-order', remark: '旧数据' }] });
  await refresh;
  assert.equal(f.store.snapshot().refreshing, false);
  assert.equal(f.store.snapshot().data.orders[0].remark, '体验');
});
