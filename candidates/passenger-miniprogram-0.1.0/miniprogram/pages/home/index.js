'use strict';
const shared = require('../shared');
const { base, store, coords, error } = shared;
const picker = require('../../lib/map-picker');

const page = base({
  data: {
    kind: 'STANDARD',
    editingRemark: false,
    draftRemark: '',
    origin: null,
    destination: null,
    waypoints: [],
    remark: '',
    scheduledDate: '',
    scheduledTime: '',
    riderId: '',
    riderLabel: '本人',
    mapLat: 30.697,
    mapLng: 111.286,
    markers: [],
    polyline: []
  },

  syncState(s) {
    this.setData({
      riderOptions: [{ id: '', name: '本人' }].concat(s.riders || []),
      active: (s.orders || []).find(o => !['DONE', 'CANCELLED'].includes(o.stage) && !(o.kind === 'RESERVED' && ['AVAILABLE', 'RESERVED'].includes(o.stage))) || null,
      reservations: (s.orders || []).filter(o => o.kind === 'RESERVED' && ['AVAILABLE', 'RESERVED'].includes(o.stage)).map(shared.decorate)
    });
    const operations=require('../../lib/operations');
    const kinds=['STANDARD','RESERVED','BID'].filter(k=>operations.kindEnabled(s,k));
    this.setData({availableKinds:kinds,kind:kinds.includes(this.data.kind)?this.data.kind:(kinds[0]||'')});
  },

  chooseKind(e) {
    this.setData({
      kind: e.currentTarget.dataset.kind,
    });
  },

  choosePoint(e) {
    this.experience(e);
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
    if (purpose === 'waypoint') {
      if (this.data.waypoints.length >= 2) return error(new Error('最多添加2个途经点'));
      this.setData({ waypoints: this.data.waypoints.concat([point]) });
    } else {
      this.setData({ [purpose]: point });
    }
    this.drawMap();
  },

  drawMap() {
    const list = [this.data.origin].concat(this.data.waypoints).concat(this.data.destination ? [this.data.destination] : []).filter(Boolean);
    const markers = list.map((p, i) => Object.assign(coords.wgs84ToGcj02(p.latitude, p.longitude), {
      id: i,
      iconPath: '/assets/location-pin.png',
      width: 28,
      height: 36,
      anchor: { x: 0.5, y: 1 },
      title: p.name,
      label: { content: p.name }
    }));
    this.setData({
      markers,
      mapLat: markers[0] ? markers[0].latitude : 30.697,
      mapLng: markers[0] ? markers[0].longitude : 111.286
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
    if (!require('../../lib/operations').kindEnabled(d.state,d.kind)) return error(new Error('当前地区未开放此叫车类型，请刷新后选择'));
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
  let picked = null;
  try {
    picked = picker.consumePickedLocation();
  } catch (e) {
    error(e);
  }
  if (picked) this.applyPoint(picked.purpose, picked.location);

  const repeat = getApp().globalData.repeatOrder;
  if (repeat) {
    getApp().globalData.repeatOrder = null;
    this.setData({
      origin: repeat.origin,
      destination: repeat.destination,
      waypoints: [],
      kind: 'STANDARD'
    });
    this.drawMap();
  }

  const local = getApp().globalData.selectedPlace;
  if (local) {
    getApp().globalData.selectedPlace = null;
    this.applyPoint(local.purpose, local.location);
  }
};

Page(page);
