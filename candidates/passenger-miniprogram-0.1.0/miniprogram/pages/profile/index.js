'use strict';
const shared = require('../shared');
const { base, store, error, points, getAccountOwner } = shared;
const avatarLib = (shared && shared.avatar && typeof shared.avatar.loadAvatar === 'function')
  ? shared.avatar
  : null;
const DEFAULT_AVATAR = '/assets/avatars/avatar-male.png';

const page = base({
  data: {
    showInviteModal: false,
    showPointsModal: false,
    showRulesModal: false,
    showAvatarModal: false,
    avatarModals: [],
    avatarWechatControls: [],
    avatarImages: [{ id: 0, src: DEFAULT_AVATAR }],
    avatarSrc: DEFAULT_AVATAR,
    avatarMode: 'preset',
    avatarPreset: 'male',
    avatarLabel: '卡通男士',
    maleAvatarPath: DEFAULT_AVATAR,
    femaleAvatarPath: '/assets/avatars/avatar-female.png',
    inviteCode: '演示未启用',
    complaintCount: 0,
    pointsData: {
      totalPoints: 0,
      availablePoints: 0,
      referralStats: { invitedCount: 0, firstOrderCount: 0, totalBonusPoints: 0 },
      history: [],
      tierRules: []
    }
  },

  syncState(state) {
    const orders = (state && state.orders) || [];
    const complaintCount = orders.reduce((n, o) => n + ((o && o.complaints && o.complaints.length) || 0), 0);
    this.setData({ complaintCount });
    this.refreshAvatar();
    this.refreshPoints();
  },

  refreshAvatar() {
    if (!avatarLib) return;
    const session = avatarLib.currentSession(store);
    if (this._avatarModal && !avatarLib.sameSession(this._avatarModal.session, session)) {
      this.closeAvatarModal();
    }
    avatarLib.renderAvatar(this, avatarLib.loadAvatar(wx, session.accountKey), session);
  },

  refreshPoints() {
    try {
      const accountKey = typeof getAccountOwner === 'function' ? getAccountOwner() : null;
      if (!accountKey) {
        this.setData({ pointsData: JSON.parse(JSON.stringify(points.DEFAULT_POINTS_DATA)), inviteCode: '演示未启用' });
        return;
      }
      if (points && points.loadPointsData) {
        const pd = points.loadPointsData(typeof wx !== 'undefined' ? wx : null, accountKey);
        this.setData({ pointsData: pd });
      }
    } catch (_) {}
  },

  onOpenAvatarModal() {
    if (!avatarLib || this._avatarModal) return;
    const session = avatarLib.currentSession(store);
    if (session.authenticated && !session.accountKey) return;
    this.refreshAvatar();
    const id = (this._avatarModalId || 0) + 1;
    this._avatarModalId = id;
    const modal = { id, session };
    this._avatarModal = modal;
    this.rotateWechatControl(modal);
    this.setData({ showAvatarModal: true, avatarModals: [{ id }] });
  },

  closeAvatarModal() {
    this._avatarModal = null;
    this.setData({ showAvatarModal: false, avatarModals: [], avatarWechatControls: [] });
  },

  activeAvatarModal(e) {
    const modal = this._avatarModal;
    const id = e?.currentTarget?.dataset?.modalId;
    return modal && Number(id) === modal.id &&
      avatarLib.sameSession(modal.session, avatarLib.currentSession(store)) ? modal : null;
  },

  onCloseAvatarModal(e) {
    if (this.activeAvatarModal(e)) this.closeAvatarModal();
  },

  rotateWechatControl(modal) {
    const id = (this._avatarWechatId || 0) + 1;
    this._avatarWechatId = id;
    modal.wechatId = id;
    this.setData({ avatarWechatControls: [{ id }] });
  },

  onSelectPresetAvatar(e) {
    const modal = this.activeAvatarModal(e);
    if (!modal) return;
    modal.album = null;
    this.rotateWechatControl(modal);
    try {
      const info = avatarLib.savePresetAvatar(e.currentTarget.dataset.preset, wx, modal.session.accountKey);
      avatarLib.renderAvatar(this, info, modal.session);
      wx.showToast({ title: '已切换为' + info.label, icon: 'success' });
    } catch (err) {
      error(err);
    }
  },

  saveChosenAvatarPath(modal, rawPath, successTitle) {
    try {
      const info = avatarLib.saveTempAvatar(wx, rawPath, modal.session.accountKey);
      avatarLib.renderAvatar(this, info, modal.session);
      this.closeAvatarModal();
      wx.showToast({ title: successTitle, icon: 'success' });
    } catch (err) {
      error(err);
    }
  },

  onStartWechatAvatar(e) {
    const modal = this.activeAvatarModal(e);
    if (modal && Number(e.currentTarget.dataset.wechatId) === modal.wechatId) modal.album = null;
  },

  onChooseWechatAvatar(e) {
    const modal = this.activeAvatarModal(e);
    if (!modal || Number(e.currentTarget.dataset.wechatId) !== modal.wechatId) return;
    modal.album = null;
    this.rotateWechatControl(modal);
    const avatarUrl = e.detail?.avatarUrl;
    if (!avatarUrl) {
      wx.showToast({ title: '未获取到微信头像，请尝试从相册选择', icon: 'none' });
      return;
    }
    this.saveChosenAvatarPath(modal, avatarUrl, '已更换微信头像');
  },

  onChooseAlbumAvatar(e) {
    const modal = this.activeAvatarModal(e);
    if (!modal) return;
    this.rotateWechatControl(modal);
    const request = {};
    modal.album = request;
    const consume = () => {
      if (this._avatarModal !== modal || modal.album !== request ||
          !avatarLib.sameSession(modal.session, avatarLib.currentSession(store))) return false;
      modal.album = null;
      return true;
    };
    const onSuccess = path => {
      if (consume()) this.saveChosenAvatarPath(modal, path, '头像已更新');
    };
    const onFail = err => {
      if (consume() && !/cancel/i.test(err?.errMsg || '')) {
        error(new Error('暂时无法打开相册，请检查相册权限'));
      }
    };
    const selection = { count: 1, sourceType: ['album', 'camera'], sizeType: ['compressed'], fail: onFail };
    try {
      if (typeof wx.chooseMedia === 'function') {
        wx.chooseMedia({
          ...selection,
          mediaType: ['image'],
          success: res => onSuccess(res?.tempFiles?.[0]?.tempFilePath)
        });
      } else if (typeof wx.chooseImage === 'function') {
        wx.chooseImage({
          ...selection,
          success: res => onSuccess(res?.tempFilePaths?.[0])
        });
      } else {
        consume();
        error(new Error('当前客户端不支持从相册选图'));
      }
    } catch (err) {
      onFail(err);
    }
  },

  onAvatarImageError(e) {
    if (avatarLib) avatarLib.showImageFallback(this, e, avatarLib.currentSession(store));
  },

  goOrders() {
    wx.switchTab({
      url: '/pages/orders/index'
    });
  },

  goCoupons() {
    wx.navigateTo({
      url: '/pages/coupons/index'
    });
  },

  goSafety() {
    wx.navigateTo({
      url: '/pages/safety/index'
    });
  },

  onOpenPoints() {
    this.refreshPoints();
    this.setData({ showPointsModal: true });
  },

  onClosePoints() {
    this.setData({ showPointsModal: false });
  },

  onOpenRules() {
    this.setData({ showRulesModal: true });
  },

  onCloseRules() {
    this.setData({ showRulesModal: false });
  },

  onOpenInvite() {
    this.refreshPoints();
    const mobile = this.data.state && this.data.state.passenger && this.data.state.passenger.mobile;
    const suffix = mobile ? mobile.slice(-4) : '6688';
    this.setData({
      showInviteModal: true,
      inviteCode: 'YJX' + suffix
    });
  },

  onCloseInvite() {
    this.setData({ showInviteModal: false });
  },

  onCopyInviteCode() {
    const text = `【宜捷行开发体验】邀请您体验页面。演示邀请码 [${this.data.inviteCode}] 未接入服务端拉新，不发放乘车券、积分或其他奖励。`;
    wx.setClipboardData({
      data: text,
      success: () => {
        wx.showToast({ title: '邀请语与邀请码已复制', icon: 'success' });
        this.onCloseInvite();
      },
      fail: () => {
        wx.showToast({ title: '复制失败，请重试', icon: 'none' });
      }
    });
  },

  async logout() {
    try {
      await store.logout();
    } catch (e) {
      error(e);
    }
  }
});

const show = page.onShow;
page.onShow = function() {
  if (show) show.call(this);
  this.refreshAvatar();
};

const unload = page.onUnload;
page.onUnload = function() {
  this._avatarModal = null;
  this._avatarRendered = null;
  if (unload) unload.call(this);
};

Page(page);