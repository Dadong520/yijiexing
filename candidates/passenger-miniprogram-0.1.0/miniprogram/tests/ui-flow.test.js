'use strict';
const test=require('node:test');const assert=require('node:assert/strict');const vm=require('node:vm');const fs=require('node:fs');const path=require('node:path');
const root=path.resolve(__dirname,'..');
function load(name,{store={},wx={},picker={}}={}){let page;store.snapshot ||= () => ({authenticated:false,sessionEpoch:0});const shared={base:x=>Object.assign({onShow(){}},x),store,present:{money:n=>(n/100).toFixed(2),shortTime:v=>v||''},coords:{readPoint:require('../lib/coordinates').readPoint,gcj02ToWgs84:(latitude,longitude)=>({latitude,longitude}),wgs84ToGcj02:(latitude,longitude)=>({latitude,longitude}),point:(lat,lng)=>{if(!Number.isFinite(lat)||!Number.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180)throw Error('坐标无效');return {latitude:lat,longitude:lng};}},error:e=>errors.push(e.message),modal:async()=>true,decorate:o=>o};const errors=[];const globalData={};vm.runInNewContext(fs.readFileSync(path.join(root,'pages',name,'index.js'),'utf8'),{require:p=>p==='../shared'?shared:p==='../../lib/session'?require('../lib/session'):p==='../../lib/pickup-points'?require('../lib/pickup-points'):p==='../../lib/operations'?require('../lib/operations'):picker,Page:p=>page=p,wx,getApp:()=>({globalData}),console,String,Number,JSON,Date,encodeURIComponent,decodeURIComponent});page.data=Object.assign({},page.data);page.setData=function(x){Object.assign(this.data,x);};return{page,errors,globalData};}
test('payment freezes amount and rejects a changed quote after confirmation',async()=>{let count=0,paid=0;const {page,errors}=load('order-detail',{store:{confirmPayment:()=>({id:'NEG1',expectedFare:++count===1?1000:1100,fareVersion:1,quoteVersion:2,amount:1000}),refresh:async()=>{},action:async()=>paid++}});page.data.id='NEG1';await page.pay();assert.equal(paid,0);assert.match(errors[0],/变化/);});
test('payment preserves frozen id, amount and version in the submitted request',async()=>{let submitted;const frozen={id:'PORD1',expectedFare:2200,fareVersion:3};const {page}=load('order-detail',{store:{confirmPayment:()=>frozen,refresh:async()=>{},action:async(name,payload)=>{submitted={name,payload};}}});page.data.id='PORD1';await page.pay();assert.equal(submitted.name,'order.pay');assert.equal(submitted.payload.id,'PORD1');assert.equal(submitted.payload.expectedFare,2200);assert.equal(submitted.payload.fareVersion,3);assert.equal(submitted.payload.outcome,'SUCCESS');});
test('negotiation accepts pair URI and stops malformed code before claiming',async()=>{const {page,errors}=load('negotiation');let claims=0;page.act=async()=>{claims++;};page.data.authenticated=true;page.data.pairCode='yijiexing://negotiation?code=abcdefghijkl';await page.claim();assert.equal(claims,1);assert.equal(page.data.pairCode,'abcdefghijkl');page.data.pairCode='bad code';await page.claim();assert.equal(claims,1);assert.match(errors[0],/配对码/);});
test('home never asks for location before a user picks and preserves WGS84 points',()=>{let picks=0;const {page}=load('home',{picker:{pickLocation:()=>{picks++;}}});assert.equal(picks,0);page.data.waypoints=[];page.applyPoint('origin',{name:'已有地点',latitude:30.1,longitude:111.1,coordinateSystem:'WGS84'});assert.equal(page.data.origin.latitude,30.1);assert.equal(page.data.origin.longitude,111.1);});
test('every page script parses and WXML tags are balanced',()=>{const voids=new Set(['input','image','import','include']);for(const name of ['home','orders','order-detail','profile','login','places','settings','negotiation','coupons','safety']){new vm.Script(fs.readFileSync(path.join(root,'pages',name,'index.js'),'utf8'));const xml=fs.readFileSync(path.join(root,'pages',name,'index.wxml'),'utf8').replace(/\{\{[\s\S]*?\}\}/g,'EXPR');const stack=[];for(const match of xml.matchAll(/<\s*(\/)?([\w-]+)\b[^>]*?(\/?)>/g)){const [,close,tag,self]=match;if(close){assert.equal(stack.pop(),tag,name+' closing '+tag);}else if(!self&&!voids.has(tag))stack.push(tag);}assert.deepEqual(stack,[],name+' unclosed tags');}});

test('removing a waypoint redraws markers immediately',()=>{const {page}=load('home');page.data.origin={name:'上车',latitude:30.1,longitude:111.1};page.data.destination={name:'终点',latitude:30.3,longitude:111.3};page.data.waypoints=[{name:'途经',latitude:30.2,longitude:111.2}];page.drawMap();assert.equal(page.data.markers.length,3);page.removeWaypoint({currentTarget:{dataset:{index:'0'}}});assert.equal(page.data.markers.length,2);assert.equal(page.data.waypoints.length,0);});
test('bad plugin result is shown as an error without crashing onShow',()=>{for(const name of ['home','places','order-detail']){const {page,errors}=load(name,{picker:{consumePickedLocation(){throw Error('插件结果无效');}}});assert.doesNotThrow(()=>page.onShow());assert.deepEqual(errors,['插件结果无效']);}});
test('display decorators keep business enums but expose Chinese text and Beijing times',()=>{let shared;const presentation=require('../lib/presentation');vm.runInNewContext(fs.readFileSync(path.join(root,'pages/shared.js'),'utf8'),{require:p=>p.includes('presentation')?presentation:p.includes('operations')?require('../lib/operations'):{},module:{set exports(x){shared=x;}},wx:{},Object,Number,Date,JSON});const o=shared.decorate({id:'PORD_SAFE',stage:'WAIT_PAY',kind:'BID',fare:1000,paymentStatus:'UNPAID',fareSource:'DEMO_ESTIMATE',negotiationStatus:'DISPUTED',createdAt:'2026-10-24T01:30:00Z',events:[{type:'DRIVER_ACCEPT',at:'2026-10-24T01:30:00Z'}],complaints:[{status:'PENDING'}]});assert.equal(o.kind,'BID');assert.equal(o.kindText,'司机竞价');assert.equal(o.paymentStatusText,'尚未支付');assert.equal(o.fareSourceText,'独立体验估价');assert.equal(o.negotiationStatusText,'已提出价格异议');assert.equal(o.createdAtText,'10-24 09:30');assert.equal(o.events[0].typeText,'司机已接单');assert.equal(o.complaints[0].statusText,'等待处理');const state=shared.displayState({support:{capabilities:[{status:'__proto__'}]},invoices:[{status:'SIMULATED_ISSUED'}]});assert.equal(state.support.capabilities[0].statusText,'服务能力待确认');assert.equal(state.invoices[0].statusText,'模拟回执已生成');});


test('waiting reservations remain accessible while immediate booking is available',()=>{const {page}=load('home');const waiting={id:'RES1',kind:'RESERVED',stage:'RESERVED',scheduledAt:'2026-10-28T10:00:00+08:00'};page.syncState({orders:[waiting]});assert.equal(page.data.active,null);assert.equal(page.data.reservations[0].id,'RES1');const immediate={id:'NOW1',kind:'STANDARD',stage:'PICKUP'};page.syncState({orders:[waiting,immediate]});assert.equal(page.data.active.id,'NOW1');assert.equal(page.data.reservations.length,1);});
test('ordinary pending orders and unpaid completed trips still block a new call',()=>{const {page}=load('home');for(const stage of ['AVAILABLE','PREPAY','WAIT_PAY']){page.syncState({orders:[{id:'BLOCK',kind:'STANDARD',stage}]});assert.equal(page.data.active.id,'BLOCK');}});

test('a legacy no-destination flag cannot bypass the destination selection requirement',async()=>{const {page,errors}=load('home');page.data.authenticated=true;page.data.state={passenger:{city:'420500'}};page.data.origin={name:'起点',latitude:30.1,longitude:111.1};page.data.destination=null;page.data.destinationPending=true;let calls=0;page.act=async()=>{calls++;};await page.submit();assert.equal(calls,0);assert.match(errors[0],/请选择目的地/);});
test('new calls always submit a complete destination even if an obsolete flag is present',async()=>{const {page}=load('home');page.data.authenticated=true;page.data.state={passenger:{city:'420500'}};page.data.origin={name:'起点',latitude:30.1,longitude:111.1};page.data.destination={name:'终点',latitude:30.2,longitude:111.2};page.data.destinationPending=true;let submitted;page.act=async(action,payload)=>{submitted={action,payload};return null;};await page.submit();assert.equal(submitted.action,'order.create');assert.equal(submitted.payload.destination,'终点');assert.equal(submitted.payload.destinationLat,30.2);assert.equal(submitted.payload.destinationPending,undefined);});
test('a refreshed regional closure removes new kinds and refuses direct new-call handler',async()=>{
  const {page,errors}=load('home');page.data.authenticated=true;
  const state={passenger:{city:'420500'},operations:{passengerFeatures:{features:{instant:false,reservation:false,bidding:false,invoice:false}}},orders:[]};
  page.data.state=state;page.syncState(state);assert.equal(page.data.kind,'');assert.equal(page.data.availableKinds.length,0);
  page.data.kind='STANDARD';page.data.origin={name:'起点',latitude:30.1,longitude:111.1};page.data.destination={name:'终点',latitude:30.2,longitude:111.2};let calls=0;page.act=async()=>{calls++;};await page.submit();assert.equal(calls,0);assert.match(errors[0],/未开放/);
  state.operations.passengerFeatures.features.reservation=true;page.syncState(state);assert.equal(page.data.kind,'RESERVED');
});
test('invoice page follows the order flag after switching region and refuses a disabled order handler',async()=>{
  const state={passenger:{city:'B'},operations:{passengerFeatures:{features:{invoice:false}}},orders:[{id:'A-DONE',city:'A',stage:'DONE',paid:true,invoiceApplicationEnabled:true}],invoices:[],invoiceTitles:[{id:'TITLE',title:'测试抬头'}]};
  const {page,errors}=load('settings',{store:{snapshot:()=>({data:state})}});page.data.state=state;page.data.titleId='TITLE';page.syncState(state);
  assert.equal(page.data.eligibleOrders.length,1);
  let count=0;page.act=async(name,payload)=>{count++;assert.equal(name,'invoice.apply');assert.equal(payload.orderId,'A-DONE');};
  await page.apply({currentTarget:{dataset:{id:'A-DONE'}}});assert.equal(count,1);
  state.operations.passengerFeatures.features.invoice=true;state.orders[0].invoiceApplicationEnabled=false;page.syncState(state);assert.equal(page.data.eligibleOrders.length,0);
  await page.apply({currentTarget:{dataset:{id:'A-DONE'}}});assert.equal(count,1);assert.match(errors[0],/此订单服务地区/);
});

test('repeated payment taps during the verification refresh submit only once', async () => {
  let finishRefresh;
  const refreshGate = new Promise(resolve => { finishRefresh = resolve; });
  const frozen = { id: 'PORD1', expectedFare: 2200, fareVersion: 3 };
  let submitted = 0;
  const { page } = load('order-detail', { store: {
    confirmPayment: () => frozen,
    refresh: () => refreshGate,
    action: async () => { submitted++; }
  } });
  page.data.id = frozen.id;
  const payment = page.pay();
  await page.pay();
  assert.equal(page.data.paymentPending, true);
  assert.equal(submitted, 0);
  finishRefresh();
  await payment;
  assert.equal(submitted, 1);
  assert.equal(page.data.paymentPending, false);
});

test('app.json tabBar defines distinct selected/unselected colors and existing icons under 40KB', () => {
  const app = JSON.parse(fs.readFileSync(path.join(root, 'app.json'), 'utf8'));
  assert.notEqual(app.tabBar.color.toLowerCase(), app.tabBar.selectedColor.toLowerCase());
  assert.equal(app.tabBar.list.length, 3);
  for (const tab of app.tabBar.list) {
    assert.ok(tab.iconPath && tab.selectedIconPath);
    assert.notEqual(tab.iconPath, tab.selectedIconPath);
    for (const rel of [tab.iconPath, tab.selectedIconPath]) {
      const p = path.join(root, rel);
      assert.ok(fs.existsSync(p), 'missing ' + rel);
      assert.ok(fs.statSync(p).size <= 40 * 1024, 'icon <= 40KB ' + rel);
    }
  }
});

test('places supports map tap confirmation dock, order-destination return, and favorite modal', () => {
  let backed = 0;
  const { page, globalData } = load('places', { wx: { navigateBack: () => { backed++; } } });
  page.onLoad({ pick: 'order-destination' });
  assert.equal(page.data.purpose, 'order-destination');
  page.onMapTap({ detail: { latitude: 30.68, longitude: 111.31 } });
  assert.ok(page.data.selectedPoint);
  assert.equal(page.data.mapMarkers.length, 1);
  page.confirmSelectedPoint();
  assert.equal(backed, 1);
  assert.equal(globalData.selectedPlace.purpose, 'order-destination');

  page.onLoad({});
  assert.equal(page.data.purpose, '');
  page.openAddModal();
  assert.equal(page.data.showAddModal, true);
  page.pickQuickLabel({ currentTarget: { dataset: { label: '公司' } } });
  assert.equal(page.data.label, '公司');
  page.closeAddModal();
  assert.equal(page.data.showAddModal, false);
});

test('settings aggregates sorted complaint records, supports one-tap title selection, and toggles modals', () => {
  const state = {
    passengerFeatureSwitches: { invoice: true },
    invoiceTitles: [
      { id: 'T1', type: 'PERSONAL', title: '个人抬头A' },
      { id: 'T2', type: 'COMPANY', title: '宜昌企业B' }
    ],
    orders: [
      {
        id: 'ORD-OLD', origin: '东站', destination: '广场', kind: 'STANDARD', stage: 'DONE', paid: true, fare: 1800,
        complaints: [{ id: 'PC-1', reason: '绕路问题', content: '多绕了路', status: 'PENDING', createdAt: '2026-12-09T10:00:00Z' }]
      },
      {
        id: 'ORD-NEW', origin: '三峡', destination: '港窑路', kind: 'STANDARD', stage: 'WAIT_PAY', paid: false, fare: 2500,
        driver: { name: '张师傅', plate: '鄂E12345' },
        complaints: [{ id: 'PC-2', reason: '费用争议', content: '等待时间较长', status: 'REPLIED', reply: '已核查调价', createdAt: '2026-12-10T10:00:00Z' }]
      }
    ],
    invoices: [],
    riders: [{ id: 'R1', name: '李四', mobile: '13800001111' }]
  };
  const { page } = load('settings', { store: { snapshot: () => ({ data: state }) } });
  page.onLoad({ section: 'complaints' });
  page.data.state = state;
  page.syncState(state);

  assert.equal(page.data.section, 'complaints');
  assert.equal(page.data.complaintRecords.length, 2);
  assert.equal(page.data.complaintRecords[0].id, 'PC-2');
  assert.equal(page.data.complaintRecords[0].reply, '已核查调价');
  assert.equal(page.data.titleId, '');

  page.selectTitleChip({ currentTarget: { dataset: { id: 'T2' } } });
  assert.equal(page.data.titleId, 'T2');
  assert.equal(page.data.titleLabel, '宜昌企业B');

  page.openRiderModal();
  assert.equal(page.data.showRiderModal, true);
  page.openTitleModal();
  assert.equal(page.data.showTitleModal, true);
});

test('order-detail opens consent modal per consent ID and shared.decorate formats itemized fareBreakdown', () => {
  let shared;
  const presentation = require('../lib/presentation');
  vm.runInNewContext(fs.readFileSync(path.join(root, 'pages/shared.js'), 'utf8'), {
    require: p => p.includes('presentation') ? presentation : p.includes('operations') ? require('../lib/operations') : {},
    module: { set exports(x) { shared = x; } },
    wx: {}, Object, Number, Date, JSON
  });
  const decorated = shared.decorate({
    id: 'ORD-137',
    stage: 'WAIT_PAY',
    kind: 'STANDARD',
    fare: 13730,
    serviceFee: 0,
    couponAmount: 0,
    fareSource: 'METERED',
    fareDetail: { startPrice: 800, distanceFee: 2080, waitFee: 10850, waitMinutes: 217, meters: 12900, returnApplied: true, night: false }
  });
  assert.equal(decorated.fareSourceText, '按实际定位里程计费');
  assert.equal(decorated.fareBreakdown.length, 3);
  assert.equal(decorated.fareBreakdown[0].value, '¥8.00');
  assert.equal(decorated.fareBreakdown[1].value, '¥20.80');
  assert.match(decorated.fareBreakdown[1].sub, /12\.9 km/);
  assert.match(decorated.fareBreakdown[1].sub, /含回空费/);
  assert.equal(decorated.fareBreakdown[2].value, '¥108.50');
  assert.equal(decorated.fareBreakdown[2].sub, '217 分钟');
  assert.equal(shared.decorate({ ...decorated, fare: 3200, fareSource: 'ADMIN_SIMULATED_ADJUSTMENT' }).fareBreakdown.length, 0);
  assert.equal(shared.decorate({ ...decorated, fare: 3200 }).fareBreakdown.length, 0);
  const bid = shared.decorate({ ...decorated, kind: 'BID', driverId: 'DRIVER1', fare: 3500, tripFare: 3000, serviceFee: 500 });
  assert.equal(bid.fareBreakdown.map(row => row.label).join(','), '司机报价,区域服务费');
  const cancelledBeforeSelection = shared.decorate({ ...decorated, kind: 'BID', stage: 'CANCELLED', tripFare: 13730 });
  assert.equal(cancelledBeforeSelection.fareBreakdown[0].label, '起步费');

  const future = new Date(Date.now() + 120000).toISOString();
  const { page } = load('order-detail');
  page.onLoad({ id: 'ORD-C1' });
  page.syncState({
    orders: [{
      id: 'ORD-C1', stage: 'TRIP', fare: 2000,
      origin: '起点', originLat: 30.66, originLng: 111.36,
      destination: '终点', destinationLat: 30.70, destinationLng: 111.29,
      distanceConsent: { id: 'DC-1', type: 'DROPOFF', status: 'PENDING', expectedStage: 'TRIP', expiresAt: future }
    }]
  });
  assert.equal(page.data.order.distanceConsent.active, true);
  assert.equal(page.data.consentModalDismissed, false);
  page.dismissConsentModal();
  assert.equal(page.data.consentModalDismissed, true);
  page.syncState({
    orders: [{
      id: 'ORD-C1', stage: 'TRIP', fare: 2000,
      origin: '起点', originLat: 30.66, originLng: 111.36,
      destination: '终点', destinationLat: 30.70, destinationLng: 111.29,
      distanceConsent: { id: 'DC-2', type: 'DROPOFF', status: 'PENDING', expectedStage: 'TRIP', expiresAt: future }
    }]
  });
  assert.equal(page.data.consentModalDismissed, false);
});

test('home choosePoint directly opens WeChat location picker without intermediate places page while experience still opens places', async () => {
  const calls = [];
  const navigated = [];
  const { page } = load('home', {
    picker: {
      async pickLocation({ purpose }) {
        calls.push(purpose);
        return purpose === 'origin'
          ? { name: '万达广场', latitude: 30.69, longitude: 111.29, coordinateSystem: 'WGS84' }
          : { name: '宜昌东站', latitude: 30.66, longitude: 111.37, coordinateSystem: 'WGS84' };
      }
    },
    wx: {
      navigateTo(opts) { navigated.push(opts.url); }
    }
  });

  await page.choosePoint({ currentTarget: { dataset: { purpose: 'origin' } } });
  await page.choosePoint({ currentTarget: { dataset: { purpose: 'destination' } } });
  assert.deepEqual(calls, ['origin', 'destination']);
  assert.deepEqual(navigated, []);
  assert.equal(page.data.origin.name, '万达广场');
  assert.equal(page.data.destination.name, '宜昌东站');

  page.experience({ currentTarget: { dataset: { purpose: 'origin' } } });
  assert.deepEqual(navigated, ['/pages/places/index?pick=origin']);
});

test('home renders real onlineDrivers and active driver location on map without fabricating missing vehicles', () => {
  const { page } = load('home');
  page.syncState({ orders: [] });
  assert.equal(page.data.onlineVehicleCount, 0);
  assert.equal(page.data.markers.length, 0);
  assert.match(page.data.vehicleBadgeText, /待服务端推送/);

  page.syncState({
    onlineDrivers: [
      { id: 'D1', plate: '鄂E11111', location: { latitude: 30.701, longitude: 111.291, heading: 45 } },
      { driverId: 'D2', latitude: 30.705, longitude: 111.295, heading: 120 }
    ],
    orders: [
      {
        id: 'ORD-ACT',
        kind: 'STANDARD',
        stage: 'PICKUP',
        driverId: 'D1',
        driver: { id: 'D1', plate: '鄂E11111', location: { latitude: 30.702, longitude: 111.292 } }
      }
    ]
  });

  assert.equal(page.data.onlineVehicleCount, 2);
  assert.equal(page.data.markers.length, 2);
  assert.equal(page.data.markers[0].iconPath, '/assets/icons/map-car.png');
  assert.equal(page.data.markers[1].iconPath, '/assets/icons/map-car.png');
  assert.equal(page.data.markers[0].latitude, 30.702);
  assert.match(page.data.vehicleBadgeText, /2 辆/);
});

test('home and avatar PNG assets exist and are non-empty', () => {
  for (const rel of [
    'assets/avatars/avatar-male.png',
    'assets/avatars/avatar-female.png',
    'assets/icons/scan.png',
    'assets/icons/map-car.png'
  ]) {
    const p = path.join(root, rel);
    assert.ok(fs.existsSync(p), 'missing ' + rel);
    const size = fs.statSync(p).size;
    assert.ok(size > 100 && size <= 40 * 1024, rel + ' size out of bounds: ' + size);
  }
});

test('malformed vehicle locations leave valid nearby cars and the trip route visible', () => {
  const {page} = load('home');
  const invalid = [null, '', '  ', [], false, 0, 91, 'NaN'];
  const onlineDrivers = invalid.map(latitude => ({ latitude, longitude: 111 }));
  onlineDrivers.push({id: 'valid', location: {latitude: '30.7', longitude: 111}});
  const active = {id: 'trip', stage: 'PICKUP', driver: {location: {latitude: 30, longitude: 181}}};
  page.syncState({orders: [active], onlineDrivers});
  assert.equal(page.data.markers.length, 1);
  assert.equal(page.data.onlineVehicles[0].id, 'valid');
  const detail = load('order-detail').page;
  detail.data.id = active.id;
  detail.syncState({orders: [{...active, originLat: 30, originLng: 111}]});
  assert.equal(detail.data.markers.length, 1);
  assert.equal(detail.data.markers[0].title, '上车点');
});
