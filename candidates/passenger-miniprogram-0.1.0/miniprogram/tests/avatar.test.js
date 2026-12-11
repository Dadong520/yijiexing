'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const avatar = require('../lib/avatar');

function makeMockWx({ failSaveFile = false } = {}) {
  const store = new Map();
  return {
    store,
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
          return 'wxfile://usr/saved_' + path.basename(tempPath);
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

test('persistTempAvatar prefers saveFileSync and falls back safely when filesystem throws', () => {
  const wxOk = makeMockWx({ failSaveFile: false });
  assert.equal(avatar.persistTempAvatar(wxOk, 'wxfile://tmp/pick.jpg'), 'wxfile://usr/saved_pick.jpg');

  const wxFail = makeMockWx({ failSaveFile: true });
  assert.equal(avatar.persistTempAvatar(wxFail, 'wxfile://tmp/pick.jpg'), 'wxfile://tmp/pick.jpg');
});
