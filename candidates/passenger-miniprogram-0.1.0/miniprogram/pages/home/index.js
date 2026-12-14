'use strict';
const shared = require('../shared');
const { base, store, coords, error } = shared;
const picker = require('../../lib/map-picker');
const { currentSession, sameSession } = require('../../lib/session');
const { recommendations, distanceMeters } = require('../../lib/pickup-points');
const avatarLib = (shared && shared.avatar && typeof shared.avatar.loadAvatar === 'function')
  ? shared.avatar
  : null;
const DEFAULT_AVATAR = '/assets/avatars/avatar-male.png';

function extractOnlineVehicles(state, active) {
  const rawList = state && (state.onlineDrivers || state.nearbyDrivers || state.onlineVehicles);
  const candidates = Array.isArray(rawList) ? rawList : [];
  const vehicles = [];
  const indexById = new Map();

  for (let i = 0; i < candidates.length; i++) {
    const item = candidates[i];
    if (!item || typeof item !== 'object') continue;
    const loc = (item.location && typeof item.location === 'object') ? item.location : item;
    const position = coords.readPoint(loc);
    if (!position) continue;
    const id = String(item.driverId || item.id || '').trim() || ('veh-' + i);
    const heading = Number(loc.heading ?? loc.bearing ?? item.heading ?? item.bearing);
    const plate = String(item.plate || '').trim();
    const record = {
      id,
      latitude: position.latitude,
      longitude: position.longitude,
      heading: Number.isFinite(heading) ? heading : 0,
      plate,
      title: plate ? ('在线车辆 · ' + plate) : '附近在线车辆',
      isAssigned: false
    };
    if (indexById.has(id)) {
      vehicles[indexById.get(id)] = record;
    } else {
      indexById.set(id, vehicles.length);
      vehicles.push(record);
    }
  }

  if (active && active.driver && active.driver.location) {
    const loc = active.driver.location;
    const position = coords.readPoint(loc);
    if (position) {
      const id = String(active.driverId || active.driver.id || 'active-driver');
      const heading = Number(loc.heading ?? loc.bearing);
      const plate = String(active.driver.plate || '').trim();
      const record = {
        id,
        latitude: position.latitude,
        longitude: position.longitude,
        heading: Number.isFinite(heading) ? heading : 0,
        plate,
        title: plate ? ('接驾车辆 · ' + plate) : '接驾车辆实时定位',
        isAssigned: true
      };
      if (indexById.has(id)) {
        vehicles[indexById.get(id)] = record;
      } else {
        indexById.set(id, vehicles.length);
        vehicles.push(record);
      }
    }
  }

  return vehicles;
}

const page = base({
  data: {
    kind: 'STANDARD',
    editingRemark: false,
    draftRemark: '',
    origin: null,
    pickupOptions: [],
    pickupChanged: false,
    pickupRevision: 0,
    destination: null,
    waypoints: [],
    remark: '',
    scheduledDate: '',
    scheduledTime: '',
    riderId: '',
    riderLabel: '本人',
    avatarImages: [{ id: 0, src: DEFAULT_AVATAR }],
    avatarSrc: DEFAULT_AVATAR,
    avatarMode: 'preset',
    onlineVehicles: [],
    onlineVehicleCount: 0,
    vehicleBadgeText: '在线车辆定位 · 待服务端推送实时坐标',
    mapLat: 30.697,
    mapLng: 111.286,
    markers: [],
    polyline: []
  },

  refreshAvatar() {
    if (!avatarLib) return;
    const session = avatarLib.currentSession(store);
    avatarLib.renderAvatar(this, avatarLib.loadAvatar(wx, session.accountKey), session);
  },

  onAvatarImageError(e) {
    if (avatarLib) avatarLib.showImageFallback(this, e, avatarLib.currentSession(store));
  },

  goProfile() {
    if (typeof wx !== 'undefined' && typeof wx.switchTab === 'function') {
      wx.switchTab({ url: '/pages/profile/index' });
    }
  },

  syncState(s) {
    const session = currentSession(store);
    if (this._pickupSession && !sameSession(this._pickupSession, session)) {
      this._mapRequest = null;
      // A guest may select an origin before logging in. Private suggestions stay with their owner.
      if (this._pickupSession.authenticated) {
        this.resetPickup(null);
        this.setData({ destination: null, waypoints: [], riderId: '', remark: '', draftRemark: '', editingRemark: false });
      }
    }
    this._pickupSession = session;
    this.refreshPickupOptions(s);
    const active = (s.orders || []).find(o => !['DONE', 'CANCELLED'].includes(o.stage) && !(o.kind === 'RESERVED' && ['AVAILABLE', 'RESERVED'].includes(o.stage))) || null;
    const reservations = (s.orders || []).filter(o => o.kind === 'RESERVED' && ['AVAILABLE', 'RESERVED'].includes(o.stage)).map(shared.decorate);
    const onlineVehicles = extractOnlineVehicles(s, active);
    const onlineVehicleCount = onlineVehicles.length;
    const vehicleBadgeText = onlineVehicleCount > 0
      ? ('附近在线车辆 ' + onlineVehicleCount + ' 辆')
      : '在线车辆定位 · 待服务端推送实时坐标';
    this.setData({
      riderOptions: [{ id: '', name: '本人' }].concat(s.riders || []),
      active,
      reservations,
      onlineVehicles,
      onlineVehicleCount,
      vehicleBadgeText
    });
    const operations = require('../../lib/operations');
    const kinds = ['STANDARD', 'RESERVED', 'BID'].filter(k => operations.kindEnabled(s, k));
    this.setData({ availableKinds: kinds, kind: kinds.includes(this.data.kind) ? this.data.kind : (kinds[0] || '') });
    this.refreshAvatar();
    this.drawMap();
  },

  chooseKind(e) {
    this.setData({
      kind: e.currentTarget.dataset.kind
    });
  },

  async choosePoint(e) {
    const purpose = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.purpose;
    if (!['origin', 'destination', 'waypoint'].includes(purpose)) return;
    return this.openMapPicker(purpose);
  },

  async openMapPicker(purpose, location) {
    if (this._openingMap) return;
    this._openingMap = true;
    const request = { session: currentSession(store), purpose };
    this._mapRequest = request;
    try {
      const picked = await picker.pickLocation({ purpose, location });
      if (!picked?.pendingPlugin) this.finishMapPick(request, picked);
    } catch (err) {
      if (sameSession(request.session, currentSession(store))) error(err);
    } finally {
      this._openingMap = false;
    }
  },

  finishMapPick(request, result) {
    if (!request || this._mapRequest !== request) return;
    this._mapRequest = null;
    if (!result || !sameSession(request.session, currentSession(store))) return;
    this.applyPoint(request.purpose, result);
  },

  resetPickup(point) {
    this._mapRequest = null;
    this._pickupAnchor = point;
    this._manualPickup = null;
    this.setData({ origin: point, pickupChanged: false, pickupOptions: [],
      pickupRevision: this.data.pickupRevision + 1 });
    this.refreshPickupOptions(this.data.state || {});
  },

  refreshPickupOptions(state) {
    const anchor = this._pickupAnchor;
    if (!anchor) return;
    const options = recommendations(anchor, state);
    if (this._manualPickup) {
      const manual = { ...this._manualPickup };
      const same = options.findIndex(p => distanceMeters(p, manual) < 12);
      if (same >= 0) options.splice(same, 1);
      options.unshift(manual);
    }
    const current = this.data.origin;
    for (const p of options) {
      p.key = [p.latitude, p.longitude].join(',');
      p.selected = this.data.pickupChanged && current.name === p.name &&
        p.latitude === current.latitude && p.longitude === current.longitude;
    }
    if (JSON.stringify(options) !== JSON.stringify(this.data.pickupOptions)) {
      this.setData({ pickupOptions: options, pickupRevision: this.data.pickupRevision + 1 });
    }
  },

  selectPickup(e) {
    const { revision, index } = e.currentTarget.dataset;
    if (this.data.busy || Number(revision) !== this.data.pickupRevision) return;
    const selected = Number(index) === -1 ? this._pickupAnchor : this.data.pickupOptions[Number(index)];
    if (!selected) return;
    this.usePickup(selected);
  },

  usePickup(point) {
    this._mapRequest = null;
    const { name, latitude, longitude } = point;
    this.setData({ origin: { name, latitude, longitude }, pickupChanged: point !== this._pickupAnchor });
    this.refreshPickupOptions(this.data.state || {});
    this.drawMap();
  },

  pickNearby() {
    const anchor = this._pickupAnchor;
    if (!anchor || this.data.busy) return;
    return this.openMapPicker('nearby-pickup', coords.wgs84ToGcj02(anchor.latitude, anchor.longitude));
  },

  editRemark() {
    this.setData({ editingRemark: true, draftRemark: this.data.remark });
  },

  closeRemark() {
    this.setData({ editingRemark: false });
  },

  saveRemark() {
    this.setData({ remark: this.data.draftRemark.trim(), editingRemark: false });
  },

  setReservation(e) {
    const minutes = Number(e.currentTarget.dataset.minutes);
    if (![30, 60, 120].includes(minutes)) return;
    const local = new Date(Date.now() + (minutes + 480) * 60000).toISOString();
    this.setData({ scheduledDate: local.slice(0, 10), scheduledTime: local.slice(11, 16) });
  },

  applyPoint(purpose, location) {
    const w = location.coordinateSystem === 'WGS84' ? location : coords.gcj02ToWgs84(location.latitude, location.longitude);
    const point = { name: location.name || location.address, latitude: w.latitude, longitude: w.longitude };
    if (purpose === 'origin' || purpose === 'nearby-pickup') {
      coords.point(point.latitude, point.longitude);
      if (purpose === 'nearby-pickup') {
        if (!this._pickupAnchor || this.data.busy) return;
        const distance = distanceMeters(this._pickupAnchor, point);
        if (distance > 500) return error(new Error('请在起点 500 米内选门口，换起点请点起点栏'));
        this._manualPickup = { ...point, distance, source: '地图选点' };
        return this.usePickup(point);
      }
      this.resetPickup(point);
    } else if (purpose === 'waypoint') {
      if (this.data.waypoints.length >= 2) return error(new Error('最多添加2个途经点'));
      this.setData({ waypoints: this.data.waypoints.concat([point]) });
    } else {
      this.setData({ [purpose]: point });
    }
    this.drawMap();
  },

  drawMap() {
    const list = [this.data.origin].concat(this.data.waypoints).concat(this.data.destination ? [this.data.destination] : []).filter(Boolean);
    const routeMarkers = list.map((p, i) => Object.assign(coords.wgs84ToGcj02(p.latitude, p.longitude), {
      id: i,
      iconPath: '/assets/location-pin.png',
      width: 28,
      height: 36,
      anchor: { x: 0.5, y: 1 },
      title: p.name,
      label: { content: p.name }
    }));
    const vehicles = Array.isArray(this.data.onlineVehicles) ? this.data.onlineVehicles : [];
    const vehicleMarkers = vehicles.map((v, idx) => Object.assign(coords.wgs84ToGcj02(v.latitude, v.longitude), {
      id: 1000 + idx,
      iconPath: '/assets/icons/map-car.png',
      width: 34,
      height: 34,
      anchor: { x: 0.5, y: 0.5 },
      rotate: Number.isFinite(v.heading) ? v.heading : 0,
      title: v.title,
      callout: {
        content: v.title,
        color: '#0f1b2a',
        fontSize: 12,
        borderRadius: 8,
        padding: 6,
        bgColor: '#ffffff',
        display: 'BYCLICK'
      }
    }));
    const markers = routeMarkers.concat(vehicleMarkers);
    const focus = routeMarkers[0] || vehicleMarkers[0];
    this.setData({
      markers,
      mapLat: focus ? focus.latitude : 30.697,
      mapLng: focus ? focus.longitude : 111.286
    });
  },

  experience(e) {
    const purpose = e.currentTarget.dataset.purpose;
    if (!['origin', 'destination', 'waypoint'].includes(purpose)) return;
    wx.navigateTo({ url: '/pages/places/index?pick=' + purpose });
  },

  removeWaypoint(e) {
    this.setData({
      waypoints: this.data.waypoints.filter((_, i) => i !== Number(e.currentTarget.dataset.index))
    });
    this.drawMap();
  },

  chooseRider(e) {
    const rider = this.data.riderOptions[Number(e.detail.value)];
    if (rider) this.setData({ riderId: rider.id, riderLabel: rider.name });
  },

  date(e) {
    this.setData({ scheduledDate: e.detail.value });
  },

  time(e) {
    this.setData({ scheduledTime: e.detail.value });
  },

  async submit() {
    if (!this.data.authenticated) return this.login();
    const d = this.data;
    if (!require('../../lib/operations').kindEnabled(d.state, d.kind)) return error(new Error('当前地区未开放此叫车类型，请刷新后选择'));
    if (!d.origin) return error(new Error('请选择上车地点'));
    if (!d.destination) return error(new Error('请选择目的地'));

    const payload = {
      kind: d.kind,
      origin: d.origin.name,
      originLat: d.origin.latitude,
      originLng: d.origin.longitude,
      city: d.state.passenger.city,
      remark: d.remark,
      waypoints: d.waypoints
    };

    Object.assign(payload, {
      destination: d.destination.name,
      destinationLat: d.destination.latitude,
      destinationLng: d.destination.longitude
    });

    if (d.riderId) payload.riderId = d.riderId;

    // 遵循Codex审查要求：未接入服务端营销前，不将本地优惠券或调度加价伪造发送到真实订单
    if (d.kind === 'RESERVED') {
      const date = new Date(d.scheduledDate + 'T' + d.scheduledTime + ':00+08:00');
      if (!Number.isFinite(date.getTime())) return error(new Error('请选择预约日期与时间'));
      payload.scheduledAt = date.toISOString();
    }

    const r = await this.act('order.create', payload);
    if (r && r.result && r.result.order) {
      wx.navigateTo({ url: '/pages/order-detail/index?id=' + encodeURIComponent(r.result.order.id) });
    }
  }
});

const show = page.onShow;
page.onShow = function() {
  show.call(this);
  this.refreshAvatar();
  let picked = null;
  try {
    picked = picker.consumePickedLocation();
  } catch (e) {
    error(e);
  }
  if (picked && this._mapRequest?.purpose === picked.purpose) {
    this.finishMapPick(this._mapRequest, picked.location);
  }

  const repeat = getApp().globalData.repeatOrder;
  getApp().globalData.repeatOrder = null;
  const session = currentSession(store);
  if (repeat && sameSession(repeat.session, session)) {
    this.setData({
      destination: repeat.destination,
      waypoints: [],
      kind: 'STANDARD'
    });
    this.applyPoint('origin', { ...repeat.origin, coordinateSystem: 'WGS84' });
  }

  const local = getApp().globalData.selectedPlace;
  getApp().globalData.selectedPlace = null;
  if (local && sameSession(local.session, session) && ['origin', 'waypoint', 'destination'].includes(local.purpose)) {
    this.applyPoint(local.purpose, local.location);
  }
};

Page(page);
