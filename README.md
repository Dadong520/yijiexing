# 宜捷行

本仓库保存司机Android、乘客Android、乘客微信小程序、Web管理后台、共享体验后端及对应测试/发布证据。历史冻结目录仅供追溯，不代表当前源码或运行状态。

## 当前体验版（2026-12-04）

[PR #63](https://github.com/Dadong520/yijiexing/pull/63) 已合并到 `main`。运营后台、乘客端和司机端已上线 UI v2.0，两个 Android 应用均支持应用内更新。[PR #72](https://github.com/Dadong520/yijiexing/pull/72) 修复司机端漏报更新，登录页和「我的」可主动检查。[PR #66](https://github.com/Dadong520/yijiexing/pull/66) 优化了乘客目的地搜索，键盘开启时即可点选候选地址。[PR #68](https://github.com/Dadong520/yijiexing/pull/68) 优化了司机获派后全屏接驾、联系乘客和订单提示。[PR #70](https://github.com/Dadong520/yijiexing/pull/70) 加入司机订阅补差、预约降级及 App 内到期提醒，并把自动、日间和夜间模式应用到页面、地图与导航。

| 项目 | 当前版本 | 入口 |
|---|---|---|
| 乘客 Android | `1.1.28-experience`（30） | [下载乘客端 APK](https://yijiexing-demo.hbzjhs.xyz/download-passenger.apk) |
| 司机 Android | `0.3.31-cloud`（34） | [下载司机端 APK](https://yijiexing-demo.hbzjhs.xyz/download.apk) |
| 运营管理后台 | UI v2.0，沿用原账号 | [打开后台](https://demo-admin.hbzjhs.xyz/) |
| 体验 API | 健康检查与应用更新清单 | [服务状态](https://yijiexing-demo.hbzjhs.xyz/health) · [更新清单](https://yijiexing-demo.hbzjhs.xyz/download-manifest.json) |
| 微信小程序 | 仓库提供源码 | [小程序目录](candidates/passenger-miniprogram-0.1.0/miniprogram) |

乘客 `1.1.27-experience` 和司机 `0.3.30-cloud` 均可在应用内升级。更早的版本可以下载对应 APK 覆盖安装。本批保留原包名和签名，已通过公开整包下载核对更新清单中的文件大小与 SHA-256。[发布回执](coordination/evidence/DUP-20261204-01/release/RELEASE-RECEIPT.json)

## 长期项目从这里接手

**先读 [AGENTS.md](AGENTS.md) 与 [START_HERE](coordination/START_HERE.md)。** 项目记忆、预警和换会话方案见[MEMORY_POLICY](coordination/MEMORY_POLICY.md)，新对话可复制[接手指令](coordination/NEW_CHAT_PROMPT.txt)。用户只向coordinator提需求，角色登记见SESSION_REGISTRY.json。禁止把旧副本覆盖中央状态，或每次恢复遍历全部历史。

- 当前发布/唯一工作目录/剩余限制：[STATE](coordination/STATE.md)。本机中央`/Users/dongge/Documents/New project 2/coordination`可能比Git检查点更新，先核对。
- 活跃任务：[BOARD](coordination/BOARD.json)；长期决定：[DECISIONS](coordination/DECISIONS.md)；角色细节：handoffs；契约：contracts。
- 恢复与提交检查：`python3 tools/check_coordination.py --memory-role <role> --session-id <真实会话ID>`；检查器不测量模型内部上下文，不等于业务验收。

## 11月21日司乘 Android 体验版（历史乘客28、司机30）

[PR61](https://github.com/Dadong520/yijiexing/pull/61) 已合并。乘客侧更新选址、订单和投诉图片预览；司机侧更新竞抢倒计时、接驾联系、位置同步和钱包。乘客 `1.1.26-experience`（28）、司机 `0.3.27-cloud`（30），可覆盖升级。

双端91/141项单测、小程序74项回归、非作者复核与隔离模拟器通过。双公开安装包完整下载匹配原签名验收包。后台、API和数据快照保持。[发布回执](coordination/evidence/UIF-20261120-01/release/FINAL-RELEASE-RECEIPT.json)。

## 11月19日司乘 Android 界面优化（乘客27、司机29）

[PR59](https://github.com/Dadong520/yijiexing/pull/59) 已合并。乘客端更新选址面板、优惠券和订单费用明细，司机端更新听单、定位、资质、钱包与个人页。两端保留原签名，乘客 `1.1.25-experience`（27）、司机 `0.3.26-cloud`（29）。

双端构建、89/137项单测、小程序74项回归、非作者复核及隔离模拟器覆盖升级通过。公开下载整包匹配验收包，后台/API及业务数据快照保持。[发布回执](coordination/evidence/UIF-20261118-01/release/FINAL-RELEASE-RECEIPT.json)。

## 11月12日《修改意见3.0》（历史乘客26、司机28）

区域运价和服务费、订单分账、公司分账账户、空车费结清、优惠券资金池/制券预览、新人券、积分拉新、服务分与发票冲红重开/技术服务费模拟开票已接入双Android与管理后台。后台可直接查找区域运价管理、区域服务费管理、公司分账账户管理、优惠券资金池、制作优惠券等菜单。

[PR57](https://github.com/Dadong520/yijiexing/pull/57)准确headCI通过，merge `9a76fc4e466092eaa85308d556ca35e454e688ca`。乘客 `1.1.24-experience/code26`、司机 `0.3.25-cloud/code28` 原包名原签名已发布；后台/API均为 `fb3-9a76fc4`。公开HTTPS两个完整安装包与验收原包SHA256一致，旧账户与56笔历史订单零丢失。

后端344、后台10+18、乘客89、司机133、小程序74、工具27项通过，两会话非作者审查及隔离模拟器UI验收通过。模拟账务边界保留，未接真实扫呗/银行/税务；个人手机/OEM/实车本批未验，小程序按确认暂不改。[完整发布回执](coordination/evidence/FBC-20261111-01/release/FINAL-RELEASE-RECEIPT.json)。

## 11月3日WorkBuddy复核整改（历史乘客25、司机27）

报告中取消不同步、状态不更新和金额不一致比较了不同乘客的两张订单，不能作为该三项故障证据。同单原生发单、竞抢、上车/送达确认、模拟支付及取消已复测通过。逐项依据见[报告复核与整改](coordination/evidence/WB-20261103-01/ASSESSMENT.md)。

修复异常定位恢复、首页半展开起终点完整显示、近距离同名历史地点去重、权限入口与手机竖屏。两端使用非调试experience构建，移除预览组件；双ARM与原生库压缩后乘客107.27→42.57MB、司机133.11→115.44MB，保留备用地图和原签名升级兼容。

产品源0ee42cf，[PR55](https://github.com/Dadong520/yijiexing/pull/55)精确headCI通过，merge cd3fd461210bac7206c93fb2c2f7cbcc17e2892f。乘客1.1.23-experience/code25、司机0.3.24-cloud/code27已发布，公开HTTPS整包回读核对版本/签名/哈希通过。两端77+127单测、tools27/mini74/check、独立源码审查与Android14隔离原生矩阵通过。原生业务为本地TLS合成数据，真实手机/OEM/实车/真实资金未验；固定浅色保留，未新增暗色或平板适配。

后台/API配置、IAM和revision未变，无云业务POST；订单保留、旧包归档和完整下载证明见[发布回执](coordination/evidence/WB-20261103-01/release/FINAL-RELEASE-RECEIPT.json)。本轮AVD、fixture和作者CLI均停止。

## 11月2日界面反馈（历史乘客24、司机26）

乘客与司机统一主次按钮、辅助色和多色图标，完善已有空列表插画；乘客订单页签更紧凑、申请记录对齐、地图面板拖动和恢复入口更易点击。司机钱包与会员卡重新排版，新单提醒显示3秒收起倒计时，5秒竞抢显示服务端实际剩余时间；定位异常提供重新定位入口。

产品源 `ee38a2e101c6297b5093eb2e180db0f9a38dc54d`：[PR53](https://github.com/Dadong520/yijiexing/pull/53)准确head CI41429590905通过，merge `2d918d3c3b9711d8aa21b0e9d4ca34e70a05faaa`。乘客1.1.22-experience/code24、司机0.3.23-cloud/code26，原包名与签名。Claude实现，Codex实际构建与原生验收，另一个Codex会话独立复核。乘客69、司机127单元测试，工具27、小程序74项通过；定位缓存和请求释放问题已修复复测。

两APK已条件保护归档旧包并提升公开入口；本机从公开HTTPS完整下载、实际核验版本/签名/SHA256均与原验收包一致。API/admin完整配置、IAM和revision不变，本轮无后台或后端业务功能修改。51订单及5联系人全部保留；一笔订单在发布前更新乘客位置和更新时间，其余存储字段不变，发布过程无云业务POST。

隔离Android14模拟器与合成API对手覆盖3秒提示、后台直接抢单、5秒最近司机授予、取消重开、地图拖动、1.3倍字号与空列表；真实资金、个人设备/OEM、物理声音和实车未验。AVD及本地测试服务已关闭。见[实际发布回执](coordination/evidence/UIF-20261102-01/release/FINAL-RELEASE-RECEIPT.json)、[构建证明](coordination/evidence/UIF-20261102-01/build/FINAL-BUILD-PROOF.json)、[原生验收](coordination/evidence/UIF-20261102-01/native/FINAL_REVIEW.json)和[独立差量复核](coordination/evidence/UIFB-20261102-01/C4_DELTA_REVIEW.json)。

## 新单提醒与最近司机竞抢（历史司机25）

司机听单时，新订单在前台弹窗或后台悬浮窗提示3秒，可直接点击抢单；提示收起后仍可在订单大厅查看。未授予悬浮窗权限时使用系统通知及其“立即抢单”按钮。系统通知与浮窗需要用户在系统设置中授权，系统强杀后需重新打开应用。

普通共享即时、预约订单由首位有效抢单司机开启服务端固定5秒竞抢；截止后从仍符合接单条件的候选中，按入场时有效定位到乘客起点的直线距离选出唯一司机。同距按入场先后及司机ID确定。候选等待期间不开放乘客电话或进入接驾。获派司机在乘客上车前取消，同一订单重新开启下一轮；上车后沿用原取消限制。乘客选价、议价、私有示例和金额规则保持。

产品源 `36fdf2c1bddd859f3dff22fbeb2d7e70aa94ec7c`，司机 `0.3.22-cloud / code25`，原包名和签名。独立后端307项及2项额外HTTP/CAS测试、司机122项单元测试和8组隔离原生场景通过。Claude主要实现，Codex完成额度中断后的取消弹窗修复，另一会话复核通过。原生使用一个隔离模拟器及合成API对手；未验证多台个人手机、实车、OEM省电和物理语音。见[最终构建](coordination/evidence/GRAB-20261101-01/FINAL_BUILD_PROOF.json)、[原生验收](coordination/evidence/GRAB-20261101-01/native/FINAL_REVIEW.json)及[独立差量复核](coordination/evidence/GRABRB-20261101-01/C2_DELTA_REVIEW.json)。

[PR51](https://github.com/Dadong520/yijiexing/pull/51)准确headCI通过后已合并，产品merge `03fbf3e198e690d06d7b1dac65e106cf1411865c`。独立体验API的default100及所有既有API标签均切到 `driver-demo-grab-36fdf2c`，标签名与URL保持，临时标签移除，避免旧服务绕过竞抢规则。后台整个配置和IAM、API其他ENV/身份/automatic/min0max1/请求计费/900秒/并发1均保持。司机原包已上传、受generation条件保护归档旧24并提升固定对象；本机从公开HTTPS入口完整下载，文件大小和SHA256与已验原包相同，并对公开下载包实际运行aapt/apksigner核对版本25、包名和原签名。乘客23原包与固定generation保持。发布前后48→48笔原订单及2→2联系人完整行相同，旧数据0丢失/0字段变化，云业务POST0。见[实际发布回执](coordination/evidence/GRAB-20261101-01/release/FINAL-RELEASE-RECEIPT.json)。

## 应用内导航与途经点往返（司机24已发布）

有有效异地途经点的订单允许起终点相同，保留全路段累计估价与原有最多两个途经点。司机的订单卡、接单确认和新订单弹窗展示完整有序途经信息；应用内嵌高德导航，按下一处未完成途经点逐段指引，完成后再前往终点。功能面板可上拉展开、下拉至全屏地图，并保留恢复入口。

导航页复用接驾、尾号核验、途经点确认、距离与乘客同意、送达等原业务操作。导航到达只提示，不自动推进订单。司机明确点击联系乘客后，服务端仅向当前归属司机开放有效订单的下单联系人快照，确认后打开系统拨号页，不会自动呼出或冒充隐私中继；旧单无可靠号码快照会明确提示不可用。

产品源 `6cdcee1a68d57465e4196243f22478c69733654c`，司机 `0.3.21-cloud / code24`，乘客原 `1.1.21-experience / code23` 源码与安装包保持。Claude实现，Codex独立复核与实际执行后端284、司机95项单测及19组隔离原生场景，原包签名/身份/私有值检查通过。高德真实道路算路和指引已在模拟GPS的隔离ARM64模拟器中观察到；未验证实车行驶、语音、OEM或实际电话接通。范围和产物绑定见[原生验收](coordination/evidence/NAVI-20261031-01/D2-native/FINAL_REVIEW.json)和[构建证明](coordination/evidence/NAVI-20261031-01/FINAL_BUILD_PROOF.json)。

[PR49](https://github.com/Dadong520/yijiexing/pull/49)已准确head CI通过并合并，产品merge `6a52f55402b49f5d736b68ea58a860a53c7c4a27`。已更新独立体验API与司机安装包，由同一独立项目的一次性校验任务从公开HTTPS入口完整下载，大小和SHA256与独立验收原包一致，以全字节相等绑定原包已验的版本24、包名和原签名；没有冒称在云端重新运行Android验包工具；乘客23原安装包与固定对象generation保持，无需重装乘客。旧司机23受generation条件保护归档。

API `driver-demo-navi-6cdcee1`使用已构建不可变镜像，default100及稳定user-test入口均切新版，其他历史QA tags保持。实际custom/default/user-test只读新接口、健康和鉴权回读通过。API其他配置、IAM、ENV、服务身份、automatic/min0/max1/请求计费/API900秒及并发1保持；后台完整配置与IAM保持原样。发布前后46→46笔旧订单完整存储行相同，0丢失/0字段修改/0新增，比较范围仅passenger_orders。云业务POST0；没有用线上真实订单和资金跑验收。见[实际发布回执](coordination/evidence/NAVI-20261031-01/release/FINAL-RELEASE-RECEIPT.json)。

## 上一轮地点选择与界面简化（历史版本23）

[PR47](https://github.com/Dadong520/yijiexing/pull/47)已合并并实际发布。产品源0ef2a8d3982dfca0e85a3b756a6004c1825ba798，合并SHAa1527d2b27aeb2a5dd97e40736fd8e0bb5f4841f；准确headb78b7fcedbae1be7cffa3360bb9944a450a43c88/CI41197382855 SUCCESS。乘客1.1.21-experience/code23、司机0.3.20-cloud/code23，原包名、原签名可覆盖安装。

乘客点选有效常用、历史或搜索地点后直接回填返回，无需“使用此地点”二次按钮；缺少有效坐标的旧地点会显示原因并按名称搜索，不能把未知位置当作零坐标。途经点入口移入目的地页，最多两个，可修改和删除。选址只修改草稿，不会自动叫车或支付；修改已有订单目的地仍保留明确的重新估价确认。

两端共享组件采用白色与中性色、克制品牌色、较轻边线，减少渐变、重阴影和重复卡片，突出路线与主要操作；金额独立整行，辅助按钮在窄屏可换行。沿用原三态地图功能面板、手动起点保护、新草稿定位起点和空终点规则。

Claude实现，Codex分别负责独立源审与构建/隔离模拟器验收，root核对准确源码及产物后合并发布。实际执行范围、测试数量、截图和未运行项见[独立验收](coordination/evidence/RIDEF-20261031-01/FINAL_REVIEW.json)及[构建来源](coordination/evidence/RIDEF-20261031-01/FINAL_BUILD_PROOF.json)，不将源码复核或合成数据场景称作完整真实业务验证。

两个公开HTTPS整包均完整下载核对，大小、SHA256、包名、版本及原签名与独立验收产物一致。发布前后45→45笔订单，旧订单0丢失、0字段变化，新增0；仅比较passenger_orders。仅替换独立体验项目安装包，旧22按generation条件归档；后端/后台产品树及CloudRun配置、IAM、revision和traffic保持。实际回执见[发布记录](coordination/evidence/RIDE-20261031-01/release/FINAL-RELEASE-RECEIPT.json)。

真实高德底图、POI/逆地理/路线成功和个人手机/OEM未验证；本轮隔离QA不带provider凭据。真实资金、认证与微信发布不在本轮范围。各项未运行与资源清理结果以独立验收记录为准。

## 上一轮地图拖动与乘客选址（历史版本22）

[PR45](https://github.com/Dadong520/yijiexing/pull/45)已合并并实际发布。产品源d6d5206a82f16987fd51371044fb12e76ba9f8d8，产品合并SHA49bc669ec8f412756eb782498bcedeecb4098b52；准确head125699eb8729e43bd3ec83d2db50bd292b479afd/CI41185604204 SUCCESS。乘客1.1.20-experience/code22、司机0.3.19-cloud/code22，原包名/原签名支持覆盖安装。

乘客出行首页、乘客订单、司机听单首页和司机行程页均支持功能面板三态拖动：上拖展开并滚动全部功能，半展同时看地图和功能，下拖至全屏地图，仅保留恢复入口。全屏暂隐藏应用顶栏、身份栏和底部导航，恢复、返回或账号切换后还原；订单阶段变化继续露出关键操作。屏幕配置重建按设计回到半展开，避免遗留隐藏导航，不承诺跨重建保持全屏。

乘客新草稿以可靠当前定位作为起点，目的地名称及坐标默认空，手动起点和已有草稿/订单不被覆盖。起终点选址每次查询为空，地图在上、输入和模糊结果在下；选中并确认才修改草稿，取消保留原值。新查询立即作废旧选择，防抖/搜索期间不能确认旧点；路线不完整时不能交换或提交。

Claude完成三阶段实现与退修，Codex独立业务及原生验收。最终D6实际乘客54/司机77项单测零失败，双原包及隔离测试包重新构建；M1/M2/M3四页面拖动、滚动末项、全屏、点击恢复、阶段、返回、小屏键盘、账号和定位/选址保护通过。少数早期原生场景按明确函数/处理器相同继承，旧图保留原SHA；没有把所有图伪标最终版。模拟器、本地服务和端口转发已清理。root tools27/mini74/check与相关扫描用例1通过，实际执行及继承来源见记录。

两个公开HTTPS整包已完整下载，大小、SHA256、包名、版本和原签名均匹配独立验收原包。发布前后45→45笔订单，旧订单0丢失/0字段改，新增0；比较范围仅passenger_orders。仅替换独立体验项目GCS安装包，旧21受generation保护归档；后端/后台产品树、CloudRun完整配置、IAM、revision和traffic不变，automatic/min0/max1/请求计费及concurrency1保持。

隔离QA无provider凭据且离线；真实底图、正向POI/模糊结果成功、逆地理、路线及相机位移/捏合成功未验证。地图区域触摸仲裁、尺寸和控件验证不等于provider成功。无个人手机/OEM/真实资金或云业务写，合成阶段不代表完整真实行程。见[实际发布回执](coordination/evidence/MAPS-20261031-01/release/FINAL-RELEASE-RECEIPT.json)、[最终独立验收](coordination/evidence/MAPSF-20261031-01/FINAL_REVIEW.json)和[最终构建来源](coordination/evidence/MAPSF-20261031-01/FINAL_BUILD_PROOF.json)。

## 上一轮司乘界面优化（历史版本21）

[PR43](https://github.com/Dadong520/yijiexing/pull/43)已合并并实际发布。产品源ecc9d8d0e63f5ee1c9a8f45df87e92f7b42e0ea5，产品合并SHA8e8da981faa54de0bd12d24e1921d3d20a3d570b，准确PR head089ea8c/CI41063380582 SUCCESS。乘客1.1.19-experience/code21、司机0.3.18-cloud/code21，原包名/原签名支持覆盖安装。

Claude完成主要实现和审查退回修复，Codex独立验收。统一字号、按钮、弹窗及个人中心，乘客订单操作固定底部、地点/途经点通过选点、欠款提示合并；司机听单设置收紧，工具移至个人中心，行程导航与主操作同行，钱包按页签查看。独立验收发现的小屏大字按钮截字、证件待审重复催更新已修复复验，原失败图与记录保留。

实际17d集成单测乘客54/司机77零失败，root tools27/mini74及项目检查PASS；后续只修改弹窗布局与证件显示，按明确来源继承相关测试，不冒称最终SHA重跑。乘客281构建整树等同最终ECC，司机ECC重新构建；独立原生G1/P1–P4/D1–D3及两项差量复验PASS，隔离环境已清理。场景含合成状态与模拟资金，未把每个阶段布局检查称完整真实订单生命周期。

两公开HTTPS整包已重新完整下载，版本、包名、原签名、大小和SHA256与验收原包一致。初次下载未完整和并发429保留；在不改服务单请求配置的情况下单独下载后均PASS。发布前后45笔原订单全部存储字段一致，0丢失/0修改/0新增；范围为passenger_orders，不扩称全部数据库表。仅GCS安装包替换，旧20受generation保护归档；API/admin完整配置、IAM、revision和traffic保持，automatic/min0/max1/请求计费未改。

本轮没有后台或后端功能变更。真实地图服务/逆地理/外部高德接收、OEM、个人手机、真实资金未验；微信缺AppID未微信编译或发布。未提交叫车草稿在返回编辑/设置时保留，跨底栏重建保留不是本轮承诺。见[实际发布回执](coordination/evidence/UIT-20261030-01/release/FINAL-RELEASE-RECEIPT.json)、[最终独立原生验收](coordination/evidence/UI30F-20261030-01/NATIVE_ACCEPTANCE_FINAL.json)与[最终构建来源](coordination/evidence/UI30F-20261030-01/BUILD_PROOF_ecc9d8d.json)。

## 上一轮导航、定位和确认交互（历史版本20）

[PR41](https://github.com/Dadong520/yijiexing/pull/41)已合并并实际发布，产品源6ab66bdcd20b43dfd314917881342dcdcc165a9e，合并SHA3fdd19cb5bcb89ef19999e9fd7c2dac7571323f8。乘客1.1.18-experience/code20、司机0.3.17-cloud/code20，原包名/原签名支持覆盖安装。Claude Code负责实现与修复，Codex独立完成业务、原生及发布数据复核。

司机在真实进入接驾或行程阶段后自动打开现有外部导航，保留手动入口；乘客确认按账号/订单/请求隔离，失败能重试、点击时重验状态与有效期。定位默认起点尊重权限与手动选择，地址400ms搜索可取消并重试；公告/权限引导/内外确认框按优先级显示。司机身份栏位于地图上方，钱包列表默认3条可展开。

独立验收包括791基线7组/65原生截图，以及最终两条说明文字的6ab差量重建/2页面截图；原65图片保留原SHA。54/77项已实际执行的单测按源码对象一致或明确文案差异复用，不冒称重跑。两个公开HTTPS整包的大小、哈希、版本和原签名匹配独立验收包。44笔旧订单全保留：43笔全字段一致，1笔仅正常并发定位及更新时间变化，经独立定位回执/时间/源路径核验；严格全字段相等的初始FAIL保留，未覆盖新数据。API/admin完整配置、IAM、revision、traffic不变，仅固定GCS安装包提升，automatic/min0/max1/请求计费保持。

本地联测使用合成订单、mockGPS和实际Android Intent接收器；真实高德/逆地理成功、真实地图应用/OEM及真实资金未验。公告既有先领取后显示机制仍不能保证跨账号/进程重启后的持久补弹。见[实际完整发布回执](coordination/evidence/NAV-20261029-01/release/FINAL-RELEASE-RECEIPT.json)、[原生验收](coordination/evidence/NAVF-20261029-01/FINAL_REVIEW.json)、[文案差量](coordination/evidence/NAVF-20261029-01/COPY_DELTA_REVIEW.json)与[并发定位复核](coordination/evidence/NAVD-20261030-01/REVIEW.json)。

## 上一轮UI交互优化（历史发布）

[PR39](https://github.com/Dadong520/yijiexing/pull/39)已合并并发布，产品源137e41534f823c538fe62ff10820f491e0e55074，合并SHA a720d76e9f822dcfc860c4f324993c18f3c7b6e0。乘客1.1.17-experience/code19、司机0.3.16-cloud/code19，原包名/原体验签名。Claude Code完成主要实现，Codex分别做原生与业务语义独立审查。

司机首页整理为可筛选订单大厅，突出状态、新单金额与已知/未知距离及沙箱估算来源；钱包与个人中心重新分组，会员卡更醒目，补齐语义图标和空状态。乘客全屏选址可滚动历史，返回不改草稿，取消成功才回首页、失败留详情，详情返回统一首页，个人中心功能直接展开。

非作者原生31/70项单测、双构建和57组截图通过；乘客完整源码子树同最终版继承已验收构建，司机按最终SHA重建。mini74及10页25JS检查、准确PR head CI通过，原包名/版本19/原签名/HTTPS/hash及私有值零匹配通过。两公开HTTPS整包与独立验收包完全一致，42笔旧订单全部字段一致。此次仅更新固定APK对象，API/admin完整配置、IAM、revision与traffic未改；仍automatic/min0/max1/既有请求计费。

实际地图provider/手机OEM与真实资金未在本轮验证；隔离原生QA使用合成数据，未宣称三端真实业务全通过。见[实际发布报告](coordination/evidence/UIO-20261029-01/release/FINAL-RELEASE-REPORT.md)、[完整回执](coordination/evidence/UIO-20261029-01/release/FINAL-RELEASE-RECEIPT.json)和[原生独立验收](coordination/evidence/UIOV-20261029-01/REVIEW.json)。

## 首轮配色升级与Claude Code接入（历史发布）

产品107e226d1d23fc6d7ef5dab75229962bd38306d8已通过[PR37](https://github.com/Dadong520/yijiexing/pull/37)合并并发布。乘客1.1.16-experience/code18、司机0.3.15-cloud/code18，原包名/原体验签名。保留青绿品牌，加入蓝/暖橙/紫模块层次，统一危险操作与状态色，增强文字和交互轮廓对比度。后台与双Android已更新；小程序共享样式已改，仍缺AppID未微信发布。

非作者原生验收/双端构建与31/63项测试、mini74、admin4、协作门禁27通过；公开HTTPS两个整包/hash/版本/原签名匹配，原有39订单全字段一致。两服务ccui-107e226-test1为100%，配置/IAM/automatic/min0max1/请求计费保持。高德真实鉴权、OEM及全部页面穷举未验，模拟账务边界未改变。见[实际发布回执](coordination/evidence/CCUI-20261029-01/release/FINAL-RELEASE-REPORT.md)与[独立原生结果](coordination/evidence/CCUIV-20261029-01/REVIEW.json)。

Claude Code已真实接入并完成主力实现，Gemini按用户决定暂时停派；唯一协调者仍负责派单、独立验收、合并发布，Astra只按疑难派单。

## 上一批乘客端UI体验版（历史发布）

固定产品7d6dc6014906c80be87b39f4433ec494ae067098已完成13图涉及页面改造与三类持久默认项，乘客1.1.15-experience/code17，司机不变。详情首屏金额取消、整页行程设置保草稿、紧凑列表/空态、联系帮助页、回执和投诉层级均经隔离模拟器复核；本地数据为合成场景。默认HTTP6组、兼容13组、运营7组、Android31与构建、mini74组件等同、独立版本/签名/Key0检查通过，见[本轮独立验收](coordination/evidence/PUI-20261028-01/INDEPENDENT_ACCEPTANCE.md)。[PR32](https://github.com/Dadong520/yijiexing/pull/32)已合并主分支a542f6640681956f330e91bc67ecf2f62cfcbda8；API/后台新版100%，乘客固定APK已更新并完成HTTPS整包、原签名回读。发布前后39旧单全部存储字段一致，实际部署与边界见[本轮发布回执](coordination/evidence/PUI-20261028-01/release/FINAL-RELEASE-REPORT.md)。

## 《修改意见 2.0》首批能力（历史发布）

首批完成公司与客服电话、公告草稿发布撤回、地区乘客功能发布开关和三证提前60天提醒/新证审核替换。后台位置：**平台运维→公告管理、公司与客服电话、乘客端功能配置；司机管理→资质到期提醒**。原32类保留在**配置与治理→历史草稿与人工记录**。

固定产品817ed22已独立验收：7组新HTTP/13组兼容、真实隔离后台DOM、Android24/63和构建、mini72/admin4；frontend独立复核root包签名/版本/hash及源码绑定。见[独立验收](coordination/evidence/PMV-20261028-01/INDEPENDENT_ACCEPTANCE.md)。[PR30](https://github.com/Dadong520/yijiexing/pull/30)已合并主分支7402b117d55bd4d0f1404a5ae2ff0c1cf2e8e0a5，后台/API新版均100%流量，两固定APK已更新、旧包已归档；真实HTTPS整包下载/hash/包名/版本/原签名均回读通过。该批发布时38笔旧单保留，一笔实时定位并发刷新，其余订单字段一致。见[实际发布回执](coordination/evidence/PMV-20261028-01/release/FINAL-RELEASE-REPORT.md)，部署细节与限制见[STATE](coordination/STATE.md)。旧版发布记录保留PR28/PR29。

高德控制台乘客SHA1字母O/数字0笔误已由用户修正，原SDK生成请求从10008恢复10000/1POI；实际手机底图与地点搜索仍待用户验证，本轮无凭据隔离QA不作真实地图成功证据。微信真机、部分设备GUI未测。支付、退款、提现、发票均模拟；分账与积分已按BIZ-10接入独立体验环境，见11月12日发布记录。文档28组剩余需求后续分批，PMPOST未集成。两APK沿用原签名支持覆盖安装，不把本版称全项目最终验收。

当前源码路径：`candidates/driver-0.3.6-r2/android`（目录名历史保留，实际版本看Gradle）、`apps/passenger-android`、`apps/admin-console/web`、`apps/cloud-service`。本机唯一可写后端工作树按STATE指定，不能同时修改重复快照。releases和冻结v8保存原基线，不直接改。

## 已验证的本轮能力与边界

新版本权限引导、司机前台/后台新单提醒；接客/送达默认300米，超距或定位不可靠须本人乘客同意，后台可配。独立双模拟器与后台同单完成29.26元模拟支付；完整范围、失败/未测项见[验收报告](coordination/evidence/REL-20261025-02/REPORT.md)与[运行/回退说明](coordination/evidence/REL-20261025-02/OPERATIONS.md)。不能把模拟器测试写成所有厂商真机、永久常驻或正式支付已验收。

独立Google Cloud项目`yijiexing-driver-demo-1023/us-west1`采用Cloud Run自动伸缩、按请求计费、min0/max1；无访问自动缩0，下次请求自动启动，不保活、不自动手工暂停。旧“云已暂停，必须用户通知才恢复”状态已过时。通过适用测试后由coordinator统一发布，保留后台账号/会话/RBAC/审计、服务间IAM、数据和接口；driver-admin按用户授权取消外层IAP；禁止连接原测试/生产。

支付、退款、提现均模拟。地图/短信/微信身份/实名认证/发票/厂商推送缺少真实配置时逐项记NOT_RUN，不用H5预览或模拟回执冒充真实接入。密码、密钥、私有账号库、APK、缓存不入Git；大文件优先直连。
