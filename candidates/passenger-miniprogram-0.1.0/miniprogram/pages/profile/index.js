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

  applyAvatarInfo(info) {
    const next = info || { mode: 'preset', preset: 'male', src: DEFAULT_AVATAR, label: '卡通男士' };
    this.setData({
      avatarSrc: next.src || DEFAULT_AVATAR,
      avatarMode: next.mode || 'preset',
      avatarPreset: next.preset || 'male',
      avatarLabel: next.label || '卡通男士'
    });
  },

  refreshAvatar() {
    try {
      const accountKey = typeof getAccountOwner === 'function' ? getAccountOwner() : null;
      if (!avatarLib) {
        this.applyAvatarInfo(null);
        return;
      }
      const wxPlatform = typeof wx !== 'undefined' ? wx : null;
      this.applyAvatarInfo(avatarLib.loadAvatar(wxPlatform, accountKey));
    } catch (_) {
      this.applyAvatarInfo(null);
    }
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
    this.refreshAvatar();
    this.setData({ showAvatarModal: true });
  },

  onCloseAvatarModal() {
    this.setData({ showAvatarModal: false });
  },

  onSelectPresetAvatar(e) {
    const preset = e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.preset;
    const presetKey = preset === 'female' ? 'female' : 'male';
    const accountKey = typeof getAccountOwner === 'function' ? getAccountOwner() : null;
    const wxPlatform = typeof wx !== 'undefined' ? wx : null;
    const info = avatarLib
      ? avatarLib.savePresetAvatar(presetKey, wxPlatform, accountKey)
      : {
          mode: 'preset',
          preset: presetKey,
          src: presetKey === 'female' ? '/assets/avatars/avatar-female.png' : DEFAULT_AVATAR,
          label: presetKey === 'female' ? '卡通女士' : '卡通男士'
        };
    this.applyAvatarInfo(info);
    if (wxPlatform && typeof wxPlatform.showToast === 'function') {
      wxPlatform.showToast({ title: '已切换为' + info.label, icon: 'success' });
    }
  },

  saveChosenAvatarPath(rawPath, successTitle) {
    const accountKey = typeof getAccountOwner === 'function' ? getAccountOwner() : null;
    const wxPlatform = typeof wx !== 'undefined' ? wx : null;
    try {
      const persisted = avatarLib ? avatarLib.persistTempAvatar(wxPlatform, rawPath) : String(rawPath || '').trim();
      if (!persisted) throw new Error('头像图片路径无效，请重新选择');
      const info = avatarLib
        ? avatarLib.saveCustomAvatar(persisted, wxPlatform, accountKey)
        : { mode: 'custom', preset: this.data.avatarPreset || 'male', src: persisted, label: '自定义头像' };
      this.applyAvatarInfo(info);
      this.setData({ showAvatarModal: false });
      if (wxPlatform && typeof wxPlatform.showToast === 'function') {
        wxPlatform.showToast({ title: successTitle || '头像已更换', icon: 'success' });
      }
    } catch (err) {
      error(err);
    }
  },

  onChooseWechatAvatar(e) {
    const avatarUrl = e && e.detail && e.detail.avatarUrl;
    if (!avatarUrl) {
      if (typeof wx !== 'undefined' && wx.showToast) {
        wx.showToast({ title: '未获取到微信头像，请尝试从相册选择', icon: 'none' });
      }
      return;
    }
    this.saveChosenAvatarPath(avatarUrl, '已更换微信头像');
  },

  onChooseAlbumAvatar() {
    const wxPlatform = typeof wx !== 'undefined' ? wx : null;
    if (!wxPlatform) return;
    const onFail = err => {
      const msg = (err && err.errMsg) || '';
      if (/cancel/i.test(msg)) return;
      error(new Error('暂时无法打开相册，请检查小程序相册权限'));
    };
    if (typeof wxPlatform.chooseMedia === 'function') {
      wxPlatform.chooseMedia({
        count: 1,
        mediaType: ['image'],
        sourceType: ['album', 'camera'],
        sizeType: ['compressed'],
        success: res => {
          const path = res && res.tempFiles && res.tempFiles[0] && res.tempFiles[0].tempFilePath;
          if (path) this.saveChosenAvatarPath(path, '头像已更新');
        },
        fail: onFail
      });
    } else if (typeof wxPlatform.chooseImage === 'function') {
      wxPlatform.chooseImage({
        count: 1,
        sizeType: ['compressed'],
        sourceType: ['album', 'camera'],
        success: res => {
          const path = res && res.tempFilePaths && res.tempFilePaths[0];
          if (path) this.saveChosenAvatarPath(path, '头像已更新');
        },
        fail: onFail
      });
    } else {
      error(new Error('当前客户端不支持从相册选图'));
    }
  },

  onAvatarImageError() {
    if (this.data.avatarMode !== 'custom') return;
    const accountKey = typeof getAccountOwner === 'function' ? getAccountOwner() : null;
    const wxPlatform = typeof wx !== 'undefined' ? wx : null;
    const info = avatarLib ? avatarLib.resetToPreset(wxPlatform, accountKey) : null;
    this.applyAvatarInfo(info);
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

Page(page);