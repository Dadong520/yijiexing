'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path');
const root=path.resolve(__dirname,'..');
function setup(){let snapshot={authenticated:true,data:{passenger:{id:'A',name:'甲'}},pending:[]},listener,unsubscribed=0,intervals=0,page,copied='';const memory=new Map();const wx={getStorageSync:k=>memory.get(k),setStorageSync:(k,v)=>memory.set(k,structuredClone(v)),setClipboardData:x=>{copied=x.data;x.success();},showToast(){}};
 const store={snapshot:()=>snapshot,subscribe:fn=>{listener=fn;fn(snapshot);return()=>unsubscribed++;},refresh:async()=>{},logout:async()=>{}};
 const points=require('../lib/points');const avatar=require('../lib/avatar');const sharedModule={exports:{}};const context={module:sharedModule,require:p=>p==='../lib/store'?store:require(path.join(root,'pages',p)),wx,console,setInterval:()=>++intervals,clearInterval(){},Object,Number,JSON,Date};vm.runInNewContext(fs.readFileSync(path.join(root,'pages/shared.js'),'utf8'),context);
 vm.runInNewContext(fs.readFileSync(path.join(root,'pages/profile/index.js'),'utf8'),{require:()=>sharedModule.exports,Page:x=>page=x,wx,JSON,console});page.data=structuredClone(page.data);page.setData=x=>Object.assign(page.data,x);return{page,points,avatar,wx,memory,change:id=>{snapshot=id?{authenticated:true,data:{passenger:{id,name:id}},pending:[]}:{authenticated:false,data:{},pending:[]};listener(snapshot);},stats:()=>({unsubscribed,intervals,copied})};}
test('profile keeps base subscription, follows stable account owner, and clears demo display on logout',()=>{const x=setup();x.points.savePointsData({...structuredClone(x.points.DEFAULT_POINTS_DATA),availablePoints:11,totalPoints:11},x.wx,'A');x.page.onShow();assert.equal(x.page.data.authenticated,true);assert.equal(x.page.data.state.passenger.id,'A');assert.equal(x.page.data.pointsData.availablePoints,11);assert.equal(x.stats().intervals,1);x.change('B');assert.equal(x.page.data.state.passenger.id,'B');assert.equal(x.page.data.pointsData.availablePoints,0);x.change(null);assert.equal(x.page.data.authenticated,false);assert.equal(x.page.data.pointsData.availablePoints,0);x.page.onHide();assert.equal(x.stats().unsubscribed,1);});
test('copied invitation explains inactive rewards and does not promise registration credit',()=>{const x=setup();x.page.onShow();x.page.onCopyInviteCode();assert.match(x.stats().copied,/未接入/);assert.match(x.stats().copied,/不发放/);assert.doesNotMatch(x.stats().copied,/注册即送/);});
test('profile avatar defaults to cartoon male and stays isolated across account switches and logout',()=>{
  const x=setup();
  x.page.onShow();
  assert.equal(x.page.data.avatarSrc,'/assets/avatars/avatar-male.png');
  x.page.onSelectPresetAvatar({currentTarget:{dataset:{preset:'female'}}});
  assert.equal(x.page.data.avatarSrc,'/assets/avatars/avatar-female.png');
  x.page.onChooseWechatAvatar({detail:{avatarUrl:'wxfile://tmp/wechat_a.png'}});
  assert.equal(x.page.data.avatarSrc,'wxfile://tmp/wechat_a.png');
  assert.equal(x.page.data.showAvatarModal,false);

  x.change('B');
  assert.equal(x.page.data.avatarSrc,'/assets/avatars/avatar-male.png');
  x.change('A');
  assert.equal(x.page.data.avatarSrc,'wxfile://tmp/wechat_a.png');
  x.change(null);
  assert.equal(x.page.data.avatarSrc,'/assets/avatars/avatar-male.png');
});
