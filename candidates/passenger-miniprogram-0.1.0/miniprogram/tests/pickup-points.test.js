'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const { createRequire } = require('node:module');
const { recommendations } = require('../lib/pickup-points');
const coords = require('../lib/coordinates');
const { createPicker } = require('../lib/map-picker');

const plaza = { name: '星光广场', latitude: 30.7, longitude: 111.3, coordinateSystem: 'WGS84' };
const nearby = (address, offset) => ({ address, latitude: plaza.latitude + offset, longitude: plaza.longitude });
const east = nearby('星光广场东门', 0.002);
const west = nearby('星光广场（西门）', -0.001);

test('same venue before nearer unrelated entrances, named gates before prior boarding addresses', () => {
  const options = recommendations(plaza, {
    orders: [{ stage: 'DONE', origin: '沿江路50号', originLat: 30.7003, originLng: 111.3 }],
    favorites: [east, nearby('花园小区北门', 0.0005), nearby('星光广场东门', 0.00202)],
    historicalLocations: [west, nearby('星光广场店铺', 0.0006)]
  });
  assert.deepEqual(options.map(p => p.name), ['星光广场（西门）','星光广场东门','花园小区北门','沿江路50号']);
  assert.equal(options[0].distance, 111);
  assert.equal(options[1].source, '常用点');
  assert.equal(options[3].source, '曾上车');
});

test('no invented gates, malformed, restricted, distant, or unconfirmed ordinary addresses', () => {
  const favorites = [null, east, { ...east, latitude: 0 }, { ...east, latitude: null },
    nearby('商场入口', 0.008), nearby('广场停车场入口', 0.002), nearby('东门便利店', 0.001),
    nearby('星光广场南门', 0), nearby('星光广场消防入口', 0.001), nearby('家', 0.001)];
  assert.deepEqual(recommendations(plaza, {}), []);
  assert.deepEqual(recommendations(plaza, {favorites: favorites.filter(p => p !== east),
    orders: [{ stage:'CANCELLED', origin:'某商场', originLat:30.701, originLng:111.3 }]}), []);
  const named = recommendations(plaza, { favorites: [{ ...nearby('星光广场', 0.001), label:'南门' }] });
  assert.equal(named[0].name, '星光广场 · 南门');
});

function load() {
  let page, native, payload;
  const globalData = {};
  const state = { passenger: {id:'A',city:'420500'}, favorites:[east, west], orders:[] };
  let snapshot = { authenticated:true, sessionEpoch:1, data:state };
  const wx = { chooseLocation: opts => { native = opts; } };
  const picker = createPicker(wx, {mode:'native'});
  const filename = require.resolve('../pages/home/index');
  const fromPage = createRequire(filename);
  const shared = { ...require('../pages/shared'), store:{snapshot:()=>snapshot},
    base: x => ({ onShow() {}, ...x }), error: err => { throw err; } };
  vm.runInNewContext(fs.readFileSync(filename,'utf8'), {
    require: p => p === '../shared' ? shared : p === '../../lib/map-picker' ? picker : fromPage(p),
    Page: p => { page = p; }, getApp: () => ({globalData}), wx
  });
  page.setData = patch => Object.assign(page.data, patch);
  page.act = async (name, data) => { payload = data; };
  page.setData({state,authenticated:true});
  page.syncState(state);
  return { page, globalData, session: () => require('../lib/session').currentSession(shared.store), choose: () => native, payload: () => payload,
    switchAccount() { snapshot = {authenticated:true,sessionEpoch:2,data:{passenger:{id:'B'}}};
      page.data.state = snapshot.data; page.syncState(snapshot.data); } };
}

function tap(page, index) {
  return { currentTarget: { dataset: { revision:page.data.pickupRevision, index } } };
}

test('common points and repeat booking keep original until selected, send exact WGS84 and restore', async () => {
  const h = load();
  const page = h.page;
  h.globalData.selectedPlace = {session:h.session(),purpose:'origin',location:plaza};
  page.onShow();
  assert.equal(page.data.pickupOptions.length, 2);
  assert.equal(page.data.origin.name, plaza.name);
  page.applyPoint('destination', {...plaza, name:'终点', longitude:111.35});
  const oldTap = tap(page, 1);
  page.selectPickup(tap(page, 0));
  page.selectPickup(oldTap);
  assert.equal(page.data.markers[0].latitude, coords.wgs84ToGcj02(west.latitude,west.longitude).latitude);
  await page.submit();
  assert.equal(h.payload().origin, west.address);
  assert.equal(h.payload().originLat, west.latitude);
  assert.equal(h.payload().originLng, west.longitude);
  assert.equal(h.payload().destination, '终点');
  page.selectPickup(tap(page, -1));
  assert.equal(page.data.origin.name, plaza.name);
  h.globalData.repeatOrder = {session:h.session(),origin:plaza, destination:page.data.destination};
  page.onShow();
  assert.equal(page.data.pickupOptions[0].name, west.address);
});

test('centered native map uses GCJ02, preserves cancellation, ignores stale callbacks and resets on account switch', async () => {
  const h = load(), page = h.page;
  const map = coords.wgs84ToGcj02(plaza.latitude,plaza.longitude);
  const pick = page.choosePoint({ currentTarget:{dataset:{purpose:'origin'}} });
  await page.choosePoint({ currentTarget:{dataset:{purpose:'origin'}} });
  h.choose().success({...map, name:plaza.name});
  await pick;
  const cancel = page.pickNearby();
  assert.ok(Math.abs(h.choose().latitude - map.latitude) < 1e-7);
  h.choose().fail({errMsg:'chooseLocation:fail cancel'});
  await cancel;
  assert.equal(page.data.origin.name, plaza.name);
  const gate = page.pickNearby();
  h.choose().success({name:'西南门',...coords.wgs84ToGcj02(30.7012,111.3001)});
  await gate;
  assert.ok(Math.abs(page.data.origin.latitude - 30.7012) < 1e-7);
  assert.equal(page.data.pickupOptions[0].selected, true);
  const stale = page.pickNearby();
  page.applyPoint('origin', {...plaza,name:'别处',latitude:30.81});
  h.choose().success({...map,name:'旧门口'});
  await stale;
  assert.equal(page.data.origin.name,'别处');
  assert.equal(page.data.pickupOptions.length, 0);
  page.applyPoint('origin',plaza);
  const late = page.pickNearby();
  h.switchAccount();
  h.choose().success({...map,name:'旧门口'});
  await late;
  assert.equal(page.data.origin,null);
  assert.equal(page.data.pickupOptions.length,0);
});

test('pending place and repeat-order transfers are consumed only by their original login', () => {
  const h = load();
  h.globalData.selectedPlace = {session:h.session(),purpose:'origin',location:plaza};
  h.globalData.repeatOrder = {session:h.session(),origin:plaza,destination:east};
  h.switchAccount();
  h.page.onShow();
  assert.equal(h.page.data.origin, null);
  assert.equal(h.page.data.destination, null);
  assert.equal(h.globalData.selectedPlace, null);
  assert.equal(h.globalData.repeatOrder, null);
  h.globalData.selectedPlace = {session:{...h.session(),epoch:0},purpose:'origin',location:plaza};
  h.page.onShow();
  assert.equal(h.page.data.origin, null);
});

test('faraway manual selection keeps the previous pickup and its restore action', async () => {
  const h = load();
  h.page.applyPoint('origin',plaza);
  h.page.selectPickup(tap(h.page, 0));
  const result = h.page.pickNearby();
  h.choose().success({name:'远处东门',...coords.wgs84ToGcj02(30.73,111.3)});
  await assert.rejects(result, /500 米/);
  assert.equal(h.page.data.origin.name, west.address);
  h.page.selectPickup(tap(h.page,-1));
  assert.equal(h.page.data.origin.name, plaza.name);
});
