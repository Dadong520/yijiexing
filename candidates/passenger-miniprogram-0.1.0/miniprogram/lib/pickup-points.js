'use strict';
const { readPoint } = require('./coordinates');

const gate = /(?:[东西南北]{1,2}(?:[一二三四五六七八九十\d]+号?)?门|[A-Za-z一二三四五六七八九十\d]+号?门|正门|大门|侧门|后门|出入口|入口|出口|门口|上车点|上客区|上下客区|乘车点|候车点|接送点|上客点)(?=$|[\s·（()）\-])/;
const excluded = /停车场|车库|匝道|隧道|地铁|高速|落客专用|仅限下客|只下不上|非机动车|内部通道|地库|地下|消防|应急|禁停|禁行|封闭|施工|员工通道|货运|体验地点|地图选定位置/;
const radians = Math.PI / 180;

// Both points are stored in WGS84. Only the native map uses GCJ02.
function distanceMeters(a, b) {
  const lat = (b.latitude - a.latitude) * radians;
  const lng = (b.longitude - a.longitude) * radians;
  const h = Math.sin(lat / 2) ** 2 +
    Math.cos(a.latitude * radians) * Math.cos(b.latitude * radians) * Math.sin(lng / 2) ** 2;
  return Math.round(12742000 * Math.asin(Math.sqrt(Math.min(1, h))));
}

function venue(name) {
  return String(name || '').split(' · ')[0].split(gate)[0].replace(/[\s(（-]/g, '');
}

function recommendations(anchor, state) {
  if (!readPoint(anchor)) return [];
  const nearby = [];
  const site = venue(anchor.name);
  function add(name, location, source) {
    const point = readPoint(location);
    if (!point || typeof name !== 'string') return;
    name = name.trim();
    if (name.length < 2 || name.length > 100 || excluded.test(name)) return;
    const door = gate.test(name);
    if (!door && source !== '曾上车') return;
    const distance = distanceMeters(anchor, point);
    if (distance < 8 || distance > (door ? 500 : 200)) return;
    const matching = site.length >= 2 && venue(name).includes(site);
    nearby.push({ ...point, name, distance, source, rank: door ? (matching ? 0 : 1) : 2 });
  }

  for (const order of state.orders || []) {
    if (order?.stage !== 'DONE') continue;
    add(order.origin, { latitude: order.originLat, longitude: order.originLng }, '曾上车');
  }
  for (const place of state.favorites || []) {
    if (typeof place?.address !== 'string') continue;
    // Only a gate label can supplement the street address. Do not send private nicknames.
    const label = String(place.label || '').trim();
    const simpleGate = label.match(gate)?.[0] === label && label.length > 0;
    const name = simpleGate && !gate.test(place.address) ? place.address + ' · ' + label : place.address;
    add(name, place, '常用点');
  }
  for (const place of state.historicalLocations || []) add(place?.address, place, '历史地点');

  nearby.sort((a, b) => a.rank - b.rank || a.distance - b.distance);
  const results = [];
  for (const candidate of nearby) {
    if (results.some(p => distanceMeters(p, candidate) < 12)) continue;
    results.push(candidate);
    if (results.length === 5) break;
  }
  return results;
}

module.exports = { recommendations, distanceMeters };
