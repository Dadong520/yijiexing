'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const avatar = require('../lib/avatar');

function makeMockWx({ failSaveFile = false, savedPath } = {}) {
  const store = new Map();
  const removed = [];
  return {
    store,
    removed,
    getStorageSync(key) {
      return store.has(key) ? structuredClone(store.get(key)) : '';
    },
    setStorageSync(key, value) {
      store.set(key, structuredClone(value));
    },
    getFileSystemManager() {
      return {
        saveFileSync(tempPath) {
          if (failSaveFile) throw new Error('fs quota');
          return savedPath ?? 'wxfile://usr/saved_' + path.basename(tempPath);
        },
        removeSavedFile({ filePath }) {
          removed.push(filePath);
        }
      };
    }
  };
}

test('avatar defaults to cartoon male preset and switches cleanly to female and custom', () => {
  const root = path.resolve(__dirname, '..');
  assert.ok(fs.existsSync(path.join(root, 'assets/avatars/avatar-male.png')));
  assert.ok(fs.existsSync(path.join(root, 'assets/avatars/avatar-female.png')));

  const wxMock = makeMockWx();
  const initial = avatar.loadAvatar(wxMock, 'U1');
  assert.equal(initial.mode, 'preset');
  assert.equal(initial.preset, 'male');
  assert.equal(initial.src, '/assets/avatars/avatar-male.png');
  assert.equal(initial.label, '卡通男士');

  const female = avatar.savePresetAvatar('female', wxMock, 'U1');
  assert.equal(female.mode, 'preset');
  assert.equal(female.preset, 'female');
  assert.equal(female.src, '/assets/avatars/avatar-female.png');
  assert.equal(avatar.loadAvatar(wxMock, 'U1').src, '/assets/avatars/avatar-female.png');

  const custom = avatar.saveCustomAvatar('wxfile://usr/my_photo.jpg', wxMock, 'U1');
  assert.equal(custom.mode, 'custom');
  assert.equal(custom.src, 'wxfile://usr/my_photo.jpg');
  assert.equal(avatar.loadAvatar(wxMock, 'U1').src, 'wxfile://usr/my_photo.jpg');

  const reset = avatar.resetToPreset(wxMock, 'U1');
  assert.equal(reset.mode, 'preset');
  assert.equal(reset.preset, 'female');
  assert.equal(reset.src, '/assets/avatars/avatar-female.png');
});

test('avatar storage isolates accounts A, B, and guest and rejects unsafe custom paths', () => {
  const wxMock = makeMockWx();
  avatar.saveCustomAvatar('wxfile://usr/alice.png', wxMock, 'A');
  avatar.savePresetAvatar('female', wxMock, 'B');

  assert.equal(avatar.loadAvatar(wxMock, 'A').src, 'wxfile://usr/alice.png');
  assert.equal(avatar.loadAvatar(wxMock, 'B').src, '/assets/avatars/avatar-female.png');
  assert.equal(avatar.loadAvatar(wxMock, null).src, '/assets/avatars/avatar-male.png');

  assert.throws(() => avatar.saveCustomAvatar('javascript:alert(1)', wxMock, 'A'), /无效/);
  assert.throws(() => avatar.saveCustomAvatar('   ', wxMock, 'A'), /无效/);
  assert.equal(avatar.resolveAvatar({ mode: 'custom', preset: 'male', customPath: 'data:text/html,x' }).src, '/assets/avatars/avatar-male.png');
});

test('custom avatar publishes only a permanent path after both writes succeed', () => {
  const picked = 'wxfile://tmp/pick.jpg';
  const saved = 'wxfile://usr/saved_pick.jpg';
  const wxOk = makeMockWx();
  const updated = avatar.saveTempAvatar(wxOk, picked, 'A');
  assert.equal(updated.src, saved);
  assert.equal(avatar.loadAvatar(wxOk, 'A').src, saved);
  for (const wx of [makeMockWx({ failSaveFile: true }), makeMockWx({ savedPath: picked }),
    makeMockWx({ savedPath: 'http://tmp/also-temporary.jpg' }), makeMockWx({ savedPath: '' })]) {
    const previous = avatar.savePresetAvatar('female', wx, 'A');
    assert.throws(() => avatar.saveTempAvatar(wx, picked, 'A'), /头像图片保存失败/);
    assert.deepEqual(avatar.loadAvatar(wx, 'A'), previous);
  }
});

test('metadata failures discard only the new file and preserve the previous record', () => {
  const wx = makeMockWx();
  const previous = avatar.saveCustomAvatar('wxfile://usr/previous.png', wx, 'A');
  wx.setStorageSync = () => { throw new Error('storage quota'); };
  assert.throws(() => avatar.saveTempAvatar(wx, 'wxfile://tmp/pick.jpg', 'A'), /头像设置保存失败/);
  assert.deepEqual(avatar.loadAvatar(wx, 'A'), previous);
  assert.deepEqual(wx.removed, ['wxfile://usr/saved_pick.jpg']);

  wx.getStorageSync = () => { throw new Error('read error'); };
  assert.throws(() => avatar.saveTempAvatar(wx, 'wxfile://tmp/other.jpg', 'A'), /头像设置读取失败/);
  assert.deepEqual(wx.removed, ['wxfile://usr/saved_pick.jpg']);
});

test('avatar session keeps its epoch across refresh and changes on A to B to A logins', async () => {
  const { createStore } = require('../lib/store');
  let account = 'A';
  const wx = makeMockWx();
  const store = createStore({ wx, api: {
    async request(op, body) {
      if (op === 'login') account = body.mobile;
      return { token: 'test-session', passenger: { id: account } };
    }
  } });
  await store.login('A', '111111');
  const firstA = avatar.currentSession(store);
  await store.refresh();
  assert.equal(avatar.sameSession(firstA, avatar.currentSession(store)), true);
  await store.logout();
  await store.login('B', '111111');
  await store.login('A', '111111');
  const finalA = avatar.currentSession(store);
  assert.equal(finalA.accountKey, firstA.accountKey);
  assert.equal(avatar.sameSession(firstA, finalA), false);
});
