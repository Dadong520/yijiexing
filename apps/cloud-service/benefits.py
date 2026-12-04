from common import *
from seed import CITIES, RIGHTS, PARAMS, default_config

class BenefitsMixin:
    def config_row(self,scope,target):
        row=self.db.execute('SELECT * FROM configs WHERE scope=? AND target=?',(scope,target)).fetchone()
        require(row is not None,'配置目标不存在',404)
        return row
    def city(self,city):
        c=next((c for c in CITIES if c['id']==city),None)
        require(c is not None,'城市不在云端演示字典中',400)
        return c
    def effective(self,city):
        c=self.city(city); rows=[self.config_row('national','CN'),self.config_row('region',c['region']),self.config_row('city',city)]
        result={}; sources={}; version=[]
        def merge(dest,patch,path,source):
            for k,v in patch.items():
                full=f'{path}.{k}' if path else k
                if isinstance(v,dict):
                    if not isinstance(dest.get(k),dict): dest[k]={}
                    merge(dest[k],v,full,source)
                else: dest[k]=clone(v);sources[full]=source
        for r in rows:
            merge(result,json.loads(r['published']), '', {'scope':r['scope'],'target':r['target'],'version':r['version'],'label':{'national':'全国默认','region':c['regionName'],'city':c['name']}[r['scope']]})
            version.append(f'{r["scope"]}:{r["target"]}:{r["version"]}')
        return result,sources,'|'.join(version)
    def quota_label(self,q):
        if q['type']=='UNLIMITED': return '完全免费不限额（云端演示模拟）'
        if q['type']=='AMOUNT': return f'每月免费{q["freeAmount"]/100:g}元，超额{q["overagePrice"]/100:g}元/次'
        return f'每月{q["freeOrders"]}单免费，超额{q["overagePrice"]/100:g}元/单'
    def level_payload(self,code,config,sources,version):
        v=clone(config['levels'][code]);p=v['params'];q=clone(p['mapQuota']);q['label']=self.quota_label(q)
        rights=[]
        for key,label,group in RIGHTS:
            enabled=v['rights'].get(key,False)
            if key=='offlineNegotiation': enabled=enabled and p['offlineNegotiation']
            if key=='voice':enabled=enabled and p.get('voiceEnabled',True)
            if key=='map': val=q['label']
            elif key=='nearby': val=f'{p["nearbyKm"]:g}公里'
            elif key=='voice': val=f'{p["voiceCount"]}次 / {p["voiceSpeed"]:g}倍速'
            else: val='支持' if enabled else '暂不开放'
            src=sources.get(f'levels.{code}.rights.{key}',{'label':'全国默认'})
            if key in ('nearby','map','voice','offlineNegotiation'):
                par={'nearby':'nearbyKm','map':'mapQuota.freeOrders','voice':'voiceCount','offlineNegotiation':'offlineNegotiation'}[key]
                src=sources.get(f'levels.{code}.params.{par}',src)
            rights.append({'key':key,'label':label,'group':group,'enabled':bool(enabled),'value':val,'source':src['label']})
        v.update(implementedRightsCount=len(rights),dictionaryIncomplete=True,rightsCountNotice='56/62为原型标称，云端演示已实现25项核心权益，全量字典待确认',rights=rights,mapQuota=q,version=version,source=sources.get(f'levels.{code}.price',{'label':'全国默认'})['label'],saleEnabled=bool(v.get('saleEnabled',False) and v.get('enabled',True) and config['systemEnabled']),sandbox=True)
        return v
    def trial_status(self,account,config):
        start=parse_time(account['trial_start']); elapsed=max(0,(now()-start).total_seconds());used=int(elapsed//86400)
        days=config['trialDays']; limit=config['trialOrders']; completed=account['trial_completed']
        expired=elapsed>=days*86400 or completed>=limit
        reason='ORDER_LIMIT' if completed>=limit else ('DAYS_LIMIT' if expired else '')
        return {'status':'ENDED' if expired else 'ACTIVE','startAt':account['trial_start'],'endAt':stamp(start+dt.timedelta(days=days)),'daysTotal':days,'daysUsed':used,'daysRemaining':max(0,days-used),'ordersLimit':limit,'ordersCompleted':completed,'ordersRemaining':max(0,limit-completed),'endReason':reason,'reason':{'ORDER_LIMIT':'完成订单达到体验上限','DAYS_LIMIT':'体验天数已结束','':'体验中'}[reason],'policy':'全账户首次云端演示登录开始；仅已完成且支付订单计数；取消单不计，跨城不重置。'}
    def subscriptions(self,driver):
        current=now()
        subs=[json.loads(r['payload']) for r in self.db.execute(
            'SELECT payload FROM subscriptions WHERE driver=? ORDER BY created DESC',(driver,))]
        orders=[json.loads(r['payload']) for r in self.db.execute(
            'SELECT payload FROM member_orders WHERE driver=? ORDER BY created DESC',(driver,))]
        orders_by_id={o['id']:o for o in orders}
        for sub in subs:
            end=parse_time(sub['endAt'])
            if sub['status']=='ACTIVE' and end<=current:
                sub.update(status='EXPIRED',autoRenew=False,nextChargeAt=None)
                self.save_membership_record('subscriptions',sub)
            if sub['status']=='SCHEDULED' and parse_time(sub['startAt'])<=current:
                sub['status']='ACTIVE' if end>current else 'EXPIRED'
                self.save_membership_record('subscriptions',sub)
                order=orders_by_id[sub['orderId']]
                order['entitlementsStatus']=sub['status']
                self.save_membership_record('member_orders',order)
            sub['daysRemaining']=self.membership_days_remaining(end,current)
        pending=[]
        for order in orders:
            if order.get('changeType')!='DOWNGRADE':
                continue
            if order['status'] not in ('SUCCESS','EXPIRED') and parse_time(order['startAt'])<=current:
                order.update(status='EXPIRED',entitlementsStatus='EXPIRED')
                self.save_membership_record('member_orders',order)
            awaiting_payment=order['status'] not in ('SUCCESS','EXPIRED')
            scheduled=order['entitlementsStatus']=='SCHEDULED'
            if awaiting_payment or scheduled:
                pending.append({
                    'orderId':order['id'],'city':order['city'],'cityName':order['cityName'],
                    'levelName':order['levelName'],'amount':order['amount'],
                    'startAt':order['startAt'],'remindAt':order['remindAt'],
                    'status':'SCHEDULED' if scheduled else 'AWAITING_PAYMENT',
                    'reminderDue':awaiting_payment and parse_time(order['remindAt'])<=current,
                })
        invoices=[json.loads(r['payload']) for r in self.db.execute(
            'SELECT payload FROM invoices WHERE driver=? ORDER BY created DESC',(driver,))]
        active=[s for s in subs if s['status']=='ACTIVE']
        return {'active':next(iter(active),None),'activeSubscriptions':active,'history':subs,
                'orders':orders,'invoices':invoices,'pendingChanges':pending,'sandbox':True}

    def save_membership_record(self,table,record):
        self.db.execute(f'UPDATE {table} SET payload=? WHERE id=?',(dumps(record),record['id']))

    @staticmethod
    def membership_days_remaining(end,current):
        remaining=max(dt.timedelta(),end-current)
        return remaining.days + bool(remaining.seconds or remaining.microseconds)

    def subscription_change_quote(self,active,level,current):
        if active['level']=='VIP':
            return {'changeType':'DOWNGRADE','amount':level['price'],'startAt':active['endAt'],
                    'remindAt':stamp(parse_time(active['endAt'])-dt.timedelta(days=7))}
        end=parse_time(active['endAt'])
        # Use the paid plan's original annual price and the remaining part of the same term.
        previous_price=active['rightsSnapshot'].get('price',active['amount'])
        delta=max(0,level['price']-previous_price)
        # Use complete billable days (any started remaining day counts), rounded up to whole cents.
        days=min(365,self.membership_days_remaining(end,current))
        return {'changeType':'UPGRADE','amount':(delta*days+364)//365,'endAt':active['endAt']}

    def catalog(self,driver,city=None):
        a=self.account(driver);city=city or json.loads(a['profile'])['driver']['city'];c=self.city(city)
        config,sources,version=self.effective(city);sublist=self.subscriptions(driver)
        sub=next((s for s in sublist['activeSubscriptions'] if s['city']==city),None)
        trial=self.trial_status(a,config)
        levels=[self.level_payload(l,config,sources,version) for l in ('TRIAL','NORMAL','VIP')]
        pending=next((o for o in sublist['pendingChanges'] if o['city']==city),None)
        quotes={}
        if sub and not pending:
            for level in levels:
                if level['id'] not in ('TRIAL',sub['level']) and level['saleEnabled']:
                    quotes[level['id']]=self.subscription_change_quote(sub,level,now())
        missed_downgrade=any(o.get('changeType')=='DOWNGRADE' and o['city']==city and
                             o['status']=='EXPIRED' for o in sublist['orders'])
        trial_available=not missed_downgrade and trial['status']=='ACTIVE'
        return {'city':c,'cities':CITIES,'version':version,'source':sources.get('levels.NORMAL.price',{'label':'全国默认'})['label'],'sources':sources,'levels':levels,'trial':trial,'subscription':sub,'active':sub,'subscriptions':sublist['history'],'orders':sublist['orders'],'invoices':sublist['invoices'],'pendingChanges':sublist['pendingChanges'],'subscriptionChangeQuotes':quotes,'currentLevel':sub['level'] if sub else ('TRIAL' if trial_available else 'EXPIRED'),'canAccept':bool(sub or (trial_available and config['systemEnabled'] and config['levels']['TRIAL']['enabled'])),'serverTime':stamp(),'sandbox':True,'notice':'云端演示隔离服务；支付、发票和续费均为沙箱状态，不收款或扣款。','pendingPolicies':['首年优惠资格未确认，不自动使用','订阅限购买城市；跨城规则待业务确认','未接支付机构，续费开关仅记录云端演示意愿，不安排实际扣款']}

    def membership_reminder_notices(self,driver):
        return [
            {'id':'MEMBER-DOWNGRADE-'+change['orderId'],'title':'司机订阅即将到期',
             'content':f"{change['cityName']}的订阅即将到期，请在到期前支付{change['levelName']}费用。",
             'createdAt':change['remindAt'],'type':'MEMBERSHIP','memberOrderId':change['orderId']}
            for change in self.subscriptions(driver)['pendingChanges'] if change['reminderDue']
        ]

    def check_right(self,driver,key,city=None):
        cat=self.catalog(driver,city)
        require(cat['canAccept'],'体验已结束或当前城市等级未开放新增接单；历史订单、钱包、提现、资质与客服仍可使用',403,{'reason':'TRIAL_ENDED' if cat['trial']['status']=='ENDED' else 'LEVEL_DISABLED','trial':cat['trial']})
        sub=cat['subscription']; level=sub['rightsSnapshot'] if sub else next(l for l in cat['levels'] if l['id']=='TRIAL')
        right=next((r for r in level['rights'] if r['key']==key),None)
        require(right is not None and right['enabled'],'当前等级或所在城市未开放此权益',403,{'feature':key,'city':cat['city']['id']})
        # Regional prohibitions apply even if a subscription's level snapshot permits it.
        if key=='offlineNegotiation':
            config,_,_=self.effective(cat['city']['id'])
            require(config['levels'][level['id']]['params']['offlineNegotiation'],'该城市不开放线下议价订单',403)
        return cat
    def create_member_order(self,driver,p):
        city=str(p.get('city',''));code=p.get('level');require(code in ('NORMAL','VIP'),'仅普通与VIP支持年付开通')
        require(p.get('agree') is True,'请先阅读并同意会员服务协议')
        require(p.get('autoRenew',False) in (True,False),'自动续费状态错误')
        method=p.get('paymentMethod','WECHAT');require(method in ('WECHAT','ALIPAY'),'仅支持微信或支付宝沙箱方式')
        key=textfield(p.get('idempotencyKey'),'幂等标识',1,100)
        existing=self.db.execute('SELECT payload FROM member_orders WHERE driver=? AND idem=?',(driver,key)).fetchone()
        identity={k:p.get(k) for k in ('city','level','version','agree','autoRenew','paymentMethod')}
        if 'changeType' in p:
            identity['changeType']=p['changeType']
            identity['previousSubscriptionId']=p.get('previousSubscriptionId')
            identity['quotedAmount']=p.get('quotedAmount')
        if existing:
            o=json.loads(existing['payload']);require(o['requestIdentity']==identity,'该幂等标识已用于不同订单',409)
            return {'order':o,'idempotent':True}
        cat=self.catalog(driver,city);require(p.get('version')==cat['version'],'价格配置已变化，请刷新并重新确认',409,{'version':cat['version']})
        lev=next(l for l in cat['levels'] if l['id']==code);require(lev['saleEnabled'],'该城市等级暂未开放购买',403)
        sub=cat['subscription']
        change_type=p.get('changeType')
        require(change_type in (None,'UPGRADE','DOWNGRADE'),'订阅变更类型不合法')
        current=now()
        o={'id':uid('MO'),'city':city,'cityName':cat['city']['name'],'level':code,'levelName':lev['name'],'amount':lev['price'],'originalAmount':lev['price'],'discount':0,'status':'PENDING','entitlementsStatus':'PENDING','startAt':None,'endAt':None,'autoRenew':p.get('autoRenew',False),'paymentMethod':method,'version':cat['version'],'rightsSnapshot':clone(lev),'createdAt':stamp(current),'sandbox':True,'requestIdentity':identity,'period':'YEAR','periodLabel':'年付365天','agreementVersion':'local-membership-v1','trialPolicy':cat['trial']['policy']}
        if not change_type:
            require(sub is None,'当前城市已有在期订阅，请使用订阅变更入口',409)
        else:
            require(sub is not None and sub['id']==p.get('previousSubscriptionId')
                    and parse_time(sub['endAt'])>current,'当前订阅已变化，请重新选择',409)
            require(not any(c['city']==city for c in cat['pendingChanges']),
                    '当前城市已有预约降级，请在我的订阅查看',409)
            require(code!=sub['level'],'请选择不同的订阅等级',409)
            quote=self.subscription_change_quote(sub,lev,current)
            require(type(p.get('quotedAmount')) is int and quote['amount']==p['quotedAmount']
                    and quote['changeType']==change_type,'订阅变更报价已变化，请刷新后确认',409)
            o.update(quote,previousSubscriptionId=sub['id'],autoRenew=False)
            if change_type=='UPGRADE':
                o.update(periodLabel='升级至原订阅到期',quoteExpiresAt=stamp(
                    min(parse_time(sub['endAt']),current+dt.timedelta(days=1))))
            else:
                o['endAt']=stamp(parse_time(o['startAt'])+dt.timedelta(days=365))
        self.db.execute('INSERT INTO member_orders VALUES (?,?,?,?,?)',(o['id'],driver,key,dumps(o),stamp(current)))
        self.audit('DRIVER:'+driver,'membership.create',None,o)
        return {'order':o}
    def member_order(self,driver,oid):
        self.subscriptions(driver)
        r=self.db.execute('SELECT payload FROM member_orders WHERE id=? AND driver=?',(oid,driver)).fetchone();require(r is not None,'会员订单不存在',404)
        return json.loads(r['payload'])
    def pay_member(self,driver,p):
        o=self.member_order(driver,p.get('orderId'));outcome=p.get('outcome');require(outcome in ('SUCCESS','FAILED','CANCEL','PENDING'),'支付结果不合法')
        if p.get('paymentMethod') is not None:
            require(p['paymentMethod'] in ('WECHAT','ALIPAY'),'支付方式无效')
            require(o['status']!='SUCCESS' or p['paymentMethod']==o['paymentMethod'],'成功订单不能更改支付方式',409)
            o['paymentMethod']=p['paymentMethod']
        if o['status']=='SUCCESS':
            sub=next((s for s in self.subscriptions(driver)['history'] if s['orderId']==o['id']),None)
            return {'order':o,'subscription':sub,'idempotent':True}
        require(o['status']!='EXPIRED','预约降级已过期，请重新选择订阅',409)
        if outcome!='SUCCESS':
            o['status']={'FAILED':'FAILED','CANCEL':'CANCELLED','PENDING':'PROCESSING'}[outcome]
            self.save_membership_record('member_orders',o)
            return {'order':o}

        cat=self.catalog(driver,o['city'])
        lev=next(l for l in cat['levels'] if l['id']==o['level'])
        active=cat['subscription']
        current=now()
        change=o.get('changeType')
        if change=='DOWNGRADE':
            # The driver reserved this plan at the displayed price and can pay through the deadline.
            start=parse_time(o['startAt'])
            require(active and active['id']==o['previousSubscriptionId'] and current<start,
                    '预约降级已过期，请重新选择订阅',409)
            end=parse_time(o['endAt'])
            status='SCHEDULED'
        else:
            require(lev['saleEnabled'],'等级已停售，云端演示支付未扣款，请返回重新选择',409)
            require(cat['version']==o['version'] and lev['price']==o['originalAmount'],
                    '支付前配置已变化，沙箱未收款，请重新确认新价格',409,
                    {'amount':lev['price'],'version':cat['version']})
            start=current
            status='ACTIVE'
            if change=='UPGRADE':
                require(active and active['id']==o['previousSubscriptionId'] and
                        current<parse_time(o['quoteExpiresAt']),'升级报价已失效，请重新确认',409)
                require(not any(c['city']==o['city'] for c in cat['pendingChanges']),
                        '已有预约降级，不能继续支付这笔升级订单',409)
                end=parse_time(active['endAt'])
                o['autoRenew']=active['autoRenew']
                old=clone(active)
                old.update(status='UPGRADED',autoRenew=False,nextChargeAt=None,replacedAt=stamp(current))
                self.save_membership_record('subscriptions',old)
            else:
                require(active is None,'已有在期订阅，请使用订阅变更入口',409)
                end=start+dt.timedelta(days=365)
        sub={'id':uid('MS'),'orderId':o['id'],'city':o['city'],'cityName':o['cityName'],'level':o['level'],'levelName':o['levelName'],'amount':o['amount'],'status':status,'startAt':stamp(start),'paidPeriodStartAt':stamp(start),'endAt':stamp(end),'autoRenew':o['autoRenew'],'nextChargeAt':stamp(end) if o['autoRenew'] else None,'paymentMethod':o['paymentMethod'],'version':o['version'],'rightsSnapshot':o['rightsSnapshot'],'createdAt':stamp(current),'sandbox':True,'renewalNotice':'仅云端演示续费意愿，不是支付机构签约，不实际扣款'}
        o.update(status='SUCCESS',entitlementsStatus=status,startAt=stamp(start),endAt=stamp(end),paidAt=stamp(current),subscriptionId=sub['id'])
        self.db.execute('INSERT INTO subscriptions VALUES (?,?,?,?)',(sub['id'],driver,dumps(sub),stamp(current)))
        self.save_membership_record('member_orders',o)
        self.audit('SANDBOX_PROVIDER','membership.payment.success',None,{'orderId':o['id'],'subscriptionId':sub['id'],'amount':o['amount']})
        return {'order':o,'subscription':sub}
    def renewal(self,driver,p):
        self.subscriptions(driver)
        r=self.db.execute('SELECT payload FROM subscriptions WHERE id=? AND driver=?',(p.get('subscriptionId'),driver)).fetchone();require(r is not None,'订阅不存在',404)
        s=json.loads(r['payload']);require(s['status']=='ACTIVE','仅在期订阅可调整续费')
        enabled=p.get('enabled');require(isinstance(enabled,bool),'续费状态须为布尔值')
        if enabled:
            cat=self.catalog(driver,s['city']);require(next(l for l in cat['levels'] if l['id']==s['level'])['saleEnabled'],'等级已停售，不支持开启续费',403)
        before=clone(s);s['autoRenew']=enabled;s['nextChargeAt']=s['endAt'] if enabled else None
        self.db.execute('UPDATE subscriptions SET payload=? WHERE id=?',(dumps(s),s['id']))
        self.audit('DRIVER:'+driver,'membership.renewal',before,s)
        return {'subscription':s,'sandbox':True}
    def invoice(self,driver,p):
        o=self.member_order(driver,p.get('orderId'));require(o['status']=='SUCCESS','仅支付成功订单可以申请发票')
        typ=p.get('type','PERSONAL');require(typ in ('PERSONAL','COMPANY'),'发票类型无效')
        title=textfield(p.get('title'),'发票抬头',2,100);tax=str(p.get('taxNumber','')).upper();require(not tax or bool(re.fullmatch('[0-9A-Z]{15,20}',tax)),'税号须为15至20位大写字母或数字')
        if typ=='COMPANY': require(bool(re.fullmatch(r'(?:[0-9A-Z]{15}|[0-9A-Z]{18}|[0-9A-Z]{20})',tax)),'企业税号须为15、18或20位')
        exists=self.db.execute('SELECT payload FROM invoices WHERE driver=? AND order_id=?',(driver,o['id'])).fetchone()
        if exists: return {'invoice':json.loads(exists['payload']),'idempotent':True}
        inv={'id':uid('INV'),'orderId':o['id'],'type':typ,'title':title,'taxNumber':tax,'amount':o['amount'],'status':'SANDBOX_ACCEPTED','statusLabel':'云端演示受理，未开具真实发票','createdAt':stamp(),'sandbox':True}
        self.db.execute('INSERT INTO invoices VALUES (?,?,?,?,?)',(inv['id'],driver,o['id'],dumps(inv),stamp()))
        return {'invoice':inv}
