'use strict';
const { base, coords, error } = require('../shared');
const picker = require('../../lib/map-picker');

const experiences = [
  { address: '体验地点 · 宜昌东站', latitude: 30.6597, longitude: 111.3618 },
  { address: '体验地点 · 夷陵广场', latitude: 30.7022, longitude: 111.2854 },
  { address: '体验地点 · 三峡游客中心', latitude: 30.6777, longitude: 111.3002 }
];

function fromMap(location) {
  const point = location.coordinateSystem === 'WGS84' ? location :
    coords.gcj02ToWgs84(location.latitude, location.longitude);
  return { address: location.name || location.address, latitude: point.latitude, longitude: point.longitude };
}

const page = base({
  data: {
    purpose: '', label: '', address: '', latitude: '', longitude: '', query: '',
    favoriteRows: [], historyRows: [], experienceRows: [], mapLat: 30.697, mapLng: 111.286
  },
  onLoad(q) {
    const purpose = ['origin', 'destination', 'waypoint'].includes(q.pick) ? q.pick : '';
    this.setData({ purpose });
  },
  syncState(state) {
    const query = this.data.query.trim().toLowerCase();
    const filter = rows => rows.filter(place =>
      !query || [place.label, place.address].some(text => String(text || '').toLowerCase().includes(query))
    );
    this.setData({
      favoriteRows: filter(state.favorites || []),
      historyRows: filter(state.historicalLocations || []),
      experienceRows: filter(experiences)
    });
  },
  search(e) {
    this.setData({ query: e.detail.value });
    this.syncState(this.data.state);
  },
  select(e) {
    const { source, index } = e.currentTarget.dataset;
    const rows = { favorites: this.data.favoriteRows, history: this.data.historyRows, experiences: this.data.experienceRows }[source] || [];
    this.deliver(rows[Number(index)]);
  },
  deliver(place) {
    if (!place) return;
    if (this.data.purpose) {
      if (this._delivering) return;
      const { latitude, longitude } = place;
      const name = place.address || place.name;
      if (!name || !Number.isFinite(latitude) || !Number.isFinite(longitude)) return error(new Error('该地点缺少有效坐标'));
      try { coords.point(latitude, longitude); } catch (e) { return error(e); }
      this._delivering = true;
      getApp().globalData.selectedPlace = { purpose: this.data.purpose, location: { name, latitude, longitude, coordinateSystem: 'WGS84' } };
      wx.navigateBack({ fail: () => {
        this._delivering = false;
        getApp().globalData.selectedPlace = null;
        error(new Error('未能返回下单页，请重试'));
      } });
      return;
    }
    this.setData({ label: place.label || '', address: place.address, latitude: String(place.latitude), longitude: String(place.longitude) });
  },
  async choose() {
    try {
      // Consume the native/plugin result on this page before returning it to the original draft.
      const location = await picker.pickLocation({ purpose: 'favorite' });
      if (location && !location.pendingPlugin) this.deliver(fromMap(location));
    } catch (e) {
      error(e);
    }
  },
  async save() {
    const d = this.data;
    const latitude = Number(d.latitude);
    const longitude = Number(d.longitude);
    if (!d.latitude.trim() || !d.longitude.trim()) return error(new Error('请填写经纬度'));
    try { coords.point(latitude, longitude); } catch (e) { return error(e); }
    if (!d.address.trim()) return error(new Error('请填写地址名称'));
    if (d.purpose) return this.deliver({ address: d.address.trim(), latitude, longitude });
    await this.act('favorite.save', { label: d.label || '常用地址', address: d.address.trim(), latitude, longitude });
  },
  remove(e) {
    this.act('favorite.remove', { id: e.currentTarget.dataset.id });
  }
});
const show = page.onShow;
page.onShow = function() {
  show.call(this);
  try {
    const picked = picker.consumePickedLocation();
    if (picked?.purpose === 'favorite') this.deliver(fromMap(picked.location));
  } catch (e) {
    error(e);
  }
};
Page(page);
