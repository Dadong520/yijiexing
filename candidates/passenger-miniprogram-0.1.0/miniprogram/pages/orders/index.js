'use strict';
const { base, decorate } = require('../shared');
const filters = [
  { id: 'ALL', label: '全部' },
  { id: 'ACTIVE', label: '进行中' },
  { id: 'DONE', label: '已完成' },
  { id: 'CANCELLED', label: '已取消' }
];

function matches(order, filter) {
  if (filter === 'ALL') return true;
  if (filter === 'ACTIVE') return !['DONE', 'CANCELLED'].includes(order.stage);
  return order.stage === filter;
}

Page(base({
  data: { filter: 'ALL', filterTabs: filters, visibleOrders: [] },
  syncState(state) {
    const orders = state.orders || [];
    this.setData({
      filterTabs: filters.map(filter => ({
        ...filter,
        count: orders.filter(order => matches(order, filter.id)).length
      })),
      visibleOrders: orders.filter(order => matches(order, this.data.filter)).map(decorate)
    });
  },
  selectFilter(e) {
    const filter = e.currentTarget.dataset.filter;
    if (!filters.some(item => item.id === filter)) return;
    this.setData({ filter });
    this.syncState(this.data.state);
  },
  open(e) {
    wx.navigateTo({ url: '/pages/order-detail/index?id=' + encodeURIComponent(e.currentTarget.dataset.id) });
  }
}));
