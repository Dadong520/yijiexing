'use strict';
const { base, store, error } = require('../shared');

Page(base({
  data: { mobile: '', code: '', simulation: '', openHelp: false },
  toggleHelp() {
    this.setData({ openHelp: !this.data.openHelp });
  },
  onMobileInput(e) {
    this.setData({ mobile: e.detail.value, code: '', simulation: '' });
  },
  async sendCode() {
    const mobile = this.data.mobile;
    if (!/^1\d{10}$/.test(mobile)) return error(new Error('请输入白名单手机号'));
    try {
      const result = await store.sendCode(mobile);
      if (this.data.mobile === mobile) {
        this.setData({ simulation: '模拟验证码：' + result.verificationCode + '（未发送真实短信）' });
      }
    } catch (e) {
      error(e);
    }
  },
  async submit() {
    if (!/^1\d{10}$/.test(this.data.mobile) || !/^\d{6}$/.test(this.data.code)) {
      return error(new Error('请核对手机号及 6 位模拟验证码'));
    }
    try {
      await store.login(this.data.mobile, this.data.code);
      this.setData({ simulation: '', code: '' });
      wx.switchTab({ url: '/pages/home/index' });
    } catch (e) {
      error(e);
    }
  }
}));
