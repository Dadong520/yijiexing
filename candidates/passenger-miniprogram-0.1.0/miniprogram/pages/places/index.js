'use strict';
const { base, coords, error, store } = require('../shared');
const picker = require('../../lib/map-picker');
const { currentSession, sameSession } = require('../../lib/session');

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
    purpose: '',
    editId: '',
    label: '',
    address: '',
    latitude: '',
    longitude: '',
    mapPickedName: '',
    query: '',
    favoriteRows: [],
    historyRows: [],
    experienceRows: [],
    mapLat: 30.697,
    mapLng: 111.286,
    mapMarkers: [],
    selectedPoint: null,
    showAddModal: false,
    showManualModal: false
  },
  onLoad(q) {
    this._selectionSession = currentSession(store);
    const purpose = ['origin', 'destination', 'waypoint', 'order-destination'].includes(q.pick) ? q.pick : '';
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
  setMapPreview(place) {
    if (!place) return;
    const latitude = Number(place.latitude);
    const longitude = Number(place.longitude);
    const name = String(place.address || place.name || '').trim();
    if (!name || !Number.isFinite(latitude) || !Number.isFinite(longitude)) {
      return error(new Error('该地点缺少有效坐标'));
    }
    try {
      const gcj = coords.wgs84ToGcj02(latitude, longitude);
      this.setData({
        mapLat: gcj.latitude,
        mapLng: gcj.longitude,
        mapMarkers: [{
          id: 1,
          latitude: gcj.latitude,
          longitude: gcj.longitude,
          iconPath: '/assets/location-pin.png',
          width: 28,
          height: 36,
          anchor: { x: 0.5, y: 1 },
          title: name
        }],
        selectedPoint: { address: name, latitude, longitude }
      });
    } catch (e) {
      error(e);
    }
  },
  clearSelectedPoint() {
    this.setData({ selectedPoint: null, mapMarkers: [] });
  },
  confirmSelectedPoint() {
    if (!this.data.selectedPoint) return error(new Error('请先在地图中选择地点'));
    this.deliver(this.data.selectedPoint);
  },
  onMapTap(e) {
    if (!this.data.purpose) return;
    const detail = e && e.detail ? e.detail : null;
    if (!detail || !Number.isFinite(detail.latitude) || !Number.isFinite(detail.longitude)) return;
    try {
      const wgs = coords.gcj02ToWgs84(detail.latitude, detail.longitude);
      this.setMapPreview({
        address: '地图选定位置 (' + wgs.latitude.toFixed(4) + ', ' + wgs.longitude.toFixed(4) + ')',
        latitude: wgs.latitude,
        longitude: wgs.longitude
      });
    } catch (err) {
      error(err);
    }
  },
  applyFavoritePicked(place) {
    if (!place) return;
    this.setData({
      address: place.address || '',
      latitude: String(place.latitude),
      longitude: String(place.longitude),
      mapPickedName: place.address || '已选地图坐标',
      showAddModal: true
    });
  },
  openAddModal() {
    this.setData({
      showAddModal: true,
      editId: '',
      label: '',
      address: '',
      latitude: '',
      longitude: '',
      mapPickedName: ''
    });
  },
  closeAddModal() {
    this.setData({ showAddModal: false, editId: '', mapPickedName: '' });
  },
  editFavorite(e) {
    const id = e.currentTarget.dataset.id;
    const item = (this.data.state.favorites || []).find(f => f.id === id);
    if (!item) return;
    this.setData({
      showAddModal: true,
      editId: item.id,
      label: item.label || '',
      address: item.address || '',
      latitude: String(item.latitude),
      longitude: String(item.longitude),
      mapPickedName: ''
    });
  },
  pickQuickLabel(e) {
    const label = e.currentTarget.dataset.label || '';
    if (label) this.setData({ label });
  },
  openManualModal() {
    this.setData({ showManualModal: true });
  },
  closeManualModal() {
    this.setData({ showManualModal: false });
  },
  deliver(place) {
    if (!place) return;
    if (this.data.purpose) {
      if (this._delivering) return;
      if (!sameSession(this._selectionSession, currentSession(store))) {
        return error(new Error('账号已切换，请返回后重新选点'));
      }
      const { latitude, longitude } = place;
      const name = place.address || place.name;
      if (!name || !Number.isFinite(latitude) || !Number.isFinite(longitude)) return error(new Error('该地点缺少有效坐标'));
      try { coords.point(latitude, longitude); } catch (e) { return error(e); }
      this._delivering = true;
      getApp().globalData.selectedPlace = { session: this._selectionSession, purpose: this.data.purpose, location: { name, latitude, longitude, coordinateSystem: 'WGS84' } };
      wx.navigateBack({ fail: () => {
        this._delivering = false;
        getApp().globalData.selectedPlace = null;
        error(new Error('未能返回下单页，请重试'));
      } });
      return;
    }
    this.setData({
      label: place.label || this.data.label || '',
      address: place.address,
      latitude: String(place.latitude),
      longitude: String(place.longitude),
      mapPickedName: place.address || ''
    });
  },
  async choose() {
    try {
      // Consume the native/plugin result on this page so user gets a clear confirmation dock or modal state.
      const location = await picker.pickLocation({ purpose: 'favorite' });
      if (location && !location.pendingPlugin) {
        const point = fromMap(location);
        if (this.data.purpose) this.setMapPreview(point);
        else this.applyFavoritePicked(point);
      }
    } catch (e) {
      error(e);
    }
  },
  async save() {
    const d = this.data;
    const latitude = Number(d.latitude);
    const longitude = Number(d.longitude);
    if (!String(d.latitude || '').trim() || !String(d.longitude || '').trim()) return error(new Error('请先在地图选点或填写经纬度'));
    try { coords.point(latitude, longitude); } catch (e) { return error(e); }
    if (!String(d.address || '').trim()) return error(new Error('请填写地址名称'));
    if (d.purpose) {
      this.setData({ showManualModal: false });
      return this.deliver({ address: d.address.trim(), latitude, longitude });
    }
    const payload = {
      label: (d.label || '').trim() || '常用地址',
      address: d.address.trim(),
      latitude,
      longitude
    };
    if (d.editId) payload.id = d.editId;
    const res = await this.act('favorite.save', payload);
    if (res) {
      this.setData({
        showAddModal: false,
        editId: '',
        label: '',
        address: '',
        latitude: '',
        longitude: '',
        mapPickedName: ''
      });
    }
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
    if (picked?.purpose === 'favorite') {
      const point = fromMap(picked.location);
      if (this.data.purpose) this.setMapPreview(point);
      else this.applyFavoritePicked(point);
    }
  } catch (e) {
    error(e);
  }
};
Page(page);
