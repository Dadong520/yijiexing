'use strict';
const { base, store, error, modal, decorate } = require('../shared');

Page(base({
  data: {
    section: 'profile',
    name: '',
    mobile: '',
    title: '',
    taxNumber: '',
    email: '',
    invoiceType: 'PERSONAL',
    content: '',
    editId: '',
    titleId: '',
    titleLabel: '请选择抬头',
    regionId: '',
    eligibleOrders: [],
    complaintRecords: [],
    showRiderModal: false,
    showTitleModal: false
  },

  onLoad(q) {
    this.setData({ section: (q && q.section) || 'profile' });
  },

  syncState(s) {
    const ops = require('../../lib/operations');
    const orders = (s && s.orders) || [];
    const eligibleOrders = orders
      .filter(o => o.stage === 'DONE' && o.paid && !((s && s.invoices) || []).some(i => i.orderId === o.id) && ops.invoiceEnabled(s, o))
      .map(o => decorate(o));

    const titles = (s && s.invoiceTitles) || [];
    const selectedTitle = titles.find(t => t.id === this.data.titleId);
    const titleId = selectedTitle?.id || '';
    const titleLabel = selectedTitle?.title || (titles.length ? '请选择抬头' : '请先添加抬头');

    const complaintRecords = [];
    for (const raw of orders) {
      const o = decorate(raw);
      for (const c of (o.complaints || [])) {
        complaintRecords.push({
          id: c.id || '',
          orderId: o.id || '',
          origin: o.origin || '起点',
          destination: o.destinationPending ? '目的地待补充' : (o.destination || '终点'),
          fareText: o.fareText || '',
          driverName: (o.driver && o.driver.name) || '',
          driverPlate: (o.driver && o.driver.plate) || '',
          reason: c.reason || '行程服务问题',
          content: c.content || '',
          status: c.status || 'PENDING',
          statusText: c.statusText || (c.status === 'REPLIED' ? '已回复' : '等待处理'),
          reply: c.reply || '',
          attachmentsCount: (c.attachments && c.attachments.length) || 0,
          createdAt: c.createdAt || '',
          createdAtText: c.createdAtText || ''
        });
      }
    }
    complaintRecords.sort((a, b) => {
      const ta = Date.parse(a.createdAt || '') || 0;
      const tb = Date.parse(b.createdAt || '') || 0;
      return tb - ta;
    });

    this.setData({ eligibleOrders, complaintRecords, titleId, titleLabel });
  },

  async saveProfile() {
    const p = {};
    if (this.data.name) p.name = this.data.name;
    if (this.data.regionId) p.city = this.data.regionId;
    await this.act('profile.update', p);
  },

  city(e) {
    const r = this.data.state.regions[Number(e.detail.value)];
    if (!r) return;
    if (!r.enabled) return error(new Error('该城市当前未开放'));
    this.setData({ regionId: r.id, regionName: r.name });
  },

  openRiderModal() {
    this.setData({ showRiderModal: true, editId: '', name: '', mobile: '' });
  },

  closeRiderModal() {
    this.setData({ showRiderModal: false, editId: '', name: '', mobile: '' });
  },

  async saveRider() {
    const name = (this.data.name == null ? '' : '' + this.data.name).trim();
    const mobile = (this.data.mobile == null ? '' : '' + this.data.mobile).trim();
    if (!name) return error(new Error('请填写乘车人姓名'));
    if (!/^1\d{10}$/.test(mobile)) return error(new Error('乘车人手机号须为11位数字'));
    const payload = Object.assign({ name, mobile }, this.data.editId ? { id: this.data.editId } : {});
    const r = await this.act('rider.save', payload);
    if (r) this.setData({ name: '', mobile: '', editId: '', showRiderModal: false });
  },

  editRider(e) {
    const r = ((this.data.state && this.data.state.riders) || []).find(item => item.id === e.currentTarget.dataset.id);
    if (!r) return;
    this.setData({ name: r.name, mobile: r.mobile, editId: r.id, showRiderModal: true });
  },

  async removeRider(e) {
    if (await modal('删除乘车人', '历史行程中的乘车人信息仍保留。')) {
      await this.act('rider.remove', { id: e.currentTarget.dataset.id });
    }
  },

  openTitleModal() {
    this.setData({
      showTitleModal: true,
      editId: '',
      invoiceType: 'PERSONAL',
      title: '',
      taxNumber: '',
      email: ''
    });
  },

  closeTitleModal() {
    this.setData({ showTitleModal: false, editId: '', title: '', taxNumber: '', email: '' });
  },

  invoiceType(e) {
    this.setData({ invoiceType: e.currentTarget.dataset.type });
  },

  async saveTitle() {
    const p = {
      type: this.data.invoiceType,
      title: (this.data.title == null ? '' : '' + this.data.title).trim(),
      taxNumber: (this.data.taxNumber == null ? '' : '' + this.data.taxNumber).trim(),
      email: (this.data.email == null ? '' : '' + this.data.email).trim()
    };
    if (this.data.editId) p.id = this.data.editId;
    const r = await this.act('invoice.title.save', p);
    if (r) this.setData({ editId: '', title: '', taxNumber: '', email: '', showTitleModal: false });
  },

  editTitle(e) {
    const t = ((this.data.state && this.data.state.invoiceTitles) || []).find(item => item.id === e.currentTarget.dataset.id);
    if (!t) return;
    this.setData({
      editId: t.id,
      invoiceType: t.type,
      title: t.title,
      taxNumber: t.taxNumber || '',
      email: t.email || '',
      showTitleModal: true
    });
  },

  removeTitle(e) {
    this.act('invoice.title.remove', { id: e.currentTarget.dataset.id });
  },

  selectTitleChip(e) {
    const id = e.currentTarget.dataset.id;
    const t = ((this.data.state && this.data.state.invoiceTitles) || []).find(item => item.id === id);
    if (!t) return;
    this.setData({ titleId: t.id, titleLabel: t.title });
  },

  titlePick(e) {
    const titles = (this.data.state && this.data.state.invoiceTitles) || [];
    const t = titles[Number(e.detail.value)];
    if (!t) return;
    this.setData({ titleId: t.id, titleLabel: t.title });
  },

  async apply(e) {
    const state = this.data.state || (store.snapshot().data || {});
    const id = e.currentTarget.dataset.id;
    const order = (state.orders || []).find(o => o.id === id);
    if (order && !require('../../lib/operations').invoiceEnabled(state, order)) {
      return error(new Error('此订单服务地区已关闭新的模拟开票申请'));
    }
    if (!order) return error(new Error('订单尚未同步，请刷新后重试'));
    const title = (state.invoiceTitles || []).find(t => t.id === this.data.titleId);
    if (!title) return error(new Error('请先选择发票抬头'));
    if (!await modal('申请模拟开票回执', '抬头：' + title.title + '。仅生成体验回执，不能报销，也不会实际发送邮件。')) return;
    const latestState = this.data.state || (store.snapshot().data || {});
    const current = (latestState.invoiceTitles || []).find(t => t.id === title.id);
    if (!current || ['title', 'type', 'taxNumber', 'email'].some(key => current[key] !== title[key])) {
      return error(new Error('发票抬头已变化，请重新选择'));
    }
    await this.act('invoice.apply', { orderId: id, titleId: title.id });
  },

  async selectCompany(e) {
    await this.act('ops.company.select', { companyId: e.currentTarget.dataset.id || null });
  },

  async callCompany() {
    try {
      await require('../../lib/operations').dialCompany(wx, this.data.state.operations && this.data.state.operations.company);
    } catch (e) {
      error(e);
    }
  },

  async feedback() {
    const r = await this.act('feedback.submit', { content: this.data.content });
    if (r) this.setData({ content: '' });
  },

  unblock(e) {
    this.act('order.unblockDriver', { driverId: e.currentTarget.dataset.id });
  },

  copyReference(e) {
    const code = e.currentTarget.dataset.code;
    if (code && typeof wx !== 'undefined' && wx.setClipboardData) {
      wx.setClipboardData({ data: '' + code });
    }
  },

  openOrder(e) {
    const id = e.currentTarget.dataset.id;
    if (id) wx.navigateTo({ url: '/pages/order-detail/index?id=' + encodeURIComponent(id) });
  }
}));