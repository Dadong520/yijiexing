const store=require('../lib/store');
const present=require('../lib/presentation');
const coords=require('../lib/coordinates');
const coupons=require('../lib/coupons');
const safety=require('../lib/safety');
const extras=require('../lib/extras');
const points=require('../lib/points');
const operations=require('../lib/operations');
const avatar=require('../lib/avatar');

function buildFareBreakdown(order) {
  const { fare, fareDetail: detail, fareSource, kind, stage } = order;
  if (order.destinationPending || fareSource === 'ADMIN_SIMULATED_ADJUSTMENT') return [];
  const serviceFee = order.serviceFee || 0;
  const coupon = order.couponAmount || 0;
  const hasDriverQuote = kind === 'BID' && stage !== 'AVAILABLE' && (order.driverId || order.driver?.id) && Number.isSafeInteger(order.tripFare);
  const base = hasDriverQuote ? order.tripFare : detail?.startPrice;
  const distance = hasDriverQuote ? 0 : detail?.distanceFee;
  const wait = hasDriverQuote ? 0 : detail?.waitFee ?? 0;
  if (![base, distance, wait, serviceFee, coupon].every(n => Number.isSafeInteger(n) && n >= 0) ||
      base + distance + wait + serviceFee - coupon !== fare) return [];
  const rows = [];
  const add = (label, amount, sub = '') => rows.push({
    label, sub, value: (amount < 0 ? '-¥' : '¥') + present.money(Math.abs(amount))
  });
  if (hasDriverQuote) {
    add('司机报价', base);
  } else {
    add('起步费', base);
    const km = Number.isFinite(detail.meters) ? (detail.meters / 1000).toFixed(1) + ' km' : '';
    add('里程费', distance, [km, detail.returnApplied ? '含回空费' : '', detail.night ? '含夜间费' : ''].filter(Boolean).join(' · '));
    if (wait > 0) add('等候/低速费', wait, (detail.waitMinutes || 0) + ' 分钟');
  }
  if (serviceFee > 0) add('区域服务费', serviceFee);
  if (coupon > 0) add('优惠券抵扣', -coupon, order.couponLabel || '');
  return rows;
}
function decorate(o){return Object.assign({},o,{stageText:present.stageLabel(o.stage),fareText:o.destinationPending?'费用待定':'¥'+present.money(o.fare||0),shortId:o.id&&o.id.slice(-8),kindText:present.kindLabel(o.kind),paymentStatusText:present.paymentStatusLabel(o.paymentStatus),fareSourceText:present.fareSourceLabel(o.fareSource),fareBreakdown:buildFareBreakdown(o),negotiationStatusText:present.negotiationStatusLabel(o.negotiationStatus),createdAtText:present.shortTime(o.createdAt),updatedAtText:present.shortTime(o.updatedAt),expiresAtText:present.shortTime(o.expiresAt),scheduledAtText:present.shortTime(o.scheduledAt),driver:o.driver?Object.assign({},o.driver,{location:o.driver.location?Object.assign({},o.driver.location,{receivedAtText:present.shortTime(o.driver.location.receivedAt)}):null}):null,events:(o.events||[]).map(e=>Object.assign({},e,{typeText:present.eventLabel(e.type),atText:present.shortTime(e.at)})),complaints:(o.complaints||[]).map(c=>Object.assign({},c,{statusText:present.complaintStatusLabel(c.status),createdAtText:present.shortTime(c.createdAt)}))});}
function displayState(raw){const state=Object.assign({},raw);state.feedback=(raw.feedback||[]).map(f=>Object.assign({},f,{statusText:present.complaintStatusLabel(f.status),createdAtText:present.shortTime(f.createdAt)}));state.passengerFeatureSwitches=operations.features(raw);state.company=operations.companyView(raw.operations&&raw.operations.company);state.invoices=(raw.invoices||[]).map(i=>Object.assign({},i,{statusText:i.status==='SIMULATED_ISSUED'?'模拟回执已生成':'回执状态待刷新',createdAtText:present.shortTime(i.createdAt)}));if(raw.support)state.support=Object.assign({},raw.support,{capabilities:(raw.support.capabilities||[]).map(c=>Object.assign({},c,{statusText:['AVAILABLE','SIMULATED','UNCONFIGURED','PARTIAL'].includes(c.status)?({AVAILABLE:'已提供',SIMULATED:'仅模拟体验',UNCONFIGURED:'尚未配置',PARTIAL:'部分能力可用'})[c.status]:'服务能力待确认'}))});return state;}
function getAccountOwner(){const snap=store.snapshot();if(!snap||!snap.authenticated)return null;if(snap.data&&snap.data.passenger&&snap.data.passenger.id)return snap.data.passenger.id;if(snap.data&&snap.data.passengerId)return snap.data.passengerId;return null;}
function base(extra){const merged=Object.assign({data:{state:{},orders:[],authenticated:false,busy:false,error:'',pending:[]},getAccountKey(){return getAccountOwner();},onShow(){this._visible=true;this._unsubscribe=store.subscribe(s=>{const state=displayState(s.data||{});this.setData({state,authenticated:s.authenticated,busy:s.busy,error:s.error||'',pending:(s.pending||[]).map(p=>Object.assign({},p,{actionText:present.actionLabel(p.action),statusText:present.pendingStatusLabel(p.status)})),orders:(state.orders||[]).map(decorate),config:s.config});if(this.syncState)this.syncState(state);operations.presentAnnouncements({store,wx:typeof wx!=='undefined'?wx:null,isVisible:()=>this._visible===true});});if(store.snapshot().authenticated){store.refresh().catch(()=>{});this._poll=setInterval(()=>{const {busy,refreshing}=store.snapshot();if(this._visible&&!busy&&!refreshing)store.refresh().catch(()=>{});},5000);}},onHide(){this.stop();},onUnload(){this.stop();},stop(){this._visible=false;if(this._unsubscribe)this._unsubscribe();clearInterval(this._poll);},input(e){this.setData({[e.currentTarget.dataset.field]:e.detail.value});},go(e){wx.navigateTo({url:e.currentTarget.dataset.url});},login(){wx.navigateTo({url:'/pages/login/index'});},refresh(){store.refresh().catch(error);},retry(e){store.retry(e.currentTarget.dataset.id).catch(error);},async act(name,payload){try{return await store.action(name,payload);}catch(e){error(e);return null;}}},extra);merged.data=Object.assign({state:{},orders:[],authenticated:false,busy:false,error:'',pending:[]},extra.data||{});return merged;}
function error(e){wx.showToast({title:e.message||String(e),icon:'none',duration:3000});}
function modal(title,content){return new Promise(resolve=>wx.showModal({title,content,success:r=>resolve(r.confirm),fail:()=>resolve(false)}));}

module.exports={base,store,present,coords,decorate,displayState,error,modal,coupons,safety,extras,points,getAccountOwner,operations,avatar};

