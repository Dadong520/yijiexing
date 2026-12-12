'use strict';

const STORAGE_BASE_KEY = 'yijiexing.avatar.v1';
const DEFAULT_PRESET = 'male';

const PRESETS = {
  male: {
    key: 'male',
    label: '卡通男士',
    path: '/assets/avatars/avatar-male.png'
  },
  female: {
    key: 'female',
    label: '卡通女士',
    path: '/assets/avatars/avatar-female.png'
  }
};

function getStorageKey(accountKey) {
  if (!accountKey || accountKey === 'anonymous') {
    return `${STORAGE_BASE_KEY}.guest`;
  }
  return `${STORAGE_BASE_KEY}.${accountKey}`;
}

function getStorage(wxPlatform) {
  const p = wxPlatform || (typeof wx !== 'undefined' ? wx : null);
  if (!p || typeof p.getStorageSync !== 'function' || typeof p.setStorageSync !== 'function') {
    return null;
  }
  return p;
}

function isSafeCustomPath(value) {
  if (typeof value !== 'string') return false;
  const trimmed = value.trim();
  if (!trimmed || trimmed.length > 512) return false;
  if (/[\r\n\0]/.test(trimmed)) return false;
  if (/^(javascript|vbscript|data):/i.test(trimmed)) return false;
  return true;
}

function resolveAvatar(raw) {
  const presetKey = raw && raw.preset === 'female' ? 'female' : DEFAULT_PRESET;
  const presetInfo = PRESETS[presetKey];
  if (raw && raw.mode === 'custom' && isSafeCustomPath(raw.customPath)) {
    const customPath = raw.customPath.trim();
    return {
      mode: 'custom',
      preset: presetKey,
      customPath,
      src: customPath,
      label: '自定义头像'
    };
  }
  return {
    mode: 'preset',
    preset: presetKey,
    customPath: '',
    src: presetInfo.path,
    label: presetInfo.label
  };
}

function loadAvatar(wxPlatform, accountKey) {
  const p = getStorage(wxPlatform);
  if (!p) return resolveAvatar(null);
  try {
    const raw = p.getStorageSync(getStorageKey(accountKey));
    return resolveAvatar(raw);
  } catch (_) {
    return resolveAvatar(null);
  }
}

function saveAvatarRecord(record, wxPlatform, accountKey) {
  const resolved = resolveAvatar(record);
  const p = getStorage(wxPlatform);
  if (!p) throw new Error('头像设置保存失败，请重试');
  try {
    p.setStorageSync(getStorageKey(accountKey), {
      mode: resolved.mode,
      preset: resolved.preset,
      customPath: resolved.customPath
    });
  } catch (_) {
    throw new Error('头像设置保存失败，请重试');
  }
  return resolved;
}

function savePresetAvatar(preset, wxPlatform, accountKey) {
  const presetKey = preset === 'female' ? 'female' : DEFAULT_PRESET;
  return saveAvatarRecord({ mode: 'preset', preset: presetKey, customPath: '' }, wxPlatform, accountKey);
}

function readAvatarForSave(wxPlatform, accountKey) {
  const p = getStorage(wxPlatform);
  if (!p) throw new Error('头像设置读取失败，请重试');
  try {
    return resolveAvatar(p.getStorageSync(getStorageKey(accountKey)));
  } catch (_) {
    throw new Error('头像设置读取失败，请重试');
  }
}

function saveCustomAvatar(filePath, wxPlatform, accountKey) {
  if (!isSafeCustomPath(filePath)) {
    throw new Error('头像图片路径无效，请重新选择');
  }
  const current = readAvatarForSave(wxPlatform, accountKey);
  return saveAvatarRecord({
    mode: 'custom',
    preset: current.preset,
    customPath: filePath.trim()
  }, wxPlatform, accountKey);
}

function saveTempAvatar(wxPlatform, tempFilePath, accountKey) {
  if (!isSafeCustomPath(tempFilePath)) {
    throw new Error('头像图片路径无效，请重新选择');
  }
  const current = readAvatarForSave(wxPlatform, accountKey);
  const cleanPath = tempFilePath.trim();
  let fsm;
  let saved;
  try {
    fsm = wxPlatform.getFileSystemManager();
    saved = fsm.saveFileSync(cleanPath);
  } catch (_) {
    throw new Error('头像图片保存失败，请清理本机存储空间后重试');
  }
  if (!isSafeCustomPath(saved) || saved.trim() === cleanPath || /^(?:wxfile|https?):\/\/tmp(?:[./_-]|$)/i.test(saved.trim())) {
    throw new Error('头像图片保存失败，请重新选择');
  }
  saved = saved.trim();
  try {
    return saveAvatarRecord({
      mode: 'custom',
      preset: current.preset,
      customPath: saved
    }, wxPlatform, accountKey);
  } catch (err) {
    // The previous record still owns its file. Only discard the new, unreferenced file.
    if (saved !== current.customPath) {
      try { fsm.removeSavedFile({ filePath: saved }); } catch (_) {}
    }
    throw err;
  }
}

function currentSession(store) {
  const snap = store.snapshot();
  const accountKey = snap.authenticated && (snap.data?.passenger?.id || snap.data?.passengerId);
  return { accountKey: accountKey || null, epoch: snap.sessionEpoch, authenticated: snap.authenticated };
}

function sameSession(first, second) {
  return first.epoch === second.epoch && first.accountKey === second.accountKey &&
    first.authenticated === second.authenticated;
}

function showImage(page, rendered, info) {
  const id = (page._avatarImageId || 0) + 1;
  page._avatarImageId = id;
  rendered.id = id;
  page.setData({
    avatarImages: [{ id, src: info.src }],
    avatarSrc: info.src,
    avatarMode: info.mode,
    avatarPreset: info.preset,
    avatarLabel: info.label
  });
}

function renderAvatar(page, info, session) {
  const previous = page._avatarRendered;
  if (previous && sameSession(previous.session, session) && previous.info.src === info.src &&
      previous.info.mode === info.mode && previous.info.preset === info.preset) return;
  const rendered = { session, info };
  page._avatarRendered = rendered;
  showImage(page, rendered, info);
}

function showImageFallback(page, event, session) {
  const rendered = page._avatarRendered;
  const imageId = event?.currentTarget?.dataset?.imageId;
  if (!rendered || page.data.avatarMode !== 'custom' || Number(imageId) !== rendered.id ||
      !sameSession(session, rendered.session)) return;
  showImage(page, rendered, resolveAvatar({ preset: rendered.info.preset }));
}

function resetToPreset(wxPlatform, accountKey) {
  const current = loadAvatar(wxPlatform, accountKey);
  return savePresetAvatar(current.preset, wxPlatform, accountKey);
}

module.exports = {
  STORAGE_BASE_KEY,
  DEFAULT_PRESET,
  PRESETS,
  getStorageKey,
  isSafeCustomPath,
  resolveAvatar,
  loadAvatar,
  savePresetAvatar,
  saveCustomAvatar,
  saveTempAvatar,
  currentSession,
  sameSession,
  renderAvatar,
  showImageFallback,
  resetToPreset
};
