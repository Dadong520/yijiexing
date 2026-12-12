'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'..');
function setup(){let epoch=0,snapshot={authenticated:true,sessionEpoch:epoch,data:{passenger:{id:'A',name:'甲'}},pending:[]},listener,unsubscribed=0,intervals=0,page,copied='';const memory=new Map();const toasts=[];const wx={getStorageSync:k=>memory.get(k),setStorageSync:(k,v)=>memory.set(k,structuredClone(v)),setClipboardData:x=>{copied=x.data;x.success();},showToast:x=>toasts.push(x),getFileSystemManager:()=>({saveFileSync:p=>'wxfile://usr/'+path.basename(p),removeSavedFile(){}})};
 const store={snapshot:()=>snapshot,subscribe:fn=>{listener=fn;fn(snapshot);return()=>unsubscribed++;},refresh:async()=>{},logout:async()=>{}};
 const points=require('../lib/points');const avatar=require('../lib/avatar');const sharedModule={exports:{}};const context={module:sharedModule,require:p=>p==='../lib/store'?store:require(path.join(root,'pages',p)),wx,console,setInterval:()=>++intervals,clearInterval(){},Object,Number,JSON,Date};vm.runInNewContext(fs.readFileSync(path.join(root,'pages/shared.js'),'utf8'),context);
 vm.runInNewContext(fs.readFileSync(path.join(root,'pages/profile/index.js'),'utf8'),{require:()=>sharedModule.exports,Page:x=>page=x,wx,JSON,console});page.data=structuredClone(page.data);page.setData=x=>Object.assign(page.data,x);return{page,points,avatar,wx,memory,toasts,change:(id,{notify=true}={})=>{epoch++;snapshot=id?{authenticated:true,sessionEpoch:epoch,data:{passenger:{id,name:id}},pending:[]}:{authenticated:false,sessionEpoch:epoch,data:{},pending:[]};if(notify)listener(snapshot);},stats:()=>({unsubscribed,intervals,copied})};}
test('profile keeps base subscription, follows stable account owner, and clears demo display on logout',()=>{const x=setup();x.points.savePointsData({...structuredClone(x.points.DEFAULT_POINTS_DATA),availablePoints:11,totalPoints:11},x.wx,'A');x.page.onShow();assert.equal(x.page.data.authenticated,true);assert.equal(x.page.data.state.passenger.id,'A');assert.equal(x.page.data.pointsData.availablePoints,11);assert.equal(x.stats().intervals,1);x.change('B');assert.equal(x.page.data.state.passenger.id,'B');assert.equal(x.page.data.pointsData.availablePoints,0);x.change(null);assert.equal(x.page.data.authenticated,false);assert.equal(x.page.data.pointsData.availablePoints,0);x.page.onHide();assert.equal(x.stats().unsubscribed,1);});
test('copied invitation explains inactive rewards and does not promise registration credit',()=>{const x=setup();x.page.onShow();x.page.onCopyInviteCode();assert.match(x.stats().copied,/未接入/);assert.match(x.stats().copied,/不发放/);assert.doesNotMatch(x.stats().copied,/注册即送/);});
function avatarEvent(page, { detail, ...dataset } = {}) {
  return { currentTarget: { dataset: {
    modalId: page.data.avatarModals[0]?.id,
    wechatId: page.data.avatarWechatControls[0]?.id,
    imageId: page.data.avatarImages[0].id,
    ...dataset
  } }, detail };
}

test('profile avatar defaults to cartoon male and stays isolated across account switches and logout', () => {
  const x = setup();
  x.page.onShow();
  assert.equal(x.page.data.avatarSrc, '/assets/avatars/avatar-male.png');
  x.page.onOpenAvatarModal();
  x.page.onSelectPresetAvatar(avatarEvent(x.page, { preset: 'female' }));
  assert.equal(x.page.data.avatarSrc, '/assets/avatars/avatar-female.png');
  x.page.onChooseWechatAvatar(avatarEvent(x.page, { detail: { avatarUrl: 'wxfile://tmp/wechat_a.png' } }));
  assert.equal(x.page.data.avatarSrc, 'wxfile://usr/wechat_a.png');
  assert.equal(x.page.data.showAvatarModal, false);

  x.change('B');
  assert.equal(x.page.data.avatarSrc, '/assets/avatars/avatar-male.png');
  x.change('A');
  assert.equal(x.page.data.avatarSrc, 'wxfile://usr/wechat_a.png');
  x.change(null);
  assert.equal(x.page.data.avatarSrc, '/assets/avatars/avatar-male.png');
});

test('old native and album completions cannot write after A to B to A while profile is detached', () => {
  const x = setup();
  let album;
  x.wx.chooseMedia = options => { album = options; };
  x.page.onShow();
  x.page.onOpenAvatarModal();
  x.page.onChooseAlbumAvatar(avatarEvent(x.page));
  const oldNative = avatarEvent(x.page, { detail: { avatarUrl: 'wxfile://tmp/late-native.png' } });
  x.page.onHide();
  x.change('B', { notify: false });
  album.success({ tempFiles: [{ tempFilePath: 'wxfile://tmp/late-album.png' }] });
  x.change('A', { notify: false });
  album.success({ tempFiles: [{ tempFilePath: 'wxfile://tmp/late-album.png' }] });
  x.page.onChooseWechatAvatar(oldNative);
  x.page.onShow();
  assert.equal(x.page.data.showAvatarModal, false);
  for (const id of ['A', 'B', null]) assert.equal(x.memory.has(x.avatar.getStorageKey(id)), false);
  assert.equal(x.toasts.length, 0);
});

test('reopened modal and newer pickers reject old callbacks and accept the current result once', () => {
  const x = setup();
  const albums = [];
  x.wx.chooseImage = options => albums.push(options);
  x.page.onShow();
  x.page.onOpenAvatarModal();
  const old = avatarEvent(x.page, { detail: { avatarUrl: 'wxfile://tmp/stale.png' } });
  x.page.onChooseAlbumAvatar(avatarEvent(x.page));
  x.page.onCloseAvatarModal(avatarEvent(x.page));
  x.page.onOpenAvatarModal();
  x.page.onCloseAvatarModal(old);
  x.page.onChooseWechatAvatar(old);
  albums[0].fail({ errMsg: 'old failure' });
  assert.equal(x.page.data.showAvatarModal, true);
  assert.equal(x.memory.has(x.avatar.getStorageKey('A')), false);
  assert.equal(x.toasts.length, 0);

  x.page.onChooseAlbumAvatar(avatarEvent(x.page));
  const latest = avatarEvent(x.page, { detail: { avatarUrl: 'wxfile://tmp/latest.png' } });
  x.page.onStartWechatAvatar(latest);
  albums[1].success({ tempFilePaths: ['wxfile://tmp/older.png'] });
  assert.equal(x.memory.has(x.avatar.getStorageKey('A')), false);
  x.page.onChooseWechatAvatar(latest);
  x.page.onChooseWechatAvatar(latest);
  assert.equal(x.page.data.avatarSrc, 'wxfile://usr/latest.png');
  assert.equal(x.toasts.length, 1);
});

test('image error events are scoped to the exact displayed image and never rewrite its record', () => {
  const x = setup();
  x.avatar.saveCustomAvatar('wxfile://usr/original.png', x.wx, 'A');
  x.page.onShow();
  const original = avatarEvent(x.page);
  x.change('B');
  x.change('A');
  x.page.onAvatarImageError(original);
  assert.equal(x.page.data.avatarSrc, 'wxfile://usr/original.png');

  const replaced = avatarEvent(x.page);
  x.avatar.saveCustomAvatar('wxfile://usr/new.png', x.wx, 'A');
  x.page.refreshAvatar();
  x.page.onAvatarImageError(replaced);
  assert.equal(x.page.data.avatarSrc, 'wxfile://usr/new.png');

  x.page.onAvatarImageError(avatarEvent(x.page));
  x.page.refreshAvatar();
  assert.equal(x.page.data.avatarSrc, '/assets/avatars/avatar-male.png');
  assert.equal(x.avatar.loadAvatar(x.wx, 'A').src, 'wxfile://usr/new.png');
});

test('file and metadata write failures keep previous avatar and show no success', () => {
  const x = setup();
  const previous = x.avatar.saveCustomAvatar('wxfile://usr/previous.png', x.wx, 'A');
  x.page.onShow();
  x.page.onOpenAvatarModal();
  const filesystem = x.wx.getFileSystemManager;
  x.wx.getFileSystemManager = () => ({ saveFileSync() { throw new Error('fs quota'); } });
  const pick = { detail: { avatarUrl: 'wxfile://tmp/replacement.png' } };
  x.page.onChooseWechatAvatar(avatarEvent(x.page, pick));
  x.wx.getFileSystemManager = filesystem;
  x.wx.setStorageSync = () => { throw new Error('storage quota'); };
  x.page.onChooseWechatAvatar(avatarEvent(x.page, pick));
  x.page.onSelectPresetAvatar(avatarEvent(x.page, { preset: 'female' }));
  assert.equal(x.page.data.showAvatarModal, true);
  assert.equal(x.page.data.avatarSrc, previous.src);
  assert.deepEqual(x.avatar.loadAvatar(x.wx, 'A'), previous);
  assert.deepEqual(x.toasts.map(t => t.icon), ['none', 'none', 'none']);
});
