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
  if (p) {
    try {
      p.setStorageSync(getStorageKey(accountKey), {
        mode: resolved.mode,
        preset: resolved.preset,
        customPath: resolved.customPath
      });
    } catch (_) {}
  }
  return resolved;
}

function savePresetAvatar(preset, wxPlatform, accountKey) {
  const presetKey = preset === 'female' ? 'female' : DEFAULT_PRESET;
  return saveAvatarRecord({ mode: 'preset', preset: presetKey, customPath: '' }, wxPlatform, accountKey);
}

function saveCustomAvatar(filePath, wxPlatform, accountKey) {
  if (!isSafeCustomPath(filePath)) {
    throw new Error('头像图片路径无效，请重新选择');
  }
  const current = loadAvatar(wxPlatform, accountKey);
  return saveAvatarRecord({
    mode: 'custom',
    preset: current.preset,
    customPath: filePath.trim()
  }, wxPlatform, accountKey);
}

function persistTempAvatar(wxPlatform, tempFilePath) {
  if (!isSafeCustomPath(tempFilePath)) {
    throw new Error('头像图片路径无效，请重新选择');
  }
  const cleanPath = tempFilePath.trim();
  const p = wxPlatform || (typeof wx !== 'undefined' ? wx : null);
  try {
    if (p && typeof p.getFileSystemManager === 'function') {
      const fsm = p.getFileSystemManager();
      if (fsm && typeof fsm.saveFileSync === 'function') {
        const saved = fsm.saveFileSync(cleanPath);
        if (isSafeCustomPath(saved)) return saved.trim();
      }
    }
  } catch (_) {}
  return cleanPath;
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
  persistTempAvatar,
  resetToPreset
};
